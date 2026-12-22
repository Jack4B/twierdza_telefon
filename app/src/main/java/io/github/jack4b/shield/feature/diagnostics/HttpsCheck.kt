package io.github.jack4b.shield.feature.diagnostics

import io.github.jack4b.shield.data.adblock.HttpsCaStatus
import io.github.jack4b.shield.data.adblock.VpnState

/** Stan Lokalnej Tarczy HTTPS w Teście działania. */
internal enum class HttpsCheck { OFF, BLOCKER_OFF, PAUSED, NO_CA, NOT_INSTALLED, NOT_RUNNING, TLS_ERROR, BROWSER_BYPASSED, REGENERATE, EXPIRING, OK }

private const val EXPIRY_WARNING_MS = 14L * 24 * 3600 * 1000

/**
 * Od najpoważniejszego: bez certyfikatu strony by się nie otwierały, potem filtr niedziałający,
 * na końcu rzeczy, które dopiero przestaną działać. [tlsOk] = wynik próbnego połączenia przez filtr (null = nie sprawdzano).
 */
internal fun httpsCheck(enabled: Boolean, blockerOn: Boolean, ca: HttpsCaStatus, vpn: VpnState, tlsOk: Boolean?, now: Long = System.currentTimeMillis()): HttpsCheck = when {
    !enabled -> HttpsCheck.OFF
    !ca.generated -> HttpsCheck.NO_CA
    !ca.installedInSystem -> HttpsCheck.NOT_INSTALLED
    !blockerOn -> HttpsCheck.BLOCKER_OFF
    vpn.httpsPausedByServer -> HttpsCheck.PAUSED
    !vpn.httpsActive -> HttpsCheck.NOT_RUNNING
    tlsOk == false -> HttpsCheck.TLS_ERROR
    vpn.httpsBypassedApps.isNotEmpty() -> HttpsCheck.BROWSER_BYPASSED
    ca.needsRegeneration -> HttpsCheck.REGENERATE
    ca.expiresAtMillis != null && ca.expiresAtMillis - now < EXPIRY_WARNING_MS -> HttpsCheck.EXPIRING
    else -> HttpsCheck.OK
}
