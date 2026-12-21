package io.github.jack4b.shield.feature.diagnostics

import io.github.jack4b.shield.data.adblock.HttpsCaStatus
import io.github.jack4b.shield.data.adblock.VpnState
import org.junit.Assert.assertEquals
import org.junit.Test

class HttpsCheckTest {
    private val now = 1_000_000_000_000L
    private val year = 365L * 24 * 3600 * 1000
    private val ca = HttpsCaStatus(generated = true, installedInSystem = true, expiresAtMillis = now + year)
    private val vpn = VpnState(httpsActive = true)

    private fun check(enabled: Boolean = true, on: Boolean = true, ca: HttpsCaStatus = this.ca, vpn: VpnState = this.vpn, tls: Boolean? = true) =
        httpsCheck(enabled, on, ca, vpn, tls, now)

    @Test
    fun `kazdy stan Tarczy HTTPS ma wlasny wynik`() {
        assertEquals(HttpsCheck.OK, check())
        assertEquals(HttpsCheck.OFF, check(enabled = false))
        assertEquals(HttpsCheck.NO_CA, check(ca = HttpsCaStatus()))
        assertEquals(HttpsCheck.NOT_INSTALLED, check(ca = ca.copy(installedInSystem = false)))
        assertEquals(HttpsCheck.BLOCKER_OFF, check(on = false))
        assertEquals(HttpsCheck.NOT_RUNNING, check(vpn = VpnState(), tls = null))
        assertEquals(HttpsCheck.TLS_ERROR, check(tls = false))
        assertEquals(HttpsCheck.BROWSER_BYPASSED, check(vpn = vpn.copy(httpsBypassedApps = setOf("org.mozilla.firefox"))))
        assertEquals(HttpsCheck.REGENERATE, check(ca = ca.copy(needsRegeneration = true)))
        assertEquals(HttpsCheck.EXPIRING, check(ca = ca.copy(expiresAtMillis = now + 1000)))
    }

    @Test
    fun `pojedyncza pominieta strona to nie awaria`() {
        assertEquals(HttpsCheck.OK, check(vpn = vpn.copy(httpsBypassedHosts = setOf("przypiety.pl"))))
    }
}
