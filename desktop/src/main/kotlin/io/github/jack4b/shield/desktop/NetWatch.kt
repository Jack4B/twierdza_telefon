package io.github.jack4b.shield.desktop

import java.net.NetworkInterface

/**
 * Obserwacja sieci bez PowerShella (tanie wywołanie systemowe): zmiana kart = nowe Wi-Fi, kabel albo VPN.
 * Dopiero wtedy Tarcza czyta ustawienia DNS kart, więc w spoczynku nie uruchamia żadnych procesów.
 */
object NetWatch {
    data class Snapshot(val cards: Set<String>, val tunnel: Boolean)

    fun snapshot(): Snapshot {
        val up = runCatching { NetworkInterface.getNetworkInterfaces()?.toList() }.getOrNull().orEmpty()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
        return Snapshot(
            // Tylko IPv4: tymczasowe adresy IPv6 zmieniają się same i nie oznaczają nowej sieci.
            cards = up.map { n -> n.name + n.inetAddresses.toList().filter { it.address.size == 4 }.map { it.hostAddress }.sorted() }.toSet(),
            tunnel = up.any { WinDns.isTunnel(it.displayName.orEmpty()) },
        )
    }

    /** Czy trzeba teraz przeczytać DNS kart: po zmianie sieci, a przy nierozwiązanym problemie co [RECHECK_MS]. */
    fun needsCheck(prev: Snapshot?, now: Snapshot, bypassing: Boolean, sinceCheckMs: Long): Boolean =
        now != prev || (now.tunnel && bypassing && sinceCheckMs >= RECHECK_MS)

    const val PERIOD_MS = 15_000L
    const val RECHECK_MS = 60_000L
}
