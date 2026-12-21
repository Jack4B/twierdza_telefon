package io.github.jack4b.shield.feature.links

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import io.github.jack4b.shield.ui.components.QuickTile
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.components.TileGrid
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.TechType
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
import androidx.compose.material.icons.rounded.Campaign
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
    /** Otwórz we wbudowanym czystym podglądzie bez reklam i ramek (CleanWebActivity). */
    val onOpenClean: ((String) -> Unit)? = null,
    val onOpenWith: (String) -> Unit = {},
    val onShare: (String) -> Unit = {},
    val onCopy: (String) -> Unit = {},
    val onCheckOnline: (LinkReport) -> Unit = {},
    val onUnshorten: (LinkReport) -> Unit = {},
    val onConfigureServices: () -> Unit = {},
    /** Reguła domeny (Link Shield): domena, true = ufaj, false = blokuj. null = brak akcji (np. podgląd). */
    val onDomainRule: ((String, Boolean) -> Unit)? = null,
    /** „Zamknij — nie otwieraj” przy niebezpiecznym linku (ekran: wstecz, arkusz: zamknij). null = bez przycisku. */
    val onClose: (() -> Unit)? = null,
    /** Zgłoszenie strony do CERT Polska / NCSC — z pełnym adresem. null = bez pozycji w menu. */
    val onReport: ((String) -> Unit)? = null,
)

/**
 * Wynik sprawdzenia linku (0.33, wygląd techniczny): adres z hostem w kolorze werdyktu, kafelek werdyktu
 * z punktami i 10-segmentowym paskiem ryzyka, sygnały z etykietą ważności, zwijane szczegóły techniczne,
 * siatka akcji i — przy niebezpiecznym linku — „Zamknij — nie otwieraj” jako główny przycisk.
 */
@Composable
fun LinkReportCard(
    report: LinkReport,
    online: OnlineState?,
    unshorten: UnshortenState?,
    onlineServices: List<ExternalService>,
    actions: LinkActions,
    modifier: Modifier = Modifier,
    easyMode: Boolean = false,
) {
    val visual = report.verdict.visual()
    var confirmOpen by rememberSaveable(report.cleanedUrl) { mutableStateOf(false) }
    val dangerous = report.verdict == Verdict.DANGEROUS

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.tileGap)) {
        UrlBlock(url = report.originalUrl, host = report.url.rawHost, hostColor = visual.color.content)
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
        val ascii = report.url.asciiHost
        if (ascii != null && ascii != report.url.unicodeHost) {
            Text(
                stringResource(R.string.lr_real_domain, ascii),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        VerdictTile(report, visual.color)

        if (report.findings.isNotEmpty()) {
            TechLabel(stringResource(R.string.lr_signals, report.findings.size), Modifier.padding(start = Spacing.xs, top = Spacing.xs))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                report.findings.sortedByDescending { it.severity }.forEach { SignalRow(it) }
            }
        }

        if (report.isShortened) UnshortenRow(report, unshorten, actions)

        if (!easyMode) TechDetails(report)

        ActionGrid(report, online, onlineServices, actions, easyMode = easyMode, onOpenAnyway = { confirmOpen = true })

        val buttonShape = MaterialTheme.shapes.medium
        if (dangerous) {
            actions.onClose?.let { close ->
                Button(
                    onClick = close,
                    shape = buttonShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onSurface,
                        contentColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.primaryButtonHeight),
                ) { Text(stringResource(R.string.lr_close), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) }
            }
            if (report.findings.none { it.code == FindingCode.DANGEROUS_SCHEME }) {
                OutlinedButton(
                    onClick = { confirmOpen = true },
                    shape = buttonShape,
                    border = BorderStroke(1.dp, ShieldTheme.status.danger.container),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.lr_3), color = ShieldTheme.status.danger.content) }
            }
        } else {
            val trackersRemoved = report.removedParams.isNotEmpty()
            Button(
                onClick = { actions.onOpen(report.cleanedUrl) },
                shape = buttonShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.primaryButtonHeight),
            ) {
                Icon(if (trackersRemoved) Icons.Rounded.CleaningServices else Icons.AutoMirrored.Rounded.OpenInNew, null)
                Spacer(Modifier.width(Spacing.s))
                Text(if (trackersRemoved) stringResource(R.string.lr_1) else stringResource(R.string.lr_2))
            }
            val openClean = actions.onOpenClean
            val isWeb = report.cleanedUrl.startsWith("http://", true) || report.cleanedUrl.startsWith("https://", true)
            if (openClean != null && isWeb) {
                OutlinedButton(
                    onClick = { openClean(report.cleanedUrl) },
                    shape = buttonShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.VerifiedUser, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.s))
                    Text(stringResource(R.string.lr_open_clean))
                }
            }
        }

        AnimatedVisibility(online is OnlineState.Done) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                (online as? OnlineState.Done)?.verdicts?.forEach { OnlineVerdictView(it, actions) }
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

/** Werdykt: etykieta, słowo w kolorze statusu, punkty i pasek 10 segmentów (1 pkt = 1 segment). */
@Composable
private fun VerdictTile(report: LinkReport, color: StatusColor) {
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Surface(
        shape = MaterialTheme.shapes.large,
        color = surface,
        border = BorderStroke(1.dp, color.content.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .background(Brush.linearGradient(0f to color.container.copy(alpha = 0.7f), 0.7f to surface))
                .padding(horizontal = Spacing.l, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TechLabel(stringResource(R.string.lr_verdict), color = color.content, modifier = Modifier.weight(1f))
                TechLabel(stringResource(R.string.lr_risk))
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(
                    LinkTexts.headline(report.verdict),
                    style = MaterialTheme.typography.headlineSmall,
                    color = color.content,
                    modifier = Modifier.weight(1f),
                )
                val muted = ShieldTheme.muted
                Text(
                    buildAnnotatedString {
                        append(report.score.toString())
                        withStyle(SpanStyle(color = muted, fontSize = 14.sp)) { append("\u00A0" + stringResource(R.string.lr_points)) }
                    },
                    style = TechType.number.copy(fontSize = 28.sp, lineHeight = 32.sp),
                    color = color.content,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            RiskBar(report.score, safe = report.verdict == Verdict.SAFE)
            Text(LinkTexts.summary(report), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** 10 segmentów (1 pkt = 1 segment): 1–5 bursztynowe, 6–10 czerwone (próg werdyktu); przy bezpiecznym — zielone. */
@Composable
private fun RiskBar(score: Int, safe: Boolean) {
    val s = ShieldTheme.status
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val description = stringResource(R.string.lr_risk_desc, score.coerceAtMost(10))
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
    ) {
        for (i in 1..10) {
            val color = when {
                i > score -> track
                safe -> s.safe.content
                i < 6 -> s.suspicious.content
                else -> s.danger.content
            }
            Box(Modifier.weight(1f).height(6.dp).background(color, RoundedCornerShape(2.dp)))
        }
    }
}

/** Sygnał: etykieta ważności (KRYT / WYS / ŚR / NIS / INFO), tytuł i jedno zdanie wyjaśnienia. */
@Composable
private fun SignalRow(finding: LinkFinding) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val (tag, color) = when (finding.severity) {
        Severity.CRITICAL -> R.string.sev_critical to s.danger
        Severity.HIGH -> R.string.sev_high to s.danger
        Severity.MEDIUM -> R.string.sev_medium to s.suspicious
        Severity.LOW -> R.string.sev_low to s.unknown
        Severity.INFO -> R.string.sev_info to StatusColor(scheme.primary, scheme.primaryContainer, scheme.onPrimaryContainer)
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Surface(shape = MaterialTheme.shapes.extraSmall, color = color.container, contentColor = color.content) {
                Text(
                    stringResource(tag),
                    style = TechType.value.copy(fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 40.dp).padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(LinkTexts.title(finding), style = MaterialTheme.typography.titleSmall)
                Text(LinkTexts.description(finding), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/** Zwijane szczegóły techniczne: host, domena, adres ASCII, protokół, usunięte trackery, przekierowania. */
@Composable
private fun TechDetails(report: LinkReport) {
    var open by rememberSaveable(report.cleanedUrl) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.animateContentSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { open = !open }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp),
            ) {
                TechLabel(stringResource(R.string.lr_tech), Modifier.weight(1f))
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = ShieldTheme.muted)
            }
            if (open) {
                val rows = buildList {
                    add(stringResource(R.string.lr_k_host) to (report.url.unicodeHost ?: report.url.rawHost))
                    add(stringResource(R.string.lr_k_domain) to report.registrableDomain.ifBlank { "—" })
                    report.url.asciiHost?.takeIf { it != report.url.unicodeHost }?.let { add(stringResource(R.string.lr_k_ascii) to it) }
                    add(stringResource(R.string.lr_k_scheme) to report.url.scheme)
                    add(stringResource(R.string.lr_k_trackers) to report.removedParams.joinToString(", ").ifEmpty { "—" })
                    if (report.via.isNotEmpty()) add(stringResource(R.string.lr_k_via) to report.via.joinToString(" → "))
                }
                rows.forEach { (key, value) ->
                    HorizontalDivider(color = scheme.outlineVariant)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(key, style = MaterialTheme.typography.bodySmall, color = ShieldTheme.muted)
                        Text(
                            breakableHost(value),
                            style = MonoStyle.copy(fontSize = 13.sp),
                            color = if (key == stringResource(R.string.lr_k_scheme) && value == "http") ShieldTheme.status.suspicious.content else scheme.onSurface,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Siatka akcji: sprawdzanie online, reguła domeny (blokuj / ufaj; inaczej Udostępnij), kopiuj, więcej.
 * 4 w rzędzie, przy wąskim ekranie lub dużej czcionce 2.
 */
@Composable
private fun ActionGrid(
    report: LinkReport,
    online: OnlineState?,
    services: List<ExternalService>,
    actions: LinkActions,
    easyMode: Boolean = false,
    onOpenAnyway: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val host = report.url.hostKey
    val domain = if (io.github.jack4b.shield.engine.link.Domains.isIpAddress(host)) host else io.github.jack4b.shield.engine.link.Domains.registrableDomain(host)
    val userRule = report.findings.firstOrNull { it.code == FindingCode.ALLOWLISTED || it.code == FindingCode.BLOCKLISTED && it.detail == null }
    val ruleAction = actions.onDomainRule?.takeIf { domain.isNotBlank() && report.url.scheme in setOf("http", "https") }
    // Bezpieczny → „Ufaj domenie”, inaczej „Blokuj domenę”; gdy reguła już jest — Udostępnij.
    val trust = report.verdict == Verdict.SAFE
    val showRule = ruleAction != null && userRule?.code != (if (trust) FindingCode.ALLOWLISTED else FindingCode.BLOCKLISTED)
    val loading = online is OnlineState.Loading
    val tiles: List<@Composable (Modifier) -> Unit> = buildList {
        if (!easyMode) {
            add { m ->
                QuickTile(
                    if (services.isEmpty()) Icons.Rounded.AddLink else Icons.Rounded.Cloud,
                    when {
                        loading -> stringResource(R.string.widget_loading)
                        services.isEmpty() -> stringResource(R.string.lr_t_setup)
                        else -> stringResource(R.string.lr_t_online, services.size)
                    },
                    accent,
                    { if (!loading) { if (services.isEmpty()) actions.onConfigureServices() else actions.onCheckOnline(report) } },
                    m,
                )
            }
        }
        add { m ->
            if (showRule) {
                QuickTile(
                    if (trust) Icons.Rounded.VerifiedUser else Icons.Rounded.Block,
                    stringResource(if (trust) R.string.lr_t_trust else R.string.lr_t_block),
                    accent,
                    { ruleAction?.invoke(domain, trust) },
                    m,
                )
            } else {
                QuickTile(Icons.Rounded.Share, stringResource(R.string.lr_t_share), accent, { actions.onShare(report.cleanedUrl) }, m)
            }
        }
        add { m -> QuickTile(Icons.Rounded.ContentCopy, stringResource(R.string.action_copy), accent, { actions.onCopy(report.cleanedUrl) }, m) }
        add { m -> MoreTile(report, actions, onOpenAnyway, m) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = if (easyMode) {
            if (fits(maxWidth, 260.dp)) 3 else 2
        } else {
            if (fits(maxWidth, 330.dp)) 4 else 2
        }
        TileGrid(tiles, columns = cols)
    }
}

@Composable
private fun MoreTile(report: LinkReport, actions: LinkActions, onOpenAnyway: () -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        QuickTile(Icons.Rounded.MoreHoriz, stringResource(R.string.hist_9), MaterialTheme.colorScheme.primary, { open = true }, Modifier.fillMaxSize())
        MoreMenuItems(report, actions, onOpenAnyway, open) { open = false }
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
private fun MoreMenuItems(report: LinkReport, actions: LinkActions, onOpenAnyway: () -> Unit, expanded: Boolean, onDismiss: () -> Unit) {
    run {
        DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
            val dangerous = report.verdict == Verdict.DANGEROUS
            DropdownMenuItem(
                text = { Text(stringResource(R.string.lr_8)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                onClick = {
                    onDismiss()
                    if (dangerous) onOpenAnyway() else actions.onOpenWith(report.cleanedUrl)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.lr_9)) },
                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                onClick = {
                    onDismiss()
                    actions.onShare(report.cleanedUrl)
                },
            )
            actions.onReport?.let { onReport ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.srep_menu)) },
                    leadingIcon = { Icon(Icons.Rounded.Campaign, null) },
                    onClick = {
                        onDismiss()
                        onReport(report.originalUrl)
                    },
                )
            }
            if (report.originalUrl != report.cleanedUrl && !dangerous) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lr_10)) },
                    leadingIcon = { Icon(Icons.Rounded.Link, null) },
                    onClick = {
                        onDismiss()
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
                            onDismiss()
                            onRule(domain, true)
                        },
                    )
                }
                if (userRule?.code != FindingCode.BLOCKLISTED) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.ld_block_domain, domain)) },
                        leadingIcon = { Icon(Icons.Rounded.Block, null) },
                        onClick = {
                            onDismiss()
                            onRule(domain, false)
                        },
                    )
                }
            }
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
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, color.content.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(verdict.title, style = MaterialTheme.typography.titleSmall, color = color.content)
            verdict.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
