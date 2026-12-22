package io.github.jack4b.shield.engine.message

/**
 * Porządkuje tekst odczytany ze zrzutu ekranu, zanim trafi do [MessageAnalyzer]:
 * naprawia `http:/adres`, skleja link złamany na dwa wiersze i usuwa pasek stanu telefonu.
 */
object ScreenshotText {
    private val SCHEME = Regex("""(?i)\b(https?) ?[:;] ?/{1,2} ?(?=\w)""")
    private val STATUS_BAR = Regex("""(?i)^\W*\d{1,2}[:.]\d{2}\b.*(\d ?%|\b(5g|4g|lte|volte|wifi)\b).*$""")
    private val LINK_AT_END = Regex("""(?i)(?:https?://|www\.)\S+$|\b[\p{L}\p{N}-]+(?:\.[\p{L}\p{N}-]+)*\.\p{L}{2,}/\S*$""")
    private val CONTINUATION = Regex("""^[\p{L}\p{N}\-._~/?#=&%+]+$""")

    fun clean(raw: String): String {
        val lines = raw.lines().map { it.trim().replace(SCHEME) { m -> m.groupValues[1].lowercase() + "://" } }
            .filterNot { STATUS_BAR.matches(it) }
        val longest = lines.maxOfOrNull { it.length } ?: 0
        val out = StringBuilder()
        var previous = ""
        for (line in lines) {
            when {
                line.isEmpty() -> if (previous.isNotEmpty()) out.append("\n\n")
                previous.isEmpty() -> out.append(line)
                continuesLink(previous, line, longest) -> out.append(line)
                else -> out.append('\n').append(line)
            }
            previous = line
        }
        return out.toString().trim()
    }

    /** Wiersz kończy się linkiem aż przy prawej krawędzi, a następny zaczyna się od kawałka adresu, nie od zwykłego słowa. */
    private fun continuesLink(previous: String, line: String, longest: Int): Boolean {
        if (previous.length < longest * 0.75 || LINK_AT_END.find(previous) == null) return false
        val first = line.substringBefore(' ')
        if (!CONTINUATION.matches(first) || first.startsWith("http", ignoreCase = true) || first.startsWith("www.", ignoreCase = true)) return false
        return previous.last() in "/-=?&%_." && !first.first().isUpperCase() || first.any { it in "/=?&%_" } || first == line && first.any(Char::isDigit) && !first.all(Char::isDigit)
    }
}
