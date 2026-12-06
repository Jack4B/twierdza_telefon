package io.github.jack4b.shield.feature.adblock

import io.github.jack4b.shield.engine.dns.IpTcpPacket
import io.github.jack4b.shield.engine.dns.IpUdpPacket
import io.github.jack4b.shield.engine.dns.TlsSniExtractor
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.DatagramSocket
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
 * Lekka, czysto Kotlinowa Zapora Pakietowa TCP/UDP (2.3.0) oparta na pojedynczym `Selector` NIO:
 * - przechwytuje ruch TCP i UDP z tunelu VPN w trybie Pełnej Zapory (bez roota i bez natywnych blobów),
 * - inspekcja TLS ClientHello SNI oraz HTTP `Host:` PRZED zestawieniem gniazda do serwera (zero MITM, zero wycieku pakietów),
 * - kontrola QUIC (UDP:443) zmuszająca przeglądarki do bezpiecznego fallbacku na TCP:443 pod kontrolą SNI,
 * - natychmiastowy kill-switch (TCP RST) dla sesji przy zgaszonym ekranie (Screen-Off), Lockdown i Tylko Wi-Fi.
 */
internal class PacketFirewall(
    private val protectTcp: (Socket) -> Boolean,
    private val protectUdp: (DatagramSocket) -> Boolean,
    private val writeTun: (ByteArray) -> Unit,
    private val resolveOwner: (proto: Int, src: ByteArray, srcPort: Int, dst: ByteArray, dstPort: Int) -> FirewallOwner?,
    private val cutReasonFor: (FirewallOwner?) -> String?,
    private val shouldBlockSni: (host: String, owner: FirewallOwner?) -> String?,
    private val isSniBlockingEnabled: () -> Boolean,
    private val isBlockQuicEnabled: () -> Boolean,
    private val isBlockBrowserDohEnabled: () -> Boolean,
    private val onDnsPacket: (IpUdpPacket) -> Unit,
    private val onBlockedEvent: (hostOrTarget: String, reason: String, owner: FirewallOwner?, isSni: Boolean, isQuic: Boolean) -> Unit,
) {
    data class FirewallOwner(val pkg: String, val label: String, val system: Boolean)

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
        @Volatile var clientSeq: Long,
        @Volatile var serverSeq: Long,
        @Volatile var lastActive: Long = System.currentTimeMillis(),
        @Volatile var upstreamStarted: Boolean = false,
        @Volatile var connected: Boolean = false,
        @Volatile var clientFin: Boolean = false,
        @Volatile var serverFin: Boolean = false,
        @Volatile var closed: Boolean = false,
        @Volatile var channel: SocketChannel? = null,
        @Volatile var selectionKey: SelectionKey? = null,
        val pendingWrites: ConcurrentLinkedQueue<ByteBuffer> = ConcurrentLinkedQueue(),
    )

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
        val killedTcp = tcpSessions.values.filter { predicate(it.owner) }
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
        if (isBlockQuicEnabled() && TlsSniExtractor.isQuicPacket(pkt.destinationPort, pkt.payload.size)) {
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
            val owner = resolveOwner(IpTcpPacket.PROTO_TCP, pkt.source, pkt.sourcePort, pkt.destination, pkt.destinationPort)
            val cutReason = cutReasonFor(owner)
            if (cutReason != null) {
                writeTun(pkt.rstReply())
                onBlockedEvent(formatTarget(pkt.destination, pkt.destinationPort), cutReason, owner, false, false)
                return
            }
            // Blokada obchodzenia DNS przez hardcoded IP DoH/DoT (8.8.8.8:443, 1.1.1.1:443, port 853)
            if (isBlockBrowserDohEnabled() &&
                (pkt.destinationPort == 853 || (pkt.destinationPort == 443 && TlsSniExtractor.isKnownPublicDohIp(pkt.destination)))
            ) {
                writeTun(pkt.rstReply())
                onBlockedEvent(formatTarget(pkt.destination, pkt.destinationPort), "DoH/DoT bypass", owner, true, false)
                return
            }

            if (tcpSessions.size >= MAX_TCP_SESSIONS) evictOldestTcp()
            val initialServerSeq = seqGen.addAndGet(65_537L) and 0xFFFF_FFFFL
            val session = TcpSession(
                key = key,
                srcBytes = pkt.source,
                dstBytes = pkt.destination,
                owner = owner,
                clientSeq = (pkt.seq + 1L) and 0xFFFF_FFFFL,
                serverSeq = (initialServerSeq + 1L) and 0xFFFF_FFFFL,
            )
            tcpSessions[key] = session
            writeTun(pkt.synAckReply(serverSeq = initialServerSeq))
            return
        }

        val session = existing ?: run {
            if (!pkt.isRst) writeTun(pkt.rstReply())
            return
        }
        session.lastActive = System.currentTimeMillis()

        // Sprawdzenie reguł także dla otwartych sesji (np. zgasł ekran lub włączono Lockdown w trakcie połączenia)
        val cutReason = cutReasonFor(session.owner)
        if (cutReason != null) {
            closeTcp(session, sendRst = true)
            onBlockedEvent(formatTarget(pkt.destination, pkt.destinationPort), cutReason, session.owner, false, false)
            return
        }

        if (pkt.payload.isNotEmpty()) {
            // Proste odrzucenie duplikatu retransmisji: akceptuj gdy seq pasuje do oczekiwanego clientSeq
            val expected = session.clientSeq
            if (pkt.seq != expected) {
                // Wyślij aktualny ACK, żeby klient zsynchronizował okno
                sendTcpControl(session, IpTcpPacket.FLAG_ACK)
                return
            }
            session.clientSeq = (expected + pkt.payload.size) and 0xFFFF_FFFFL

            if (!session.upstreamStarted) {
                // Inspekcja pierwszego segmentu (TLS ClientHello SNI lub HTTP Host) PRZED otwarciem połączenia w świat!
                if (isSniBlockingEnabled()) {
                    val host = TlsSniExtractor.extractSni(pkt.payload) ?: TlsSniExtractor.extractHttpHost(pkt.payload)
                    if (host != null) {
                        val blockReason = shouldBlockSni(host, session.owner)
                        if (blockReason != null) {
                            closeTcp(session, sendRst = true)
                            onBlockedEvent(host, "SNI · $blockReason", session.owner, true, false)
                            return
                        }
                    }
                }
                sendTcpControl(session, IpTcpPacket.FLAG_ACK)
                session.pendingWrites.add(ByteBuffer.wrap(pkt.payload))
                startTcpUpstream(session)
            } else {
                sendTcpControl(session, IpTcpPacket.FLAG_ACK)
                session.pendingWrites.add(ByteBuffer.wrap(pkt.payload))
                enableWriteInterest(session)
            }
        }

        if (pkt.isFin) {
            if (!session.clientFin) {
                session.clientFin = true
                session.clientSeq = (session.clientSeq + 1L) and 0xFFFF_FFFFL
                sendTcpControl(session, IpTcpPacket.FLAG_ACK)
                if (session.serverFin || !session.upstreamStarted) {
                    closeTcp(session, sendRst = false)
                } else {
                    pendingRegistrations.add {
                        runCatching { session.channel?.shutdownOutput() }
                    }
                    selector.wakeup()
                }
            }
        }
    }

    private fun startTcpUpstream(session: TcpSession) {
        session.upstreamStarted = true
        runCatching {
            val ch = SocketChannel.open()
            ch.configureBlocking(false)
            if (!protectTcp(ch.socket())) {
                ch.close()
                closeTcp(session, sendRst = true)
                return
            }
            ch.socket().tcpNoDelay = true
            session.channel = ch
            val remote = InetSocketAddress(InetAddress.getByAddress(session.dstBytes), session.key.dstPort)
            val immediate = ch.connect(remote)
            pendingRegistrations.add {
                if (session.closed || !ch.isOpen) {
                    runCatching { ch.close() }
                    return@add
                }
                runCatching {
                    if (immediate) {
                        session.connected = true
                        val ops = SelectionKey.OP_READ or if (session.pendingWrites.isNotEmpty()) SelectionKey.OP_WRITE else 0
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
            val k = session.selectionKey
            if (!session.closed && session.connected && k != null && k.isValid) {
                runCatching { k.interestOps(k.interestOps() or SelectionKey.OP_WRITE) }
            }
        }
        selector.wakeup()
    }

    // ---------- Selector I/O Loop ----------

    private fun ioLoop() {
        val readBuf = ByteBuffer.allocate(16_384)
        var lastGc = System.currentTimeMillis()
        while (running.get()) {
            try {
                while (true) {
                    val task = pendingRegistrations.poll() ?: break
                    task()
                }
                selector.select(500L)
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
                if (now - lastGc >= 5_000L) {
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
                    session.connected = true
                    session.lastActive = System.currentTimeMillis()
                    val ops = SelectionKey.OP_READ or if (session.pendingWrites.isNotEmpty()) SelectionKey.OP_WRITE else 0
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
                if (session.pendingWrites.isEmpty()) {
                    key.interestOps(key.interestOps() and SelectionKey.OP_WRITE.inv())
                }
            }
            if (key.isValid && key.isReadable) {
                readBuf.clear()
                val n = ch.read(readBuf)
                if (n < 0) {
                    if (!session.serverFin) {
                        session.serverFin = true
                        sendTcpControl(session, IpTcpPacket.FLAG_FIN or IpTcpPacket.FLAG_ACK)
                        session.serverSeq = (session.serverSeq + 1L) and 0xFFFF_FFFFL
                    }
                    closeTcp(session, sendRst = false)
                    return
                }
                if (n > 0) {
                    session.lastActive = System.currentTimeMillis()
                    readBuf.flip()
                    val all = ByteArray(n)
                    readBuf.get(all)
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
        } catch (_: Exception) {
            closeTcp(session, sendRst = true)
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

    private fun sendTcpControl(session: TcpSession, flags: Int) {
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
        if (session.closed) return
        session.closed = true
        tcpSessions.remove(session.key, session)
        if (sendRst) {
            runCatching { sendTcpControl(session, IpTcpPacket.FLAG_RST or IpTcpPacket.FLAG_ACK) }
        }
        runCatching { session.selectionKey?.cancel() }
        runCatching { session.channel?.close() }
        session.pendingWrites.clear()
    }

    private fun closeUdp(session: UdpSession) {
        udpSessions.remove(session.key, session)
        runCatching { session.selectionKey?.cancel() }
        runCatching { session.channel.close() }
    }

    private fun cleanupIdle(now: Long) {
        tcpSessions.values.filter { now - it.lastActive > TCP_IDLE_MS }.forEach { closeTcp(it, sendRst = false) }
        udpSessions.values.filter { now - it.lastActive > UDP_IDLE_MS }.forEach { closeUdp(it) }
    }

    private fun evictOldestTcp() {
        tcpSessions.values.minByOrNull { it.lastActive }?.let { closeTcp(it, sendRst = false) }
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
        private const val MSS_CHUNK = 1360
        private const val MAX_TCP_SESSIONS = 256
        private const val MAX_UDP_SESSIONS = 128
        private const val TCP_IDLE_MS = 120_000L
        private const val UDP_IDLE_MS = 45_000L
        private const val HEX = "0123456789abcdef"
    }
}
