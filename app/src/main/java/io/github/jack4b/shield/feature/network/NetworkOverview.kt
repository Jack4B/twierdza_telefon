package io.github.jack4b.shield.feature.network

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AppWeek
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.data.adblock.DayStats
import io.github.jack4b.shield.data.adblock.NetworkInsights
import io.github.jack4b.shield.data.apps.AppIcon
import io.github.jack4b.shield.engine.dns.DataSaved
import io.github.jack4b.shield.feature.adblock.AdblockSubpage
import io.github.jack4b.shield.feature.adblock.AdblockUiState
import io.github.jack4b.shield.feature.adblock.AdblockViewModel
import io.github.jack4b.shield.feature.adblock.AppMode
import io.github.jack4b.shield.feature.adblock.HourChart
import io.github.jack4b.shield.feature.adblock.Legend
import io.github.jack4b.shield.feature.adblock.WeekCard
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.components.TileAccents
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.TechType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Dziś względem średniej z poprzednich dni z ruchem; null, gdy nie ma z czym porównać. */
internal fun trendVsAverage(todayBlocked: Int, week: List<DayReport>): Int? {
    val previous = week.dropLast(1).filter { it.total > 0 }
    if (previous.isEmpty()) return null
    val avg = previous.map { it.blocked }.average()
    return if (avg <= 0.0) null else ((todayBlocked - avg) / avg * 100).roundToInt()
}

/** Dzień w jednym kafelku: duża liczba, udział i porównanie, wykres godzin i szacowany transfer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NetworkDayCard(today: DayStats, week: List<DayReport>) {
    val scheme = MaterialTheme.colorScheme
    val blocked = today.blockedSum
    val total = today.totalSum
    val percent = if (total == 0) 0 else blocked * 100 / total
    val trend = trendVsAverage(blocked, week)
    val saved = remember(week, blocked) { DataSaved.estimateBytesForDomains(week.lastOrNull()?.domains.orEmpty(), blocked.toLong()) }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = fits(maxWidth, 290.dp)
                val number: @Composable (Modifier) -> Unit = { m ->
                    Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TechLabel(stringResource(R.string.nov_today))
                        Text(NetworkInsights.fmt(blocked), style = TechType.number.copy(fontSize = 36.sp, lineHeight = 42.sp), maxLines = 1, softWrap = false)
                    }
                }
                val facts: @Composable (TextAlign, Alignment.Horizontal) -> Unit = { align, horizontal ->
                    Column(horizontalAlignment = horizontal, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.nov_share, percent, NetworkInsights.fmt(total)), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = align)
                        trend?.let {
                            // Więcej blokad to nie „lepiej” ani „gorzej” — kolor neutralny, bez zieleni i czerwieni.
                            Text(
                                when {
                                    it > 0 -> stringResource(R.string.nov_up, it)
                                    it < 0 -> stringResource(R.string.nov_down, -it)
                                    else -> stringResource(R.string.nov_same)
                                },
                                style = MaterialTheme.typography.labelMedium, color = scheme.primary, textAlign = align,
                            )
                        }
                    }
                }
                if (wide) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        number(Modifier.weight(1f))
                        facts(TextAlign.End, Alignment.End)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        number(Modifier)
                        facts(TextAlign.Start, Alignment.Start)
                    }
                }
            }
            HourChart(today)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Legend(scheme.primary, stringResource(R.string.nov_blocked), scheme.tertiary)
                Legend(scheme.outlineVariant, stringResource(R.string.nov_all))
                if (saved > 0) {
                    Text(stringResource(R.string.start_saved_today, DataSaved.formatBytes(saved)), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Nagłówek sekcji z przejściem do pełnej listy. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SectionLink(title: String, link: String, onClick: () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        SectionHeader(title)
        TextButton(onClick = onClick) { Text(link) }
    }
}

/** Które aplikacje pytały dziś o daną domenę. */
internal fun appsForDomain(day: DayReport?, domain: String): List<String> =
    day?.apps?.values.orEmpty()
        .filter { domain in it.domains }
        .sortedByDescending { it.domains[domain] ?: 0 }
        .map { it.label }
        .distinct()

@Composable
internal fun TopDomainsCard(domains: List<Pair<String, Int>>, day: DayReport?, isAllowed: (String) -> Boolean, onOpen: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val safe = ShieldTheme.status.safe.content
    val max = domains.firstOrNull()?.second?.coerceAtLeast(1) ?: 1
    GroupCard {
        domains.forEach { (domain, count) ->
            val allowed = isAllowed(domain)
            val apps = remember(day, domain) { appsForDomain(day, domain) }
            val sub = when {
                allowed -> stringResource(R.string.hist_24)
                apps.isEmpty() -> stringResource(R.string.nov_system_wide)
                else -> apps.take(2).joinToString() + if (apps.size > 2) stringResource(R.string.and_n_more, apps.size - 2) else ""
            }
            GroupItem(
                Modifier.clickable(onClickLabel = stringResource(R.string.di_open, domain)) { onOpen(domain) }
                    .padding(horizontal = Spacing.l, vertical = Spacing.m),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        Text(breakableHost(domain), style = TechType.value, modifier = Modifier.weight(1f))
                        Text(NetworkInsights.fmt(count), style = TechType.value)
                    }
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = if (allowed) safe else scheme.onSurfaceVariant)
                    Bar(count / max.toFloat(), if (allowed) safe else scheme.primary)
                }
            }
        }
    }
}

@Composable
internal fun TopAppsCard(apps: List<AppWeek>, mode: (String) -> AppMode, onOpen: (String) -> Unit) {
    GroupCard {
        apps.forEach { a ->
            val m = mode(a.packageName)
            ListRow(
                title = a.label,
                subtitle = pluralStringResource(R.plurals.nov_app_blocked, a.today, NetworkInsights.fmt(a.today)) + " · " +
                    pluralStringResource(R.plurals.nov_app_servers, a.servers, NetworkInsights.fmt(a.servers)) +
                    if (m != AppMode.FILTERED) " · " + stringResource(m.label).lowercase() else "",
                leading = { AppIcon(a.packageName, 36.dp) },
                modifier = Modifier.clickable { onOpen(a.packageName) },
            )
        }
    }
}

/** Dwa wyjścia na końcu Przeglądu: naprawa i raport. */
@Composable
internal fun OverviewLinks(onTroubleshoot: () -> Unit, onReport: () -> Unit) {
    val warn = ShieldTheme.status.suspicious
    val accent = TileAccents.tertiary
    GroupCard {
        ListRow(
            title = stringResource(R.string.trouble_title),
            subtitle = stringResource(R.string.tr_row_sub),
            leading = { IconBubble(Icons.Rounded.Build, container = warn.container, content = warn.content, size = 40) },
            modifier = Modifier.clickable(onClick = onTroubleshoot),
        )
        ListRow(
            title = stringResource(R.string.nrep_title),
            subtitle = stringResource(R.string.nrep_sub),
            leading = { IconBubble(Icons.Rounded.BarChart, container = accent.container, content = accent.content, size = 40) },
            modifier = Modifier.clickable(onClick = onReport),
        )
    }
}

data class ReportActions(
    val onOpenApp: (String) -> Unit = {},
    val onShare: (String) -> Unit = {},
    val onStats: (Boolean) -> Unit = {},
    val onClear: () -> Unit = {},
)

/** Raport prywatności: wszystko, co opisuje dłuższy okres niż dziś — wcześniej rozrzucone po Przeglądzie. */
@Composable
fun PrivacyReportScreen(onBack: () -> Unit, onOpenApp: (String) -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val catalog by c.appCatalog.apps.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    val month = rememberLiveDays(c, reload, 30)
    val installed = remember(catalog) { catalog?.mapTo(HashSet()) { it.packageName } }
    PrivacyReportContent(
        state = state,
        month = month,
        installed = installed,
        actions = ReportActions(
            onOpenApp = onOpenApp,
            onShare = { shareText(context, it) },
            onStats = { v -> scope.launch { c.adblockRepository.setStatsEnabled(v) } },
            onClear = {
                scope.launch {
                    withContext(Dispatchers.IO) { c.adblockStats.clear() }
                    c.adblockRuntime.appStats.clear()
                    c.adblockRuntime.domainCounter.clear()
                    c.adblockRuntime.publishApps()
                    reload++
                }
            },
        ),
        onBack = onBack,
    )
}

private fun shareText(context: android.content.Context, text: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
    runCatching {
        context.startActivity(android.content.Intent.createChooser(send, context.getString(R.string.priv_sum_share)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
fun PrivacyReportContent(
    state: AdblockUiState,
    month: List<DayReport>,
    installed: Set<String>?,
    actions: ReportActions,
    onBack: () -> Unit,
) {
    val week = month.takeLast(7)
    var allInsights by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val insights = remember(week, state.today) { NetworkInsights.build(week, state.today) }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.net_2)) },
            text = { Text(stringResource(R.string.net_4)) },
            confirmButton = { TextButton(onClick = { confirmClear = false; actions.onClear() }) { Text(stringResource(R.string.hist_8)) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    AdblockSubpage(stringResource(R.string.nrep_title), onBack) {
        if (week.isEmpty()) {
            item { Hint(stringResource(R.string.net_14)) }
        } else {
            item { PrivacySummaryCard(week, month, installed, actions.onOpenApp, actions.onShare) }
            item { WeekCard(week) }
            item { DataSavedCard(state, week) }
            lifetimeItem(state)
        }
        if (insights.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.net_8)) }
            item { InsightsCard(if (allInsights) insights else insights.take(3)) }
            if (!allInsights && insights.size > 3) {
                item { TextButton(onClick = { allInsights = true }) { Text(stringResource(R.string.net_all_insights, insights.size)) } }
            }
        }
        item { SectionHeader(stringResource(R.string.net_16)) }
        item {
            GroupCard {
                SwitchRow(
                    title = stringResource(R.string.net_17),
                    subtitle = stringResource(R.string.net_18),
                    checked = state.settings.statsEnabled,
                    onCheckedChange = actions.onStats,
                )
                ListRow(
                    title = stringResource(R.string.nrep_clear),
                    subtitle = stringResource(R.string.nrep_clear_sub),
                    leading = { IconBubble(Icons.Rounded.DeleteSweep, size = 40) },
                    trailing = null,
                    modifier = Modifier.clickable { confirmClear = true },
                )
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.lifetimeItem(state: AdblockUiState) {
    item { lifetimeText(state.lifetime)?.let { Hint(it) } }
}
