package io.github.jack4b.shield.feature.links

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.OnlineVerdict
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.LinkFinding
import io.github.jack4b.shield.engine.link.LinkReport
import io.github.jack4b.shield.engine.link.Severity
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.ui.components.UrlBlock
import io.github.jack4b.shield.ui.components.visual
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.StatusColor

/** Akcje karty wyniku — te same w aplikacji i w arkuszu "Otwórz za pomocą". */
data class LinkActions(
    val onOpen: (String) -> Unit = {},
    val onOpenWith: (String) -> Unit = {},
    val onShare: (String) -> Unit = {},
    val onCopy: (String) -> Unit = {},
    val onCheckOnline: (LinkReport) -> Unit = {},
    val onUnshorten: (LinkReport) -> Unit = {},
    val onConfigureServices: () -> Unit = {},
    /** Reguła domeny (Link Shield): domena, true = ufaj, false = blokuj. null = brak akcji (np. podgląd). */
    val onDomainRule: ((String, Boolean) -> Unit)? = null,
)

@Composable
fun LinkReportCard(
    report: LinkReport,
    online: OnlineState?,
    unshorten: UnshortenState?,
    onlineServices: List<ExternalService>,
    actions: LinkActions,
    modifier: Modifier = Modifier,
) {
    val visual = report.verdict.visual()
    var confirmOpen by rememberSaveable(report.cleanedUrl) { mutableStateOf(false) }
    val dangerous = report.verdict == Verdict.DANGEROUS

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        // Werdykt: kolor + ikona + słowo + jedno zdanie "dlaczego".
        Surface(color = visual.color.container, contentColor = visual.color.onContainer, modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.l),
                modifier = Modifier.padding(Spacing.xl),
            ) {
                Icon(visual.icon, contentDescription = null, modifier = Modifier.size(44.dp))
                Column(Modifier.weight(1f)) {
                    Text(LinkTexts.headline(report.verdict), style = MaterialTheme.typography.headlineSmall)
                    Text(LinkTexts.summary(report), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            if (report.via.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Icon(Icons.Rounded.AltRoute, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.lr_via, report.via.joinToString(" → ")),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            UrlBlock(url = report.originalUrl, host = report.url.rawHost)
            val ascii = report.url.asciiHost
            if (ascii != null && ascii != report.url.unicodeHost) {
                Text(
                    stringResource(R.string.lr_real_domain, ascii),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (report.findings.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    report.findings.forEach { FindingRow(it) }
                }
            }

            if (report.isShortened) UnshortenRow(report, unshorten, actions)

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Akcje — najważniejsza na górze, duża.
            val trackersRemoved = report.removedParams.isNotEmpty()
            if (!dangerous) {
                Button(
                    onClick = { actions.onOpen(report.cleanedUrl) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.primaryButtonHeight),
                ) {
                    Icon(if (trackersRemoved) Icons.Rounded.CleaningServices else Icons.AutoMirrored.Rounded.OpenInNew, null)
                    Spacer(Modifier.width(Spacing.s))
                    Text(if (trackersRemoved) stringResource(R.string.lr_1) else stringResource(R.string.lr_2))
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                OnlineButton(report, online, onlineServices, actions, Modifier.weight(1f))
                OutlinedButton(onClick = { actions.onCopy(report.cleanedUrl) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.ContentCopy, stringResource(R.string.action_copy), Modifier.size(18.dp))
                }
                MoreMenu(report, actions, onOpenAnyway = { confirmOpen = true })
            }
            if (dangerous && report.findings.none { it.code == FindingCode.DANGEROUS_SCHEME }) {
                TextButton(onClick = { confirmOpen = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.lr_3), color = MaterialTheme.colorScheme.error)
                }
            }

            AnimatedVisibility(online is OnlineState.Done) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    (online as? OnlineState.Done)?.verdicts?.forEach { OnlineVerdictView(it, actions) }
                }
            }
        }
    }

    if (confirmOpen) {
        AlertDialog(
            onDismissRequest = { confirmOpen = false },
            icon = { Icon(Icons.Rounded.Warning, null) },
            title = { Text(stringResource(R.string.lr_4)) },
            text = { Text(stringResource(R.string.lr_5)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmOpen = false
                    actions.onOpen(report.cleanedUrl)
                }) { Text(stringResource(R.string.action_open), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmOpen = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun UnshortenRow(report: LinkReport, state: UnshortenState?, actions: LinkActions) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            FilledTonalButton(
                onClick = { actions.onUnshorten(report) },
                enabled = state != UnshortenState.Loading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state == UnshortenState.Loading) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(18.dp))
                }
                Spacer(Modifier.width(Spacing.s))
                Text(stringResource(R.string.lr_6))
            }
            Text(
                (state as? UnshortenState.Failed)?.let { stringResource(R.string.lr_unshorten_failed, it.message) }
                    ?: stringResource(R.string.lr_unshorten_hint, report.registrableDomain),
                style = MaterialTheme.typography.labelMedium,
                color = if (state is UnshortenState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OnlineButton(
    report: LinkReport,
    state: OnlineState?,
    services: List<ExternalService>,
    actions: LinkActions,
    modifier: Modifier,
) {
    val loading = state is OnlineState.Loading
    OutlinedButton(
        onClick = { if (services.isEmpty()) actions.onConfigureServices() else actions.onCheckOnline(report) },
        enabled = !loading,
        modifier = modifier.heightIn(min = 48.dp),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        when {
            loading -> CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            services.isEmpty() -> Icon(Icons.Rounded.AddLink, null, Modifier.size(18.dp))
            else -> Icon(Icons.Rounded.Cloud, null, Modifier.size(18.dp))
        }
        Spacer(Modifier.width(Spacing.s))
        Text(
            when {
                loading -> stringResource(R.string.widget_loading)
                services.isEmpty() -> stringResource(R.string.lr_7)
                services.size == 1 -> stringResource(R.string.lr_check_in, services.first().displayName)
                else -> stringResource(R.string.lr_check_online_n, services.size)
            },
            // Dwie linie zamiast wielokropka — „Sprawdź online (2)” musi być czytelne na wąskim ekranie.
            maxLines = 2,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MoreMenu(report: LinkReport, actions: LinkActions, onOpenAnyway: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.hist_9)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val dangerous = report.verdict == Verdict.DANGEROUS
            DropdownMenuItem(
                text = { Text(stringResource(R.string.lr_8)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                onClick = {
                    open = false
                    if (dangerous) onOpenAnyway() else actions.onOpenWith(report.cleanedUrl)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.lr_9)) },
                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                onClick = {
                    open = false
                    actions.onShare(report.cleanedUrl)
                },
            )
            if (report.originalUrl != report.cleanedUrl && !dangerous) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lr_10)) },
                    leadingIcon = { Icon(Icons.Rounded.Link, null) },
                    onClick = {
                        open = false
                        actions.onOpen(report.originalUrl)
                    },
                )
            }
            val host = report.url.hostKey
            val domain = if (io.github.jack4b.shield.engine.link.Domains.isIpAddress(host)) host else io.github.jack4b.shield.engine.link.Domains.registrableDomain(host)
            actions.onDomainRule?.takeIf { domain.isNotBlank() && report.url.scheme in setOf("http", "https") }?.let { onRule ->
                val userRule = report.findings.firstOrNull { it.code == FindingCode.ALLOWLISTED || it.code == FindingCode.BLOCKLISTED }
                if (userRule?.code != FindingCode.ALLOWLISTED) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.ld_trust_domain, domain)) },
                        leadingIcon = { Icon(Icons.Rounded.VerifiedUser, null) },
                        onClick = {
                            open = false
                            onRule(domain, true)
                        },
                    )
                }
                if (userRule?.code != FindingCode.BLOCKLISTED) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.ld_block_domain, domain)) },
                        leadingIcon = { Icon(Icons.Rounded.Block, null) },
                        onClick = {
                            open = false
                            onRule(domain, false)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FindingRow(finding: LinkFinding) {
    val s = ShieldTheme.status
    val (icon: ImageVector, color) = when (finding.severity) {
        Severity.CRITICAL, Severity.HIGH -> Icons.Rounded.Error to s.danger.content
        Severity.MEDIUM -> Icons.Rounded.Warning to s.suspicious.content
        Severity.LOW -> Icons.Rounded.Info to s.unknown.content
        Severity.INFO -> when (finding.code) {
            FindingCode.TRACKERS_REMOVED -> Icons.Rounded.CleaningServices
            FindingCode.REDIRECT_UNWRAPPED -> Icons.Rounded.AltRoute
            else -> Icons.Rounded.Info
        } to MaterialTheme.colorScheme.primary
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
private fun OnlineVerdictView(verdict: OnlineVerdict, actions: LinkActions) {
    val s = ShieldTheme.status
    val color: StatusColor = when (verdict.level) {
        OnlineVerdict.Level.MALICIOUS -> s.danger
        OnlineVerdict.Level.SUSPICIOUS -> s.suspicious
        OnlineVerdict.Level.CLEAN -> s.safe
        OnlineVerdict.Level.UNKNOWN, OnlineVerdict.Level.ERROR -> s.unknown
    }
    Surface(color = color.container, contentColor = color.onContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(verdict.title, style = MaterialTheme.typography.titleMedium)
            verdict.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            when {
                verdict.reportUrl != null -> TextButton(
                    onClick = { actions.onOpen(verdict.reportUrl) },
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) { Text(stringResource(R.string.lr_11), color = color.content) }
                verdict.level == OnlineVerdict.Level.ERROR -> TextButton(onClick = actions.onConfigureServices) {
                    Text(stringResource(R.string.lr_12), color = color.content)
                }
            }
        }
    }
}
