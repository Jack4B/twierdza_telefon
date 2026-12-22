package io.github.jack4b.shield.engine.wg

import io.github.jack4b.shield.engine.dns.IpUdpPacket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Zapytania DNS Tarczy wysyłane tunelem, żeby dostawca internetu ich nie widział.
 * Tarcza nie ma tu gniazda systemowego (jej własny ruch omija VPN), więc sama składa pakiety UDP.
 */
class TunnelDns(
    private val config: WgConfig,
    val servers: List<ByteArray>,
    private val send: (ByteArray) -> Unit,
) {
    private class Waiting(val server: ByteArray, val id: Int, val answer: CompletableFuture<ByteArray> = CompletableFuture())

    private val waiting = ConcurrentHashMap<Int, Waiting>()
    // Port źródłowy to część zabezpieczenia DNS przed podrobioną odpowiedzią.
    private val random = SecureRandom()

    /** Odpowiedź albo null. Pierwsza próba bywa dłuższa: tunel może dopiero uzgadniać klucze. */
    fun query(payload: ByteArray, timeoutMs: Long = 2_500, attempts: Int = 2): ByteArray? {
        if (payload.size < 12) return null
        val id = u16(payload, 0)
        repeat(attempts) {
            for (server in servers) {
                val source = config.sourceFor(server.size == 16) ?: continue
                val w = Waiting(server, id)
                val port = claimPort(w) ?: return null
                try {
                    send(IpUdpPacket.build(server.size == 16, source, server, port, 53, payload))
                    return w.answer.get(timeoutMs, TimeUnit.MILLISECONDS)
                } catch (_: java.util.concurrent.TimeoutException) {
                    // następny serwer
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return null
                } finally {
                    waiting.remove(port, w)
                }
            }
        }
        return null
    }

    /** True, gdy pakiet z tunelu był odpowiedzią na nasze pytanie (nie trafia wtedy do aplikacji). */
    fun onTunnelPacket(raw: ByteArray): Boolean {
        val proto = if (raw[0].toInt() and 0xF0 == 0x40) raw[9] else raw[6]
        if (proto.toInt() != 17 || waiting.isEmpty()) return false
        val p = IpUdpPacket.parse(raw) ?: return false
        if (p.sourcePort != 53 || p.destinationPort < FIRST_PORT) return false
        val w = waiting[p.destinationPort] ?: return false
        if (!p.source.contentEquals(w.server) || p.payload.size < 12 || u16(p.payload, 0) != w.id) return false
        w.answer.complete(p.payload)
        return true
    }

    private fun claimPort(w: Waiting): Int? {
        repeat(64) {
            val port = FIRST_PORT + random.nextInt(65_536 - FIRST_PORT)
            if (waiting.putIfAbsent(port, w) == null) return port
        }
        return null
    }

    private fun u16(b: ByteArray, o: Int) = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    private companion object {
        /** Powyżej portów, które Android rozdaje aplikacjom (do 60 999). */
        const val FIRST_PORT = 61_000
    }
}
