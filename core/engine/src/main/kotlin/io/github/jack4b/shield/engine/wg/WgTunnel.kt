package io.github.jack4b.shield.engine.wg

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Połączenie z serwerem WireGuard: gniazdo UDP, wątek odbioru i wątek zegara wokół [WgPeer].
 * Gniazdo musi omijać VPN ([protect]) — inaczej zaszyfrowany ruch wracałby do tunelu.
 */
class WgTunnel(
    private val config: WgConfig,
    clock: () -> Long,
    private val protect: (DatagramSocket) -> Boolean,
    /** Adres serwera; pytany przy starcie i po każdej zmianie sieci. Nie może iść przez tunel. */
    private val resolve: (String) -> InetAddress?,
    /** Rozpakowany pakiet IP z tunelu (do filtra i dalej do aplikacji). */
    private val onPacket: (ByteArray) -> Unit,
) {
    enum class State { CONNECTING, CONNECTED, NO_ANSWER, NO_ADDRESS }

    data class Stats(val state: State, val lastHandshake: Long?, val received: Long, val sent: Long)

    private val running = AtomicBoolean(false)
    private val timer = Object()
    private var timerKick = false
    private var rebind = false
    @Volatile private var socket: DatagramSocket? = null
    @Volatile private var endpoint: InetSocketAddress? = null
    private val peer = WgPeer(config, clock, onHandshake = ::kick, transmit = ::transmit)
    private val now = clock

    fun start() {
        if (!running.compareAndSet(false, true)) return
        Thread(::timerLoop, "tarcza-wg-timer").apply { isDaemon = true }.start()
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        peer.close()
        runCatching { socket?.close() }
        kick()
    }

    /** Pakiet IP z telefonu do serwera. */
    fun send(packet: ByteArray, length: Int = packet.size) {
        if (!running.get()) return
        peer.send(packet, length)
        kickIfIdle()
    }

    /** Wi-Fi ↔ LTE: nowe gniazdo, ponowne ustalenie adresu i od razu wiadomość do serwera. */
    fun networkChanged() {
        synchronized(timer) { rebind = true }
        kick()
    }

    fun stats(): Stats {
        val hs = peer.lastHandshake
        val fresh = hs != null && now() - hs < WgPeer.REJECT_AFTER_TIME
        val state = when {
            endpoint == null -> if (running.get() && resolveFailed) State.NO_ADDRESS else State.CONNECTING
            peer.noAnswer() -> State.NO_ANSWER
            // Bezczynny tunel celowo nie odnawia klucza, więc stary klucz to nadal „połączono”.
            fresh || hs != null -> State.CONNECTED
            else -> State.CONNECTING
        }
        return Stats(state, hs, peer.receivedBytes.get(), peer.sentBytes.get())
    }

    @Volatile private var resolveFailed = false
    @Volatile private var resolvedAt = 0L

    private fun transmit(data: ByteArray) {
        val to = endpoint ?: return
        val s = socket ?: return
        // Brak sieci albo zapchany bufor: pakiet przepada jak każdy UDP, wyższa warstwa ponowi.
        runCatching { s.send(DatagramPacket(data, data.size, to)) }
    }

    private fun open(): Boolean {
        val address = runCatching { resolve(config.endpointHost) }.getOrNull()
        if (address == null) {
            resolveFailed = true
            return false
        }
        resolveFailed = false
        resolvedAt = now()
        val s = DatagramSocket()
        if (!protect(s)) {
            s.close()
            return false
        }
        runCatching { s.receiveBufferSize = BUFFER; s.sendBufferSize = BUFFER }
        val old = socket
        endpoint = InetSocketAddress(address, config.endpointPort)
        socket = s
        runCatching { old?.close() }
        Thread({ receiveLoop(s) }, "tarcza-wg-in").apply { isDaemon = true }.start()
        return true
    }

    private fun receiveLoop(s: DatagramSocket) {
        val buf = ByteArray(65_535)
        val packet = DatagramPacket(buf, buf.size)
        while (running.get() && !s.isClosed) {
            try {
                packet.length = buf.size
                s.receive(packet)
                peer.receive(buf, packet.length)?.let(onPacket)
                kickIfIdle()
            } catch (_: Exception) {
                // Np. ICMP „port unreachable” albo chwilowy brak sieci — gniazdo działa dalej, chyba że je zamknięto.
                if (!s.isClosed) runCatching { Thread.sleep(50) }
            }
        }
    }

    @Volatile private var sleepingLong = false

    private fun kickIfIdle() { if (sleepingLong) kick() }

    private fun kick() = synchronized(timer) {
        timerKick = true
        timer.notifyAll()
    }

    private fun timerLoop() {
        var opened = false
        var backoff = 1_000L
        while (running.get()) {
            val again = synchronized(timer) { rebind.also { rebind = false } }
            if (!opened || again) {
                val first = !opened
                val ok = open()
                opened = opened || ok
                if (ok) {
                    backoff = 1_000L
                    if (first) peer.connect() else peer.networkChanged()
                } else {
                    // Nie ma jeszcze sieci albo DNS nie odpowiada.
                    synchronized(timer) { if (opened) rebind = true }
                    pause(backoff)
                    backoff = (backoff * 2).coerceAtMost(60_000L)
                    continue
                }
            }
            val next = peer.tick()
            if (peer.noAnswer() && now() - resolvedAt >= RESOLVE_AGAIN) synchronized(timer) { rebind = true } else pause(next)
        }
        runCatching { socket?.close() }
    }

    private fun pause(ms: Long) = synchronized(timer) {
        if (!timerKick && running.get()) {
            sleepingLong = ms > SHORT
            timer.wait(if (ms == Long.MAX_VALUE) 0 else ms.coerceAtLeast(1))
            sleepingLong = false
        }
        timerKick = false
    }

    private companion object {
        const val BUFFER = 1 shl 20
        /** Krótszego snu nie przerywamy przy każdym pakiecie: zegar i tak zaraz zajrzy. */
        const val SHORT = 15_000L
        /** Serwer w domu miewa zmienny adres: gdy milczy, pytamy o niego ponownie, ale nie częściej. */
        const val RESOLVE_AGAIN = 60_000L
    }
}
