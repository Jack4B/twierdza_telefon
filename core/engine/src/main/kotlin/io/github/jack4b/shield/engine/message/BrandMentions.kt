package io.github.jack4b.shield.engine.message

import io.github.jack4b.shield.engine.link.KnownLists
import io.github.jack4b.shield.engine.link.LinkReport

/**
 * Wiadomość podaje się za firmę lub urząd, a link prowadzi pod obcy adres
 * („ING: ograniczyliśmy dostęp… https://ing.software”). To najpewniejszy ślad wyłudzenia bez żadnej bazy.
 *
 * Liczy się tylko nadawca albo początek treści: znajomy piszący „na Allegro taniej niż tu: ceneo.pl” za Allegro się nie podaje.
 */
internal object BrandMentions {

    private class Brand(phrase: String, val official: Set<String>) {
        val regex = Regex("(?<![\\p{L}\\d])(?:$phrase)(?![\\p{L}\\d])")
    }

    private fun known(vararg keys: String): Set<String> = keys.flatMap { KnownLists.BRANDS.getValue(it) }.toSet()

    private val GOV = setOf("gov.pl", "zus.pl")

    private val BRANDS = listOf(
        Brand("inpost|paczkomat\\w*", known("inpost")),
        Brand("dpd", known("dpd")),
        Brand("dhl", known("dhl")),
        Brand("gls", known("gls")),
        Brand("ups", setOf("ups.com")),
        Brand("fedex", known("fedex")),
        Brand("poczt\\w* polsk\\w*|pocztex", known("pocztapolska")),
        Brand("orlen paczka", known("orlen")),
        Brand("allegro", known("allegro")),
        Brand("olx", known("olx")),
        Brand("vinted", known("vinted")),
        Brand("pko(?: bp| bank\\w*)?|ipko|iko", known("pkobp", "ipko")),
        Brand("mbank\\w*", known("mbank")),
        Brand("santander\\w*", known("santander")),
        Brand("pekao", known("pekao")),
        Brand("ing", known("ing")),
        Brand("mill?enn?ium|mill?enn?et\\w*", known("millennium")),
        Brand("alior\\w*", known("aliorbank")),
        Brand("velobank", known("velobank")),
        Brand("bnp paribas", known("bnpparibas")),
        Brand("credit agricole", known("creditagricole")),
        Brand("revolut", known("revolut")),
        Brand("blik", known("blik")),
        Brand("pge", known("pge")),
        Brand("tauron", known("tauron")),
        Brand("enea", known("enea")),
        Brand("energa", known("energa")),
        Brand("orange", known("orange")),
        Brand("m[o0]bywatel|profil zaufany|epuap", GOV),
        Brand("rzad polski|godlo polski|urzad skarbowy|e-us|krajowa administracja skarbowa|podatki|zus|nfz|" +
            "urzad ruchu drogowego|wladze ruchu drogowego|gitd", GOV),
        Brand("netflix|n\\.e\\.t\\.f\\.l\\.i\\.x", known("netflix")),
        Brand("facebook|meta", known("facebook")),
        Brand("whatsapp", known("whatsapp")),
        Brand("paypal", known("paypal")),
        Brand("amazon", known("amazon")),
        Brand("apple|icloud", known("apple")),
        Brand("booking(?:\\.com)?", known("booking")),
        Brand("royal mail", setOf("royalmail.com")),
        Brand("evri", setOf("evri.com")),
        Brand("usps", setOf("usps.com")),
        Brand("hmrc", known("hmrc")),
        Brand("barclays", known("barclays")),
        Brand("hsbc", known("hsbc")),
        Brand("lloyds", known("lloyds")),
        Brand("natwest", known("natwest")),
        Brand("monzo", known("monzo")),
    )

    /** Ile znaków z początku treści uznajemy za „przedstawienie się”. */
    private const val INTRO = 45

    private fun claimed(sender: String?, normalized: String): List<Brand> {
        // Nazwa w samym adresie to nie przedstawienie się — tym zajmuje się ocena linku.
        val intro = normalized.replace(URL, " ").take(INTRO)
        val from = sender?.takeIf { s -> s.any { it.isLetter() } }?.let(MessageAnalyzer::normalizeText).orEmpty()
        return BRANDS.filter { it.regex.containsMatchIn(from) || it.regex.containsMatchIn(intro) }
    }

    /** Wszystkie linki prowadzą na prawdziwą stronę tej firmy: prośba o wpłatę czy aktualizację danych jest wtedy zwyczajna. */
    fun onlyOfficialLinks(sender: String?, normalized: String, links: List<LinkReport>): Boolean {
        if (links.isEmpty()) return false
        val claimed = claimed(sender, normalized)
        return claimed.isNotEmpty() && links.all { link ->
            val host = link.url.hostKey
            claimed.any { KnownLists.isOfficial(host, it.official) } && USER_CONTENT.none { host == it || host.endsWith(".$it") }
        }
    }

    /** Oficjalne domeny, pod którymi każdy może mieć swoją stronę lub czat. */
    private val USER_CONTENT = setOf("wa.me", "amazonaws.com", "facebook.com", "fb.me", "goo.gl")

    /** Nazwa firmy i obcy host, gdy wiadomość przedstawia się jako firma, ale linkuje gdzie indziej. */
    fun foreignLink(sender: String?, normalized: String, links: List<LinkReport>): String? {
        if (links.isEmpty()) return null
        val claimed = claimed(sender, normalized)
        if (claimed.isEmpty()) return null
        return links.firstOrNull { link ->
            val host = link.url.hostKey
            claimed.none { KnownLists.isOfficial(host, it.official) } && !KnownLists.isKnownService(host)
        }?.url?.unicodeHost
    }

    private val URL = Regex("https?://\\S+")
}
