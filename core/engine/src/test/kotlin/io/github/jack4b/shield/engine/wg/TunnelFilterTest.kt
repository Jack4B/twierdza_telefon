package io.github.jack4b.shield.engine.wg

import io.github.jack4b.shield.engine.dns.IpTcpPacket
import io.github.jack4b.shield.engine.dns.IpUdpPacket
import io.github.jack4b.shield.engine.dns.PacketFirewall.FirewallOwner
import java.nio.ByteBuffer
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TunnelFilterTest {
    private val phone = byteArrayOf(10, 77, 0, 2)
    private val site = byteArrayOf(93, 184.toByte(), 1, 2)
    private val dns = byteArrayOf(10, 111, 222.toByte(), 1)
    private val toApp = ArrayList<ByteArray>()
    private val toServer = ArrayList<ByteArray>()
    private val asked = ArrayList<IpUdpPacket>()
    private val events = ArrayList<String>()
    private var owner = FirewallOwner("app.ok", "Ok", false)
    private var cut = setOf<String>()
    private var quic = false

    private val filter = TunnelFilter(
        virtualDns = listOf(dns),
        writeTun = { toApp += it },
        toServer = { b, n -> toServer += b.copyOf(n) },
        resolveOwner = { _, _, _, _, _ -> owner },
        cutReasonFor = { o -> "bez internetu".takeIf { o?.pkg in cut } },
        shouldBlockSni = { h, _ -> "lista".takeIf { h == "ads.example.com" } },
        isSniBlockingEnabled = { true },
        shouldBlockQuic = { quic },
        shouldBlockDohBypass = { true },
        onDnsPacket = { asked += it },
        onBlockedEvent = { t, r, _, _, _ -> events += "$t $r" },
    )

    private fun give(p: ByteArray) = filter.onTunPacket(p.copyOf(2000), p.size)
    private fun tcp(flags: Int, seq: Long, data: ByteArray = ByteArray(0), dst: ByteArray = site, port: Int = 443, from: Int = 5000) =
        IpTcpPacket.build(false, phone, dst, from, port, seq, 1, flags, payload = data)
    private fun udp(dst: ByteArray, port: Int, size: Int = 40) = IpUdpPacket.build(false, phone, dst, 5001, port, ByteArray(size))

    private fun hello(host: String): ByteArray {
        val e = javax.net.ssl.SSLContext.getDefault().createSSLEngine(host, 443).apply {
            useClientMode = true
            sslParameters = sslParameters.also { it.serverNames = listOf(javax.net.ssl.SNIHostName(host)) }
        }
        val out = ByteBuffer.allocate(e.session.packetBufferSize)
        e.wrap(ByteBuffer.allocate(0), out)
        return out.array().copyOf(out.position())
    }

    @Test
    fun `zwykle polaczenie przechodzi bez zmian`() {
        val sent = listOf(tcp(2, 99), tcp(16, 100), tcp(24, 100, hello("www.example.com")))
        sent.forEach(::give)
        assertEquals(3, toServer.size)
        sent.zip(toServer).forEach { (a, b) -> assertContentEquals(a, b) }
        assertTrue(toApp.isEmpty() && events.isEmpty())
    }

    @Test
    fun `zablokowana strona w powitaniu z dwoch pakietow dostaje RST po obu stronach`() {
        val h = hello("ads.example.com")
        give(tcp(2, 99))
        give(tcp(16, 100, h.copyOf(60)))
        give(tcp(16, 100, h.copyOf(60))) // ponowiony segment nie psuje skladania
        give(tcp(24, 160, h.copyOfRange(60, h.size)))
        assertEquals(listOf("ads.example.com lista"), events)
        assertTrue(IpTcpPacket.parse(toApp.single())!!.isRst)
        assertTrue(IpTcpPacket.parse(toServer.last())!!.isRst)
        val before = toServer.size
        give(tcp(24, 160, h.copyOfRange(60, h.size)))
        assertEquals(before, toServer.size, "ponowienie nie moze wyjsc")
        assertEquals(1, events.size)
    }

    @Test
    fun `aplikacja bez internetu, takze w trakcie polaczenia`() {
        give(tcp(2, 99)); give(tcp(16, 100, ByteArray(10)))
        assertEquals(2, toServer.size)
        cut = setOf("app.ok")
        filter.killFlows { it?.pkg == "app.ok" }
        give(tcp(16, 110, ByteArray(10)))
        give(udp(site, 5555))
        assertEquals(2, toServer.size)
        assertEquals(2, events.size)
        cut = emptySet()
        give(udp(site, 5555))
        assertEquals(3, toServer.size, "po przywroceniu internetu UDP dziala dalej")
    }

    @Test
    fun `DNS zawsze do Tarczy, obejscia zatrzymane`() {
        give(udp(dns, 53)); give(udp(byteArrayOf(8, 8, 8, 8), 53))
        assertEquals(2, asked.size)
        give(tcp(2, 1, dst = dns, port = 853, from = 5002))
        give(tcp(2, 1, dst = byteArrayOf(8, 8, 8, 8), from = 5003))
        give(udp(dns, 443))
        assertTrue(toServer.isEmpty())
        assertEquals(2, toApp.size)
        quic = true
        give(udp(site, 443))
        assertTrue(toServer.isEmpty())
        assertTrue(events.last().startsWith("QUIC"))
    }

    @Test
    fun `zapytanie DNS przez tunel - przyjmuje tylko wlasciwa odpowiedz`() {
        val config = WgConfig.parse(
            "[Interface]\nPrivateKey=${Base64.getEncoder().encodeToString(ByteArray(32) { 7 })}\nAddress=10.77.0.2/32\n" +
                "[Peer]\nPublicKey=${Base64.getEncoder().encodeToString(ByteArray(32) { 9 })}\nAllowedIPs=0.0.0.0/0\nEndpoint=192.0.2.1:1\n",
        )
        val server = byteArrayOf(10, 77, 0, 1)
        val question = ByteArray(20) { it.toByte() }
        lateinit var t: TunnelDns
        val taken = ArrayList<Boolean>()
        t = TunnelDns(config, listOf(server)) { raw ->
            val q = IpUdpPacket.parse(raw)!!
            assertContentEquals(phone, q.source)
            fun answer(from: ByteArray, id: Int, mark: Int) = IpUdpPacket.build(
                false, from, phone, 53, q.sourcePort, ByteArray(20) { mark.toByte() }.also { it[0] = 0; it[1] = id.toByte() },
            )
            taken += t.onTunnelPacket(answer(byteArrayOf(6, 6, 6, 6), 1, 66))
            taken += t.onTunnelPacket(answer(server, 5, 66))
            taken += t.onTunnelPacket(answer(server, 1, 11))
        }
        assertEquals(11, t.query(question)!![5].toInt())
        assertEquals(listOf(false, false, true), taken)
        assertNull(TunnelDns(config, listOf(server)) {}.query(question, timeoutMs = 20))
    }
}
