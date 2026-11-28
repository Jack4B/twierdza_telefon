package io.github.jack4b.shield.screenshots

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.TextLayoutResult
import java.io.File

/**
 * Automatyczny przegląd tekstów na ekranie (polskie słowa są długie!):
 * - MID_WORD — słowo złamane w środku („zatrzymany|ch”),
 * - CLIPPED — tekst jednoliniowy szerszy niż miejsce (ucięty bez wielokropka),
 * - TRUNCATED — krótka etykieta z wielokropkiem („Połącze…”).
 * Adresy, skróty SHA i inne „słowa” bez spacji dłuższe niż linia są pomijane — tam łamanie jest nieuniknione.
 */
object TextAudit {
    data class Issue(val screen: String, val kind: String, val text: String)

    private const val SHORT_LABEL = 30

    fun audit(screen: String, compose: ComposeContentTestRule): List<Issue> {
        val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        val issues = mutableListOf<Issue>()
        for (node in nodes) {
            val results = mutableListOf<TextLayoutResult>()
            runCatching { node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) }
            for (r in results) {
                val text = r.layoutInput.text.text
                if (text.isBlank() || looksUnbreakable(text)) continue
                for (line in 0 until r.lineCount - 1) {
                    val end = r.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) {
                        issues += Issue(screen, "MID_WORD", text)
                        break
                    }
                }
                if (r.lineCount == 1 && !r.isLineEllipsized(0) && r.multiParagraph.intrinsics.maxIntrinsicWidth - r.size.width > 2f) issues += Issue(screen, "CLIPPED", text)
                if (r.lineCount > 0 && r.isLineEllipsized(r.lineCount - 1) && text.length <= SHORT_LABEL) issues += Issue(screen, "TRUNCATED", text)
            }
        }
        return issues.distinct()
    }

    /** URL, skrót, numer pakietu… — jedno „słowo” bez spacji, którego nie da się sensownie zawinąć. */
    private fun looksUnbreakable(text: String): Boolean =
        "://" in text || text.split(' ').any { it.length > 24 && it.none(Char::isWhitespace) && (it.any { c -> c == '/' || c == '.' } || it.all(Char::isLetterOrDigit)) }

    private val all = mutableListOf<Issue>()

    @Synchronized
    fun record(issues: List<Issue>) {
        all += issues
        val file = File("build/outputs/text-audit.txt")
        file.parentFile?.mkdirs()
        file.writeText(all.joinToString("\n") { "${it.kind}\t${it.screen}\t${it.text.replace('\n', ' ')}" })
    }
}
