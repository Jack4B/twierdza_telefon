package io.github.jack4b.shield.feature.scan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.scan.FileReputationReport
import io.github.jack4b.shield.data.scan.ReputationTexts
import io.github.jack4b.shield.engine.scan.FileVerdict
import io.github.jack4b.shield.engine.scan.SourceLevel
import io.github.jack4b.shield.engine.scan.SourceResult
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.StatusColor
import io.github.jack4b.shield.ui.theme.TechType

/**
 * Wynik pliku z wielu źródeł (1.1.0): łączny werdykt + wiersz na każde źródło (co powiedziało, szczegół, raport).
 * Wspólny dla Skanera i arkusza „Skanuj w Tarczy”.
 */
@Composable
fun ReputationCard(report: FileReputationReport, onOpenUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    val s = ShieldTheme.status
    val (icon, color, title, subtitle) = when (report.verdict) {
        FileVerdict.DANGEROUS -> VerdictInfo(Icons.Rounded.GppBad, s.danger, R.string.rep_v_dangerous, R.string.rep_v_dangerous_text)
        FileVerdict.SUSPICIOUS -> VerdictInfo(Icons.Rounded.GppMaybe, s.suspicious, R.string.rep_v_suspicious, R.string.rep_v_suspicious_text)
        FileVerdict.KNOWN_GOOD -> VerdictInfo(Icons.Rounded.VerifiedUser, s.safe, R.string.rep_v_known, R.string.rep_v_known_text)
        FileVerdict.CLEAN -> VerdictInfo(Icons.Rounded.VerifiedUser, s.safe, R.string.rep_v_clean, R.string.rep_v_clean_text)
        FileVerdict.UNKNOWN -> VerdictInfo(Icons.Rounded.HelpOutline, s.unknown, R.string.rep_v_unknown, R.string.rep_v_unknown_text)
    }
    StatusCard(icon = icon, color = color, title = stringResource(title), subtitle = stringResource(subtitle), modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            report.results.forEach { SourceRow(it, onOpenUrl) }
        }
    }
}

private data class VerdictInfo(val icon: androidx.compose.ui.graphics.vector.ImageVector, val color: StatusColor, val title: Int, val subtitle: Int)

@Composable
private fun SourceRow(r: SourceResult, onOpenUrl: (String) -> Unit) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val color = when (r.level) {
        SourceLevel.MALICIOUS -> s.danger
        SourceLevel.SUSPICIOUS -> s.suspicious
        SourceLevel.CLEAN, SourceLevel.KNOWN_GOOD -> s.safe
        SourceLevel.UNKNOWN, SourceLevel.ERROR -> s.unknown
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(ReputationTexts.sourceName(r.source), style = TechType.value.copy(fontSize = 12.sp), color = scheme.onSurfaceVariant)
                Text(ReputationTexts.levelText(r), style = MaterialTheme.typography.titleSmall, color = color.content)
                r.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
            }
            r.reportUrl?.let { url ->
                TextButton(onClick = { onOpenUrl(url) }, modifier = Modifier.widthIn(min = 48.dp)) {
                    Text(stringResource(R.string.rep_report), textAlign = TextAlign.Center)
                }
            }
        }
    }
}
