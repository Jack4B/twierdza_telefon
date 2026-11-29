package io.github.jack4b.shield.engine.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UserDomainTest {
    @Test
    fun `normalizacja domeny uzytkownika`() {
        assertEquals("example.com", Domains.normalizeUserDomain("example.com"))
        assertEquals("example.com", Domains.normalizeUserDomain(" https://www.Example.com/path?q=1 "))
        assertEquals("shop.example.com", Domains.normalizeUserDomain("*.shop.example.com"))
        assertEquals("xn--bcher-kva.de", Domains.normalizeUserDomain("bücher.de"))
        assertEquals("192.168.1.10", Domains.normalizeUserDomain("192.168.1.10"))
        assertNull(Domains.normalizeUserDomain("localhost"))
        assertNull(Domains.normalizeUserDomain("not a domain"))
        assertNull(Domains.normalizeUserDomain(""))
    }

    @Test
    fun `regula uzytkownika wygrywa z analiza`() {
        val rep = CompositeDomainReputation(
            listOf(
                InMemoryDomainReputation(blocked = mapOf("zly-sklep.pl" to "Twoja reguła"), trusted = mapOf("moj-bank-test.pl" to "Twoja reguła")),
            ),
        )
        val analyzer = LinkAnalyzer(rep)
        assertEquals(Verdict.DANGEROUS, analyzer.analyze("https://promo.zly-sklep.pl/x")!!.verdict)
        assertEquals(Verdict.SAFE, analyzer.analyze("https://moj-bank-test.pl/logowanie")!!.verdict)
    }
}
