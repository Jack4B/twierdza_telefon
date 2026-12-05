package io.github.jack4b.shield.engine.web

/** Wyodrębniony artykuł do Trybu Czytania (Reader Mode) w Clean View 2.0 — 100% offline, bez JavaScriptu. */
data class ExtractedArticle(
    val title: String,
    val paragraphs: List<String>,
) {
    val isEmpty: Boolean get() = paragraphs.isEmpty()
}

/**
 * Czysty, offline'owy ekstraktor treści artykułu z surowego HTML.
 * Działa również w trybie „Bez JavaScriptu” — wycina skrypty, style, nawigację, banery cookie,
 * ramki iframe i zostawia czysty tekst z tytułami i akapitami.
 */
object ArticleExtractor {

    private val DROP_BLOCKS = Regex(
        """<(script|style|noscript|svg|iframe|nav|header|footer|aside|form|button|template)\b[^>]*>.*?</\1>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val HTML_COMMENTS = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
    private val TITLE_TAG = Regex("""<title\b[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val H1_TAG = Regex("""<h1\b[^>]*>(.*?)</h1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ARTICLE_TAG = Regex("""<article\b[^>]*>(.*?)</article>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val MAIN_TAG = Regex("""<main\b[^>]*>(.*?)</main>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val BLOCK_TAGS = Regex("""<(p|h2|h3|h4|li|blockquote)\b[^>]*>(.*?)</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ANY_TAG = Regex("""<[^>]+>""")
    private val MULTI_SPACE = Regex("""\s+""")

    fun extract(html: String, fallbackTitle: String = ""): ExtractedArticle {
        if (html.isBlank()) return ExtractedArticle(fallbackTitle, emptyList())
        val noComments = HTML_COMMENTS.replace(html, " ")
        val title = H1_TAG.find(noComments)?.groupValues?.get(1)?.let(::cleanText)?.takeIf(String::isNotBlank)
            ?: TITLE_TAG.find(noComments)?.groupValues?.get(1)?.let(::cleanText)?.takeIf(String::isNotBlank)
            ?: fallbackTitle

        val stripped = DROP_BLOCKS.replace(noComments, " ")
        val scope = ARTICLE_TAG.findAll(stripped).maxByOrNull { it.value.length }?.groupValues?.get(1)
            ?: MAIN_TAG.findAll(stripped).maxByOrNull { it.value.length }?.groupValues?.get(1)
            ?: stripped

        val blocks = BLOCK_TAGS.findAll(scope)
            .map { match ->
                val tag = match.groupValues[1].lowercase()
                val text = cleanText(match.groupValues[2])
                tag to text
            }
            .filter { (tag, text) ->
                when (tag) {
                    "h2", "h3", "h4" -> text.length in 3..220
                    "li" -> text.length >= 25
                    else -> text.length >= 30
                }
            }
            .map { (tag, text) -> if (tag.startsWith("h")) "## $text" else text }
            .distinct()
            .take(150)
            .toList()

        if (blocks.isNotEmpty()) {
            return ExtractedArticle(title, blocks)
        }

        // Awaryjnie: prosty tekst ze strony bez bloków <p>
        val plain = cleanText(scope)
            .split(Regex("""(?<=[.!?])\s+"""))
            .chunked(3)
            .map { it.joinToString(" ") }
            .filter { it.length >= 25 }
            .take(40)
        return ExtractedArticle(title, plain)
    }

    /** Buduje bezpieczny, całkowicie offline HTML do wyświetlenia w WebView (zero skryptów, zero zasobów zewnętrznych). */
    fun toReaderHtml(article: ExtractedArticle, sourceHost: String, darkTheme: Boolean): String {
        val bg = if (darkTheme) "#111418" else "#FAFAFC"
        val fg = if (darkTheme) "#E8ECF1" else "#161B22"
        val muted = if (darkTheme) "#98A4B3" else "#59636E"
        val accent = if (darkTheme) "#6FA3FF" else "#2B59C3"
        val body = buildString {
            for (p in article.paragraphs) {
                if (p.startsWith("## ")) {
                    append("<h2>").append(escapeHtml(p.removePrefix("## "))).append("</h2>\n")
                } else {
                    append("<p>").append(escapeHtml(p)).append("</p>\n")
                }
            }
        }
        return """
            <!doctype html>
            <html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline';">
            <style>
              body{background:$bg;color:$fg;font-family:sans-serif;line-height:1.65;font-size:18px;margin:0;padding:20px 18px 48px;max-width:700px;}
              .host{color:$accent;font-size:13px;letter-spacing:.4px;margin-bottom:6px;}
              h1{font-size:24px;line-height:1.25;margin:0 0 18px;}
              h2{font-size:19px;line-height:1.35;margin:24px 0 10px;color:$accent;}
              p{margin:0 0 14px;}
              .empty{color:$muted;}
            </style></head><body>
            <div class="host">${escapeHtml(sourceHost)}</div>
            <h1>${escapeHtml(article.title)}</h1>
            ${body.ifBlank { "<p class=\"empty\">—</p>" }}
            </body></html>
        """.trimIndent()
    }

    private fun cleanText(s: String): String = decodeEntities(ANY_TAG.replace(s, " "))
        .let { MULTI_SPACE.replace(it, " ") }
        .trim()

    private fun decodeEntities(s: String): String = s
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&mdash;", "—")
        .replace("&ndash;", "–")
        .replace("&hellip;", "…")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
