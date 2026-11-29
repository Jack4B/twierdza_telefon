package io.github.jack4b.shield.engine.link

/**
 * Public Suffix List (publicsuffix.org, MPL-2.0) — sekcje ICANN i prywatne (np. `github.io`, `blogspot.com`,
 * więc `jan.github.io` to osobna „domena”, a nie cały GitHub). Plik w zasobach silnika, reguły IDN
 * zamienione na punycode (hosty w Tarczy są w ASCII). Algorytm wg publicsuffix.org/list:
 * najdłuższa pasująca reguła, wyjątki `!` wygrywają, brak dopasowania = reguła „*” (ostatnia etykieta).
 */
class PublicSuffixList(rules: Sequence<String>) {
    private val exact = HashSet<String>()
    private val wildcard = HashSet<String>()
    private val exceptions = HashSet<String>()

    init {
        rules.map { it.trim().lowercase() }.filter { it.isNotEmpty() && !it.startsWith("//") }.forEach { r ->
            when {
                r.startsWith("!") -> exceptions += r.drop(1)
                r.startsWith("*.") -> wildcard += r.drop(2)
                else -> exact += r
            }
        }
    }

    val size: Int get() = exact.size + wildcard.size + exceptions.size

    /** Sufiks publiczny hosta (np. `com.pl`, `github.io`, `uk` dla `x.uk`). */
    fun publicSuffix(host: String): String {
        val labels = host.lowercase().trimEnd('.').split('.')
        for (i in labels.indices) {
            val candidate = labels.subList(i, labels.size).joinToString(".")
            if (candidate in exceptions) return labels.subList(i + 1, labels.size).joinToString(".")
            if (candidate in exact) return candidate
            if (i + 1 < labels.size && labels.subList(i + 1, labels.size).joinToString(".") in wildcard) return candidate
        }
        return labels.last()
    }

    /** eTLD+1, np. `a.b.allegro.pl` → `allegro.pl`; null, gdy host sam jest sufiksem publicznym. */
    fun registrable(host: String): String? {
        val h = host.lowercase().trimEnd('.')
        val suffix = publicSuffix(h)
        if (h == suffix) return null
        val rest = h.removeSuffix(".$suffix")
        return rest.substringAfterLast('.') + "." + suffix
    }

    companion object {
        /** Lista dołączona do silnika; null, gdy zasobu brak (wtedy przybliżenie w [Domains]). */
        val DEFAULT: PublicSuffixList? by lazy {
            PublicSuffixList::class.java.getResourceAsStream("/io/github/jack4b/shield/engine/public_suffix_list.txt")
                ?.bufferedReader()?.use { r -> PublicSuffixList(r.readLines().asSequence()) }
        }
    }
}
