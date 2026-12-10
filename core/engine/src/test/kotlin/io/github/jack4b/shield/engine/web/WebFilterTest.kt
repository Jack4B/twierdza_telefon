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
        assertTrue(".x:has(.y){display:none!important}" in f.cosmeticCss("example.com"))
        assertTrue(f.skipped >= 1)
        assertTrue(f.proceduralRules >= 1, "Domenowe :has-text() jest teraz obsługiwane w Extended CSS")
        assertTrue(f.scriptletRules >= 1, "Domenowe ##+js(nostif) jest teraz obsługiwane przez ScriptletEngine")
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

    @Test
    fun `test obciazeniowy 120 tys regul bez Regex - szybkie budowanie i niskie zuzycie pamieci`() {
        System.gc()
        val rt = Runtime.getRuntime()
        val beforeBytes = rt.totalMemory() - rt.freeMemory()
        val t0 = System.nanoTime()

        val b = WebFilter.Builder()
        // 60 tys. czystych reguł domenowych (jak AdGuard / EasyList / EasyPrivacy)
        for (i in 0 until 60_000) b.addLine("||ad-network-$i.example.com^")
        // 30 tys. reguł ścieżkowych i z opcjami (jak MajkiIT + EasyList)
        for (i in 0 until 30_000) b.addLine("||portal-$i.pl/ads/banner_*.js\$script,third-party")
        // 30 tys. reguł kosmetycznych (w tym duplikaty z wielu list)
        for (i in 0 until 15_000) {
            b.addLine("##.ad-slot-$i")
            b.addLine("##.ad-slot-$i") // duplikat — musi zostać zdeduplikowany
        }
        b.addLine("@@||ad-network-42.example.com^")
        b.addLine("|https://exact.test/pixel.gif|")
        b.addLine("||sub.wp.pl/reklama^")

        val wf = b.build()
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        System.gc()
        val retainedMb = ((rt.totalMemory() - rt.freeMemory()) - beforeBytes).coerceAtLeast(0L) / (1024 * 1024)

        assertTrue(elapsedMs < 5_000, "Zbudowanie 120 tys. reguł trwało za długo: ${elapsedMs} ms")
        assertTrue(retainedMb < 48, "120 tys. reguł zajęło za dużo RAM: ${retainedMb} MB")
        assertEquals(90_003, wf.networkRules)
        assertEquals(15_000, wf.cosmeticRules, "Duplikaty ogólnych selektorów powinny zostać zdeduplikowane")

        // Weryfikacja dopasowań O(1) dla domen, wyjątków, kotwic i wildcardów
        assertNotNull(wf.match(WebFilter.Request("https://cdn.ad-network-59999.example.com/a.js", WebFilter.Type.SCRIPT, "wp.pl")))
        assertNull(wf.match(WebFilter.Request("https://ad-network-42.example.com/a.js", WebFilter.Type.SCRIPT, "wp.pl")))
        assertNotNull(wf.match(WebFilter.Request("https://portal-12345.pl/ads/banner_top.js", WebFilter.Type.SCRIPT, "onet.pl")))
        assertNull(wf.match(WebFilter.Request("https://portal-12345.pl/ads/banner_top.js", WebFilter.Type.SCRIPT, "portal-12345.pl")))
        assertNotNull(wf.match(WebFilter.Request("https://exact.test/pixel.gif", WebFilter.Type.IMAGE, "wp.pl")))
        assertNull(wf.match(WebFilter.Request("https://exact.test/pixel.gif?x=1", WebFilter.Type.IMAGE, "wp.pl")))
        assertNotNull(wf.match(WebFilter.Request("https://x.sub.wp.pl/reklama?id=1", WebFilter.Type.XHR, "wp.pl")))
        assertNull(wf.match(WebFilter.Request("https://x.sub.wp.pl/reklama2", WebFilter.Type.XHR, "wp.pl")))
    }

    @Test
    fun `budzet ogolnych selektorow CSS ogranicza globalne reguly ale zachowuje 100 procent domenowych i style`() {
        val b = WebFilter.Builder(maxGenericSelectors = 3)
        for (i in 1..10) b.addLine("##.gen-$i")
        b.addLine("onet.pl##.onet-ad")
        b.addLine("onet.pl##body:style(overflow: auto!important)")
        val wf = b.build()
        val css = wf.cosmeticCss("www.onet.pl")
        assertTrue(".gen-1{display:none!important}" in css, css)
        assertTrue(".gen-3{display:none!important}" in css, css)
        assertFalse(".gen-4{display:none!important}" in css, "Selektory ponad budżet ogólny powinny być pominięte")
        assertTrue(".onet-ad{display:none!important}" in css, "Reguły domenowe nie mogą być ucinane budżetem ogólnym")
        assertTrue("body{overflow: auto!important}" in css, "Reguły :style() nie mogą być ucinane budżetem ogólnym")
    }

    @Test
    fun `Extended CSS - natywne has oraz reguly proceduralne has-text upward matches-css remove i CSP nonce`() {
        val wf = WebFilter.Builder().addList(
            """
            onet.pl#?#div.slot:-abp-has(> iframe[src*="ad"])
            wp.pl##span:has-text(/^REKLAMA$/i):upward(3)
            wp.pl#?#div:-abp-contains(Materiał sponsorowany):remove()
            wp.pl##div:matches-css-before(content: REKLAMA):upward(article)
            wp.pl##article:has(span:has-text(</script>PROMO))
            wp.pl##div:matches-attr(data-ad-unit=/^box_/i)
            ~www.wp.pl,wp.pl##section:has-text(Tylko subdomeny)
            """.trimIndent(),
        ).build()

        // 1. `:-abp-has(...)` bez operatorów proceduralnych trafia do natywnego CSS `:has(...)`!
        val onetCss = wf.cosmeticCss("www.onet.pl")
        assertTrue("div.slot:has(> iframe[src*=\"ad\"]){display:none!important}" in onetCss, onetCss)

        // 2. Reguły proceduralne dla www.wp.pl (bez wykluczonej `~www.wp.pl`)
        val rules = wf.proceduralRulesFor("www.wp.pl")
        assertEquals(5, rules.size)
        val js = wf.extendedScript("www.wp.pl")
        assertTrue("REKLAMA" in js, js)
        assertTrue("\"t\":\"up\",\"n\":3" in js, js)
        assertTrue("\"t\":\"up\",\"q\":\"article\"" in js, js)
        assertTrue("\"ps\":\"::before\"" in js, js)
        assertTrue("\\u003c/script\\u003ePROMO" in js, "Znaki HTML w regule muszą być bezpiecznie zakodowane przed XSS")
        assertFalse("</script>" in js)
        assertFalse("Tylko subdomeny" in js, "~www.wp.pl musi wykluczać www.wp.pl")

        // 3. CSP: `script-src 'none'` blokuje wstrzykiwanie JS, a `'nonce-...'` jest odczytywany bez osłabiania CSP!
        assertTrue(WebFilter.isScriptBlockedByCsp("default-src 'self'; script-src 'none'"))
        assertFalse(WebFilter.isScriptBlockedByCsp("default-src 'self'; script-src 'nonce-abc12345' https://cdn.onet.pl"))
        assertEquals("abc12345", WebFilter.extractScriptNonce("script-src 'nonce-abc12345' https://cdn.onet.pl"))
        val nonceCsp = WebFilter.allowSelfAssetsInCsp(
            "style-src https://ocdn.eu; script-src 'nonce-abc12345' https://ocdn.eu",
            allowStyle = true,
            allowScript = true,
        )
        assertTrue("style-src 'self' https://ocdn.eu" in nonceCsp, nonceCsp)
        assertTrue("script-src 'nonce-abc12345' https://ocdn.eu" in nonceCsp, "Dyrektywa z nonce nie powinna być osłabiana")
        assertFalse("unsafe-inline" in nonceCsp)
    }

    @Test
    fun `reguly AdGuard i uBO - denyallow, specifichide oraz removeparam`() {
        val wf = WebFilter.Builder().addList(
            """
            *${'$'}third-party,script,domain=fakt.pl,denyallow=ocdn.eu|onet.pl
            ||onet.pl^${'$'}removeparam=srcc
            ${'$'}removeparam=/^utm_/,domain=fakt.pl|onet.pl
            @@||onet.pl/bezpieczne^${'$'}removeparam=srcc
            fakt.pl##.fakt-ad
            ##.global-ad
            @@||clean.fakt.pl^${'$'}specifichide
            """.trimIndent(),
        ).build()

        // 1. $denyallow: blokuje obce skrypty na fakt.pl, ale przepuszcza ocdn.eu i onet.pl
        assertNotNull(wf.match(Request("https://tracker.evil/ad.js", Type.SCRIPT, "www.fakt.pl")))
        assertNull(wf.match(Request("https://lib.ocdn.eu/app.js", Type.SCRIPT, "www.fakt.pl")))
        assertNull(wf.match(Request("https://www.onet.pl/js/main.js", Type.SCRIPT, "www.fakt.pl")))

        // 2. $removeparam (dokładna nazwa + regex + wyjątek @@)
        assertTrue(wf.removeParamRules >= 3)
        val cleaned = wf.removeParams("https://www.onet.pl/artykul?id=42&srcc=fakt&utm_source=promo&keep=1#top", "www.fakt.pl")
        assertNotNull(cleaned)
        assertEquals("https://www.onet.pl/artykul?id=42&keep=1#top", cleaned.first)
        assertEquals(2, cleaned.second)
        val exempted = wf.removeParams("https://www.onet.pl/bezpieczne?srcc=ok&utm_campaign=x", "www.onet.pl")
        assertNotNull(exempted)
        assertEquals("https://www.onet.pl/bezpieczne?srcc=ok", exempted.first)
        assertEquals(1, exempted.second)

        // 3. $specifichide: wyłącza reguły domenowe dla clean.fakt.pl, ale zachowuje ogólne
        val normalCss = wf.cosmeticCss("www.fakt.pl")
        assertTrue(".fakt-ad{" in normalCss && ".global-ad{" in normalCss)
        val specificOnlyCss = wf.cosmeticCss("www.fakt.pl", includeGeneric = false)
        assertTrue(".fakt-ad{" in specificOnlyCss, "Tryb iframe (includeGeneric=false) musi zachować reguły domenowe")
        assertFalse(".global-ad{" in specificOnlyCss, "Tryb iframe (includeGeneric=false) musi pomijać reguły ogólne")
        val specHideCss = wf.cosmeticCss("clean.fakt.pl")
        assertFalse(".fakt-ad{" in specHideCss, "\$specifichide musi pominąć reguły domenowe")
        assertTrue(".global-ad{" in specHideCss, "\$specifichide zachowuje reguły ogólne")
    }

    @Test
    fun `ExtendedCssScript unika layout thrashing, skanowania calego DOM i petli MutationObserver w Chrome`() {
        val wf = WebFilter.Builder().addList("wp.pl##span:has-text(REKLAMA):upward(2)").build()
        val js = wf.extendedScript("www.wp.pl")
        // Zero wymuszonego synchronicznego reflow (offsetParent) w pętlach
        assertFalse("offsetParent" in js, "Skrypt nie może wywoływać offsetParent (forced synchronous layout)")
        // Zero pełnego querySelectorAll('span,div,p,small,label') na każdą mutację
        assertFalse("querySelectorAll('span,div,p,small,label')" in js, "Zamiast pełnego QSA używamy przyrostowego TreeWalkera")
        // Zatrzymanie MutationObserver podczas zapisu do DOM oraz w kartach w tle (zero wybudzeń V8 w tle!)
        assertTrue("mo.disconnect()" in js, "MutationObserver musi być wstrzymywany podczas modyfikacji DOM i w tle")
        assertTrue("pauseDom()" in js)
        assertFalse("else fullScan=1" in js, "Przepełnienie pendingRoots nie może eskalować do pełnego skanowania DOM")
        assertTrue("r._s=new WeakSet()" in js, "Reguły proceduralne muszą buforować sprawdzone elementy w WeakSet")
        assertFalse("[class*=\"ad-slot\" i]" in js, "Kosztowne selektory wieloznakowe case-insensitive nie powinny trafiać do AD_BOX_SEL")
        // Pauza na kartach w tle + harmonogram idle + WeakSet z budżetem czasu
        assertTrue("document.hidden" in js, "Karty w tle nie powinny zużywać CPU")
        assertTrue("visibilitychange" in js)
        assertTrue("WeakSet" in js, "Już sprawdzone elementy muszą być zapamiętane bez wycieku pamięci")
        assertTrue("createTreeWalker" in js)
        assertTrue("requestIdleCallback" in js)
    }

    @Test
    fun `wyjatki @@$document, laczone generichide+specifichide, Upgrade websocket i site bez split`() {
        val wf = WebFilter.Builder().addList(
            """
            ||ads.example^
            ||ws-ad.example^${'$'}websocket
            ##.global-ad
            portal.pl##.portal-ad
            safe.pl##.safe-ad
            @@||safe.pl^${'$'}document
            @@||combo.portal.pl^${'$'}generichide,specifichide
            """.trimIndent(),
        ).build()

        // 1. @@||safe.pl^$document wyłącza blokowanie podzasobów oraz kosmetykę CSS/JS na safe.pl
        assertTrue(wf.isDocumentExempt("www.safe.pl"))
        assertNull(wf.match(Request("https://ads.example/a.js", Type.SCRIPT, "www.safe.pl")))
        assertEquals("", wf.cosmeticCss("www.safe.pl"))
        assertEquals("", wf.extendedScript("www.safe.pl"))

        // 2. Łączony wyjątek $generichide,specifichide wyłącza OBA rodzaje ukrywania
        assertEquals("", wf.cosmeticCss("combo.portal.pl"))
        assertTrue(".portal-ad{" in wf.cosmeticCss("www.portal.pl"))

        // 3. Upgrade: websocket rozpoznawany poprawnie mimo Sec-Fetch-Dest: empty
        assertEquals(Type.WEBSOCKET, WebFilter.typeFromFetchDest("empty", upgrade = "websocket"))
        assertNotNull(wf.match(Request("https://ws-ad.example/socket", Type.WEBSOCKET, "www.portal.pl")))

        // 4. Zero-alokacyjne site() dla domen 2- i 3-poziomowych
        assertEquals("wp.pl", WebFilter.site("www.wiadomosci.wp.pl"))
        assertEquals("bank.com.pl", WebFilter.site("api.bank.com.pl"))
        assertEquals("bbc.co.uk", WebFilter.site("news.bbc.co.uk"))
        assertEquals("localhost", WebFilter.site("localhost"))
    }

    @Test
    fun `skryptlety uBO i AdGuard, surogaty redirect, filtrowanie HTML i bezpieczenstwo`() {
        val wf = WebFilter.Builder().addList(
            """
            ||pagead2.googlesyndication.com^
            ||pagead2.googlesyndication.com/pagead/js/adsbygoogle.js${'$'}script,redirect=googlesyndication_adsbygoogle.js:10
            donald.pl##+js(set, window.canRunAds, true)
            donald.pl##+js(nostif, adblockDetected, 500)
            donald.pl#%#//scriptlet('prevent-bab')
            donald.pl#%#window.evil = alert(1)
            sub.donald.pl#@#+js(nostif, adblockDetected, 500)
            exempt.donald.pl#@#+js()
            donald.pl##^script:has-text(detectAdblockWall)
            wykop.pl${'$'}${'$'}script[tag-content="wykopAntiAdblock"]
            @@||clean.donald.pl^${'$'}document
            """.trimIndent(),
        ).build()

        // 1. Surogat $redirect= wygrywa z ogólną blokadą domenową ||pagead2.googlesyndication.com^
        val m = wf.match(Request("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", Type.SCRIPT, "donald.pl"))
        assertNotNull(m)
        assertEquals("googlesyndication_adsbygoogle.js", m.redirect)
        assertNotNull(RedirectSurrogates.resolve(m.redirect))

        // 2. Skryptlety uBO + AdGuard są parsowane, surowy JS (#%#window.evil...) jest odrzucany!
        val calls = wf.scriptletsFor("www.donald.pl")
        assertEquals(3, calls.size)
        assertTrue(calls.any { it.name == "set-constant" && it.args == listOf("window.canRunAds", "true") })
        assertTrue(calls.any { it.name == "no-setTimeout-if" && it.args == listOf("adblockDetected", "500") })
        assertTrue(calls.any { it.name == "prevent-bab" })
        val js = wf.antiAdblockScript("www.donald.pl")
        assertFalse("evil" in js, "Surowy JavaScript spoza białej listy skryptletów musi być odrzucony")

        // 3. Wyjątki #@#+js(...) i #@#+js() oraz @@$document działają poprawnie
        assertEquals(2, wf.scriptletsFor("sub.donald.pl").size)
        assertTrue(wf.scriptletsFor("exempt.donald.pl").isEmpty())
        assertEquals("", wf.antiAdblockScript("clean.donald.pl"))

        // 4. Filtrowanie HTML wycina tylko pasujące inline <script>, zachowuje zewnętrzne <script src> i normalny kod
        val donaldHtml = "<html><head><script src=\"/app.js\">detectAdblockWall()</script></head>" +
            "<body><script>if(1){detectAdblockWall();}</script><script>window.news=1;</script></body></html>"
        val filteredDonald = String(wf.filterHtml("www.donald.pl", donaldHtml.toByteArray()), Charsets.UTF_8)
        assertTrue("src=\"/app.js\"" in filteredDonald)
        assertTrue("window.news=1;" in filteredDonald)
        assertFalse("if(1){detectAdblockWall();}" in filteredDonald)
        // Na @@$document HTML nie jest modyfikowany
        assertEquals(donaldHtml, String(wf.filterHtml("clean.donald.pl", donaldHtml.toByteArray()), Charsets.UTF_8))

        val wykopHtml = "<html><body><script>var x='wykopAntiAdblock';</script><p>Mirko</p></body></html>"
        val filteredWykop = String(wf.filterHtml("wykop.pl", wykopHtml.toByteArray()), Charsets.UTF_8)
        assertFalse("wykopAntiAdblock" in filteredWykop)
        assertTrue("<p>Mirko</p>" in filteredWykop)

        // 5. injectAssets wstawia c.css, potem synchroniczny a.js (BEZ defer), potem defer e.js (z nonce)
        val injected = String(
            WebFilter.injectAssets(
                "<html><head><script>page()</script></head></html>".toByteArray(),
                cssHref = "/__tarcza__/c.css?v=1",
                jsHref = "/__tarcza__/e.js?v=2",
                scriptNonce = "abc123",
                antiAdblockJsHref = "/__tarcza__/a.js?v=3",
            ),
            Charsets.UTF_8,
        )
        assertTrue(
            "<head><link rel=\"stylesheet\" href=\"/__tarcza__/c.css?v=1\">" +
                "<script src=\"/__tarcza__/a.js?v=3\" nonce=\"abc123\"></script>" +
                "<script defer src=\"/__tarcza__/e.js?v=2\" nonce=\"abc123\"></script><script>page()</script>" in injected,
            injected,
        )
    }

    @Test
    fun `redirect-rule nie blokuje samodzielnie, PSL site(), surogaty mp3 mp4 vmap oraz nowe skryptlety i SVG ad`() {
        val wf = WebFilter.Builder().addList(
            """
            ||cdn.example/video/ad.mp4${'$'}media,redirect-rule=noop-1s.mp4
            ||blocked.example/vast.xml${'$'}xmlhttprequest
            ||blocked.example/vast.xml${'$'}redirect-rule=noopvmap-1.0
            ||direct.example/audio.mp3${'$'}media,redirect=noop-0.1s.mp3
            wykop.pl##+js(set-attr, body, data-adblock, 0)
            wykop.pl##+js(json-prune-fetch-response, ads.items, ads, /api/feed)
            wykop.pl##+js(no-xhr-if, /track1)
            wykop.pl##+js(no-xhr-if, /track2)
            """.trimIndent(),
        ).build()

        // 1. $redirect-rule= bez towarzyszącej reguły blokującej NIE blokuje żądania!
        assertNull(
            wf.match(Request("https://cdn.example/video/ad.mp4", Type.MEDIA, "www.wykop.pl")),
            "\$redirect-rule= nie może samodzielnie blokować żądania",
        )

        // 2. $redirect-rule= doczepia surogat, gdy inna reguła zablokowała żądanie
        val vmapHit = wf.match(Request("https://blocked.example/vast.xml", Type.XHR, "www.wykop.pl"))
        assertNotNull(vmapHit)
        assertEquals("noopvmap-1.0", vmapHit.redirect)
        val vmapSurrogate = RedirectSurrogates.resolve(vmapHit.redirect)
        assertNotNull(vmapSurrogate)
        assertEquals("application/xml; charset=utf-8", vmapSurrogate.contentType)
        assertTrue("<vmap:VMAP" in vmapSurrogate.bytes.toString(Charsets.UTF_8))

        // 3. $redirect= blokuje samodzielnie i zwraca prawidłowy MIME audio/mpeg oraz video/mp4
        val mp3Hit = wf.match(Request("https://direct.example/audio.mp3", Type.MEDIA, "www.wykop.pl"))
        assertNotNull(mp3Hit)
        val mp3Surrogate = RedirectSurrogates.resolve(mp3Hit.redirect)
        assertNotNull(mp3Surrogate)
        assertEquals("audio/mpeg", mp3Surrogate.contentType)
        assertTrue(mp3Surrogate.bytes.size > 100)
        val mp4Surrogate = RedirectSurrogates.resolve("noop-1s.mp4")
        assertNotNull(mp4Surrogate)
        assertEquals("video/mp4", mp4Surrogate.contentType)

        // 4. PublicSuffixList w WebFilter.site() obsługuje złożone sufiksy (.wroc.pl, .co.uk, .github.io)
        assertEquals("um.wroc.pl", WebFilter.site("news.um.wroc.pl"))
        assertEquals("bbc.co.uk", WebFilter.site("www.bbc.co.uk"))
        assertEquals("jan.github.io", WebFilter.site("app.jan.github.io"))

        // 5. Skryptlety set-attr, json-prune-fetch-response, współdzielona lista _xhrRes, Element.prototype.append i error listener
        val calls = wf.scriptletsFor("www.wykop.pl")
        assertEquals(4, calls.size)
        val aJs = wf.antiAdblockScript("www.wykop.pl")
        assertTrue("set-attr" in aJs && "json-prune-fetch-response" in aJs, aJs)
        assertTrue("_xhrRes" in aJs && "_xhrHooked" in aJs, aJs)
        assertTrue("['append','prepend','after']" in aJs, aJs)
        assertTrue("addEventListener('error'" in aJs, aJs)

        // 6. ExtendedCssScript obsługuje wykopowe .pub-slot-wrapper oraz placeholdery <svg> z napisem "ad"
        val eJs = wf.extendedScript("www.wykop.pl")
        assertTrue(".pub-slot-wrapper" in eJs, eJs)
        assertTrue("querySelectorAll('svg')" in eJs, eJs)
    }
}
