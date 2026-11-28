package io.github.jack4b.shield.engine.feed

/** Formaty obsługiwanych feedów. */
enum class FeedFormat {
    /** Jeden URL w linii, `#` = komentarz (OpenPhish, listy tekstowe). */
    PLAIN_URLS,

    /** CSV URLhaus: linie `#` to komentarze, URL w jednym z pól w cudzysłowie. */
    URLHAUS_CSV,

    /** JSON z API URLhaus (`/v1/urls/recent/`): `{"urls":[{"url":"…"}, …]}`. */
    URLHAUS_JSON,
}

object FeedParser {

    private val QUOTED_URL = Regex("\"(https?://[^\"]+)\"")

    /** Pole `"url": "…"` (dokładnie ten klucz — nie `urlhaus_reference`). Bez biblioteki JSON, silnik jest czystym JVM. */
    private val JSON_URL = Regex("\"url\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    /** Zwraca wpisy indeksu (bez duplikatów). Linie niepoprawne są pomijane. */
    fun parse(format: FeedFormat, text: String): List<FeedEntry> {
        if (format == FeedFormat.URLHAUS_JSON) {
            return JSON_URL.findAll(text)
                .map { unescapeJson(it.groupValues[1]) }
                .mapNotNull { FeedEntries.fromUrl(it) }
                .distinct()
                .toList()
        }
        val urls = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                when (format) {
                    FeedFormat.PLAIN_URLS -> line.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                    FeedFormat.URLHAUS_CSV -> QUOTED_URL.find(line)?.groupValues?.get(1)
                        ?: line.split(',').firstOrNull { it.startsWith("http") }
                    FeedFormat.URLHAUS_JSON -> null // obsłużone wyżej
                }
            }
        return urls.mapNotNull { FeedEntries.fromUrl(it) }.distinct().toList()
    }

    /** `\/` → `/`, `\uXXXX` → znak; reszta escape'ów dosłownie. */
    internal fun unescapeJson(value: String): String {
        if ('\\' !in value) return value
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                val n = value[i + 1]
                when (n) {
                    'u' -> if (i + 5 < value.length) {
                        value.substring(i + 2, i + 6).toIntOrNull(16)?.let { sb.append(it.toChar()) }
                        i += 6
                        continue
                    }
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    else -> sb.append(n)
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}
