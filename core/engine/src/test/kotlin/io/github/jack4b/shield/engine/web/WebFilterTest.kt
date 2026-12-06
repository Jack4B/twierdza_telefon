package io.github.jack4b.shield.engine.web

import io.github.jack4b.shield.engine.web.WebFilter.Request
import io.github.jack4b.shield.engine.web.WebFilter.Type
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebFilterTest {
    private val list = """
        ! Polskie Filtry — próbka
        ||adserver.example^
        ||www.wp.pl/a/reklama/*${'$'}script
        /banner/ad-*.gif
        -ad-banner.
        ||tracker.example^${'$'}third-party
        ||cdn.example/ads/${'$'}domain=onet.pl|~sport.onet.pl
        /^https?:\/\/www\.wp\.pl\/[a-z0-9]{24}\.js${'$'}/${'$'}script
        @@||adserver.example/allowed^
        ||evil.example^${'$'}important
        @@||evil.example^
        ||popup.example^${'$'}popup
        ##.ad-box
        ##div[id^="google_ads"]
        ~wp.pl##.sponsor
        wp.pl,o2.pl##.wp-ad
        wp.pl##div:has-text(Reklama)
        www.wp.pl#@#.ad-box
        wp.pl##+js(nostif)
        @@||nohide.example^${'$'}generichide
        example.com#?#.x:-abp-has(.y)
        /p/tm.js?
        /gpt.js${'$'}script
    """.trimIndent()

    private val f = WebFilter.Builder().addList(list).build()

    private fun req(url: String, type: Type = Type.SCRIPT, page: String? = "www.wp.pl") = f.match(Request(url, type, page))

    @Test
    fun `reguly sieciowe`() {
        assertNotNull(req("https://adserver.example/x.js"))
        assertNotNull(req("https://sub.adserver.example/x.js"), "|| obejmuje subdomeny")
        assertNull(req("https://notadserver.example/x.js"), "|| nie łapie innej domeny z tym samym końcem")
        assertNotNull(req("https://www.wp.pl/a/reklama/abc.js", Type.SCRIPT))
        assertNull(req("https://www.wp.pl/a/reklama/abc.png", Type.IMAGE), "typ zasobu")
        assertNotNull(req("https://img.example/banner/ad-300.gif", Type.IMAGE))
        assertNotNull(req("https://x.example/top-ad-banner.png", Type.IMAGE))
        assertNotNull(req("https://www.wp.pl/abcdefghijklmnopqrstuvwx.js"), "reguła regex")
        assertNull(req("https://www.wp.pl/artykul.js"))
        assertNull(req("https://www.wp.pl/", Type.DOCUMENT), "ścieżka „/p/tm.js?” to nie wyrażenie regularne")
        assertNotNull(req("https://x.example/p/tm.js?id=1"))
        assertNotNull(req("https://securepubads.g.doubleclick.net/tag/js/gpt.js"))
    }

    @Test
    fun `wyjatki, important, third-party, domain`() {
        assertNull(req("https://adserver.example/allowed/x.js"), "@@ wygrywa")
        assertNotNull(req("https://evil.example/x.js"), "important wygrywa z @@")
        assertNotNull(req("https://tracker.example/p.js", page = "www.wp.pl"))
        assertNull(req("https://tracker.example/p.js", page = "tracker.example"), "\$third-party nie dotyczy własnej strony")
        assertNotNull(req("https://cdn.example/ads/1.js", page = "www.onet.pl"))
        assertNull(req("https://cdn.example/ads/1.js", page = "sport.onet.pl"), "~domain")
        assertNull(req("https://cdn.example/ads/1.js", page = "www.wp.pl"), "domain= tylko onet.pl")
        assertNull(req("https://popup.example/x"), "\$popup pominięte")
    }

    @Test
    fun `kosmetyka`() {
        val wp = f.cosmeticCss("www.wp.pl")
        assertTrue(".wp-ad{display:none!important}" in wp)
        assertTrue("div[id^=\"google_ads\"]{" in wp)
        assertFalse(".ad-box{" in wp, "#@# dla www.wp.pl")
        assertFalse(".sponsor{" in wp, "~wp.pl wyłącza regułę ogólną")
        assertFalse("has-text" in wp, "proceduralne pominięte")
        assertFalse("nostif" in wp, "skryptlety pominięte")
        val onet = f.cosmeticCss("www.onet.pl")
        assertTrue(".ad-box{" in onet && ".sponsor{" in onet)
        assertFalse(".wp-ad{" in onet)
        assertFalse(".ad-box{" in f.cosmeticCss("nohide.example"), "\$generichide")
        assertTrue(f.skipped >= 4)
    }

    @Test
    fun `wstrzykniecie arkusza`() {
        val html = "<!doctype html><html lang=pl><HEAD><meta charset=utf-8><title>Zażółć</title></head><body></body></html>".toByteArray()
        val out = String(WebFilter.injectStylesheet(html, "/__tarcza__/c.css"), Charsets.UTF_8)
        assertTrue(out.contains("<HEAD><link rel=\"stylesheet\" href=\"/__tarcza__/c.css\"><meta"))
        assertTrue("Zażółć" in out, "UTF-8 nienaruszony")
        assertEquals(Type.SCRIPT, WebFilter.typeFromFetchDest("script"))
        assertEquals(Type.XHR, WebFilter.typeFromFetchDest("empty"))
    }

    @Test
    fun `reguly CSS style i AdGuard #$# z filtrem bezpieczenstwa i wykluczeniami domen`() {
        val wf = WebFilter.Builder().addList(
            """
            www.wp.pl###root:style(filter: none!important)
            www.wp.pl##body:style(overflow: visible!important)
            ~www.wp.pl,wp.pl##html:style(overflow: auto!important)
            wp.pl#${'$'}#.pub_300x250 { display: block!important; }
            wp.pl##body:style(background: url(https://evil.test/x.png))
            wp.pl#${'$'}#body { background: url(https://evil.test/y.png); }
            """.trimIndent(),
        ).build()

        val wwwWp = wf.cosmeticCss("www.wp.pl")
        assertTrue("#root{filter: none!important}" in wwwWp, wwwWp)
        assertTrue("body{overflow: visible!important}" in wwwWp, wwwWp)
        assertTrue(".pub_300x250{display: block!important;}" in wwwWp, wwwWp)
        assertFalse("overflow: auto" in wwwWp, "~www.wp.pl musi wykluczać www.wp.pl")
        assertFalse("evil.test" in wwwWp, "Reguły CSS z url() muszą być odrzucone")

        val subWp = wf.cosmeticCss("wiadomosci.wp.pl")
        assertTrue("html{overflow: auto!important}" in subWp, subWp)
    }

    @Test
    fun `allowSelfStyleInCsp dodaje self tylko do style-src bez oslabiania script-src`() {
        val patched1 = WebFilter.allowSelfStyleInCsp("default-src https://v.wpimg.pl; style-src https://v.wpimg.pl; script-src 'none'")
        assertTrue("style-src 'self' https://v.wpimg.pl" in patched1, patched1)
        assertTrue("script-src 'none'" in patched1, patched1)

        val patched2 = WebFilter.allowSelfStyleInCsp("default-src 'none'; script-src https://cdn.example")
        assertTrue("default-src 'none'" in patched2, patched2)
        assertTrue("style-src 'self'" in patched2, patched2)
        assertTrue("script-src https://cdn.example" in patched2, patched2)

        val untouched = WebFilter.allowSelfStyleInCsp("default-src 'self'; style-src 'self' 'unsafe-inline'")
        assertEquals("default-src 'self'; style-src 'self' 'unsafe-inline'", untouched)
    }
}
