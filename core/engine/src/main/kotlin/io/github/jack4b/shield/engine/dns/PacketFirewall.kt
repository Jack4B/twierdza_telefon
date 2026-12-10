package io.github.jack4b.shield.engine.dns

import java.io.ByteArrayOutputStream
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Stabilna, czysto Kotlinowa Zapora Pakietowa TCP/UDP (3.0.0) oparta na pojedynczym `Selector` NIO:
 * - prawidłowe 4-etapowe zamykanie TCP (`FIN_WAIT` / `CLOSING` z 10 s karencją zamiast przedwczesnego RST),
 * - kontrola przepływu (backpressure) wg rzeczywistego okna odbiorczego klienta (`clientWindow` + `clientAck`),
 * - składanie wielosegmentowego `TLS 1.3 ClientHello` (ML-KEM / Post-Quantum > 1360 B) przed inspekcją SNI,
 * - kontrola QUIC (UDP:443), natychmiastowy kill-switch (TCP RST) przy zgaszonym ekranie / Lockdown
 *   oraz bezpieczny most loopback do [io.github.jack4b.shield.engine.web.LocalHttpsProxy].
 */
class PacketFirewall(
    private val protectTcp: (Socket) -> Boolean,
    private val protectUdp: (DatagramSocket) -> Boolean,
    private val writeTun: (ByteArray) -> Unit,
    private val resolveOwner: (proto: Int, src: ByteArray, srcPort: Int, dst: ByteArray, dstPort: Int) -> FirewallOwner?,
    private val cutReasonFor: (FirewallOwner?) -> String?,
    private val shouldBlockSni: (host: String, owner: FirewallOwner?) -> String?,
    private val isSniBlockingEnabled: () -> Boolean,
    private val isBlockQuicEnabled: () -> Boolean,
    private val isBlockBrowserDohEnabled: () -> Boolean,
    private val shouldBlockQuic: (FirewallOwner?) -> Boolean = { isBlockQuicEnabled() },
    private val shouldBlockDohBypass: (FirewallOwner?) -> Boolean = { isBlockBrowserDohEnabled() },
    private val hasGlobalIpv6: () -> Boolean = { true },
    private val httpsInterceptor: ((sniHost: String, dstIp: String, dstPort: Int, owner: FirewallOwner?) -> HttpsInterceptTarget?)? = null,
    private val onDnsPacket: (IpUdpPacket) -> Unit,
    private val onBlockedEvent: (hostOrTarget: String, reason: String, owner: FirewallOwner?, isSni: Boolean, isQuic: Boolean) -> Unit,
) {
    data class FirewallOwner(
        val pkg: String,
        val label: String,
        val system: Boolean,
        val allPkgs: List<String> = listOf(pkg),
    )

    data class HttpsInterceptTarget(val proxyPort: Int, val authToken: String)

    private data class FlowKey(
        val ipv6: Boolean,
        val src: String,
        val srcPort: Int,
        val dst: String,
        val dstPort: Int,
    )

    private class TcpSession(
        val key: FlowKey,
        val srcBytes: ByteArray,
        val dstBytes: ByteArray,
        val owner: FirewallOwner?,
        var clientSeq: Long,
        var serverSeq: Long,
        var clientAck: Long,
        var clientWindow: Int,
        @Volatile var lastActive: Long = System.currentTimeMillis(),
        var upstreamStarted: Boolean = false,
        var connected: Boolean = false,
        @Volatile var connectStartedAt: Long = 0L,
        var readPaused: Boolean = false,
        var clientFin: Boolean = false,
        var outputShutdown: Boolean = false,
        var localProxyPort: Int = 0,
        @Volatile var serverFin: Boolean = false,
        @Volatile var closingSince: Long = 0L,
        @Volatile var closed: Boolean = false,
        @Volatile var channel: SocketChannel? = null,
        @Volatile var selectionKey: SelectionKey? = null,
        var sniBuffer: ByteArrayOutputStream? = null,
        val pendingWrites: ConcurrentLinkedQueue<ByteBuffer> = ConcurrentLinkedQueue(),
    ) {
        fun inFlightBytes(): Long = (serverSeq - clientAck) and 0xFFFF_FFFFL

        fun availableWindow(): Int {
            val win = clientWindow.coerceIn(MIN_WINDOW_FLOOR, MAX_IN_FLIGHT)
            val used = inFlightBytes()
            if (used > 0x7FFF_FFFFL) return win // wrap-around guard gdy clientAck jeszcze przed serverSeq
            return (win - used.toInt()).coerceAtLeast(0)
        }
    }

    private class UdpSession(
        val key: FlowKey,
        val srcBytes: ByteArray,
        val dstBytes: ByteArray,
        val owner: FirewallOwner?,
        val channel: DatagramChannel,
        @Volatile var selectionKey: SelectionKey? = null,
        @Volatile var lastActive: Long = System.currentTimeMillis(),
    )

    private val running = AtomicBoolean(false)
    private val selector: Selector = Selector.open()
    private val tcpSessions = ConcurrentHashMap<FlowKey, TcpSession>()
    private val udpSessions = ConcurrentHashMap<FlowKey, UdpSession>()
    private val pendingRegistrations = ConcurrentLinkedQueue<() -> Unit>()
    private val seqGen = AtomicLong((System.nanoTime() and 0x3FFF_FFFFL) + 100_000L)
    private var ioThread: Thread? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        ioThread = Thread(::ioLoop, "tarcza-net-io").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        tcpSessions.values.forEach { closeTcp(it, sendRst = false) }
        tcpSessions.clear()
        udpSessions.values.forEach { closeUdp(it) }
        udpSessions.clear()
        runCatching { selector.wakeup() }
        runCatching { selector.close() }
        ioThread?.interrupt()
        ioThread = null
    }

    /** Natychmiastowe zerwanie aktywnych sesji TCP (RST) i UDP pasujących do predykatu (np. zgaszony ekran / Lockdown). */
    fun killSessions(predicate: (FirewallOwner?) -> Boolean) {
        val killedTcp = tcpSessions.values.filter { !it.serverFin && predicate(it.owner) }
        killedTcp.forEach { closeTcp(it, sendRst = true) }
        val killedUdp = udpSessions.values.filter { predicate(it.owner) }
        killedUdp.forEach { closeUdp(it) }
        if (killedTcp.isNotEmpty() || killedUdp.isNotEmpty()) {
            runCatching { selector.wakeup() }
        }
    }

    /** Główny punkt wejścia z wątku odczytu TUN dla surowego pakietu IPv4/IPv6. */
    fun onTunPacket(raw: ByteArray, length: Int) {
        if (length < 20 || !running.get()) return
        val version = raw[0].toInt() ushr 4
        val proto = when (version) {
            4 -> raw[9].toInt() and 0xFF
            6 -> if (length >= 40) raw[6].toInt() and 0xFF else return
            else -> return
        }
        when (proto) {
            17 -> IpUdpPacket.parse(raw, length)?.let(::handleUdp)
            IpTcpPacket.PROTO_TCP -> IpTcpPacket.parse(raw, length)?.let(::handleTcp)
        }
    }

    // ---------- UDP ----------

    private fun handleUdp(pkt: IpUdpPacket) {
        // Port 53 (także hardcoded DNS typu 8.8.8.8:53) → zawsze do silnika DNS Tarczy!
        if (pkt.destinationPort == 53) {
            onDnsPacket(pkt)
            return
        }
        if (pkt.ipv6 && !hasGlobalIpv6()) return

        val key = flowKey(pkt.ipv6, pkt.source, pkt.sourcePort, pkt.destination, pkt.destinationPort)
        val existing = udpSessions[key]
        val owner = existing?.owner ?: resolveOwner(17, pkt.source, pkt.sourcePort, pkt.destination, pkt.destinationPort)

        val cutReason = cutReasonFor(owner)
        if (cutReason != null) {
            existing?.let(::closeUdp)
            onBlockedEvent(formatTarget(pkt.destination, pkt.destinationPort), cutReason, owner, false, false)
            return
        }

        // Kontrola QUIC (UDP:443): odrzucenie zmusza przeglądarkę do przejścia na TCP:443 (pod kontrolą SNI).
        if (shouldBlockQuic(owner) && TlsSniExtractor.isQuicPacket(pkt.destinationPort, pkt.payload.size)) {
            existing?.let(::closeUdp)
            onBlockedEvent("QUIC:${formatTarget(pkt.destination, pkt.destinationPort)}", "QUIC (UDP 443)", owner, false, true)
            return
        }

        val session = existing ?: createUdpSession(key, pkt, owner) ?: return
        session.lastActive = System.currentTimeMillis()
        runCatching {
            val dst = InetSocketAddress(InetAddress.getByAddress(pkt.destination), pkt.destinationPort)
            session.channel.send(ByteBuffer.wrap(pkt.payload), dst)
        }.onFailure { closeUdp(session) }
    }

    private fun createUdpSession(key: FlowKey, pkt: IpUdpPacket, owner: FirewallOwner?): UdpSession? {
        if (udpSessions.size >= MAX_UDP_SESSIONS) evictOldestUdp()
        return runCatching {
            val ch = DatagramChannel.open()
            ch.configureBlocking(false)
            if (!protectUdp(ch.socket())) {
                ch.close()
                return null
            }
            val session = UdpSession(key, pkt.source, pkt.destination, owner, ch)
            udpSessions[key] = session
            pendingRegistrations.add {
                if (ch.isOpen) {
                    runCatching {
                        session.selectionKey = ch.register(selector, SelectionKey.OP_READ, session)
                    }.onFailure { closeUdp(session) }
                }
            }
            selector.wakeup()
            session
        }.getOrNull()
    }

    // ---------- TCP ----------

    private fun handleTcp(pkt: IpTcpPacket) {
        val key = flowKey(pkt.ipv6, pkt.source, pkt.sourcePort, pkt.destination, pkt.destinationPort)
        val existing = tcpSessions[key]

        if (pkt.isRst) {
            existing?.let { closeTcp(it, sendRst = false) }
            return
        }

        // Nowe połączenie TCP (SYN bez ACK)
        if (pkt.isSyn && !pkt.isAck) {
            existing?.let { closeTcp(it, sendRst = false) }
            // Jeśli sieć fizyczna nie ma globalnego IPv6, odrzuć SYN od razu — Happy Eyeballs natychmiast użyje IPv4.
            if (pkt.ipv6 && !hasGlobalIpv6()) {
                writeTun(pkt.rstReply())
                return
            }
            val owner = resolveOwner(IpTcpPacket.PROTO_TCP, pkt.source, pkt.sourcePort, pkt.destination, pkt.destinationPort)
            val cutReason = cutReasonFor(owner)
            if (cutReason != null) {
                writeTun(pkt.rstReply())
                onBlockedEvent(formatTarget(pkt.destination, pkt.destinationPort), cutReason, owner, false, false)
                return
            }
            // Blokada obchodzenia DNS przez hardcoded IP DoH/DoT (8.8.8.8:443, 1.1.1.1:443, port 853)
            if (shouldBlockDohBypass(owner) &&
                (pkt.destinationPort == 853 || (pkt.destinationPort == 443 && TlsSniExtractor.isKnownPublicDohIp(pkt.destination)))
            ) {
                writeTun(pkt.rstReply())
                onBlockedEvent(formatTarget(pkt.destination, pkt.destinationPort), "DoH/DoT bypass", owner, true, false)
                return
            }

            if (tcpSessions.size >= MAX_TCP_SESSIONS) evictOldestTcp()
            val initialServerSeq = seqGen.addAndGet(65_537L) and 0xFFFF_FFFFL
            val nextServerSeq = (initialServerSeq + 1L) and 0xFFFF_FFFFL
            val session = TcpSession(
                key = key,
                srcBytes = pkt.source,
                dstBytes = pkt.destination,
                owner = owner,
                clientSeq = (pkt.seq + 1L) and 0xFFFF_FFFFL,
                serverSeq = nextServerSeq,
                clientAck = initialServerSeq,
                clientWindow = pkt.window.coerceAtLeast(MIN_WINDOW_FLOOR),
            )
            tcpSessions[key] = session
            writeTun(pkt.synAckReply(serverSeq = initialServerSeq))
            return
        }

        val session = existing ?: run {
            // Nigdy nie odpowiadamy RST na same pakiety ACK/FIN po już zamkniętej sesji — to wywoływało ERR_CONNECTION_RESET!
            if (pkt.payload.isNotEmpty() && !pkt.isFin) writeTun(pkt.rstReply())
            return
        }

        var shouldResumeRead = false
        var shouldStartUpstream = false
        var shouldEnableWrite = false
        var shouldShutdownOutput = false
        var sniBlockedHost: String? = null
        var sniBlockedReason: String? = null
        var cutReasonHit: String? = null
        var closeClean = false

        synchronized(session) {
            if (session.closed) return
            session.lastActive = System.currentTimeMillis()

            // 1. Aktualizacja okna odbiorczego i monotonicznego clientAck (bez wyścigu z wątkiem I/O!)
            if (pkt.isAck) {
                val advance = (pkt.ack - session.clientAck) and 0xFFFF_FFFFL
                if (advance in 1L..0x7FFF_FFFFL) {
                    session.clientAck = pkt.ack
                }
                if (pkt.window > 0) session.clientWindow = pkt.window
                if (session.readPaused && !session.serverFin && session.availableWindow() >= MSS_CHUNK) {
                    session.readPaused = false
                    shouldResumeRead = true
                }
                if (session.serverFin && session.clientFin && session.clientAck == session.serverSeq) {
                    closeClean = true
                    return@synchronized
                }
                // Protokoły „serwer mówi pierwszy” (IMAP, SMTP, SSH, gry poza 80/443): otwórz gniazdo od razu po ACK.
                if (!session.upstreamStarted && pkt.payload.isEmpty() && !pkt.isFin && session.key.dstPort !in SNI_INSPECT_PORTS) {
                    session.upstreamStarted = true
                    shouldStartUpstream = true
                }
            }

            // 2. Sprawdzenie reguł dla aktywnych sesji (np. zgasł ekran lub włączono Lockdown w trakcie połączenia)
            if (!session.serverFin) {
                val cut = cutReasonFor(session.owner)
                if (cut != null) {
                    cutReasonHit = cut
                    return@synchronized
                }
            }

            // 3. Dane od klienta (payload)
            if (pkt.payload.isNotEmpty()) {
                val expected = session.clientSeq
                if (pkt.seq != expected) {
                    // Retransmisja lub pakiet poza kolejnością — odeślij bieżący ACK
                    sendTcpControlLocked(session, IpTcpPacket.FLAG_ACK)
                    return@synchronized
                }
                session.clientSeq = (expected + pkt.payload.size) and 0xFFFF_FFFFL
                sendTcpControlLocked(session, IpTcpPacket.FLAG_ACK)

                if (!session.upstreamStarted) {
                    val outcome = inspectInitialPayloadLocked(session, pkt.payload)
                    when (outcome) {
                        is InitialPayloadOutcome.WaitMore -> Unit
                        is InitialPayloadOutcome.Block -> {
                            sniBlockedHost = outcome.host
                            sniBlockedReason = outcome.reason
                            return@synchronized
                        }
                        is InitialPayloadOutcome.Forward -> {
                            session.upstreamStarted = true
                            shouldStartUpstream = true
                        }
                    }
                } else if (!session.serverFin && !session.outputShutdown) {
                    session.pendingWrites.add(ByteBuffer.wrap(pkt.payload))
                    shouldEnableWrite = true
                }
            }

            // 4. Zamknięcie od strony klienta (FIN) — nigdy nie wywołuj shutdownOutput() przed opróżnieniem pendingWrites!
            if (pkt.isFin && !session.clientFin) {
                session.clientFin = true
                session.clientSeq = (session.clientSeq + 1L) and 0xFFFF_FFFFL
                sendTcpControlLocked(session, IpTcpPacket.FLAG_ACK)
                if (session.serverFin) {
                    closeClean = true
                } else if (!session.upstreamStarted) {
                    val buf = session.sniBuffer
                    if (buf != null && buf.size() > 0) {
                        val buffered = buf.toByteArray()
                        session.sniBuffer = null
                        session.pendingWrites.add(ByteBuffer.wrap(buffered))
                        session.upstreamStarted = true
                        shouldStartUpstream = true
                    } else {
                        sendTcpControlLocked(session, IpTcpPacket.FLAG_FIN or IpTcpPacket.FLAG_ACK)
                        session.serverFin = true
                        session.serverSeq = (session.serverSeq + 1L) and 0xFFFF_FFFFL
                        session.closingSince = System.currentTimeMillis()
                    }
                } else if (session.connected && session.pendingWrites.isEmpty() && !session.outputShutdown) {
                    session.outputShutdown = true
                    shouldShutdownOutput = true
                }
            }
        }

        if (closeClean) {
            closeTcp(session, sendRst = false)
            return
        }
        if (cutReasonHit != null) {
            closeTcp(session, sendRst = true)
            onBlockedEvent(formatTarget(pkt.destination, pkt.destinationPort), cutReasonHit, session.owner, false, false)
            return
        }
        if (sniBlockedHost != null) {
            closeTcp(session, sendRst = true)
            onBlockedEvent(sniBlockedHost, "SNI · ${sniBlockedReason.orEmpty()}", session.owner, true, false)
            return
        }
        if (shouldStartUpstream) startTcpUpstream(session)
        if (shouldEnableWrite) enableWriteInterest(session)
        if (shouldResumeRead) resumeReadInterest(session)
        if (shouldShutdownOutput) {
            pendingRegistrations.add {
                runCatching { session.channel?.shutdownOutput() }
            }
            selector.wakeup()
        }
    }

    private sealed class InitialPayloadOutcome {
        data object WaitMore : InitialPayloadOutcome()
        data object Forward : InitialPayloadOutcome()
        data class Block(val host: String, val reason: String) : InitialPayloadOutcome()
    }

    /**
     * Inspekcja początkowych bajtów (TLS ClientHello SNI / HTTP Host) — wywoływana pod `synchronized(session)`.
     * Obsługuje wielosegmentowe TLS 1.3 Post-Quantum ClientHello (Chrome ML-KEM > 1360 B),
     * blokowanie SNI oraz opcjonalne kierowanie ruchu HTTPS przeglądarki do lokalnego [LocalHttpsProxy].
     */
    private fun inspectInitialPayloadLocked(session: TcpSession, payload: ByteArray): InitialPayloadOutcome {
        val existingBuf = session.sniBuffer
        val data: ByteArray = if (existingBuf == null) {
            payload
        } else {
            existingBuf.write(payload)
            existingBuf.toByteArray()
        }
        val sniEnabled = isSniBlockingEnabled()
        val interceptor = httpsInterceptor

        if (sniEnabled || (interceptor != null && session.key.dstPort == 443)) {
            if (data.size >= 5 && (data[0].toInt() and 0xFF) == 0x16 && (data[1].toInt() and 0xFF) == 0x03) {
                val recordLen = 5 + (((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF))
                if (data.size < recordLen && data.size < MAX_SNI_BUFFER && recordLen <= MAX_SNI_BUFFER) {
                    if (existingBuf == null) {
                        session.sniBuffer = ByteArrayOutputStream(recordLen.coerceAtMost(MAX_SNI_BUFFER)).apply { write(payload) }
                    }
                    return InitialPayloadOutcome.WaitMore
                }
            }
            val tlsSni = TlsSniExtractor.extractSni(data)
            val host = tlsSni ?: TlsSniExtractor.extractHttpHost(data)
            if (sniEnabled && host != null) {
                val blockReason = shouldBlockSni(host, session.owner)
                if (blockReason != null) {
                    session.sniBuffer = null
                    return InitialPayloadOutcome.Block(host, blockReason)
                }
            }
            // Warstwa 3 (Tarcza 3.0.0): jeśli aktywny jest Lokalny Filtr HTTPS i host+przeglądarka kwalifikują się,
            // kierujemy to połączenie na loopback 127.0.0.1:<proxyPort> z 1-liniowym tokenem autoryzacji.
            if (interceptor != null && session.key.dstPort == 443 && tlsSni != null) {
                val dstIp = runCatching { InetAddress.getByAddress(session.dstBytes).hostAddress }.getOrNull()
                if (dstIp != null) {
                    val target = interceptor(tlsSni, dstIp, session.key.dstPort, session.owner)
                    if (target != null && target.proxyPort > 0) {
                        session.localProxyPort = target.proxyPort
                        val preamble = io.github.jack4b.shield.engine.web.LocalHttpsProxy.buildPreamble(
                            authToken = target.authToken,
                            host = tlsSni,
                            dstIp = dstIp,
                            dstPort = session.key.dstPort,
                            pkg = session.owner?.pkg,
                        )
                        session.sniBuffer = null
                        session.pendingWrites.add(ByteBuffer.wrap(preamble))
                        session.pendingWrites.add(ByteBuffer.wrap(data))
                        return InitialPayloadOutcome.Forward
                    }
                }
            }
        }

        session.sniBuffer = null
        session.pendingWrites.add(ByteBuffer.wrap(data))
        return InitialPayloadOutcome.Forward
    }

    private fun startTcpUpstream(session: TcpSession) {
        runCatching {
            val ch = SocketChannel.open()
            ch.configureBlocking(false)
            val proxyPort = synchronized(session) { session.localProxyPort }
            val remote = if (proxyPort > 0) {
                // Loopback 127.0.0.1 nie wchodzi w tunel TUN — nie wymaga protectTcp().
                InetSocketAddress(LOOPBACK_INET, proxyPort)
            } else {
                if (!protectTcp(ch.socket())) {
                    ch.close()
                    closeTcp(session, sendRst = true)
                    return
                }
                InetSocketAddress(InetAddress.getByAddress(session.dstBytes), session.key.dstPort)
            }
            ch.socket().tcpNoDelay = true
            runCatching { ch.socket().keepAlive = true }
            session.channel = ch
            session.connectStartedAt = System.currentTimeMillis()
            val immediate = ch.connect(remote)
            pendingRegistrations.add {
                val closed = synchronized(session) { session.closed }
                if (closed || !ch.isOpen) {
                    runCatching { ch.close() }
                    return@add
                }
                runCatching {
                    if (immediate) {
                        var shutOut = false
                        val ops = synchronized(session) {
                            session.connected = true
                            val hasWrites = session.pendingWrites.isNotEmpty()
                            if (!hasWrites && session.clientFin && !session.outputShutdown) {
                                session.outputShutdown = true
                                shutOut = true
                            }
                            SelectionKey.OP_READ or if (hasWrites) SelectionKey.OP_WRITE else 0
                        }
                        if (shutOut) runCatching { ch.shutdownOutput() }
                        session.selectionKey = ch.register(selector, ops, session)
                    } else {
                        session.selectionKey = ch.register(selector, SelectionKey.OP_CONNECT, session)
                    }
                }.onFailure { closeTcp(session, sendRst = true) }
            }
            selector.wakeup()
        }.onFailure {
            closeTcp(session, sendRst = true)
        }
    }

    private fun enableWriteInterest(session: TcpSession) {
        pendingRegistrations.add {
            val shouldEnable = synchronized(session) {
                !session.closed && session.connected && session.pendingWrites.isNotEmpty()
            }
            val k = session.selectionKey
            if (shouldEnable && k != null && k.isValid) {
                runCatching { k.interestOps(k.interestOps() or SelectionKey.OP_WRITE) }
            }
        }
        selector.wakeup()
    }

    private fun resumeReadInterest(session: TcpSession) {
        pendingRegistrations.add {
            val shouldEnable = synchronized(session) {
                !session.closed && session.connected && !session.serverFin && !session.readPaused
            }
            val k = session.selectionKey
            if (shouldEnable && k != null && k.isValid) {
                runCatching { k.interestOps(k.interestOps() or SelectionKey.OP_READ) }
            }
        }
        selector.wakeup()
    }

    // ---------- Selector I/O Loop ----------

    private fun ioLoop() {
        val readBuf = ByteBuffer.allocate(32_768)
        var lastGc = System.currentTimeMillis()
        while (running.get()) {
            try {
                while (true) {
                    val task = pendingRegistrations.poll() ?: break
                    task()
                }
                selector.select(250L)
                if (!running.get()) break
                val it = selector.selectedKeys().iterator()
                while (it.hasNext()) {
                    val key = it.next()
                    it.remove()
                    if (!key.isValid) continue
                    when (val att = key.attachment()) {
                        is TcpSession -> handleTcpKey(key, att, readBuf)
                        is UdpSession -> handleUdpKey(att, readBuf)
                    }
                }
                val now = System.currentTimeMillis()
                if (now - lastGc >= 1_500L) {
                    lastGc = now
                    cleanupIdle(now)
                }
            } catch (_: Exception) {
                if (!running.get()) break
            }
        }
    }

    private fun handleTcpKey(key: SelectionKey, session: TcpSession, readBuf: ByteBuffer) {
        if (session.closed) return
        val ch = session.channel ?: return
        try {
            if (key.isConnectable) {
                if (ch.finishConnect()) {
                    var shutOut = false
                    val ops = synchronized(session) {
                        if (session.closed) return
                        session.connected = true
                        session.lastActive = System.currentTimeMillis()
                        val hasWrites = session.pendingWrites.isNotEmpty()
                        if (!hasWrites && session.clientFin && !session.outputShutdown) {
                            session.outputShutdown = true
                            shutOut = true
                        }
                        SelectionKey.OP_READ or if (hasWrites) SelectionKey.OP_WRITE else 0
                    }
                    if (shutOut) runCatching { ch.shutdownOutput() }
                    key.interestOps(ops)
                }
            }
            if (key.isValid && key.isWritable) {
                while (true) {
                    val buf = session.pendingWrites.peek() ?: break
                    ch.write(buf)
                    if (buf.hasRemaining()) break
                    session.pendingWrites.poll()
                }
                session.lastActive = System.currentTimeMillis()
                var shutOut = false
                var clearWrite = false
                synchronized(session) {
                    if (session.pendingWrites.isEmpty()) {
                        clearWrite = true
                        if (session.clientFin && !session.outputShutdown) {
                            session.outputShutdown = true
                            shutOut = true
                        }
                    }
                }
                if (clearWrite) {
                    key.interestOps(key.interestOps() and SelectionKey.OP_WRITE.inv())
                }
                if (shutOut) {
                    runCatching { ch.shutdownOutput() }
                }
            }
            if (key.isValid && key.isReadable) {
                val allowed = synchronized(session) {
                    if (session.closed || session.serverFin) return
                    val avail = session.availableWindow()
                    if (avail < MSS_CHUNK) {
                        session.readPaused = true
                        runCatching { key.interestOps(key.interestOps() and SelectionKey.OP_READ.inv()) }
                        return
                    }
                    avail
                }
                readBuf.clear()
                readBuf.limit(minOf(readBuf.capacity(), allowed))
                val n = ch.read(readBuf)
                if (n < 0) {
                    // Prawidłowe pół-zamknięcie: wysyłamy FIN+ACK i zamykamy TYLKO gniazdo serwera,
                    // ale trzymamy sesję w stanie CLOSING przez 10 s na ACK/FIN klienta (zero RST!).
                    var closeBoth = false
                    synchronized(session) {
                        if (session.closed) return
                        if (!session.serverFin) {
                            session.serverFin = true
                            session.closingSince = System.currentTimeMillis()
                            sendTcpControlLocked(session, IpTcpPacket.FLAG_FIN or IpTcpPacket.FLAG_ACK)
                            session.serverSeq = (session.serverSeq + 1L) and 0xFFFF_FFFFL
                        }
                        closeBoth = session.clientFin
                    }
                    runCatching { key.cancel() }
                    runCatching { ch.close() }
                    session.channel = null
                    session.selectionKey = null
                    if (closeBoth) {
                        closeTcp(session, sendRst = false)
                    }
                    return
                }
                if (n > 0) {
                    readBuf.flip()
                    val all = ByteArray(n)
                    readBuf.get(all)
                    synchronized(session) {
                        if (session.closed || session.serverFin) return
                        session.lastActive = System.currentTimeMillis()
                        var off = 0
                        while (off < n) {
                            val chunkLen = minOf(MSS_CHUNK, n - off)
                            val chunk = if (off == 0 && chunkLen == n) all else all.copyOfRange(off, off + chunkLen)
                            val pkt = IpTcpPacket.build(
                                ipv6 = session.key.ipv6,
                                src = session.dstBytes,
                                dst = session.srcBytes,
                                srcPort = session.key.dstPort,
                                dstPort = session.key.srcPort,
                                seq = session.serverSeq,
                                ack = session.clientSeq,
                                flags = IpTcpPacket.FLAG_PSH or IpTcpPacket.FLAG_ACK,
                                payload = chunk,
                            )
                            session.serverSeq = (session.serverSeq + chunkLen) and 0xFFFF_FFFFL
                            writeTun(pkt)
                            off += chunkLen
                        }
                    }
                }
            }
        } catch (_: Exception) {
            closeTcp(session, sendRst = !session.serverFin)
        }
    }

    private fun handleUdpKey(session: UdpSession, readBuf: ByteBuffer) {
        try {
            readBuf.clear()
            val from = session.channel.receive(readBuf) as? InetSocketAddress ?: return
            val len = readBuf.position()
            if (len <= 0) return
            session.lastActive = System.currentTimeMillis()
            val payload = ByteArray(len)
            readBuf.flip()
            readBuf.get(payload)
            val srcAddr = from.address.address
            val reply = IpUdpPacket.build(
                ipv6 = session.key.ipv6,
                src = if (srcAddr.size == session.dstBytes.size) srcAddr else session.dstBytes,
                dst = session.srcBytes,
                srcPort = from.port,
                dstPort = session.key.srcPort,
                payload = payload,
            )
            writeTun(reply)
        } catch (_: Exception) {
            closeUdp(session)
        }
    }

    private fun sendTcpControlLocked(session: TcpSession, flags: Int) {
        val pkt = IpTcpPacket.build(
            ipv6 = session.key.ipv6,
            src = session.dstBytes,
            dst = session.srcBytes,
            srcPort = session.key.dstPort,
            dstPort = session.key.srcPort,
            seq = session.serverSeq,
            ack = session.clientSeq,
            flags = flags,
        )
        writeTun(pkt)
    }

    private fun closeTcp(session: TcpSession, sendRst: Boolean) {
        var ch: SocketChannel? = null
        var k: SelectionKey? = null
        synchronized(session) {
            if (session.closed) return
            session.closed = true
            tcpSessions.remove(session.key, session)
            if (sendRst) {
                runCatching { sendTcpControlLocked(session, IpTcpPacket.FLAG_RST or IpTcpPacket.FLAG_ACK) }
            }
            k = session.selectionKey
            ch = session.channel
            session.channel = null
            session.selectionKey = null
            session.pendingWrites.clear()
            session.sniBuffer = null
        }
        runCatching { k?.cancel() }
        runCatching { ch?.close() }
    }

    private fun closeUdp(session: UdpSession) {
        udpSessions.remove(session.key, session)
        runCatching { session.selectionKey?.cancel() }
        runCatching { session.channel.close() }
    }

    private fun cleanupIdle(now: Long) {
        tcpSessions.values.forEach { s ->
            when {
                // Jeśli upstream TCP nie nawiąże połączenia w 8 s (np. martwa trasa IPv6/Wi-Fi),
                // wysyłamy RST, żeby Happy Eyeballs przeglądarki natychmiast przełączył się na zapasowy adres IP!
                s.upstreamStarted && !s.connected && s.connectStartedAt > 0L && now - s.connectStartedAt > TCP_CONNECT_TIMEOUT_MS ->
                    closeTcp(s, sendRst = true)
                (s.serverFin && now - s.closingSince > TCP_CLOSING_MS) ||
                    (!s.serverFin && now - s.lastActive > TCP_IDLE_MS) ->
                    closeTcp(s, sendRst = false)
            }
        }
        udpSessions.values.filter { now - it.lastActive > UDP_IDLE_MS }.forEach { closeUdp(it) }
    }

    private fun evictOldestTcp() {
        val candidate = tcpSessions.values.filter { it.serverFin }.minByOrNull { it.closingSince }
            ?: tcpSessions.values.minByOrNull { it.lastActive }
        candidate?.let { closeTcp(it, sendRst = false) }
    }

    private fun evictOldestUdp() {
        udpSessions.values.minByOrNull { it.lastActive }?.let { closeUdp(it) }
    }

    private fun flowKey(ipv6: Boolean, src: ByteArray, srcPort: Int, dst: ByteArray, dstPort: Int): FlowKey =
        FlowKey(ipv6, bytesHex(src), srcPort, bytesHex(dst), dstPort)

    private fun bytesHex(b: ByteArray): String = buildString(b.size * 2) {
        for (byte in b) {
            val v = byte.toInt() and 0xFF
            append(HEX[v ushr 4])
            append(HEX[v and 0x0F])
        }
    }

    private fun formatTarget(addr: ByteArray, port: Int): String = runCatching {
        "${InetAddress.getByAddress(addr).hostAddress}:$port"
    }.getOrDefault("ip:$port")

    companion object {
        private const val MSS_CHUNK = 1320
        private const val MIN_WINDOW_FLOOR = 8_192
        private const val MAX_IN_FLIGHT = 64_000
        private const val MAX_SNI_BUFFER = 8_192
        private const val MAX_TCP_SESSIONS = 1024
        private const val MAX_UDP_SESSIONS = 512
        private const val TCP_CONNECT_TIMEOUT_MS = 8_000L
        private const val TCP_CLOSING_MS = 10_000L
        private const val TCP_IDLE_MS = 300_000L
        private const val UDP_IDLE_MS = 45_000L
        private const val HEX = "0123456789abcdef"
        private val LOOPBACK_INET: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        private val SNI_INSPECT_PORTS = setOf(80, 443, 8080, 8443)
    }
}
