package io.github.jack4b.shield.engine.link

import io.github.jack4b.shield.engine.feed.FeedEntries
import io.github.jack4b.shield.engine.feed.FeedEntry
import io.github.jack4b.shield.engine.feed.FeedFormat
import io.github.jack4b.shield.engine.feed.FeedMatcher
import io.github.jack4b.shield.engine.feed.FeedParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RedirectTest {

    private val analyzer = LinkAnalyzer()

    @Test
    fun `google url jest rozpakowywany i oceniany cel`() {
        val r = assertNotNull(analyzer.analyze("https://www.google.com/url?q=http%3A%2F%2Finpost-doplata.top%2Fp&sa=D&usg=AOv"))
        assertEquals("inpost-doplata.top", r.url.hostKey)
        assertEquals(listOf("www.google.com"), r.via)
        assertEquals(Verdict.DANGEROUS, r.verdict)
        assertTrue(r.findings.any { it.code == FindingCode.REDIRECT_UNWRAPPED })
        assertEquals(FindingCode.BRAND_IMPERSONATION, r.primaryFinding?.code)
    }

    @Test
    fun `facebook i outlook safelinks`() {
        assertEquals("allegro.pl", analyzer.analyze("https://l.facebook.com/l.php?u=https%3A%2F%2Fallegro.pl%2Foferta&h=AT0")!!.url.hostKey)
        val outlook = "https://eur01.safelinks.protection.outlook.com/?url=https%3A%2F%2Fevil.example%2Flogin&data=05%7C01"
        assertEquals("evil.example", analyzer.analyze(outlook)!!.url.hostKey)
    }

    @Test
    fun `zagniezdzone przekierowania`() {
        val inner = "https://l.facebook.com/l.php?u=" + java.net.URLEncoder.encode("https://mbank.pl/", "UTF-8")
        val outer = "https://www.google.pl/url?q=" + java.net.URLEncoder.encode(inner, "UTF-8")
        val r = analyzer.analyze(outer)!!
        assertEquals("mbank.pl", r.url.hostKey)
        assertEquals(listOf("www.google.pl", "l.facebook.com"), r.via)
    }

    @Test
    fun `zwykle linki nie sa ruszane`() {
        assertNull(RedirectUnwrapper.unwrap(ParsedUrl.parse("https://www.google.com/search?q=https://x.pl")!!))
        assertNull(RedirectUnwrapper.unwrap(ParsedUrl.parse("https://example.com/url?q=https://x.pl")!!))
        assertTrue(analyzer.analyze("https://allegro.pl/?q=x")!!.via.isEmpty())
    }
}

class NewFeedFormatsTest {

    @Test
    fun `lista domen cert polska`() {
        val text = "0-ilxrc-w285.p9bckp.sbs\ninpost-pl.top\n\nblogspot.com\nnie domena!\n*.zly.example\n"
        assertEquals(
            listOf(FeedEntry("0-ilxrc-w285.p9bckp.sbs", null), FeedEntry("inpost-pl.top", null), FeedEntry("zly.example", null)),
            FeedParser.parse(FeedFormat.PLAIN_DOMAINS, text),
        )
    }

    @Test
    fun `threatfox url domena ip i przejete strony`() {
        val json = """
            {"query_status":"ok","data":[
              {"ioc":"188.225.24.152:443","ioc_type":"ip:port","is_compromised":false},
              {"ioc":"worker-health.buzz","ioc_type":"domain","is_compromised":false},
              {"ioc":"https://fsbrf.org/qqkb/","ioc_type":"url","is_compromised":false},
              {"ioc":"https://hacked-bakery.pl/wp-content/x.js","ioc_type":"url","is_compromised":true},
              {"ioc":"hacked-shop.pl","ioc_type":"domain","is_compromised":true},
              {"ioc":"0123abcd","ioc_type":"sha256_hash"}
            ]}
        """.trimIndent()
        assertEquals(
            listOf(
                FeedEntry("188.225.24.152", null),
                FeedEntry("worker-health.buzz", null),
                FeedEntry("fsbrf.org", null),
                FeedEntry("hacked-bakery.pl", "/wp-content/x.js"),
            ),
            FeedParser.parse(FeedFormat.THREATFOX_JSON, json),
        )
    }

    @Test
    fun `niepoprawny json nie wywraca parsera`() {
        assertEquals(emptyList(), FeedParser.parse(FeedFormat.THREATFOX_JSON, "<html>"))
        assertEquals(emptyList(), FeedParser.parse(FeedFormat.URLHAUS_JSON, "{\"query_status\":\"unknown_auth_key\"}"))
    }

    @Test
    fun `dopasowanie wspolne dla bazy i pamieci`() {
        assertTrue(FeedMatcher.matches("evil.example", null, "login.evil.example", "/"))
        assertFalse(FeedMatcher.matches("evil.example", null, "notevil.example", "/"))
        assertTrue(FeedMatcher.matches("github.com", "/evil/repo", "github.com", "/evil/repo/blob/x"))
        assertFalse(FeedMatcher.matches("github.com", "/evil/repo", "github.com", "/evil/repository"))
        assertEquals(listOf("a.b.example.com", "b.example.com", "example.com"), FeedMatcher.candidates("www.a.b.example.com"))
        assertNull(FeedEntries.fromDomain("github.io"))
    }
}
