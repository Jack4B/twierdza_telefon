package io.github.jack4b.shield.feature.adblock

/**
 * Kiedy Tarcza może wrócić po tym, jak inny VPN przejął połączenie.
 *
 * Aplikacja VPN odbiera nam połączenie już w chwili dotknięcia „Połącz”, a jej tunel pojawia się dopiero po
 * uzgodnieniu z serwerem (często po kilku–kilkunastu sekundach). Zbyt wczesny powrót przerwałby jej łączenie,
 * bo `VpnService.prepare()` odbiera połączenie temu, kto je akurat ma.
 */
internal class VpnHandover(
    private val otherVpn: () -> Boolean,
    private val sleep: suspend (Long) -> Unit,
    /** Czeka na sygnał, że jakiś VPN zniknął, ale nie dłużej niż podany czas. */
    private val awaitChange: suspend (Long) -> Unit = sleep,
) {
    /** Wraca, gdy inny VPN się rozłączył albo w ogóle się nie pojawił. */
    suspend fun awaitRelease() {
        var waited = 0L
        while (!otherVpn()) {
            if (waited >= APPEAR_MS) return
            sleep(STEP_MS)
            waited += STEP_MS
        }
        var quiet = 0L
        while (quiet < QUIET_MS) {
            if (otherVpn()) {
                quiet = 0
                awaitChange(POLL_MS)
            } else {
                sleep(STEP_MS)
                quiet += STEP_MS
            }
        }
    }

    companion object {
        /** Tyle czasu dostaje inny VPN na połączenie się z serwerem. */
        const val APPEAR_MS = 60_000L
        /** Przerwa bez VPN-u, po której uznajemy go za wyłączony (zmiana serwera trwa zwykle krócej). */
        const val QUIET_MS = 8_000L
        const val POLL_MS = 5_000L
        const val STEP_MS = 1_000L
    }
}
