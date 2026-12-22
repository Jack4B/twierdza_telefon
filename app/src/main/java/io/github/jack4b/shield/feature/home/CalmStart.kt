package io.github.jack4b.shield.feature.home

import androidx.compose.foundation.BorderStroke
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.material.icons.rounded.Block
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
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
 * 7 dni w jednym kafelku i cztery małe skróty. Tryby awaryjne nie zajmują już głównego miejsca: Panika = SOS
 * w nagłówku, Audyt systemu — w Narzędziach i Ochronie. Makiety zaakceptowane 17.12.2026 (wariant A).
 */

/** Co robi główny przycisk karty stanu. */
internal enum class CalmPrimary { FIX, ENABLE, PAUSE, RESUME, BLOCKER_ON, STANDBY }

internal fun profileLabelRes(p: ProtectionProfile): Int = when (p) {
    ProtectionProfile.DAILY -> R.string.prof_daily
    ProtectionProfile.MAX_PRIVACY -> R.string.prof_max_privacy_short
    ProtectionProfile.TRAVEL -> R.string.prof_travel
}

/** Jeden moduł na górze Startu: ikona, nazwa i dzisiejsza liczba albo stan. */
private data class HeroModule(
    val icon: ImageVector,
    val label: Int,
    val value: String,
    val status: ModuleStatus,
    /** Bloker jest opcjonalny: wyłączony jest szary, a nie bursztynowy. */
    val optional: Boolean = false,
    val onClick: () -> Unit,
)

private class HeroProblem(val title: Int, val why: Int, val fix: Int)

/** Pierwszy niedziałający moduł, w tej samej kolejności, w jakiej naprawia go główny przycisk. */
private fun firstProblem(state: HomeUiState): HeroProblem? = when {
    state.linkShield != ModuleStatus.ACTIVE ->
        HeroProblem(R.string.calm_title_links, R.string.calm_why_links_off, R.string.calm_fix_links)
    state.callShield != ModuleStatus.ACTIVE -> HeroProblem(
        R.string.calm_title_calls,
        if (state.callRoleHeld) R.string.calm_why_calls_off else R.string.calm_why_calls_role,
        R.string.calm_fix_calls,
    )
    state.messageShield != ModuleStatus.ACTIVE -> HeroProblem(
        R.string.calm_title_messages,
        if (state.messageAccessGranted) R.string.calm_why_messages_off else R.string.calm_why_messages_access,
        R.string.calm_fix_messages,
    )
    state.scanner != ModuleStatus.ACTIVE ->
        HeroProblem(R.string.calm_title_scanner, R.string.calm_why_scanner, R.string.calm_fix_scanner)
    else -> null
}

@Composable
private fun dayLine(stats: HomeStats): String {
    val total = stats.today.total
    val trend = stats.trendPercent()
    return when {
        total == 0 -> stringResource(R.string.calm_day_none)
        trend != null && trend > 0 -> stringResource(R.string.calm_day_more, fmt(total), trend)
        trend != null && trend < 0 -> stringResource(R.string.calm_day_less, fmt(total), -trend)
        else -> stringResource(R.string.calm_day_count, fmt(total))
    }
}

/**
 * Góra Startu „Moduły” (4.0.2, makieta zaakceptowana 22.12.2026): bez karty i pierścienia. Tytuł mówi, co się
 * dzieje, pięć modułów pokazuje dzisiejsze liczby albo brak ochrony i prowadzi do swoich ekranów, pod nimi jeden
 * główny przycisk zależny od stanu i wybór profilu. Kolor napisu i ikon — z Ochrona → Wygląd.
 */
@Composable
internal fun CalmHero(
    state: HomeUiState,
    stats: HomeStats,
    heroColors: ResolvedHeroColors,
    onPrimary: (CalmPrimary) -> Unit,
    onOpenLinks: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenAdblock: () -> Unit,
    onSelectProfile: (ProtectionProfile) -> Unit,
    onEditProfiles: () -> Unit,
) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val active = state.activeCount
    val missing = state.missingModules
    val full = missing.isEmpty()
    val paused = state.adblockOn && state.adblockPaused
    val problem = firstProblem(state)
    val title = when {
        active == 0 -> stringResource(R.string.calm_title_off)
        missing.size == 1 && problem != null -> stringResource(problem.title)
        !full -> stringResource(R.string.calm_title_partial)
        paused -> stringResource(R.string.calm_title_paused)
        state.adblockOn -> stringResource(R.string.calm_title_full)
        else -> stringResource(R.string.calm_title_protected)
    }
    val titleColor = when {
        active == 0 -> s.danger.content
        !full || paused -> s.suspicious.content
        else -> heroColors.titleColor
    }
    val sub = when {
        active == 0 -> stringResource(R.string.calm_sub_off)
        missing.size == 1 && problem != null -> stringResource(problem.why)
        !full -> stringResource(R.string.cc_missing, missing.map { stringResource(it) }.joinToString(", "))
        paused -> stringResource(R.string.calm_sub_paused)
        else -> dayLine(stats)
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
        CalmPrimary.FIX -> stringResource(problem?.fix ?: R.string.calm_enable)
        CalmPrimary.ENABLE -> stringResource(R.string.calm_enable)
        CalmPrimary.PAUSE -> stringResource(R.string.qa_short_pause)
        CalmPrimary.RESUME -> stringResource(R.string.qa_short_resume)
        CalmPrimary.BLOCKER_ON -> stringResource(R.string.qa_short_blocker)
        CalmPrimary.STANDBY -> stringResource(R.string.vpn_standby_short)
    }
    val strong = primary == CalmPrimary.FIX || primary == CalmPrimary.ENABLE || primary == CalmPrimary.RESUME

    val off = stringResource(R.string.calm_v_off)
    val t = stats.today
    val value: (ModuleStatus, String) -> String = { st, on -> if (st == ModuleStatus.ACTIVE) on else off }
    val modules = listOf(
        HeroModule(Icons.Rounded.Link, R.string.calm_m_links, value(state.linkShield, compact(t.links)), state.linkShield, onClick = onOpenLinks),
        HeroModule(Icons.Rounded.Call, R.string.calm_m_calls, value(state.callShield, compact(t.calls)), state.callShield, onClick = onOpenCalls),
        HeroModule(Icons.Rounded.Sms, R.string.calm_m_messages, value(state.messageShield, compact(t.messages)), state.messageShield, onClick = onOpenMessages),
        HeroModule(
            Icons.Rounded.BugReport,
            R.string.calm_m_scanner,
            stringResource(if (state.scanner == ModuleStatus.ACTIVE) R.string.calm_v_ready else R.string.calm_v_get),
            state.scanner,
            onClick = onOpenScanner,
        ),
        HeroModule(
            Icons.Rounded.Block,
            R.string.calm_m_ads,
            when {
                paused -> stringResource(R.string.calm_v_paused)
                state.adblockOn -> compact(t.ads)
                state.adblockStandby -> stringResource(R.string.calm_v_waiting)
                else -> off
            },
            when {
                paused -> ModuleStatus.NEEDS_SETUP
                state.adblockOn -> ModuleStatus.ACTIVE
                else -> ModuleStatus.OFF
            },
            optional = !paused,
            onClick = onOpenAdblock,
        ),
    )

    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs, bottom = Spacing.s)) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp,
                ),
                color = titleColor,
                modifier = Modifier.semantics { heading() },
            )
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Pięć w rzędzie o szerokości według etykiety („Wiadomości” nie mieści się w 1/5 ekranu 360 dp); inaczej 3 + 2.
            val perRow = if (fits(maxWidth, 325.dp)) 5 else 3
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                modules.chunked(perRow).forEach { row ->
                    if (perRow == 5) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            row.forEach { m -> HeroModuleCell(m, heroColors.primary, Modifier.widthIn(min = 60.dp)) }
                        }
                    } else {
                        Row {
                            row.forEach { m -> HeroModuleCell(m, heroColors.primary, Modifier.weight(1f)) }
                            repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            CalmButton(
                text = primaryLabel,
                icon = when (primary) {
                    CalmPrimary.PAUSE -> Icons.Rounded.Pause
                    CalmPrimary.RESUME, CalmPrimary.BLOCKER_ON -> Icons.Rounded.PlayArrow
                    else -> null
                },
                filled = strong,
                color = if (strong) titleColor else scheme.onSurface,
                onClick = { onPrimary(primary) },
            )
            if (!state.isEasy) ProfileMenu(state.activeProfile, onSelectProfile, onEditProfiles)
        }
    }
}

@Composable
private fun HeroModuleCell(m: HeroModule, accent: Color, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val on = m.status == ModuleStatus.ACTIVE
    val warn = !on && !m.optional
    val color = when {
        on -> accent
        warn -> ShieldTheme.status.suspicious.content
        else -> ShieldTheme.muted
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = m.onClick)
            .padding(vertical = 6.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .background(if (on || warn) color.copy(alpha = 0.14f) else scheme.surfaceContainer, RoundedCornerShape(16.dp))
                .border(1.dp, if (on) Color.Transparent else if (warn) color else scheme.outlineVariant, RoundedCornerShape(16.dp)),
        ) {
            Icon(m.icon, null, tint = color, modifier = Modifier.size(23.dp))
        }
        Text(
            stringResource(m.label),
            style = MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.sp),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            m.value,
            style = TechType.number.copy(fontSize = 14.sp, lineHeight = 18.sp),
            color = if (on) scheme.onSurface else color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ProfileMenu(active: ProtectionProfile, onSelect: (ProtectionProfile) -> Unit, onEdit: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        CalmButton(
            text = stringResource(profileLabelRes(active)),
            description = stringResource(R.string.calm_profile, stringResource(profileLabelRes(active))),
            trailing = Icons.Rounded.KeyboardArrowDown,
            onClick = { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ProtectionProfile.entries.forEach { p ->
                DropdownMenuItem(
                    text = { Text(stringResource(profileLabelRes(p)), fontWeight = if (p == active) FontWeight.Bold else null) },
                    onClick = { open = false; onSelect(p) },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.calm_profile_edit)) },
                leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                onClick = { open = false; onEdit() },
            )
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
    description: String? = null,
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
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                modifier = if (description != null) Modifier.semantics { contentDescription = description } else Modifier,
            )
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

/** „Zatrzymane w 7 dni”: suma, średnia i wykres. Dzisiejsze liczby są wyżej, przy modułach. */
@Composable
internal fun WeekCard(
    stats: HomeStats,
    savedBytes: Long,
    heroColors: ResolvedHeroColors,
    onOpen: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val total = stats.days.sum()
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp)) {
            val wide = fits(maxWidth, 280.dp)
            val numbers: @Composable (Modifier) -> Unit = { m ->
                Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TechLabel(stringResource(R.string.calm_week))
                    Text(fmt(total), style = TechType.number.copy(fontSize = 28.sp, lineHeight = 34.sp), maxLines = 1, softWrap = false)
                    Text(
                        stringResource(R.string.calm_week_avg, fmt(stats.days.average().roundToInt())),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    if (savedBytes > 0L) {
                        Text(
                            stringResource(R.string.calm_saved_today, io.github.jack4b.shield.engine.dns.DataSaved.formatBytes(savedBytes)),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (wide) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    numbers(Modifier.weight(1f))
                    Sparkline(stats.days, heroColors.primary, heroColors.secondary, Modifier.width(128.dp).height(64.dp))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    numbers(Modifier)
                    Sparkline(stats.days, heroColors.primary, heroColors.secondary, Modifier.fillMaxWidth().height(52.dp))
                }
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
