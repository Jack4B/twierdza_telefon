package io.github.jack4b.shield.engine.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PslClearUrlsTest {

    @Test
    fun `public suffix list z zasobow`() {
        val psl = assertNotNull(PublicSuffixList.DEFAULT)
        assertTrue(psl.size > 9_000)
        assertEquals("allegro.pl", Domains.registrableDomain("a.b.allegro.pl"))
        assertEquals("sklep.com.pl", Domains.registrableDomain("www.sklep.com.pl"))
        assertEquals("bbc.co.uk", Domains.registrableDomain("news.bbc.co.uk"))
        // Platformy z sekcji prywatnej: strona użytkownika to osobna domena.
        assertEquals("jan.github.io", Domains.registrableDomain("jan.github.io"))
        assertEquals("oszust.blogspot.com", Domains.registrableDomain("www.oszust.blogspot.com"))
        // Reguły z gwiazdką i wyjątkami (*.ck, !www.ck).
        assertEquals("abc.def.ck", psl.registrable("x.abc.def.ck"))
        assertEquals("www.ck", psl.registrable("www.ck"))
        assertNull(psl.registrable("com.pl"))
        // Nieznany TLD → reguła „*”.
        assertEquals("example.zzz", Domains.registrableDomain("a.example.zzz"))
    }

    @Test
    fun `reguly ClearURLs usuwaja sledzenie dostawcow`() {
        val c = assertNotNull(ClearUrls.DEFAULT)
        assertTrue(c.size > 150, "providers=${c.size}")
        val amazon = LinkAnalyzer().analyze("https://www.amazon.de/dp/B0TEST?pd_rd_w=abc&pf_rd_p=xyz&th=1")!!
        assertTrue("pd_rd_w" in amazon.removedParams, amazon.removedParams.toString())
        assertTrue("pf_rd_p" in amazon.removedParams, amazon.removedParams.toString())
        assertEquals("https://www.amazon.de/dp/B0TEST", amazon.cleanedUrl)
        val fb = LinkAnalyzer().analyze("https://example.com/artykul?fbclid=IwAR123&id=5")!!
        assertTrue("fbclid" in fb.removedParams, fb.removedParams.toString())
        assertTrue(fb.cleanedUrl.endsWith("?id=5"), fb.cleanedUrl)
    }
}
