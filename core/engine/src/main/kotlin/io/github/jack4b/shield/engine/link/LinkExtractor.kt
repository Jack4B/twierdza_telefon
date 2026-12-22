package io.github.jack4b.shield.engine.link

/** Wyszukuje linki w dowolnym tekście (treść SMS, udostępniony tekst, zaznaczenie). */
object LinkExtractor {

    private val URL_PATTERN = Regex(
        // 1) ze schematem, 2) zaczynające się od www., 3) gołe domeny ze ścieżką (np. "inpost-pl.top/a1b2")
        """(?i)\b(?:https?://[^\s<>"'`]+|www\.[^\s<>"'`]+|[\p{L}\p{N}-]+(?:\.[\p{L}\p{N}-]+)*\.\p{L}{2,}/[^\s<>"'`]*)""",
    )

    /**
     * 4) gołe domeny bez ścieżki w środku zdania („zapłać: inp0st-pay.pl”) — telefon też robi z nich klikalny link.
     * Bez adresów e-mail i bez „domu.Do”, „juz.To”: tylko końcówki, które nie są polskimi ani angielskimi słowami.
     */
    private val BARE_PATTERN = Regex(
        """(?<![\p{L}\p{N}@./_-])[\p{L}\p{N}][\p{L}\p{N}-]*(?:\.[\p{L}\p{N}-]+)*\.([\p{L}]{2,})(?![\p{L}\p{N}@/_-]|\.\p{L})""",
    )

    private val BARE_TLDS = setOf(
        "pl", "eu", "com", "net", "org", "info", "biz", "io", "app", "dev", "uk", "de", "cz", "sk", "ua", "ru", "cn",
        "online", "site", "website", "shop", "store", "xyz", "top", "click", "icu", "cfd", "sbs", "cyou", "vip", "cc",
        "ltd", "pro", "space", "tech", "cloud", "buzz", "lol", "link", "digital", "casa", "software",
    )

    private const val TRAILING = ".,;:!?)]}>'\"»”"

    fun extract(text: String): List<String> {
        val trimmed = text.trim()
        // Cały tekst jest jednym linkiem bez ścieżki (np. "allegro.pl") — też go przyjmujemy.
        if (trimmed.none { it.isWhitespace() } && ParsedUrl.parse(trimmed) != null && URL_PATTERN.find(trimmed) == null) {
            return listOf(trimmed)
        }
        val full = URL_PATTERN.findAll(text).toList()
        val bare = BARE_PATTERN.findAll(text).filter { m ->
            isBareDomain(m.value, m.groupValues[1]) && full.none { m.range.first in it.range }
        }
        return (full + bare).sortedBy { it.range.first }
            .map { it.value.trimEnd { c -> c in TRAILING } }
            .filter { it.isNotEmpty() }
    }

    /** „Koniec.pl” po kropce kończącej zdanie to rzadkość, ale „Info.Pl” i „np.com” już nie są adresami. */
    private fun isBareDomain(value: String, tld: String): Boolean =
        tld in BARE_TLDS && value.substringBeforeLast('.').substringAfterLast('.').length >= 3 && value.any { it.isLetter() }
}
