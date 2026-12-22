package io.github.jack4b.shield.engine.wg

import io.github.jack4b.shield.engine.dns.IpUdpPacket
import java.security.SecureRandom
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WgPeerTest {
    private val rnd = SecureRandom()
    private val clientKey = WgCrypto.newPrivateKey(rnd)
    private val psk = ByteArray(32).also(rnd::nextBytes)
    private val server = TestServer(WgCrypto.newPrivateKey(rnd), WgCrypto.publicKey(clientKey), psk)
    private var now = 1_000_000L
    private var wall = 1_798_000_000_000L
    private val wire = ArrayList<ByteArray>()

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    private fun config(extra: String = "", allowed: String = "0.0.0.0/0") = WgConfig.parse(
        """
        [Interface]
        PrivateKey = ${b64(clientKey)}
        Address = 10.0.0.2/32
        [Peer]
        PublicKey = ${b64(server.public)}
        PresharedKey = ${b64(psk)}
        AllowedIPs = $allowed
        Endpoint = 192.0.2.1:51820
        $extra
        """.trimIndent(),
    )
    private fun peer(c: WgConfig = config()) = WgPeer(c, { now }, { wall }) { wire += it }
    private val client = byteArrayOf(10, 0, 0, 2)
    private val far = byteArrayOf(10, 0, 0, 1)
    private fun out(text: String) = IpUdpPacket.build(false, client, far, 4000, 7, text.toByteArray())
    private fun back(text: String, from: ByteArray = far) = IpUdpPacket.build(false, from, client, 7, 4000, text.toByteArray())
    private fun take(): ByteArray = wire.removeAt(0)
    private fun WgPeer.establish() { connect(); receive(server.handshake(take())!!) }

    @Test
    fun `pakiet czeka na klucze i nigdy nie wychodzi bez szyfrowania`() {
        val p = peer()
        p.send(out("pierwszy"))
        assertEquals(1, wire.size)
        assertEquals(148, wire[0].size)
        p.receive(server.handshake(take())!!)
        val plain = server.open(take())!!
        assertContentEquals(out("pierwszy"), plain.copyOf(out("pierwszy").size))
        assertEquals(0, plain.size % 16)
        assertContentEquals(back("odpowiedz"), p.receive(server.data(back("odpowiedz"))))
    }

    @Test
    fun `powtorzony, uszkodzony i obcy pakiet jest odrzucany`() {
        val p = peer().also { it.establish() }
        val msg = server.data(back("raz"))
        val broken = msg.copyOf().also { it[20] = (it[20] + 1).toByte() }
        assertNull(p.receive(broken))
        assertNotNull(p.receive(msg))
        assertNull(p.receive(msg), "powtorka")
        assertNull(p.receive(ByteArray(200) { 4 }))
        assertNull(p.receive(ByteArray(3)))
    }

    @Test
    fun `serwer nie moze podszyc sie pod adres spoza swojego zakresu`() {
        val p = peer(config(allowed = "10.0.0.0/24")).also { it.establish() }
        assertNotNull(p.receive(server.data(back("a"))))
        assertNull(p.receive(server.data(back("b", from = byteArrayOf(8, 8, 8, 8)))))
    }

    @Test
    fun `zly klucz wspolny albo obcy serwer nie nawiaze polaczenia`() {
        val other = TestServer(server.private, WgCrypto.publicKey(clientKey), ByteArray(32))
        val p = peer()
        p.send(out("x"))
        p.receive(other.handshake(take())!!)
        assertNull(p.lastHandshake)
        assertTrue(wire.isEmpty(), "dane nie moga wyjsc")
    }

    @Test
    fun `klucz odnawia sie po dwoch minutach, a po trzech stary nie dziala`() {
        val p = peer().also { it.establish() }
        wire.clear()
        now += 121_000; wall += 121_000
        p.send(out("x"))
        assertEquals(listOf(4, 1), wire.map { it[0].toInt() })
        val old = server.data(back("spozniony"))
        p.receive(server.handshake(wire[1])!!)
        assertNotNull(p.receive(old), "stary klucz jeszcze przyjmuje pakiety w drodze")
        wire.clear()
        now += 181_000; wall += 181_000
        p.send(out("y"))
        assertEquals(listOf(1), wire.map { it[0].toInt() }, "przeterminowany klucz nie szyfruje")
        assertNull(p.receive(server.data(back("z"))))
    }

    @Test
    fun `brak odpowiedzi - ponawia, zglasza i przestaje po 90 s`() {
        val p = peer()
        p.send(out("x"))
        assertFalse(p.noAnswer())
        var tries = 1
        while (now < 1_000_000L + 100_000) {
            val next = p.tick()
            if (next == Long.MAX_VALUE) break
            now += next; wall += next
        }
        tries = wire.size
        assertTrue(tries in 15..19, "$tries prob")
        assertTrue(p.noAnswer())
        assertEquals(Long.MAX_VALUE, p.tick())
        wire.clear()
        p.send(out("y"))
        assertEquals(1, wire.size, "nowy pakiet zaczyna od nowa")
    }

    @Test
    fun `podtrzymanie - odpowiedz po 10 s ciszy i staly odstep z konfiguracji`() {
        val p = peer().also { it.establish() }
        wire.clear()
        p.receive(server.data(back("a")))
        assertEquals(10_000, p.tick())
        now += 10_000
        p.tick()
        assertEquals(32, take().size)

        val q = peer(config("PersistentKeepalive = 25")).also { wall += 1; it.establish() }
        wire.clear()
        assertEquals(25_000, q.tick())
        now += 25_000
        q.tick()
        assertEquals(32, take().size)
    }

    @Test
    fun `serwer zrestartowany - po 15 s bez odpowiedzi nowe klucze`() {
        val p = peer().also { it.establish() }
        wire.clear()
        p.send(out("x"))
        assertEquals(15_000, p.tick())
        now += 15_000; wall += 15_000
        p.tick()
        assertEquals(1, wire.last()[0].toInt())
    }

    @Test
    fun `dwie zmiany sieci naraz - druga wiadomosc czeka 100 ms, bo serwer by ja zignorowal`() {
        val p = peer()
        p.networkChanged()
        now += 5; wall += 5
        p.networkChanged()
        assertEquals(1, wire.size)
        assertEquals(95, p.tick())
        now += 95; wall += 95
        assertTrue(p.tick() in 5_000L..5_400L)
        assertEquals(listOf(1, 1), wire.map { it[0].toInt() })
        // Ważna jest odpowiedź na ostatnią wiadomość.
        p.receive(server.handshake(wire[1])!!)
        assertFalse(p.noAnswer())
        assertNotNull(p.lastHandshake)
    }

    @Test
    fun `cofniety zegar telefonu nie blokuje polaczenia`() {
        val p = peer().also { it.establish() }
        wire.clear()
        wall -= 3_600_000
        now += 200_000
        p.send(out("x"))
        assertNotNull(server.handshake(take()))
    }

    @Test
    fun `okno powtorek`() {
        val w = ReplayWindow()
        assertTrue(w.accept(0)); assertFalse(w.accept(0))
        assertTrue(w.accept(5)); assertTrue(w.accept(3)); assertFalse(w.accept(3))
        assertTrue(w.accept(100_000)); assertFalse(w.accept(5))
        assertTrue(w.accept(100_000L - ReplayWindow.SIZE + 1)); assertFalse(w.accept(100_000L - ReplayWindow.SIZE))
        val seen = HashSet<Long>(); val r = java.util.Random(7); val v = ReplayWindow(); var top = 0L
        repeat(50_000) {
            top += r.nextInt(3)
            val n = (top - r.nextInt(3000)).coerceAtLeast(0)
            assertEquals(seen.add(n), v.accept(n), "$n")
        }
    }

    @Test
    fun `wektor testowy HChaCha20 z draft-irtf-cfrg-xchacha`() {
        fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertContentEquals(
            hex("82413b4227b27bfed30e42508a877d73a0f9e4d58a74a853c12ec41326d3ecdc"),
            WgCrypto.hchacha20(
                hex("000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"),
                hex("000000090000004a0000000031415927"),
            ),
        )
    }

    @Test
    fun `konfiguracja - bledy maja nazwe, klucz nie trafia do opisu`() {
        fun err(text: String) = assertFailsWith<WgConfigException> { WgConfig.parse(text) }.error
        val good = "[Interface]\nPrivateKey=${b64(clientKey)}\nAddress = 10.2.0.2/32, fd00::2/128\nDNS = 10.2.0.1, dom.lan\nMTU=1420\n" +
            "[Peer] # serwer\nPublicKey = ${b64(server.public)}\nAllowedIPs = 0.0.0.0/0, ::/0\nEndpoint = [2001:db8::1]:51820\n"
        val c = WgConfig.parse(good)
        assertTrue(c.routesEverything)
        assertEquals(1, c.dns.size)
        assertEquals("2001:db8::1", c.endpointHost)
        assertEquals("[2001:db8::1]:51820", c.endpoint)
        assertFalse(b64(clientKey) in c.toString())
        assertEquals(WgConfigError.EMPTY, err(" "))
        assertEquals(WgConfigError.NO_INTERFACE, err("https://example.com"))
        assertEquals(WgConfigError.NO_PEER, err(good.substringBefore("[Peer]")))
        assertEquals(WgConfigError.MANY_PEERS, err(good + good.substringAfter("[Peer]").let { "[Peer]$it" }))
        assertEquals(WgConfigError.PRIVATE_KEY, err(good.replace(b64(clientKey), "abc")))
        assertEquals(WgConfigError.ENDPOINT, err(good.replace(":51820", "")))
        assertEquals(WgConfigError.ADDRESS, err(good.replace("10.2.0.2/32", "10.2.0.999/32")))
        assertEquals(WgConfigError.AMNEZIA, err(good.replace("MTU=1420", "Jc = 4")))
        val split = WgConfig.parse(good.replace("0.0.0.0/0, ::/0", "192.168.1.10/24"))
        assertEquals("192.168.1.0/24", split.allowedIps.single().toString())
        assertFalse(split.routesEverything)
        assertTrue(split.covers(byteArrayOf(192.toByte(), 168.toByte(), 1, 77)))
        val me = byteArrayOf(10, 2, 0, 2)
        val inside = IpUdpPacket.build(false, me, byteArrayOf(192.toByte(), 168.toByte(), 1, 77), 1, 2, ByteArray(4))
        val outside = IpUdpPacket.build(false, me, byteArrayOf(8, 8, 8, 8), 1, 2, ByteArray(4))
        assertTrue(split.coversDestination(inside, inside.size))
        assertFalse(split.coversDestination(outside, outside.size))
        assertTrue(c.coversDestination(outside, outside.size))
        assertTrue(WgConfig.parse(good.replace("0.0.0.0/0, ::/0", "0.0.0.0/1, 128.0.0.0/1")).routesEverything)
    }
}
