package io.github.jack4b.shield.engine.wg

import io.github.jack4b.shield.engine.dns.IpUdpPacket
import org.junit.Assume.assumeTrue
import java.net.InetAddress
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Zgodność z oryginalnym wireguard-go. Wymaga zbudowanego serwera testowego:
 * `cd core/engine/src/test/wireguard-interop && go build -o /tmp/wg-interop . && WG_INTEROP=/tmp/wg-interop ./gradlew :core:engine:test --tests '*WgInterop*'`
 */
class WgInteropTest {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)

    @Test
    fun `laczy sie z wireguard-go, wymienia pakiety i wraca po restarcie serwera`() {
        val bin = System.getenv("WG_INTEROP").orEmpty()
        assumeTrue(bin.isNotEmpty())
        val rnd = SecureRandom()
        val client = WgCrypto.newPrivateKey(rnd)
        val server = WgCrypto.newPrivateKey(rnd)
        val psk = ByteArray(32).also(rnd::nextBytes)
        val port = java.net.DatagramSocket(0).use { it.localPort }
        fun startServer(): Process {
            val p = ProcessBuilder(bin, "$port", hex(server), hex(WgCrypto.publicKey(client)), hex(psk)).redirectErrorStream(true).start()
            assertEquals("ready", p.inputStream.bufferedReader().readLine())
            return p
        }
        val config = WgConfig.parse(
            "[Interface]\nPrivateKey=${b64(client)}\nAddress=10.77.0.2/32\n[Peer]\nPublicKey=${b64(WgCrypto.publicKey(server))}\n" +
                "PresharedKey=${b64(psk)}\nAllowedIPs=0.0.0.0/0\nEndpoint=127.0.0.1:$port\n",
        )
        val inbox = LinkedBlockingQueue<IpUdpPacket>()
        val flood = AtomicInteger()
        val tunnel = WgTunnel(config, { System.nanoTime() / 1_000_000 }, { true }, { InetAddress.getByName(it) }) { raw ->
            val p = IpUdpPacket.parse(raw)!!
            if (p.sourcePort == 9) flood.incrementAndGet() else inbox += p
        }
        val me = byteArrayOf(10, 77, 0, 2)
        val far = byteArrayOf(10, 77, 0, 1)
        fun echo(data: ByteArray, wait: Long = 8): ByteArray? {
            tunnel.send(IpUdpPacket.build(false, me, far, 4000, 7, data))
            return inbox.poll(wait, TimeUnit.SECONDS)?.payload
        }
        var process = startServer()
        try {
            tunnel.start()
            for (size in intArrayOf(1, 15, 16, 17, 500, 1392)) {
                val data = ByteArray(size).also(rnd::nextBytes)
                assertContentEquals(data, assertNotNull(echo(data), "rozmiar $size"))
            }
            assertEquals(WgTunnel.State.CONNECTED, tunnel.stats().state)

            // Zmiana sieci: nowe gniazdo (inny port), serwer musi pójść za telefonem.
            tunnel.networkChanged()
            tunnel.networkChanged()
            Thread.sleep(300)
            assertNotNull(echo(byteArrayOf(1, 2, 3)))

            // Prędkość odbioru (jeden wątek, szyfr systemowy).
            val n = 40_000
            val t = System.nanoTime()
            tunnel.send(IpUdpPacket.build(false, me, far, 4001, 9, ByteBuffer.allocate(4).putInt(n).array()))
            var last = -1
            while (flood.get() != last || last == 0) { last = flood.get(); Thread.sleep(200) }
            val s = (System.nanoTime() - t) / 1e9 - 0.2
            println("WireGuard: odebrano $last z $n pakietow, ${(last * 1392L * 8 / s / 1e6).toInt()} Mb/s")
            assertTrue(last > n / 10)

            // Serwer po restarcie nie zna kluczy; telefon sam to zauważa i uzgadnia nowe.
            process.destroy(); process.waitFor()
            process = startServer()
            var back: ByteArray? = null
            val until = System.nanoTime() + 25_000_000_000
            while (back == null && System.nanoTime() < until) back = echo(byteArrayOf(9), 1)
            assertNotNull(back, "po restarcie serwera")
        } finally {
            tunnel.stop()
            process.destroy()
        }
    }
}
