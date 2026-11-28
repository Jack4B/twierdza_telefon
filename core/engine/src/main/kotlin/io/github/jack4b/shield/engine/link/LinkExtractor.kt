package io.github.jack4b.shield.engine.link

/** Wyszukuje linki w dowolnym tekście (treść SMS, udostępniony tekst, zaznaczenie). */
object LinkExtractor {

    private val URL_PATTERN = Regex(
        // 1) ze schematem, 2) zaczynające się od www., 3) gołe domeny ze ścieżką (np. "inpost-pl.top/a1b2")
        """(?i)\b(?:https?://[^\s<>"'`]+|www\.[^\s<>"'`]+|[\p{L}\p{N}-]+(?:\.[\p{L}\p{N}-]+)*\.\p{L}{2,}/[^\s<>"'`]*)""",
    )

    private const val TRAILING = ".,;:!?)]}>'\"»”"

    fun extract(text: String): List<String> {
        val trimmed = text.trim()
        // Cały tekst jest jednym linkiem bez ścieżki (np. "allegro.pl") — też go przyjmujemy.
        if (trimmed.none { it.isWhitespace() } && ParsedUrl.parse(trimmed) != null && URL_PATTERN.find(trimmed) == null) {
            return listOf(trimmed)
        }
        return URL_PATTERN.findAll(text)
            .map { it.value.trimEnd { c -> c in TRAILING } }
            .filter { it.isNotEmpty() }
            .toList()
    }
}
