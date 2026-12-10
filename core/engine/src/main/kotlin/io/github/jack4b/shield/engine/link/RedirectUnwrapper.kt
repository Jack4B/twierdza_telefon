package io.github.jack4b.shield.engine.link

import java.net.URLDecoder

/**
 * Rozpakowuje linki-przekierowania, które niosą docelowy adres w parametrze
 * (Google, Facebook, Instagram, YouTube, Outlook SafeLinks, LinkedIn, Reddit, VK, Steam…).
 * W 100% offline — nic nie jest pobierane.
 */
object RedirectUnwrapper {

    private class Rule(val matches: (host: String, path: String) -> Boolean, val params: List<String>)

    private fun hostIs(vararg hosts: String) = { h: String, _: String -> hosts.any { h == it || h.endsWith(".$it") } }

    private val RULES = listOf(
        Rule({ h, p -> Domains.registrableDomain(h).startsWith("google.") && p == "/url" }, listOf("q", "url")),
        Rule(hostIs("l.facebook.com", "lm.facebook.com", "l.messenger.com"), listOf("u")),
        Rule(hostIs("l.instagram.com", "l.threads.net"), listOf("u")),
        Rule({ h, p -> (h == "youtube.com" || h == "www.youtube.com" || h == "m.youtube.com") && p == "/redirect" }, listOf("q")),
        Rule(hostIs("safelinks.protection.outlook.com"), listOf("url")),
        Rule({ h, p -> h.endsWith("linkedin.com") && p.startsWith("/redir") }, listOf("url")),
        Rule(hostIs("out.reddit.com"), listOf("url")),
        Rule({ h, p -> (h == "vk.com" || h == "away.vk.com" || h == "m.vk.com") && p.startsWith("/away") }, listOf("to")),
        Rule({ h, p -> h == "steamcommunity.com" && p.startsWith("/linkfilter") }, listOf("url", "u")),
        Rule(hostIs("t.umblr.com"), listOf("z")),
        Rule(hostIs("slack-redir.net"), listOf("url")),
        Rule(hostIs("disq.us"), listOf("url")),
        Rule(hostIs("exit.sc"), listOf("url")),
        Rule(hostIs("nojs.domaintools.com", "redirect.viglink.com"), listOf("u", "url")),
        // Popularne przekierowania afiliacyjne / agregatory okazji (m.in. Pepper.pl, Ceneo, Allegro):
        Rule(hostIs("digidip.net"), listOf("url")),
        Rule(hostIs("awin1.com"), listOf("ued", "p")),
        Rule(hostIs("tradedoubler.com"), listOf("url")),
        Rule(hostIs("webep1.com"), listOf("url", "target")),
        Rule(hostIs("ad.admitad.com"), listOf("ulp")),
        Rule(hostIs("go.skimresources.com", "go.redirectingat.com"), listOf("url")),
        Rule(hostIs("redirect.ceneo.pl"), listOf("url")),
        Rule({ h, p -> (h == "allegro.pl" || h == "www.allegro.pl") && p.startsWith("/events/clicks") }, listOf("redirect")),
    )

    /** Hosty, gdzie cel jest całym zapytaniem (`https://href.li/?https://cel.pl`). */
    private val QUERY_IS_TARGET = setOf("href.li", "anonym.to", "nullrefer.com", "dereferer.me")

    /** Zwraca docelowy URL albo `null`, jeśli to nie jest znane przekierowanie. */
    fun unwrap(url: ParsedUrl): String? {
        val host = url.hostKey
        val query = url.query ?: return null
        if (host.removePrefix("www.") in QUERY_IS_TARGET) return query.takeIf(::looksLikeUrl)

        // Własne reguły, a gdy brak — przekierowania z ClearURLs (~200 serwisów).
        val rule = RULES.firstOrNull { it.matches(host, url.path) }
            ?: return ClearUrls.DEFAULT?.redirectTarget(url.toUrlString())?.substringBefore(":#")?.takeIf(::looksLikeUrl)
        val params = query.split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        return rule.params.firstNotNullOfOrNull { name ->
            params[name]?.let { decode(it) }?.substringBefore(":#")?.takeIf(::looksLikeUrl)
        }
    }

    private fun decode(value: String): String? = runCatching { URLDecoder.decode(value, Charsets.UTF_8) }.getOrNull()

    private fun looksLikeUrl(value: String): Boolean =
        value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true) ||
            value.startsWith("www.", ignoreCase = true)
}
