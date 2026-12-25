package io.github.jack4b.shield.feature.adblock

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Powrót po innym VPN-ie, na sztucznym zegarze. */
class VpnHandoverTest {
    private var now = 0L

    /** [active] = czy w danej milisekundzie działa inny VPN; wynik = kiedy Tarcza może wrócić. */
    private fun releasedAt(active: (Long) -> Boolean): Long = runBlocking {
        now = 0
        VpnHandover(otherVpn = { active(now) }, sleep = { now += it }).awaitRelease()
        now
    }

    @Test
    fun `VPN ktory dlugo laczy sie z serwerem nie traci polaczenia`() {
        // Do 6.1.0 Tarcza czekała 2,5 s, a potem wyłączała się na stałe albo odbierała połączenie.
        listOf(3_000L, 12_000L, 45_000L).forEach { connects ->
            val at = releasedAt { it in connects..600_000L }
            assertTrue("łączy się po $connects ms, powrót po $at ms", at in 600_000L..620_000L)
        }
    }

    @Test
    fun `gdy zaden VPN sie nie pojawi Tarcza wraca sama`() {
        assertEquals(VpnHandover.APPEAR_MS, releasedAt { false })
    }

    @Test
    fun `zmiana serwera w innym VPN nie jest rozlaczeniem`() {
        val at = releasedAt { it < 100_000 || it in 105_000L..200_000L }
        assertTrue("$at", at > 200_000)
    }
}
