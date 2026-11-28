package io.github.jack4b.shield.feature.links

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.data.services.VirusTotalResult
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.LinkFinding
import io.github.jack4b.shield.engine.link.LinkReport
import io.github.jack4b.shield.engine.link.Severity
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.ui.components.UrlBlock
import io.github.jack4b.shield.ui.components.visual
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

/** Akcje karty wyniku — te same w aplikacji i w arkuszu "Otwórz za pomocą". */
data class LinkActions(
    val onOpen: (String) -> Unit,
    val onCopy: (String) -> Unit,
    val onScan: (LinkReport) -> Unit,
    val onConfigureVirusTotal: () -> Unit,
)

@Composable
fun LinkReportCard(
    report: LinkReport,
    vtState: VtState,
    vtAvailability: VtAvailability,
    actions: LinkActions,
    modifier: Modifier = Modifier,
) {
    val visual = report.verdict.visual()
    var confirmOpen by rememberSaveable(report.cleanedUrl) { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        // Werdykt: kolor + ikona + słowo + jedno zdanie "dlaczego".
        Surface(color = visual.color.container, contentColor = visual.color.content, modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.l),
                modifier = Modifier.padding(Spacing.xl),
            ) {
                Icon(visual.icon, contentDescription = null, modifier = Modifier.size(44.dp))
                Column {
                    Text(LinkTexts.headline(report.verdict), style = MaterialTheme.typography.headlineSmall)
                    Text(LinkTexts.summary(report), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            UrlBlock(url = report.originalUrl, host = report.url.rawHost)
            val ascii = report.url.asciiHost
            if (ascii != null && ascii != report.url.unicodeHost) {
                Text(
                    "Prawdziwy zapis domeny: $ascii",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val visibleFindings = report.findings
            if (visibleFindings.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    visibleFindings.forEach { FindingRow(it) }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Akcje — najważniejsza na górze, duża.
            val trackersRemoved = report.removedParams.isNotEmpty()
            if (report.verdict != Verdict.DANGEROUS) {
                Button(
                    onClick = { actions.onOpen(report.cleanedUrl) },
                    modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight),
                ) {
                    Icon(if (trackersRemoved) Icons.Rounded.CleaningServices else Icons.AutoMirrored.Rounded.OpenInNew, null)
                    Spacer(Modifier.width(Spacing.s))
                    Text(if (trackersRemoved) "Otwórz bez trackerów" else "Otwórz link")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { actions.onCopy(report.cleanedUrl) }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.s))
                    Text("Kopiuj")
                }
                VirusTotalButton(report, vtState, vtAvailability, actions, Modifier.weight(1f))
            }
            if (report.verdict == Verdict.DANGEROUS && report.findings.none { it.code == FindingCode.DANGEROUS_SCHEME }) {
                TextButton(onClick = { confirmOpen = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Otwórz mimo to", color = MaterialTheme.colorScheme.error)
                }
            }

            AnimatedVisibility(vtState is VtState.Done) {
                (vtState as? VtState.Done)?.let { VirusTotalResultView(it.result, actions) }
            }
        }
    }

    if (confirmOpen) {
        AlertDialog(
            onDismissRequest = { confirmOpen = false },
            icon = { Icon(Icons.Rounded.Warning, null) },
            title = { Text("Na pewno otworzyć?") },
            text = { Text("Ten link wygląda na oszustwo. Nie podawaj na tej stronie żadnych danych, haseł ani kodów BLIK.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmOpen = false
                    actions.onOpen(report.cleanedUrl)
                }) { Text("Otwórz", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmOpen = false }) { Text("Anuluj") } },
        )
    }
}

@Composable
private fun VirusTotalButton(
    report: LinkReport,
    vtState: VtState,
    availability: VtAvailability,
    actions: LinkActions,
    modifier: Modifier,
) {
    val loading = vtState is VtState.Loading
    OutlinedButton(
        onClick = {
            if (availability == VtAvailability.READY) actions.onScan(report) else actions.onConfigureVirusTotal()
        },
        enabled = !loading,
        modifier = modifier.height(48.dp),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        when {
            loading -> CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            availability == VtAvailability.READY -> Icon(Icons.Rounded.Cloud, null, Modifier.size(18.dp))
            else -> Icon(Icons.Rounded.Key, null, Modifier.size(18.dp))
        }
        Spacer(Modifier.width(Spacing.s))
        Text(
            when {
                loading -> "Sprawdzam…"
                availability == VtAvailability.READY -> "VirusTotal"
                else -> "Dodaj VirusTotal"
            },
            maxLines = 1,
        )
    }
}

@Composable
private fun FindingRow(finding: LinkFinding) {
    val s = ShieldTheme.status
    val (icon: ImageVector, color) = when (finding.severity) {
        Severity.CRITICAL, Severity.HIGH -> Icons.Rounded.Error to s.danger.content
        Severity.MEDIUM -> Icons.Rounded.Warning to s.suspicious.content
        Severity.LOW -> Icons.Rounded.Info to s.unknown.content
        Severity.INFO -> (if (finding.code == FindingCode.TRACKERS_REMOVED) Icons.Rounded.CleaningServices else Icons.Rounded.Info) to
            MaterialTheme.colorScheme.primary
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp).padding(top = 2.dp))
        Column {
            Text(LinkTexts.title(finding), style = MaterialTheme.typography.titleMedium)
            Text(
                LinkTexts.description(finding),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun VirusTotalResultView(result: VirusTotalResult, actions: LinkActions) {
    val s = ShieldTheme.status
    val (color, title, body) = when (result) {
        is VirusTotalResult.Found -> {
            val flagged = result.malicious + result.suspicious
            when {
                result.malicious > 0 -> Triple(s.danger, "VirusTotal: $flagged z ${result.total} silników ostrzega", "Złośliwe: ${result.malicious}, podejrzane: ${result.suspicious}.")
                result.suspicious > 0 -> Triple(s.suspicious, "VirusTotal: ${result.suspicious} z ${result.total} — podejrzane", "Żaden silnik nie uznał linku za złośliwy.")
                else -> Triple(s.safe, "VirusTotal: 0 z ${result.total} silników ostrzega", "Brak zgłoszeń. Nowe strony phishingowe mogą jeszcze nie być znane.")
            }
        }
        VirusTotalResult.NotFound -> Triple(s.unknown, "VirusTotal nie zna tego linku", "Brak wcześniejszych analiz. Nowy link to też sygnał — zachowaj ostrożność.")
        VirusTotalResult.InvalidKey -> Triple(s.suspicious, "Klucz VirusTotal odrzucony", "Sprawdź klucz w Ustawieniach → Serwisy zewnętrzne.")
        VirusTotalResult.RateLimited -> Triple(s.suspicious, "Limit zapytań VirusTotal", "Darmowy klucz pozwala na 4 zapytania na minutę. Spróbuj za chwilę.")
        is VirusTotalResult.Failure -> Triple(s.unknown, "Nie udało się sprawdzić", result.message)
    }
    Surface(color = color.container, contentColor = color.content, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            if (result is VirusTotalResult.Found) {
                TextButton(onClick = { actions.onOpen(result.reportUrl) }, contentPadding = ButtonDefaults.TextButtonContentPadding) {
                    Text("Pełny raport", color = color.content)
                }
            }
            if (result == VirusTotalResult.InvalidKey) {
                TextButton(onClick = actions.onConfigureVirusTotal) { Text("Ustawienia klucza", color = color.content) }
            }
        }
    }
}
