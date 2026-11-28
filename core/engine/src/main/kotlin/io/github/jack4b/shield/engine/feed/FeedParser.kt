package io.github.jack4b.shield.engine.feed

/** Formaty obsługiwanych feedów. */
enum class FeedFormat {
    /** Jeden URL w linii, `#` = komentarz (OpenPhish, listy tekstowe). */
    PLAIN_URLS,

    /** CSV URLhaus: linie `#` to komentarze, URL w jednym z pól w cudzysłowie. */
    URLHAUS_CSV,
}

object FeedParser {

    private val QUOTED_URL = Regex("\"(https?://[^\"]+)\"")

    /** Zwraca wpisy indeksu (bez duplikatów). Linie niepoprawne są pomijane. */
    fun parse(format: FeedFormat, text: String): List<FeedEntry> {
        val urls = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                when (format) {
                    FeedFormat.PLAIN_URLS -> line.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                    FeedFormat.URLHAUS_CSV -> QUOTED_URL.find(line)?.groupValues?.get(1)
                        ?: line.split(',').firstOrNull { it.startsWith("http") }
                }
            }
        return urls.mapNotNull { FeedEntries.fromUrl(it) }.distinct().toList()
    }
}
