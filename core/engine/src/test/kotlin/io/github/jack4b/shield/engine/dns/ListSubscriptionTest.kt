package io.github.jack4b.shield.engine.dns

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class ListSubscriptionTest {
    @Test
    fun `abp subscribe z MajkiIT`() {
        val s = ListSubscription.parse(
            "abp:subscribe?location=https%3a%2f%2fraw.githubusercontent.com%2fMajkiIT%2fpolish-ads-filter%2fmaster%2fcookies_filters%2fadblock_cookies.txt&title=Polskie%20Filtry%20RODO-Ciasteczkowe",
        )!!
        assertEquals("https://raw.githubusercontent.com/MajkiIT/polish-ads-filter/master/cookies_filters/adblock_cookies.txt", s.url)
        assertEquals("Polskie Filtry RODO-Ciasteczkowe", s.title)
    }

    @Test
    fun `abp z ukosnikami, odwrotna kolejnosc i strona subscribe`() {
        assertEquals("https://x.pl/a.txt", ListSubscription.parse("abp://subscribe/?title=A&location=https://x.pl/a.txt")!!.url)
        val page = ListSubscription.parse("https://subscribe.adblockplus.org/?location=https%3A%2F%2Fx.pl%2Fb.txt&title=B+list")!!
        assertEquals("https://x.pl/b.txt", page.url)
        assertEquals("B list", page.title)
    }

    @Test
    fun `zwykly adres i spacje w sciezce`() {
        val s = ListSubscription.parse("  https://raw.githubusercontent.com/DandelionSprout/adfilt/master/Alternate versions Anti-Malware List/AntiMalwareHosts.txt ")!!
        assertEquals("https://raw.githubusercontent.com/DandelionSprout/adfilt/master/Alternate%20versions%20Anti-Malware%20List/AntiMalwareHosts.txt", s.url)
        assertNull(s.title)
    }

    @Test
    fun `ubo subscribe i kopie z CDN`() {
        val ubo = ListSubscription.parse(
            "ubo:subscribe?location=https%3a%2f%2fcdn.jsdelivr.net%2fgh%2fDandelionSprout%2fadfilt%40master%2fDandelion%2520Sprout%27s%2520Anti-Malware%2520List.txt&title=Dandelion%20Sprout%27s%20Anti-Malware%20List",
        )!!
        assertEquals("https://raw.githubusercontent.com/DandelionSprout/adfilt/master/Dandelion%20Sprout's%20Anti-Malware%20List.txt", ubo.url)
        assertEquals("Dandelion Sprout's Anti-Malware List", ubo.title)
        assertEquals(
            "https://raw.githubusercontent.com/MajkiIT/polish-ads-filter/master/cookies_filters/adblock_cookies.txt",
            ListSubscription.parse("https://cdn.statically.io/gh/MajkiIT/polish-ads-filter/master/cookies_filters/adblock_cookies.txt")!!.url,
        )
        assertEquals(
            "https://raw.githubusercontent.com/MajkiIT/polish-ads-filter/master/adblock_social_filters/adblock_social_list.txt",
            ListSubscription.parse("https://github.com/MajkiIT/polish-ads-filter/raw/master/adblock_social_filters/adblock_social_list.txt")!!.url,
        )
        assertEquals("https://filtersheroes.gitlab.io/AssetsMirror/PPB.txt", ListSubscription.parse("https://filtersheroes.gitlab.io/AssetsMirror/PPB.txt")!!.url)
    }

    @Test
    fun `niepoprawne wejscie`() {
        assertNull(ListSubscription.parse(""))
        assertNull(ListSubscription.parse("raw.githubusercontent.com/x.txt"))
        assertNull(ListSubscription.parse("abp:subscribe?title=Bez adresu"))
        assertNull(ListSubscription.parse("abp:subscribe?location=javascript:alert(1)"))
        assertFalse(ListSubscription.parse("abp:subscribe?location=http%3A%2F%2Fx.pl%2Fa.txt")!!.isHttps)
    }
}
