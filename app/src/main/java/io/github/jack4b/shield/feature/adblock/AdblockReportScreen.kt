package io.github.jack4b.shield.feature.adblock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.AppStat
import io.github.jack4b.shield.data.adblock.AppStatsCollector
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun AdblockReportScreen(onBack: () -> Unit) {
    val c = LocalContext.current.appContainer
    val settings by c.adblockRepository.settings.collectAsStateWithLifecycle(initialValue = AdblockSettings())
    val today by c.adblockRuntime.today.collectAsStateWithLifecycle()
    val appsToday by c.adblockRuntime.appToday.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var reload by remember { mutableStateOf(0) }
    val stored by produceState(emptyList<DayReport>(), reload) { value = withContext(Dispatchers.IO) { c.adblockStats.week() } }
    // Dziś: dane na żywo z usługi (pliki zapisują się co minutę).
    val week = stored.map { d ->
        if (d.date == LocalDate.now() && (today.totalSum > 0 || appsToday.isNotEmpty())) {
            DayReport(d.date, today.totalSum, today.blockedSum, appsToday, c.adblockRuntime.domainsToday.value)
        } else {
            d
        }
    }
    AdblockReportContent(
        week = week,
        statsEnabled = settings.statsEnabled,
        onBack = onBack,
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
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdblockReportContent(week: List<DayReport>, statsEnabled: Boolean, onBack: () -> Unit, onStats: (Boolean) -> Unit, onClear: () -> Unit) {
    var weekMode by rememberSaveable { mutableStateOf(false) }
    val todayReport = week.lastOrNull()
    val apps: Map<String, AppStat> = if (weekMode) mergeApps(week) else todayReport?.apps.orEmpty()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Raport") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") } },
                actions = { IconButton(onClick = onClear) { Icon(Icons.Rounded.DeleteSweep, "Wyczyść statystyki") } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { WeekCard(week) }
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false to "Dziś", true to "7 dni").forEachIndexed { i, (w, label) ->
                        SegmentedButton(selected = weekMode == w, onClick = { weekMode = w }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                    }
                }
            }
            if (statsEnabled && apps.isNotEmpty()) {
                item { SectionHeader("Najczęściej blokowane domeny") }
                item { TopDomainsCard(apps) }
            }
            item { SectionHeader("Aplikacje i trackery") }
            if (!statsEnabled) {
                item { Text("Raport aplikacji jest wyłączony.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else if (apps.isEmpty()) {
                item {
                    Text(
                        "Brak danych — raport zbiera się, gdy bloker działa.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.xs),
                    )
                }
            } else {
                val sorted = apps.entries.sortedByDescending { it.value.blocked }
                val max = sorted.first().value.blocked.coerceAtLeast(1)
                items(sorted.take(40), key = { it.key }) { (pkg, st) -> AppReportRow(pkg, st, max, weekMode) }
            }
            item {
                GroupCard {
                    SwitchRow(
                        title = "Zbieraj raport aplikacji",
                        subtitle = "Które aplikacje łączą się z reklamami i trackerami. Tylko na telefonie, 7 dni, zapisywane są wyłącznie zablokowane domeny.",
                        checked = statsEnabled,
                        onCheckedChange = onStats,
                    )
                }
            }
        }
    }
}

/** Top 10 zablokowanych domen ze wszystkich aplikacji (z paskami proporcji i aplikacjami, które ich używały). */
@Composable
fun TopDomainsCard(apps: Map<String, AppStat>, limit: Int = 10) {
    val s = ShieldTheme.status
    val byDomain = HashMap<String, Int>()
    val appsByDomain = HashMap<String, MutableSet<String>>()
    apps.values.forEach { st ->
        st.domains.forEach { (d, n) ->
            if (d == AppStatsCollector.OTHER) return@forEach
            byDomain[d] = (byDomain[d] ?: 0) + n
            appsByDomain.getOrPut(d) { mutableSetOf() } += st.label
        }
    }
    val top = byDomain.entries.sortedByDescending { it.value }.take(limit)
    if (top.isEmpty()) return
    val max = top.first().value
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            top.forEachIndexed { i, (domain, count) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        Text("${i + 1}.", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(breakableHost(domain), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(fmt(count), style = MaterialTheme.typography.labelLarge, color = s.danger.content)
                    }
                    Text(
                        appsByDomain[domain].orEmpty().sorted().take(3).joinToString(),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        Box(Modifier.fillMaxWidth(count / max.toFloat()).height(6.dp).clip(CircleShape).background(s.danger.content))
                    }
                }
            }
        }
    }
}

private fun mergeApps(week: List<DayReport>): Map<String, AppStat> {
    val out = HashMap<String, AppStat>()
    week.forEach { day ->
        day.apps.forEach { (pkg, st) ->
            val cur = out[pkg]
            out[pkg] = if (cur == null) st else AppStat(st.label, cur.blocked + st.blocked, (cur.domains.keys + st.domains.keys).associateWith { (cur.domains[it] ?: 0) + (st.domains[it] ?: 0) })
        }
    }
    return out
}

@Composable
private fun WeekCard(week: List<DayReport>) {
    val s = ShieldTheme.status
    val blocked = week.sumOf { it.blocked }
    val total = week.sumOf { it.total }
    val trackers = mergeApps(week).values.flatMap { it.domains.keys }.filter { it != AppStatsCollector.OTHER }.toSet().size
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
            Text("Ostatnie 7 dni", style = MaterialTheme.typography.titleMedium)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val inRow = fits(maxWidth, 300.dp)
                val numbers: List<@Composable (Modifier) -> Unit> = listOf(
                    { m -> Num(fmt(blocked), "zablokowanych", s.danger.content, m) },
                    { m -> Num(fmt(trackers), "różnych serwerów reklam i trackerów", s.suspicious.content, m) },
                    { m -> Num(fmt(total), "zapytań", MaterialTheme.colorScheme.onSurface, m) },
                )
                if (inRow) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) { numbers.forEach { it(Modifier.weight(1f)) } }
                else Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) { numbers.forEach { it(Modifier.fillMaxWidth()) } }
            }
            val totalColor = MaterialTheme.colorScheme.outlineVariant
            val blockedColor = s.danger.content
            val max = (week.maxOfOrNull { it.total } ?: 0).coerceAtLeast(1)
            Canvas(Modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = "Wykres tygodnia: zablokowano $blocked z $total" }) {
                val slot = size.width / 7f
                val bar = slot * 0.55f
                val r = CornerRadius(bar / 4, bar / 4)
                week.forEachIndexed { i, d ->
                    val x = i * slot + (slot - bar) / 2
                    val th = size.height * d.total / max
                    val bh = size.height * d.blocked / max
                    if (th > 0) drawRoundRect(totalColor, Offset(x, size.height - th), Size(bar, th), r)
                    if (bh > 0) drawRoundRect(blockedColor, Offset(x, size.height - bh), Size(bar, bh), r)
                }
            }
            Row(Modifier.fillMaxWidth()) {
                week.forEach { d ->
                    Text(
                        listOf("pn", "wt", "śr", "cz", "pt", "so", "nd")[d.date.dayOfWeek.value - 1],
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun Num(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppReportRow(pkg: String, st: AppStat, max: Int, week: Boolean) {
    var expanded by rememberSaveable(pkg) { mutableStateOf(false) }
    val s = ShieldTheme.status
    val servers = st.domains.keys.count { it != AppStatsCollector.OTHER }
    GroupCard {
        GroupItem(Modifier.clickable { expanded = !expanded }.padding(Spacing.l)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(st.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(fmt(st.blocked), style = MaterialTheme.typography.titleMedium, color = s.danger.content)
            }
            Text(
                "${if (week) "W tym tygodniu" else "Dziś"} łączyła się z ${plural(servers)}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                Box(Modifier.fillMaxWidth(st.blocked / max.toFloat()).height(6.dp).clip(CircleShape).background(s.danger.content))
            }
            if (expanded) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    st.domains.entries.sortedByDescending { it.value }.take(12).forEach { (d, n) ->
                        Surface(shape = CircleShape, color = s.danger.container, contentColor = s.danger.onContainer) {
                            Text("${breakableHost(d)} · $n", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun plural(n: Int): String =
    if (n == 1) "1 serwerem reklamowym lub śledzącym" else "${fmt(n)} serwerami reklamowymi i śledzącymi"

private fun fmt(n: Int) = "%,d".format(n).replace(',', ' ')
