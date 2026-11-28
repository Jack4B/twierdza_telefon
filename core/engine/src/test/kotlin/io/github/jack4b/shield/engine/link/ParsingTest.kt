package io.github.jack4b.shield.engine.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ParsingTest {

    @Test
    fun `parsuje wszystkie czesci URL`() {
        val u = assertNotNull(ParsedUrl.parse("HTTPS://User:pw@Sub.Example.COM:8443/a/b?x=1#frag"))
        assertEquals("https", u.scheme)
        assertEquals("User:pw", u.userInfo)
        assertEquals("sub.example.com", u.rawHost)
        assertEquals(8443, u.port)
        assertEquals("/a/b", u.path)
        assertEquals("x=1", u.query)
        assertEquals("frag", u.fragment)
    }

    @Test
    fun `odrzuca smieci`() {
        assertNull(ParsedUrl.parse(""))
        assertNull(ParsedUrl.parse("dwa słowa"))
        assertNull(ParsedUrl.parse("https://"))
        assertNull(ParsedUrl.parse("https://a..b/"))
    }

    @Test
    fun `domena rejestrowalna`() {
        assertEquals("allegro.pl", Domains.registrableDomain("a.b.allegro.pl"))
        assertEquals("pekao.com.pl", Domains.registrableDomain("www.pekao.com.pl"))
        assertEquals("bbc.co.uk", Domains.registrableDomain("news.bbc.co.uk"))
        assertEquals(2, Domains.subdomainDepth("a.b.allegro.pl"))
    }

    @Test
    fun `ekstrakcja linkow z tekstu`() {
        val text = "Zobacz www.example.com/a, oraz (https://test.pl/x?y=1). Albo inpost-pl.top/abc!"
        assertEquals(
            listOf("www.example.com/a", "https://test.pl/x?y=1", "inpost-pl.top/abc"),
            LinkExtractor.extract(text),
        )
    }

    @Test
    fun `pojedyncza goła domena jako caly tekst`() {
        assertEquals(listOf("allegro.pl"), LinkExtractor.extract("  allegro.pl "))
    }
}
