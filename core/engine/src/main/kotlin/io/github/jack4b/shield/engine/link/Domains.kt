package io.github.jack4b.shield.engine.link

/**
 * Pomocnicze operacje na domenach.
 *
 * `registrableDomain` = eTLD+1 z pełnej Public Suffix List ([PublicSuffixList], od 0.28);
 * gdyby zasobu zabrakło — przybliżenie z listą popularnych domen drugiego poziomu (`com.pl`, `co.uk`…).
 */
object Domains {

    private val MULTI_LABEL_SUFFIXES = setOf(
        // Polska
        "com.pl", "net.pl", "org.pl", "edu.pl", "gov.pl", "info.pl", "biz.pl", "waw.pl", "krakow.pl",
        "wroc.pl", "poznan.pl", "gda.pl", "lodz.pl", "szczecin.pl", "katowice.pl",
        // Popularne zagraniczne
        "co.uk", "org.uk", "gov.uk", "ac.uk", "com.au", "net.au", "co.jp", "com.br", "com.tr", "co.in",
        "com.cn", "com.ua", "co.za", "com.mx",
    )

    private val IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    fun isIpAddress(host: String): Boolean =
        host.startsWith("[") || (IPV4.matches(host) && host.split('.').all { it.toInt() in 0..255 }) ||
            isNumericHost(host)

    /** Hosty typu `3232235777` lub `0xC0A80001` — klasyczna sztuczka ukrywania IP. */
    private fun isNumericHost(host: String): Boolean =
        host.matches(Regex("^(0x[0-9a-f]+|\\d{8,10})$"))

    /**
     * Domena z reguły użytkownika: przyjmuje „example.com”, „https://www.example.com/x”, „*.example.com”, IDN.
     * Zwraca host ASCII bez „www.” albo null, gdy to nie domena ani adres IP.
     */
    fun normalizeUserDomain(input: String): String? {
        val text = input.trim().removePrefix("*.").trim('.')
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val withScheme = if ("://" in text) text else "https://$text"
        val host = ParsedUrl.parse(withScheme)?.hostKey?.lowercase()?.trimEnd('.') ?: return null
        if (isIpAddress(host)) return host
        if ('.' !in host || host.startsWith('.') || host.contains("..")) return null
        return host.removePrefix("www.").takeIf { '.' in it } ?: host
    }

    fun registrableDomain(host: String): String {
        if (isIpAddress(host)) return host
        PublicSuffixList.DEFAULT?.let { psl -> return psl.registrable(host) ?: host }
        val labels = host.split('.').filter { it.isNotEmpty() }
        if (labels.size <= 2) return labels.joinToString(".")
        val lastTwo = labels.takeLast(2).joinToString(".")
        return if (lastTwo in MULTI_LABEL_SUFFIXES) labels.takeLast(3).joinToString(".") else lastTwo
    }

    fun tld(host: String): String = host.substringAfterLast('.', "")

    /** Liczba etykiet przed domeną rejestrowalną (np. `a.b.allegro.pl` → 2). */
    fun subdomainDepth(host: String): Int {
        val reg = registrableDomain(host)
        if (reg == host) return 0
        return host.removeSuffix(".$reg").split('.').size
    }

    /** `true`, jeśli [host] to [domain] lub jej subdomena. */
    fun isSameOrSubdomain(host: String, domain: String): Boolean =
        host == domain || host.endsWith(".$domain")
}
