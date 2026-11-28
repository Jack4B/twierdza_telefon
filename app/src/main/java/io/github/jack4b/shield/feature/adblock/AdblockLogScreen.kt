package io.github.jack4b.shield.feature.adblock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.adblock.DayStats
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.MetaRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogFilter(val label: String) { ALL("Wszystkie"), BLOCKED("Zablokowane"), ALLOWED("Dozwolone") }

data class LogActions(
    val onEnableLog: () -> Unit = {},
    val onClear: () -> Unit = {},
    val onAllow: (String) -> Unit = {},
    val onBlock: (String) -> Unit = {},
    val onUnblockApp: (String, Int) -> Unit = { _, _ -> },
    val onBlockApp: (String) -> Unit = {},
)

@Composable
fun AdblockLogScreen(onBack: () -> Unit) {
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val (gate, pinDialog) = rememberPinGate(state.settings.family)
    pinDialog()
    AdblockLogContent(
        state = state,
        onBack = onBack,
        actions = LogActions(
            onEnableLog = { vm.setLog(true) },
            onClear = vm::clearLog,
            onAllow = { d -> gate.guard { vm.addDomain(d, false) } },
            onBlock = { vm.addDomain(it, true) },
            onUnblockApp = { pkg, m -> gate.guard { vm.unblockApp(pkg, m) } },
            onBlockApp = vm::blockApp,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdblockLogContent(state: AdblockUiState, actions: LogActions, onBack: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf(LogFilter.ALL) }
    var byApp by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val entries = state.log
        .filter { when (filter) { LogFilter.ALL -> true; LogFilter.BLOCKED -> it.blocked; LogFilter.ALLOWED -> !it.blocked } }
        .filter { query.isBlank() || it.name.contains(query, true) || it.app?.contains(query, true) == true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Dziennik blokera") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") } },
                actions = { if (state.log.isNotEmpty()) IconButton(onClick = actions.onClear) { Icon(Icons.Rounded.DeleteSweep, "Wyczyść dziennik") } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { TodayCard(state.today) }
            if (state.appsToday.isNotEmpty()) {
                item { SectionHeader("Najczęściej blokowane dziś") }
                item { TopDomainsCard(state.appsToday, limit = 5) }
            }
            if (!state.settings.logEnabled) {
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text("Szczegółowy dziennik jest wyłączony", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Licznik i wykres działają zawsze. Dziennik pokaże każdą domenę i aplikację — tylko w pamięci telefonu, ostatnie 300 zapytań.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(onClick = actions.onEnableLog) { Text("Włącz dziennik") }
                        }
                    }
                }
            } else {
                if (state.log.isNotEmpty() && state.appsToday.isEmpty()) item { TopLists(state.log) }
                item {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        label = { Text("Szukaj domeny lub aplikacji") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        LogFilter.entries.forEach { f ->
                            FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                        }
                        FilterChip(selected = byApp, onClick = { byApp = !byApp }, label = { Text("Grupuj po aplikacji") })
                    }
                }
                if (entries.isEmpty()) {
                    item {
                        Text(
                            if (state.log.isEmpty()) "Brak zapytań — otwórz dowolną aplikację." else "Nic nie pasuje do filtra.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(Spacing.s),
                        )
                    }
                } else if (byApp) {
                    entries.groupBy { it.app ?: "Nieznana aplikacja" }
                        .toList().sortedByDescending { (_, list) -> list.count { it.blocked } }
                        .forEach { (app, list) ->
                            item(key = "app_$app") { SectionHeader("$app · ${list.size} (zablokowane: ${list.count { it.blocked }})") }
                            items(list.take(30), key = { "a_${it.time}_${it.name}" }) { LogEntryRow(it, state, actions) }
                        }
                } else {
                    items(entries, key = { "${it.time}_${it.name}" }) { LogEntryRow(it, state, actions) }
                }
            }
        }
    }
}

/** Liczby dnia + wykres godzinowy (zapytania i blokady). */
@Composable
private fun TodayCard(today: DayStats) {
    val s = ShieldTheme.status
    val total = today.totalSum
    val blocked = today.blockedSum
    val percent = if (total == 0) 0 else blocked * 100 / total
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
            Text("Dziś", style = MaterialTheme.typography.titleMedium)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val inRow = fits(maxWidth, 300.dp)
                val stats: List<@Composable (Modifier) -> Unit> = listOf(
                    { m -> BigNumber(fmt(blocked), "zablokowanych", s.danger.content, m) },
                    { m -> BigNumber(fmt(total), "zapytań", MaterialTheme.colorScheme.onSurface, m) },
                    { m -> BigNumber("$percent%", "to reklamy i trackery", s.suspicious.content, m) },
                )
                if (inRow) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) { stats.forEach { it(Modifier.weight(1f)) } }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) { stats.forEach { it(Modifier.fillMaxWidth()) } }
                }
            }
            HourChart(today)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                Legend(MaterialTheme.colorScheme.outlineVariant, "zapytania")
                Legend(s.danger.content, "zablokowane")
            }
        }
    }
}

@Composable
private fun BigNumber(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Legend(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HourChart(today: DayStats) {
    val totalColor = MaterialTheme.colorScheme.outlineVariant
    val blockedColor = ShieldTheme.status.danger.content
    val max = (today.total.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(96.dp).semantics {
                contentDescription = "Wykres zapytań w ciągu dnia: zablokowano ${today.blockedSum} z ${today.totalSum}"
            },
        ) {
            val slot = size.width / 24f
            val bar = slot * 0.62f
            val radius = CornerRadius(bar / 3, bar / 3)
            for (h in 0 until 24) {
                val x = h * slot + (slot - bar) / 2
                val th = size.height * today.total[h] / max
                val bh = size.height * today.blocked[h] / max
                if (th > 0) drawRoundRect(totalColor, Offset(x, size.height - th), Size(bar, th), radius)
                if (bh > 0) drawRoundRect(blockedColor, Offset(x, size.height - bh), Size(bar, bh), radius)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0", "6", "12", "18", "24").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Najczęściej blokowane domeny i aplikacje z paskami proporcji. */
@Composable
private fun TopLists(log: List<QueryLogEntry>) {
    val blocked = log.filter { it.blocked }
    if (blocked.isEmpty()) return
    val topDomains = blocked.groupingBy { it.name }.eachCount().toList().sortedByDescending { it.second }.take(5)
    val topApps = blocked.groupingBy { it.app ?: "Nieznana" }.eachCount().toList().sortedByDescending { it.second }.take(5)
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            Text("Najczęściej blokowane", style = MaterialTheme.typography.titleMedium)
            topDomains.forEach { (name, count) -> TopRow(breakableHost(name), count, topDomains.first().second) }
        }
        GroupItem(Modifier.padding(Spacing.l)) {
            Text("Aplikacje z największą liczbą blokad", style = MaterialTheme.typography.titleMedium)
            topApps.forEach { (name, count) -> TopRow(name, count, topApps.first().second) }
        }
    }
}

@Composable
private fun TopRow(label: String, count: Int, max: Int) {
    val color = ShieldTheme.status.danger
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(count.toString(), style = MaterialTheme.typography.labelLarge, color = color.content)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Box(Modifier.fillMaxWidth(count / max.toFloat()).height(6.dp).clip(CircleShape).background(color.content))
        }
    }
}

@Composable
private fun LogEntryRow(e: QueryLogEntry, state: AdblockUiState, actions: LogActions) {
    val s = ShieldTheme.status
    val time = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    var menu by remember { mutableStateOf(false) }
    val color = if (e.blocked) s.danger else s.safe
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = Spacing.l, top = Spacing.s, bottom = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 4.dp, height = 36.dp).clip(CircleShape).background(color.content))
            Column(Modifier.weight(1f).padding(start = Spacing.m), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(breakableHost(e.name), style = MaterialTheme.typography.bodyLarge)
                MetaRow(listOfNotNull(time.format(Date(e.time)), e.app, if (e.blocked) "zablokowane" else "dozwolone").joinToString(" · "))
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Akcje dla ${e.name}") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (e.blocked && e.name !in state.settings.userAllowed) {
                        DropdownMenuItem(text = { Text("Zezwól tej domenie") }, leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) }, onClick = { menu = false; actions.onAllow(e.name) })
                    }
                    if (!e.blocked && e.name !in state.settings.userBlocked) {
                        DropdownMenuItem(text = { Text("Blokuj tę domenę") }, leadingIcon = { Icon(Icons.Rounded.Block, null) }, onClick = { menu = false; actions.onBlock(e.name) })
                    }
                    e.packageName?.takeIf { it !in state.settings.blockedApps }?.let { pkg ->
                        DropdownMenuItem(text = { Text("Odetnij aplikacji internet") }, leadingIcon = { Icon(Icons.Rounded.Block, null) }, onClick = { menu = false; actions.onBlockApp(pkg) })
                    }
                    e.packageName?.let { pkg ->
                        DropdownMenuItem(text = { Text("Odblokuj aplikację na 15 min") }, leadingIcon = { Icon(Icons.Rounded.LockOpen, null) }, onClick = { menu = false; actions.onUnblockApp(pkg, 15) })
                        DropdownMenuItem(text = { Text("Odblokuj aplikację na 1 godz.") }, leadingIcon = { Icon(Icons.Rounded.LockOpen, null) }, onClick = { menu = false; actions.onUnblockApp(pkg, 60) })
                    }
                }
            }
        }
    }
}

private fun fmt(n: Int) = "%,d".format(n).replace(',', ' ')
