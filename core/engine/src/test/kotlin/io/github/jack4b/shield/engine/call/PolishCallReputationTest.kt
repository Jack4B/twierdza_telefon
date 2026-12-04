package io.github.jack4b.shield.engine.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolishCallReputationTest {

    @Test
    fun `nationalPl extracts 9-digit Polish numbers only`() {
        assertEquals("732202060", PolishCallReputation.nationalPl("+48732202060"))
        assertEquals("732202060", PolishCallReputation.nationalPl("732202060"))
        assertNull(PolishCallReputation.nationalPl("+491511234567"))
        assertNull(PolishCallReputation.nationalPl("8080"))
    }

    @Test
    fun `parseOdebracTelefon detects Polish spam with counts, category, and comments`() {
        val html = """
            <html><body>
            <h1>+48 732 202 060 NEGATYWNA OSZUSTWO numer telefonu komórkowego Poland</h1>
            <div>732202060 Recenzje: 312x negatywna</div>
            <div>159x Oszustwo 46x Usługi finansowe 40x Telemarketer 16x Automat</div>
            <div class="review_comment">Próba wyłudzenia danych osobowych i numeru PESEL przez bota.</div>
            <div class="review_comment">Automat wciska zwrot za kredyt we frankach.</div>
            </body></html>
        """.trimIndent()

        val r = PolishCallReputation.parseOdebracTelefon(html)
        assertNotNull(r)
        assertEquals(CallVerdictLevel.SPAM, r!!.level)
        assertEquals(312, r.negativeCount)
        assertEquals("Oszustwo", r.category)
        assertEquals(2, r.comments.size)
        assertTrue(r.comments.first().contains("PESEL"))
    }

    @Test
    fun `parseOdebracTelefon detects positive courier number as SAFE`() {
        val html = """
            <html><body>
            <h1>+48 500 123 456 POZYTYWNA</h1>
            <div>14x pozytywna</div>
            <div>Numer telefonu 500123456 ma pozytywne opinie.</div>
            </body></html>
        """.trimIndent()

        val r = PolishCallReputation.parseOdebracTelefon(html)
        assertNotNull(r)
        assertEquals(CallVerdictLevel.SAFE, r!!.level)
        assertEquals(14, r.positiveCount)
        assertEquals(0, r.negativeCount)
    }

    @Test
    fun `parseNieznanyNumer extracts reputation, searches, comments, operator and intensity`() {
        val html = """
            <html><body>
            <p>732 202 060 to numer komórkowy w sieci 3S</p>
            <p>Na podstawie zgłoszeń użytkowników naszego portalu, numer +48732202060 jest głównie kojarzony z oszustwami telefonicznymi.</p>
            <div>Reputacja numeru: Negatywna</div>
            <div>Liczba wyszukań: 689 103</div>
            <div>Liczba komentarzy: 1901</div>
            <div>Intensywność połączeń: Bardzo wysoka</div>
            <div class="comment-body">Męski głos, mowa o zadłużeniu, próba wyłudzenia danych.</div>
            </body></html>
        """.trimIndent()

        val r = PolishCallReputation.parseNieznanyNumer(html)
        assertNotNull(r)
        assertEquals(CallVerdictLevel.SPAM, r!!.level)
        assertEquals(689103, r.searches)
        assertEquals(1901, r.negativeCount)
        assertEquals("Oszustwo", r.category)
        assertEquals("3S", r.operatorHint)
        assertEquals(1, r.comments.size)
    }

    @Test
    fun `parseTellows parses both JSON API and HTML`() {
        val json = """{"tellows":{"number":"732202060","score":"8","searches":"4210","comments":"54","callerName":"Oszustwo kredytowe"}}"""
        val fromJson = PolishCallReputation.parseTellows(json)
        assertNotNull(fromJson)
        assertEquals(CallVerdictLevel.SPAM, fromJson!!.level)
        assertEquals(8, fromJson.score)
        assertEquals(54, fromJson.negativeCount)
        assertEquals("Oszustwo kredytowe", fromJson.category)

        val html = """<html><body><img src="/images/score/score_7.png"/><div>12 komentarzy</div><div>320 wyszukań</div><div>Rodzaj połączenia: Telemarketer</div></body></html>"""
        val fromHtml = PolishCallReputation.parseTellows(html)
        assertNotNull(fromHtml)
        assertEquals(CallVerdictLevel.SPAM, fromHtml!!.level)
        assertEquals(7, fromHtml.score)
        assertEquals("Telemarketer", fromHtml.category)
    }

    @Test
    fun `combine aggregates sources and suggests accurate PhoneBlock rating`() {
        val s1 = CallSourceResult("odebractelefon", "OdebraćTelefon.pl", CallVerdictLevel.SPAM, negativeCount = 312, category = "Oszustwo", comments = listOf("Próba wyłudzenia PESEL"))
        val s2 = CallSourceResult("nieznany_numer", "Nieznany-Numer.pl", CallVerdictLevel.SPAM, negativeCount = 1901, searches = 689103, operatorHint = "3S", category = "Oszustwo")
        val combined = PolishCallReputation.combine("+48732202060", listOf(s1, s2), checkedAt = 1234L)

        assertTrue(combined.isSpam)
        assertEquals(2213, combined.totalReports)
        assertEquals("Oszustwo", combined.primaryCategory)
        assertEquals("3S", combined.operatorHint)
        assertEquals("G_FRAUD", PolishCallReputation.suggestPhoneBlockRating(combined.primaryCategory, combined.comments))
        assertEquals("E_ADVERTISING", PolishCallReputation.suggestPhoneBlockRating("Telemarketer", listOf("Fotowoltaika")))
        assertEquals("C_PING", PolishCallReputation.suggestPhoneBlockRating("Automat", listOf("1 sygnał i rozłącza")))
    }

    @Test
    fun `PolishUkeCarriers identifies VoIP bulk pools and parses UKE CSV`() {
        val info = PhoneNumberInfo.describe("+48732202060", "48")
        assertEquals(NumberInfo.Kind.MOBILE, info.kind)
        assertEquals("3S / VoIP", info.carrierHint)
        assertTrue(info.voipPool)

        val csv = """
            # UKE TZN
            3S S.A.;73220;73229
            4592;FCN VoIP
        """.trimIndent()
        val parsed = PolishUkeCarriers.parseUkeCsv(csv)
        assertEquals("3S S.A.", parsed["73220"])
        assertEquals("FCN VoIP", parsed["4592"])
    }

    @Test
    fun `neighborPool silences third caller from same call-center block but respects contacts and repeats`() {
        val engine = CallScreeningEngine()
        val rules = listOf(
            CallRule(list = RuleList.BLOCK, kind = RuleKind.NUMBER, value = "+48732202051"),
            CallRule(list = RuleList.BLOCK, kind = RuleKind.NUMBER, value = "+48732202055"),
        )
        val policy = CallPolicy(blockNeighborPools = true, packAction = BlockAction.SILENCE)

        val d = engine.evaluate(IncomingCall("+48732202060"), rules, policy)
        assertEquals(Decision.SILENCE, d.decision)
        assertEquals(DecisionReason.NEIGHBOR_POOL, d.reason)
        assertEquals("+48732202", d.rule?.value)

        // Contact always passes
        val contact = engine.evaluate(IncomingCall("+48732202060", isContact = true), rules, policy)
        assertEquals(Decision.ALLOW, contact.decision)
        assertEquals(DecisionReason.CONTACT, contact.reason)

        // Repeated call always passes
        val repeated = engine.evaluate(IncomingCall("+48732202060", recentAttempts = 1), rules, policy)
        assertEquals(Decision.ALLOW, repeated.decision)
        assertEquals(DecisionReason.REPEATED_CALL, repeated.reason)

        // Neighbor spam count from local DB also triggers
        val dbPool = engine.evaluate(IncomingCall("+48732202099", neighborSpamCount = 2), emptyList(), policy)
        assertEquals(Decision.SILENCE, dbPool.decision)
        assertEquals(DecisionReason.NEIGHBOR_POOL, dbPool.reason)

        // Disabled setting allows
        val off = engine.evaluate(IncomingCall("+48732202060"), rules, policy.copy(blockNeighborPools = false))
        assertFalse(off.isBlocked)
    }
}
