package io.github.jack4b.shield.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneDisabled
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.engine.backup.ProtectionProfile
import io.github.jack4b.shield.feature.calls.CallTexts
import io.github.jack4b.shield.feature.links.LinkTexts
import io.github.jack4b.shield.feature.messages.MessageTexts
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.components.res
import io.github.jack4b.shield.feature.history.timeLabel
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.TechType

/*
 * Start „Spokojny” (3.9): jedno zdanie o stanie, jedno pole „Sprawdź”, tylko to, co wymaga uwagi (z akcjami),
 * „Dziś” w jednym kafelku i cztery małe skróty. Tryby awaryjne nie zajmują już głównego miejsca: Panika = SOS
 * w nagłówku, Audyt systemu — w Narzędziach i Ochronie. Makiety zaakceptowane 17.12.2026 (wariant A).
 */

/** Co robi główny przycisk karty stanu. */
internal enum class CalmPrimary { FIX, ENABLE, PAUSE, RESUME, BLOCKER_ON, STANDBY }

internal fun profileLabelRes(p: ProtectionProfile): Int = when (p) {
    ProtectionProfile.DAILY -> R.string.prof_daily
    ProtectionProfile.MAX_PRIVACY -> R.string.prof_max_privacy_short
    ProtectionProfile.TRAVEL -> R.string.prof_travel
}

/** Krótka linia stanu w nagłówku: „● chroniony · 4/4”. */
@Composable
internal fun calmStatusLine(state: HomeUiState): Pair<String, Color> {
    val s = ShieldTheme.status
    val total = state.availableCount
    val active = state.activeCount
    return when {
        active == 0 -> stringResource(R.string.calm_line_off) to s.danger.content
        active < total -> stringResource(R.string.calm_line_partial, active, total) to s.suspicious.content
        state.adblockOn && state.adblockPaused -> stringResource(R.string.calm_line_paused, active, total) to s.suspicious.content
        else -> stringResource(R.string.calm_line_on, active, total) to s.safe.content
    }
}

/**
 * Karta stanu: tytuł, jedno zdanie, pierścień N/M, główny przycisk zależny od stanu (Napraw / Włącz / Wstrzymaj /
 * Wznów) i wybór profilu w menu. Kolory tytułu i pierścienia przy pełnej ochronie — z Ochrona → Wygląd.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CalmStatusCard(
    state: HomeUiState,
    heroColors: ResolvedHeroColors,
    onPrimary: (CalmPrimary) -> Unit,
    onOpenDetails: () -> Unit,
    onSelectProfile: (ProtectionProfile) -> Unit,
    onEditProfiles: () -> Unit,
) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val total = state.availableCount
    val active = state.activeCount
    val full = active == total && total > 0
    val paused = state.adblockOn && state.adblockPaused
    val accent = when {
        active == 0 -> s.danger.content
        !full -> s.suspicious.content
        else -> heroColors.ringStart
    }
    val missing = state.missingModules.map { stringResource(it) }
    val title = stringResource(
        when {
            active == 0 -> R.string.calm_title_off
            !full -> R.string.calm_title_partial
            paused -> R.string.calm_title_paused
            else -> R.string.calm_title_full
        },
    )
    val sub = when {
        active == 0 -> stringResource(R.string.calm_sub_off)
        !full -> stringResource(R.string.cc_missing, missing.joinToString(", "))
        paused -> stringResource(R.string.calm_sub_paused)
        state.adblockOn -> stringResource(R.string.calm_sub_full_vpn)
        else -> stringResource(R.string.calm_sub_full)
    }
    val primary = when {
        active == 0 -> CalmPrimary.ENABLE
        !full -> CalmPrimary.FIX
        paused -> CalmPrimary.RESUME
        state.adblockOn && !state.adblockLocked -> CalmPrimary.PAUSE
        state.adblockStandby -> CalmPrimary.STANDBY
        else -> CalmPrimary.BLOCKER_ON
    }
    val primaryLabel = when (primary) {
        CalmPrimary.FIX -> stringResource(R.string.calm_fix, missing.firstOrNull().orEmpty())
        CalmPrimary.ENABLE -> stringResource(R.string.calm_enable)
        CalmPrimary.PAUSE -> stringResource(R.string.qa_short_pause)
        CalmPrimary.RESUME -> stringResource(R.string.qa_short_resume)
        CalmPrimary.BLOCKER_ON -> stringResource(R.string.qa_short_blocker)
        CalmPrimary.STANDBY -> stringResource(R.string.vpn_standby_short)
    }
    val strong = primary == CalmPrimary.FIX || primary == CalmPrimary.ENABLE || primary == CalmPrimary.RESUME

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = if (full && !paused) 0.32f else 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.10f), Color.Transparent)))
                .padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenDetails),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
                        color = if (full && !paused) heroColors.titleColor else scheme.onSurface,
                    )
                    Text(sub, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                LivePulseRing(
                    active = active,
                    total = total,
                    accent = accent,
                    secondaryAccent = if (full) heroColors.ringEnd else accent,
                    // Spokojny Start: pierścień bez animacji.
                    animate = false,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CalmButton(
                    text = primaryLabel,
                    icon = when (primary) {
                        CalmPrimary.PAUSE -> Icons.Rounded.Pause
                        CalmPrimary.RESUME, CalmPrimary.BLOCKER_ON -> Icons.Rounded.PlayArrow
                        else -> null
                    },
                    filled = strong,
                    color = if (strong) accent else scheme.onSurface,
                    onClick = { onPrimary(primary) },
                )
                if (!state.isEasy) {
                    var open by remember { mutableStateOf(false) }
                    Box {
                        CalmButton(
                            text = stringResource(R.string.calm_profile, stringResource(profileLabelRes(state.activeProfile))),
                            trailing = Icons.Rounded.KeyboardArrowDown,
                            onClick = { open = true },
                        )
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            ProtectionProfile.entries.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(profileLabelRes(p)), fontWeight = if (p == state.activeProfile) FontWeight.Bold else null) },
                                    onClick = { open = false; onSelectProfile(p) },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.calm_profile_edit)) },
                                leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                                onClick = { open = false; onEditProfiles() },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Przycisk 40 dp: obrysowany albo wypełniony kolorem stanu. */
@Composable
internal fun CalmButton(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    trailing: ImageVector? = null,
    filled: Boolean = false,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (filled) color else Color.Transparent,
        contentColor = if (filled) scheme.surface else color,
        border = if (filled) null else BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.heightIn(min = 40.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            icon?.let { Icon(it, null, Modifier.size(17.dp)) }
            Text(text, style = MaterialTheme.typography.labelLarge)
            trailing?.let { Icon(it, null, Modifier.size(17.dp)) }
        }
    }
}

/**
 * „Wymaga uwagi”: zatrzymane w ostatniej dobie, każde z akcją od razu (Odblokuj / To nie oszustwo / Sprawdź).
 * Pusto → jedno zdanie, że jest spokojnie.
 */
@Composable
internal fun AttentionSection(
    items: List<RecentItem>,
    onOpenHistory: () -> Unit,
    onUnblock: (String) -> Unit,
    onNotScam: (String) -> Unit,
    onCheckLink: (String) -> Unit,
) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs)) {
        TechLabel(
            if (items.isEmpty()) stringResource(R.string.calm_attention_none) else stringResource(R.string.calm_attention, items.size),
            modifier = Modifier.weight(1f).padding(start = 4.dp),
            color = if (items.isEmpty()) ShieldTheme.muted else s.suspicious.content,
        )
        TextButton(onClick = onOpenHistory) { Text(stringResource(R.string.calm_events)) }
    }
    if (items.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = scheme.surfaceContainer,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(R.string.calm_quiet),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        return
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            items.forEachIndexed { i, item ->
                if (i > 0) androidx.compose.material3.HorizontalDivider(color = scheme.outlineVariant)
                val res = res()
                when (item) {
                    is RecentItem.Call -> AttentionRow(
                        icon = Icons.Rounded.Call, color = s.danger.content,
                        title = CallTexts.number(res, item.call.number),
                        subtitle = "${CallTexts.reason(res, item.call)} · ${timeLabel(item.timestamp)}",
                        mono = true,
                        onClick = onOpenHistory,
                    ) {
                        item.call.number?.let { n -> CalmButton(stringResource(R.string.calm_unblock), onClick = { onUnblock(n) }) }
                        CalmButton(stringResource(R.string.calm_details), onClick = onOpenHistory)
                    }
                    is RecentItem.Message -> AttentionRow(
                        icon = Icons.Rounded.Sms, color = s.suspicious.content,
                        title = item.message.sender ?: item.message.appLabel ?: stringResource(R.string.hist_13),
                        subtitle = (item.message.signals.firstOrNull()?.let { MessageTexts.title(res, it) } ?: MessageTexts.headline(res, item.message.verdict)) +
                            " · " + timeLabel(item.timestamp),
                        onClick = onOpenHistory,
                    ) {
                        item.message.sender?.let { snd -> CalmButton(stringResource(R.string.calm_not_scam), onClick = { onNotScam(snd) }) }
                        CalmButton(stringResource(R.string.calm_details), onClick = onOpenHistory)
                    }
                    is RecentItem.Link -> AttentionRow(
                        icon = Icons.Rounded.Link, color = s.danger.content,
                        title = breakableHost(item.link.host),
                        subtitle = (item.link.primaryCode?.let { LinkTexts.title(io.github.jack4b.shield.engine.link.LinkFinding(it, io.github.jack4b.shield.engine.link.Severity.INFO, item.link.primaryDetail)) }
                            ?: LinkTexts.headline(item.link.verdict)) + " · " + timeLabel(item.timestamp),
                        mono = true,
                        onClick = onOpenHistory,
                    ) {
                        CalmButton(stringResource(R.string.calm_check_link), onClick = { onCheckLink(item.link.url) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttentionRow(
    icon: ImageVector,
    color: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    mono: Boolean = false,
    actions: @Composable () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(14.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = color, modifier = Modifier.size(19.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = if (mono) MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum") else MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.padding(top = 8.dp),
            ) { actions() }
        }
    }
}

/** „Dziś zatrzymane”: jedna liczba (to samo źródło co komórki), trend, wykres 7 dni i 4 komórki prowadzące dalej. */
@Composable
internal fun TodayCard(
    stats: HomeStats,
    savedBytes: Long,
    heroColors: ResolvedHeroColors,
    onOpen: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenNetwork: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val t = stats.today
    val trend = stats.trendPercent()
    val trendText = when {
        trend == null && t.total == 0 -> stringResource(R.string.start_trend_quiet)
        trend == null -> stringResource(R.string.start_trend_new)
        trend > 0 -> stringResource(R.string.start_trend_up, trend)
        trend < 0 -> stringResource(R.string.start_trend_down, -trend)
        else -> stringResource(R.string.start_trend_same)
    }
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = fits(maxWidth, 300.dp)
                val numbers: @Composable (Modifier) -> Unit = { m ->
                    Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TechLabel(stringResource(R.string.calm_today))
                        Text(fmt(t.total), style = TechType.number.copy(fontSize = 36.sp, lineHeight = 42.sp), maxLines = 1, softWrap = false)
                        Text(trendText, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
                if (wide) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        numbers(Modifier.weight(1f))
                        Sparkline(stats.days, heroColors.primary, heroColors.secondary, Modifier.width(128.dp).height(56.dp))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        numbers(Modifier)
                        Sparkline(stats.days, heroColors.primary, heroColors.secondary, Modifier.fillMaxWidth().height(52.dp))
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cells = listOf(
                    Triple(t.calls, R.string.calm_cell_calls, onOpenCalls),
                    Triple(t.messages, R.string.calm_cell_messages, onOpenHistory),
                    Triple(t.links, R.string.calm_cell_links, onOpenHistory),
                    Triple(t.ads, R.string.calm_cell_ads, onOpenNetwork),
                )
                // 4 w rzędzie tylko na szerokim ekranie — na telefonie etykiety („wiadomości”) by się ucinały (wykrył TextAudit).
                val perRow = if (fits(maxWidth, 420.dp)) 4 else 2
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    cells.chunked(perRow).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { (n, label, open) ->
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(scheme.surfaceContainerLow)
                                        .clickable(role = Role.Button, onClick = open).padding(horizontal = 10.dp, vertical = 10.dp),
                                ) {
                                    Text(compact(n), style = TechType.number.copy(fontSize = 18.sp, lineHeight = 24.sp), maxLines = 1, softWrap = false)
                                    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
            if (savedBytes > 0L) {
                Text(
                    stringResource(R.string.start_saved_today, io.github.jack4b.shield.engine.dns.DataSaved.formatBytes(savedBytes)),
                    style = TechType.value,
                    color = ShieldTheme.muted,
                )
            }
        }
    }
}

/** „Coś nie działa?” na całą szerokość i cztery małe skróty: tryb bankowy, zablokuj numer, skanuj aplikacje, narzędzia (Łatwy: dwa pierwsze). */
@Composable
internal fun CalmQuickRow(
    state: HomeUiState,
    onBankingMode: () -> Unit,
    onBlockNumber: () -> Unit,
    onScanApps: () -> Unit,
    onOpenTools: () -> Unit,
    onTroubleshoot: () -> Unit,
) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val bankLabel = if (state.isBankingMode) {
        stringResource(R.string.calm_q_bank_active, java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(state.bankingModeUntil)))
    } else {
        stringResource(R.string.calm_q_bank)
    }
    val items = buildList {
        add(Triple(Icons.Rounded.AccountBalance, bankLabel, (if (state.isBankingMode) s.suspicious.content else s.safe.content) to onBankingMode))
        add(Triple(Icons.Rounded.PhoneDisabled, stringResource(R.string.calm_q_block), scheme.primary to onBlockNumber))
        if (!state.isEasy) {
            add(Triple(Icons.Rounded.BugReport, stringResource(R.string.calm_q_scan), scheme.primary to onScanApps))
            add(Triple(Icons.Rounded.Security, stringResource(R.string.tools_chip_label), scheme.tertiary to onOpenTools))
        }
    }
    TechLabel(stringResource(R.string.calm_quick), modifier = Modifier.padding(start = 4.dp, top = Spacing.xs))
    io.github.jack4b.shield.feature.troubleshoot.TroubleshootRow(onClick = onTroubleshoot)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val perRow = if (items.size <= 2 || fits(maxWidth, 340.dp)) items.size else 2
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            items.chunked(perRow).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.height(IntrinsicSize.Max)) {
                    row.forEach { (icon, label, pair) ->
                        val (tint, action) = pair
                        Surface(
                            onClick = action,
                            shape = RoundedCornerShape(16.dp),
                            color = scheme.surfaceContainer,
                            border = BorderStroke(1.dp, scheme.outlineVariant),
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                            ) {
                                Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                                Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
    }
}
