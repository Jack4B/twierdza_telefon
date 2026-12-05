package io.github.jack4b.shield.engine.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountAndPasswordGuardTest {

    @Test
    fun `waliduje polski NRB, IBAN i rozpoznaje bank`() {
        // Oficjalny testowy polski IBAN dla PKO BP (1020)
        val validPl = IbanValidator.validate("PL61 1090 1014 0000 0712 1981 2874")
        assertTrue(validPl.valid)
        assertEquals("PL", validPl.countryCode)
        assertEquals("Santander Bank Polska", validPl.bankName)

        // 26 cyfr bez "PL"
        val validNrb = IbanValidator.validate("61 1090 1014 0000 0712 1981 2874")
        assertTrue(validNrb.valid)
        assertEquals("PL61109010140000071219812874", validNrb.normalized)

        // Zmieniona jedna cyfra → błąd sumy kontrolnej!
        val tampered = IbanValidator.validate("61 1090 1014 0000 0712 1981 2875")
        assertFalse(tampered.valid)
        assertEquals(IbanValidation.Reason.BAD_CHECKSUM, tampered.reason)
    }

    @Test
    fun `wykrywa podmiane konta i adresu kryptowalutowego przez clipper malware`() {
        val same = ClipperGuard.compare(
            "PL61 1090 1014 0000 0712 1981 2874",
            "61109010140000071219812874",
        )
        assertEquals(ClipperStatus.MATCH, same.status)

        val hijackedIban = ClipperGuard.compare(
            "PL61 1090 1014 0000 0712 1981 2874",
            "PL27 1140 2004 0000 3002 0135 5387",
        )
        assertEquals(ClipperStatus.CLIPPER_SUSPECTED, hijackedIban.status)

        val hijackedEth = ClipperGuard.compare(
            "0x71C7656EC7ab88b098defB751B7401B5f6d8976F",
            "0xAb5801a7D398351b8bE11C439e05C5B3259aeC9B",
        )
        assertEquals(ClipperStatus.CLIPPER_SUSPECTED, hijackedEth.status)
        assertEquals(CryptoKind.ETH_EVM, hijackedEth.actualCrypto?.kind)
        assertNull(CryptoAddressDetector.detect("zwykly tekst"))
    }

    @Test
    fun `HIBP k-anonymity liczy poprawny SHA-1 i parsuje odpowiedz range`() {
        // SHA-1("password") = 5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8
        val sha1 = HibpKAnonymity.sha1Hex("password".toCharArray())
        assertEquals("5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8", sha1)
        assertEquals("5BAA6", HibpKAnonymity.prefix(sha1))
        val suffix = HibpKAnonymity.suffix(sha1)
        assertEquals("1E4C9B93F3F0682250B6CF8331B7EE68FD8", suffix)

        val body = """
            1E4C9B93F3F0682250B6CF8331B7EE68FD7:0
            1E4C9B93F3F0682250B6CF8331B7EE68FD8:9545824
            1E4C9B93F3F0682250B6CF8331B7EE68FD9:12
        """.trimIndent()
        assertEquals(9545824, HibpKAnonymity.parseRangeResponse(body, suffix))
        assertEquals(0, HibpKAnonymity.parseRangeResponse(body, "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"))

        assertEquals(HibpKAnonymity.PasswordStrength.WEAK, HibpKAnonymity.evaluateStrength("123456".toCharArray()))
        assertEquals(HibpKAnonymity.PasswordStrength.STRONG, HibpKAnonymity.evaluateStrength("Tarcza!2026#Bezpieczne".toCharArray()))
    }
}
