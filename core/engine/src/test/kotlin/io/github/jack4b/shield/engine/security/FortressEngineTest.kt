package io.github.jack4b.shield.engine.security

import io.github.jack4b.shield.engine.apps.BankingApps
import io.github.jack4b.shield.engine.dns.DnsAnomalyDetector
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.message.MessageSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FortressEngineTest {

    @Test
    fun `BankingApps rozpoznaje aktualne pakiety TSB UK oraz heurystyke mobilebank`() {
        assertTrue(BankingApps.isBankingOrEid("uk.co.tsb.newmobilebank"))
        assertTrue(BankingApps.isBankingOrEid("uk.co.tsb.businessmobilebank"))
        assertTrue(BankingApps.isBankingOrEid("uk.co.tsb.mobilebank"))
        assertTrue(BankingApps.isBankingOrEid("eu.example.mybank.mobilebank"))
    }

    @Test
    fun `LinkAnalyzer wykrywa typosquatting marek i bankow PL oraz UK`() {
        val analyzer = LinkAnalyzer()
        val typo1 = analyzer.analyze("https://mbnak-logowanie.pl/auth")!!
        assertTrue(typo1.findings.any { it.code == FindingCode.BRAND_IMPERSONATION })

        val typo2 = analyzer.analyze("https://tsb-verify-uk.com/login")!!
        assertTrue(typo2.findings.any { it.code == FindingCode.BRAND_IMPERSONATION })

        val typo3 = analyzer.analyze("https://barclavs-secure.co.uk")!!
        assertTrue(typo3.findings.any { it.code == FindingCode.BRAND_IMPERSONATION })

        // Oficjalna domena TSB nie wywołuje alarmu podszywania
        val official = analyzer.analyze("https://www.tsb.co.uk/personal/")!!
        assertFalse(official.findings.any { it.code == FindingCode.BRAND_IMPERSONATION })
    }

    @Test
    fun `UssdGuard wykrywa przekierowanie polaczen i kody serwisowe`() {
        val fwd = UssdGuard.inspect("tel:*21*+48500123456#")
        assertNotNull(fwd)
        assertEquals(UssdRisk.CALL_FORWARDING, fwd!!.risk)
        assertEquals("+48500123456", fwd.forwardingTarget)

        val encoded = UssdGuard.inspect("tel:%2A%2A21%2A07700900123%23")
        assertNotNull(encoded)
        assertEquals(UssdRisk.CALL_FORWARDING, encoded!!.risk)

        val svc = UssdGuard.inspect("*#*#4636#*#*")
        assertNotNull(svc)
        assertEquals(UssdRisk.SERVICE_CODE, svc!!.risk)

        assertNull(UssdGuard.inspect("https://example.com"))
        assertNull(UssdGuard.inspect("+48 828 828 828"))
    }

    @Test
    fun `MessageAnalyzer wykrywa podszytego nadawce alfanumerycznego i kod USSD`() {
        val analyzer = MessageAnalyzer()
        val spoof1 = analyzer.analyze("InP0st", "Twoja paczka czeka na odbior.")
        assertTrue(spoof1.findings.any { it.signal == MessageSignal.SPOOFED_SENDER })

        val spoof2 = analyzer.analyze("TSB-Alert", "Verify your account now")
        assertTrue(spoof2.findings.any { it.signal == MessageSignal.SPOOFED_SENDER })

        val spoof3 = analyzer.analyze("mBanlk", "Weryfikacja przelewu")
        assertTrue(spoof3.findings.any { it.signal == MessageSignal.SPOOFED_SENDER })

        // Prawdziwy nadawca bez podmian nie wywołuje SPOOFED_SENDER
        val legit = analyzer.analyze("InPost", "Paczka gotowa do odbioru w paczkomacie WAW01A.")
        assertFalse(legit.findings.any { it.signal == MessageSignal.SPOOFED_SENDER })

        val ussdSms = analyzer.analyze("Serwis", "Wybierz *21*+48600111222# aby aktywowac")
        assertTrue(ussdSms.findings.any { it.signal == MessageSignal.SPOOFED_SENDER })
    }

    @Test
    fun `OfficialHelplines weryfikuje oficjalne infolinie PL i UK`() {
        assertEquals("Zastrzegam.pl (Wszystkie banki PL)", OfficialHelplines.verify("828 828 828")?.institution)
        assertEquals("Stop Scams UK (159)", OfficialHelplines.verify("159")?.institution)
        assertEquals("TSB Bank UK (Personal)", OfficialHelplines.verify("0345 975 8758")?.institution)
        assertEquals("PKO Bank Polski", OfficialHelplines.verify("+48 81 535 60 60")?.institution)
        assertNull(OfficialHelplines.verify("+48 500 999 888"))
    }

    @Test
    fun `DeviceHardening liczy wynik twardosci i wykrywa ryzykowne ustawienia`() {
        val clean = DeviceHardening.evaluate(DeviceHardeningInput(screenLockEnabled = true))
        assertEquals(100, clean.score)
        assertEquals(0, clean.criticalCount)

        val risky = DeviceHardening.evaluate(
            DeviceHardeningInput(
                screenLockEnabled = false,
                adbEnabled = true,
                workProfileCount = 1,
                sideloadedUnknownInstallers = listOf("FakeInstaller"),
                userCaCount = 1,
                httpProxyHost = "10.0.0.2:8080",
                securityPatchAgeDays = 400,
            ),
        )
        assertTrue(risky.score < 30)
        assertTrue(risky.criticalCount >= 5)
    }

    @Test
    fun `AttachmentInspector wykrywa RLO, podwojne rozszerzenie i niezgodnosc naglowkow email`() {
        val doubleExt = AttachmentInspector.inspect("Prosze otworzyc zalacznik faktura_vat.pdf.apk")
        assertTrue(doubleExt.dangerous)
        assertTrue(doubleExt.findings.any { it.code == AttachmentFindingCode.DOUBLE_EXTENSION })

        val rlo = AttachmentInspector.inspect("zdjecie_\u202Egpj.exe")
        assertTrue(rlo.dangerous)
        assertTrue(rlo.findings.any { it.code == AttachmentFindingCode.RLO_SPOOFING })

        val email = AttachmentInspector.inspect(
            """
            From: Security <alert@tsb.co.uk>
            Reply-To: support@evil-phish.xyz
            Authentication-Results: spf=fail dmarc=fail
            Click https://tsb-verify.xyz/login
            """.trimIndent(),
        )
        assertTrue(email.dangerous)
        assertTrue(email.findings.any { it.code == AttachmentFindingCode.EMAIL_REPLY_MISMATCH })
        assertTrue(email.findings.any { it.code == AttachmentFindingCode.EMAIL_AUTH_FAIL })
        assertEquals(1, email.extractedLinks.size)
    }

    @Test
    fun `DnsAnomalyDetector wykrywa lawine losowych domen DGA bez falszywych alarmow na zwyklych stronach`() {
        val detector = DnsAnomalyDetector(windowMs = 60_000L, threshold = 5)
        val t0 = 1_000_000L
        // Zwykłe domeny nie podnoszą alarmu
        repeat(10) { i ->
            assertNull(detector.record("com.browser", "Browser", "news$i.onet.pl", t0 + i * 100))
        }
        // Lawina losowych domen DGA z jednej aplikacji → alarm przy 5. domenie
        val dgaDomains = listOf(
            "xk9q2m8v4z7b1n5p.xyz",
            "p4w8r2t6y9u3i7o1.top",
            "q7z3x9c5v1b8n2m4.click",
            "m8n2b6v4c9x1z7q3.cyou",
            "r5t9y3u7i1o6p2a8.xyz",
        )
        var alert = null as io.github.jack4b.shield.engine.dns.DnsAnomalyAlert?
        dgaDomains.forEachIndexed { idx, d ->
            alert = detector.record("com.evil.trojan", "EvilApp", d, t0 + 1_000 + idx * 500) ?: alert
        }
        assertNotNull(alert)
        assertEquals("com.evil.trojan", alert!!.packageName)
        assertEquals(5, alert.uniqueSuspiciousCount)
    }
}
