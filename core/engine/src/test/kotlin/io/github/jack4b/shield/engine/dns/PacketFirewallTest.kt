package io.github.jack4b.shield.engine.dns

import io.github.jack4b.shield.engine.web.CaMode
import io.github.jack4b.shield.engine.web.LocalCa
import io.github.jack4b.shield.engine.web.LocalHttpsProxy
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Rygorystyczne testy maszyny stanów TCP/UDP [PacketFirewall] i mostu loopback z [LocalHttpsProxy]:
 * 1. Pełne 4-etapowe zamykanie TCP (FIN/ACK bez fałszywego RST → brak ERR_CONNECTION_RESET).
 * 2. Pakiet PSH+ACK+FIN w jednym segmencie (opróżnienie kolejki zapisu przed shutdownOutput()).
 * 3. Wielosegmentowy TLS 1.3 Post-Quantum ClientHello (> 1360 B) — składanie przed inspekcją SNI.
 * 4. Odrzucanie IPv6 SYN od razu (fail-fast RST) w sieci bez globalnego IPv6 (natychmiastowy fallback IPv4).
 * 5. Kontrola przepływu (backpressure) dla transferu 128 KB > okno 48 KB bez zakleszczeń i utraty bajtów.
 * 6. End-to-end most TUN -> PacketFirewall -> LocalHttpsProxy (real TLS ServerHello podpisane LocalCa!).
 */
class PacketFirewallTest {
    private val cleanups = mutableListOf<() -> Unit>()
    private val clientV4 = byteArrayOf(10, 111, 222.toByte(), 1)
    private val loopbackV4 = byteArrayOf(127, 0, 0, 1)

    @AfterTest
    fun tearDown() {
        cleanups.reversed().forEach { runCatching(it) }
        cleanups.clear()
    }

    private fun startFirewall(
        hasGlobalIpv6: Boolean = true,
        sniBlocker: (String) -> String? = { null },
        httpsInterceptor: ((String, String, Int, PacketFirewall.FirewallOwner?) -> PacketFirewall.HttpsInterceptTarget?)? = null,
    ): Pair<PacketFirewall, LinkedBlockingQueue<IpTcpPacket>> {
        val out = LinkedBlockingQueue<IpTcpPacket>()
        val fw = PacketFirewall(
            protectTcp = { true },
            protectUdp = { true },
            writeTun = { raw -> IpTcpPacket.parse(raw)?.let(out::add) },
            resolveOwner = { _, _, _, _, _ -> PacketFirewall.FirewallOwner("com.android.chrome", "Chrome", false) },
            cutReasonFor = { null },
            shouldBlockSni = { host, _ -> sniBlocker(host) },
            isSniBlockingEnabled = { true },
            isBlockQuicEnabled = { true },
            isBlockBrowserDohEnabled = { true },
            hasGlobalIpv6 = { hasGlobalIpv6 },
            httpsInterceptor = httpsInterceptor,
            onDnsPacket = {},
            onBlockedEvent = { _, _, _, _, _ -> },
        )
        fw.start()
        cleanups += { fw.stop() }
        return fw to out
    }

    private fun buildClientHello(sni: String, padBytes: Int = 0): ByteArray {
        val hostBytes = sni.toByteArray(Charsets.US_ASCII)
        // Extension: server_name (0x0000)
        val sniEntryLen = 1 + 2 + hostBytes.size
        val sniListLen = sniEntryLen
        val extSni = ByteArrayOutputStream().apply {
            write(0x00); write(0x00)
            write((sniListLen + 2) ushr 8); write((sniListLen + 2) and 0xFF)
            write(sniListLen ushr 8); write(sniListLen and 0xFF)
            write(0x00)
            write(hostBytes.size ushr 8); write(hostBytes.size and 0xFF)
            write(hostBytes)
        }.toByteArray()

        // Optional padding extension (0x0015) simulating Chrome ML-KEM Post-Quantum ClientHello > 1360 B
        val extPad = if (padBytes > 0) {
            ByteArrayOutputStream().apply {
                write(0x00); write(0x15)
                write(padBytes ushr 8); write(padBytes and 0xFF)
                write(ByteArray(padBytes))
            }.toByteArray()
        } else {
            ByteArray(0)
        }

        val allExt = extSni + extPad
        val body = ByteArrayOutputStream().apply {
            write(0x03); write(0x03) // TLS 1.2 legacy version
            write(ByteArray(32) { 0x11 }) // random
            write(0x00) // session id len = 0
            write(0x00); write(0x04); write(0x13); write(0x01); write(0x13); write(0x02) // TLS 1.3 ciphers
            write(0x01); write(0x00) // compression null
            write(allExt.size ushr 8); write(allExt.size and 0xFF)
            write(allExt)
        }.toByteArray()

        val handshake = ByteArrayOutputStream().apply {
            write(0x01) // ClientHello
            write((body.size ushr 16) and 0xFF)
            write((body.size ushr 8) and 0xFF)
            write(body.size and 0xFF)
            write(body)
        }.toByteArray()

        return ByteArrayOutputStream().apply {
            write(0x16); write(0x03); write(0x01)
            write((handshake.size ushr 8) and 0xFF)
            write(handshake.size and 0xFF)
            write(handshake)
        }.toByteArray()
    }

    @Test
    fun `czyste 4-etapowe zamykanie TCP bez falszywego RST przy zamykaniu przez serwer`() {
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        cleanups += { server.close() }
        thread(isDaemon = true) {
            runCatching {
                server.accept().use { c ->
                    val buf = ByteArray(1024)
                    val n = c.getInputStream().read(buf)
                    assertTrue(n > 0)
                    c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nOK".toByteArray())
                    c.getOutputStream().flush()
                }
            }
        }

        val (fw, out) = startFirewall()
        val dstPort = server.localPort
        val srcPort = 41_001
        var cSeq = 1000L

        // SYN -> SYN-ACK
        fw.onTunPacket(IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, dstPort, cSeq, 0L, IpTcpPacket.FLAG_SYN), 40)
        val synAck = assertNotNull(out.poll(3, TimeUnit.SECONDS))
        assertTrue(synAck.isSyn && synAck.isAck)
        cSeq++
        var sSeq = synAck.seq + 1

        // ACK + HTTP GET
        val req = "GET / HTTP/1.1\r\nHost: czyjtonumer.info.pl\r\n\r\n".toByteArray()
        val dataPkt = IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, dstPort, cSeq, sSeq, IpTcpPacket.FLAG_PSH or IpTcpPacket.FLAG_ACK, payload = req)
        fw.onTunPacket(dataPkt, dataPkt.size)
        cSeq += req.size

        // Odbierz dane odpowiedzi oraz FIN+ACK serwera; wyślij ACK na dane i FIN klienta; ZAKAZ jakichkolwiek RST!
        val received = ByteArrayOutputStream()
        var sawFin = false
        val deadline = System.currentTimeMillis() + 5_000
        while (!sawFin && System.currentTimeMillis() < deadline) {
            val p = out.poll(200, TimeUnit.MILLISECONDS) ?: continue
            assertFalse(p.isRst, "PacketFirewall NIE MOŻE wysyłać RST przy normalnym zamykaniu!")
            if (p.payload.isNotEmpty()) {
                received.write(p.payload)
                sSeq = (p.seq + p.payload.size) and 0xFFFF_FFFFL
                val ack = IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, dstPort, cSeq, sSeq, IpTcpPacket.FLAG_ACK)
                fw.onTunPacket(ack, ack.size)
            }
            if (p.isFin) {
                sawFin = true
                sSeq = (p.seq + p.payload.size + 1) and 0xFFFF_FFFFL
                val finAck = IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, dstPort, cSeq, sSeq, IpTcpPacket.FLAG_FIN or IpTcpPacket.FLAG_ACK)
                fw.onTunPacket(finAck, finAck.size)
            }
        }
        assertTrue(sawFin, "Serwer powinien wysłać FIN+ACK")
        assertTrue(received.toString(Charsets.UTF_8).endsWith("\r\n\r\nOK"))

        // Wyślij jeszcze spóźniony ACK po zamknięciu — NIGDY nie może wywołać RST (źródło ERR_CONNECTION_RESET w 2.3.0)!
        val lateAck = IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, dstPort, cSeq + 1, sSeq, IpTcpPacket.FLAG_ACK)
        fw.onTunPacket(lateAck, lateAck.size)
        Thread.sleep(150)
        val extra = generateSequence { out.poll() }.toList()
        assertTrue(extra.none { it.isRst }, "Spóźniony ACK po zamknięciu nie może wywoływać RST!")
    }

    @Test
    fun `PSH+ACK+FIN w jednym segmencie dostarcza cale cialo bez ClosedChannelException`() {
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        cleanups += { server.close() }
        val serverSaw = LinkedBlockingQueue<String>()
        thread(isDaemon = true) {
            runCatching {
                server.accept().use { c ->
                    val all = c.getInputStream().readBytes().toString(Charsets.UTF_8)
                    serverSaw.add(all)
                    c.getOutputStream().write("GOT:${all.length}".toByteArray())
                    c.getOutputStream().flush()
                }
            }
        }

        val (fw, out) = startFirewall()
        val dstPort = server.localPort
        val srcPort = 41_002
        var cSeq = 5000L

        fw.onTunPacket(IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, dstPort, cSeq, 0L, IpTcpPacket.FLAG_SYN), 40)
        val synAck = assertNotNull(out.poll(3, TimeUnit.SECONDS))
        cSeq++
        val sSeq = synAck.seq + 1

        // Pojedynczy segment z PSH + ACK + FIN naraz!
        val body = "HELLO-SINGLE-FIN-SEGMENT".toByteArray()
        val pkt = IpTcpPacket.build(
            false, clientV4, loopbackV4, srcPort, dstPort, cSeq, sSeq,
            IpTcpPacket.FLAG_PSH or IpTcpPacket.FLAG_ACK or IpTcpPacket.FLAG_FIN,
            payload = body,
        )
        fw.onTunPacket(pkt, pkt.size)

        assertEquals("HELLO-SINGLE-FIN-SEGMENT", serverSaw.poll(3, TimeUnit.SECONDS))
        val received = ByteArrayOutputStream()
        val deadline = System.currentTimeMillis() + 3_000
        while (received.size() < 6 && System.currentTimeMillis() < deadline) {
            val p = out.poll(200, TimeUnit.MILLISECONDS) ?: continue
            assertFalse(p.isRst, "PSH+ACK+FIN nie może powodować RST!")
            if (p.payload.isNotEmpty()) received.write(p.payload)
        }
        assertEquals("GOT:24", received.toString(Charsets.UTF_8))
    }

    @Test
    fun `skladanie wielosegmentowego TLS 1_3 Post-Quantum ClientHello i blokada SNI`() {
        val (fw, out) = startFirewall(sniBlocker = { host -> if (host == "ads.tracker.example") "tracker" else null })
        val srcPort = 41_003
        var cSeq = 9000L

        fw.onTunPacket(IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, 443, cSeq, 0L, IpTcpPacket.FLAG_SYN), 40)
        val synAck = assertNotNull(out.poll(3, TimeUnit.SECONDS))
        cSeq++
        val sSeq = synAck.seq + 1

        // 1800-bajtowy Post-Quantum ClientHello podzielony na 2 segmenty po 1360 B + reszta
        val ch = buildClientHello("ads.tracker.example", padBytes = 1700)
        assertTrue(ch.size > 1360)
        val seg1 = ch.copyOfRange(0, 1360)
        val seg2 = ch.copyOfRange(1360, ch.size)

        val p1 = IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, 443, cSeq, sSeq, IpTcpPacket.FLAG_ACK, payload = seg1)
        fw.onTunPacket(p1, p1.size)
        cSeq += seg1.size
        // Po 1. segmencie musi wrócić ACK (bez RST!), żeby Chrome dosłał 2. segment
        val ack1 = assertNotNull(out.poll(2, TimeUnit.SECONDS))
        assertTrue(ack1.isAck && !ack1.isRst)

        val p2 = IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, 443, cSeq, sSeq, IpTcpPacket.FLAG_PSH or IpTcpPacket.FLAG_ACK, payload = seg2)
        fw.onTunPacket(p2, p2.size)

        // Po złożeniu pełnego ClientHello SNI wykrywa ads.tracker.example i zrywa połączenie przez RST!
        var sawRst = false
        val deadline = System.currentTimeMillis() + 3_000
        while (!sawRst && System.currentTimeMillis() < deadline) {
            val p = out.poll(200, TimeUnit.MILLISECONDS) ?: continue
            if (p.isRst) sawRst = true
        }
        assertTrue(sawRst, "Zablokowana domena w 2-segmentowym ClientHello musi dostać RST")
    }

    @Test
    fun `brak globalnego IPv6 natychmiast odrzuca SYN IPv6 (fail-fast fallback na IPv4)`() {
        val (fw, out) = startFirewall(hasGlobalIpv6 = false)
        val src6 = InetAddress.getByName("fd00::1").address
        val dst6 = InetAddress.getByName("2606:4700:4700::1111").address
        val syn = IpTcpPacket.build(true, src6, dst6, 41_004, 443, 1234L, 0L, IpTcpPacket.FLAG_SYN)
        fw.onTunPacket(syn, syn.size)

        val reply = assertNotNull(out.poll(2, TimeUnit.SECONDS))
        assertTrue(reply.isRst && !reply.isSyn, "IPv6 SYN na sieci IPv4-only musi dostać natychmiastowe RST, a nie SYN-ACK!")
    }

    @Test
    fun `transfer 128 KB z kontrola okna odbiorczego klienta (backpressure bez zakleszczen)`() {
        val expected = ByteArray(128 * 1024) { ((it * 17 + 3) and 0xFF).toByte() }
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        cleanups += { server.close() }
        thread(isDaemon = true) {
            runCatching {
                server.accept().use { c ->
                    c.getInputStream().read() // czekaj na 1 bajt żądania
                    c.getOutputStream().write(expected)
                    c.getOutputStream().flush()
                }
            }
        }

        val (fw, out) = startFirewall()
        val dstPort = server.localPort
        val srcPort = 41_005
        var cSeq = 20_000L

        fw.onTunPacket(IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, dstPort, cSeq, 0L, IpTcpPacket.FLAG_SYN, window = 16_384), 40)
        val synAck = assertNotNull(out.poll(3, TimeUnit.SECONDS))
        cSeq++
        var sSeq = synAck.seq + 1

        val req = IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, dstPort, cSeq, sSeq, IpTcpPacket.FLAG_PSH or IpTcpPacket.FLAG_ACK, window = 16_384, payload = byteArrayOf(0x47))
        fw.onTunPacket(req, req.size)
        cSeq++

        val received = ByteArrayOutputStream(expected.size)
        val deadline = System.currentTimeMillis() + 10_000
        while (received.size() < expected.size && System.currentTimeMillis() < deadline) {
            val p = out.poll(250, TimeUnit.MILLISECONDS) ?: continue
            assertFalse(p.isRst, "Nieoczekiwany RST podczas transferu 128 KB")
            if (p.payload.isNotEmpty()) {
                assertEquals(sSeq, p.seq, "Segmenty TCP muszą przychodzić w ścisłej kolejności seq")
                received.write(p.payload)
                sSeq = (sSeq + p.payload.size) and 0xFFFF_FFFFL
                // Potwierdzamy odbiór oknem 16 KB (mniejszym niż 128 KB → wymusza wielokrotne pauzowanie i wznawianie OP_READ!)
                val ack = IpTcpPacket.build(false, clientV4, loopbackV4, srcPort, dstPort, cSeq, sSeq, IpTcpPacket.FLAG_ACK, window = 16_384)
                fw.onTunPacket(ack, ack.size)
            }
        }
        assertEquals(expected.size, received.size(), "Musi dotrzeć pełne 128 KB bez zakleszczenia backpressure")
        assertContentEquals(expected, received.toByteArray())
    }

    @Test
    fun `most PacketFirewall do LocalHttpsProxy dostarcza prawdziwy TLS ServerHello z LocalCa`() {
        val tmpDir = Files.createTempDirectory("tarcza-bridge-test").toFile()
        cleanups += { tmpDir.deleteRecursively() }
        val ca = LocalCa(tmpDir).apply { generate(setOf("wp.pl"), CaMode.PORTALS) }
        val proxy = LocalHttpsProxy(ca = ca).apply { start() }
        cleanups += { proxy.stop() }

        val (fw, out) = startFirewall(
            httpsInterceptor = { host, _, port, _ ->
                if (port == 443 && ca.covers(host)) PacketFirewall.HttpsInterceptTarget(proxy.port, proxy.authToken) else null
            },
        )
        val srcPort = 41_006
        var cSeq = 70_000L

        // 1. SYN do publicznego IP na port 443 (most kieruje na 127.0.0.1:proxy.port, bez sieci!)
        val fakeRemote = byteArrayOf(203.toByte(), 0, 113, 10)
        fw.onTunPacket(IpTcpPacket.build(false, clientV4, fakeRemote, srcPort, 443, cSeq, 0L, IpTcpPacket.FLAG_SYN), 40)
        val synAck = assertNotNull(out.poll(3, TimeUnit.SECONDS))
        assertTrue(synAck.isSyn && synAck.isAck)
        cSeq++
        var sSeq = synAck.seq + 1

        // 2. Prawdziwy ClientHello wygenerowany przez JDK SSLEngine (z SNI = www.wp.pl i prawdziwymi rozszerzeniami TLS 1.3!)
        val ks = java.security.KeyStore.getInstance("PKCS12").apply { load(null, null); setCertificateEntry("ca", ca.cert!!) }
        val tmf = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
        val clientCtx = javax.net.ssl.SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }
        val engine = clientCtx.createSSLEngine("www.wp.pl", 443).apply {
            useClientMode = true
            sslParameters = sslParameters.apply {
                endpointIdentificationAlgorithm = "HTTPS"
                serverNames = listOf(javax.net.ssl.SNIHostName("www.wp.pl"))
            }
            beginHandshake()
        }
        val chBuf = java.nio.ByteBuffer.allocate(engine.session.packetBufferSize)
        engine.wrap(java.nio.ByteBuffer.allocate(0), chBuf)
        chBuf.flip()
        val ch = ByteArray(chBuf.remaining()).also { chBuf.get(it) }
        assertTrue(ch.size > 100 && TlsSniExtractor.extractSni(ch) == "www.wp.pl")

        // Wyślij ClientHello w segmentach <= 1360 B przez TUN (jak prawdziwy telefon!)
        var off = 0
        while (off < ch.size) {
            val len = minOf(1360, ch.size - off)
            val seg = ch.copyOfRange(off, off + len)
            val chPkt = IpTcpPacket.build(false, clientV4, fakeRemote, srcPort, 443, cSeq, sSeq, IpTcpPacket.FLAG_PSH or IpTcpPacket.FLAG_ACK, payload = seg)
            fw.onTunPacket(chPkt, chPkt.size)
            cSeq = (cSeq + len) and 0xFFFF_FFFFL
            off += len
        }

        // 3. Z LocalHttpsProxy przez PacketFirewall wraca prawdziwy rekord TLS Handshake (0x16 0x03 ... ServerHello + certyfikat LocalCa)!
        val tlsReply = ByteArrayOutputStream()
        val deadline = System.currentTimeMillis() + 5_000
        while (tlsReply.size() < 200 && System.currentTimeMillis() < deadline) {
            val p = out.poll(250, TimeUnit.MILLISECONDS) ?: continue
            assertFalse(p.isRst, "Most PacketFirewall -> LocalHttpsProxy nie może zwracać RST")
            if (p.payload.isNotEmpty()) {
                tlsReply.write(p.payload)
                sSeq = (p.seq + p.payload.size) and 0xFFFF_FFFFL
                val ack = IpTcpPacket.build(false, clientV4, fakeRemote, srcPort, 443, cSeq, sSeq, IpTcpPacket.FLAG_ACK)
                fw.onTunPacket(ack, ack.size)
            }
        }
        val bytes = tlsReply.toByteArray()
        assertTrue(bytes.size >= 200, "LocalHttpsProxy powinien odesłać TLS ServerHello + certyfikat, otrzymano ${bytes.size} B")
        assertEquals(0x16, bytes[0].toInt() and 0xFF, "Pierwszy bajt odpowiedzi musi być rekordem TLS Handshake (0x16)")
        assertEquals(0x03, bytes[1].toInt() and 0xFF, "Drugi bajt musi być wersją TLS (0x03)")
    }
}
