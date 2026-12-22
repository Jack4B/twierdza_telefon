package io.github.jack4b.shield.feature.adblock

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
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
import androidx.compose.material.icons.rounded.Info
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
import io.github.jack4b.shield.feature.network.paged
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

enum class LogFilter(@androidx.annotation.StringRes val label: Int) {
    ALL(R.string.cat_all),
    BLOCKED(R.string.filter_blocked),
    ALLOWED(R.string.filter_allowed),
    HTTPS(R.string.filter_https),
}

data class LogActions(
    val onEnableLog: () -> Unit = {},
    val onClear: () -> Unit = {},
    val onAllow: (String) -> Unit = {},
    val onBlock: (String) -> Unit = {},
    val onUnblockApp: (String, Int) -> Unit = { _, _ -> },
    val onBlockApp: (String) -> Unit = {},
    /** „Dlaczego zablokowana?” — domena, pakiet aplikacji (jeśli znany), nazwa aplikacji. */
    val onExplain: ((String, String?, String?) -> Unit)? = null,
    /** Eksport dziennika DNS do pliku CSV (przez systemowe Udostępnij). */
    val onExportCsv: (() -> Unit)? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdblockLogContent(state: AdblockUiState, actions: LogActions, onBack: () -> Unit, embedded: Boolean = false) {
    var filter by rememberSaveable { mutableStateOf(LogFilter.ALL) }
    var byApp by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable(filter, byApp, query) { androidx.compose.runtime.mutableIntStateOf(50) }
    val unknownLabel = stringResource(R.string.unknown_app)
    val entries = state.log
        .filter {
            when (filter) {
                LogFilter.ALL -> true
                LogFilter.BLOCKED -> it.blocked
                LogFilter.ALLOWED -> !it.blocked
                LogFilter.HTTPS -> it.reason.startsWith("HTTPS") || it.reason.startsWith("Phishing HTML")
            }
        }
        .filter { query.isBlank() || it.name.contains(query, true) || it.app?.contains(query, true) == true }

    val body: @Composable (PaddingValues) -> Unit = { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = Spacing.s + if (embedded) io.github.jack4b.shield.ui.components.LocalBarSpace.current else 0.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            if (!embedded) item { TodayCard(state.today) }
            if (!embedded && state.appsToday.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.log_1)) }
                item { TopDomainsCard(state.appsToday, limit = 5) }
            }
            if (!state.settings.logEnabled) {
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text(stringResource(R.string.log_2), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.log_3),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(onClick = actions.onEnableLog) { Text(stringResource(R.string.neta_13)) }
                        }
                    }
                }
            } else {
                if (!embedded && state.log.isNotEmpty() && state.appsToday.isEmpty()) item { TopLists(state.log) }
                item {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        label = { Text(stringResource(R.string.log_4)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        LogFilter.entries.forEach { f ->
                            FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(stringResource(f.label)) })
                        }
                        FilterChip(selected = byApp, onClick = { byApp = !byApp }, label = { Text(stringResource(R.string.log_5)) })
                        if (actions.onExportCsv != null && state.log.isNotEmpty()) {
                            androidx.compose.material3.AssistChip(
                                onClick = actions.onExportCsv,
                                label = { Text(stringResource(R.string.log_export_csv)) },
                            )
                        }
                    }
                }
                if (entries.isEmpty()) {
                    item {
                        Text(
                            if (state.log.isEmpty()) stringResource(R.string.log_6) else stringResource(R.string.log_7),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(Spacing.s),
                        )
                    }
                } else if (byApp) {
                    entries.groupBy { it.app ?: unknownLabel }
                        .toList().sortedByDescending { (_, list) -> list.count { it.blocked } }
                        .forEach { (app, list) ->
                            item(key = "app_$app") { SectionHeader(stringResource(R.string.log_app_header, app, list.size, list.count { it.blocked })) }
                            items(list.take(30), key = { "a_${it.id}" }) { LogEntryRow(it, state, actions) }
                        }
                } else {
                    // Porcjami — dziennik ma do 300 wpisów.
                    paged(entries, shown, onMore = { shown += 50 }, key = { it.id }, page = 50) { _, e -> LogEntryRow(e, state, actions) }
                }
            }
        }
    }
    if (embedded) {
        body(PaddingValues(0.dp))
    } else {
        Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.log_8)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
                actions = { if (state.log.isNotEmpty()) IconButton(onClick = actions.onClear) { Icon(Icons.Rounded.DeleteSweep, stringResource(R.string.net_5)) } },
            )
        },
            ) { body(it) }
    }
}

/** Liczby dnia + wykres godzinowy (zapytania i blokady). */
@Composable
internal fun TodayCard(today: DayStats, footer: String? = null) {
    val s = ShieldTheme.status
    val total = today.totalSum
    val blocked = today.blockedSum
    val percent = if (total == 0) 0 else blocked * 100 / total
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = Spacing.l, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            io.github.jack4b.shield.ui.components.TechLabel(stringResource(R.string.net_today_label))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val inRow = fits(maxWidth, 300.dp)
                val stats: List<@Composable (Modifier) -> Unit> = listOf(
                    { m -> BigNumber(fmt(blocked), stringResource(R.string.tc_blocked), s.danger.content, m) },
                    { m -> BigNumber(fmt(total), stringResource(R.string.tc_queries), MaterialTheme.colorScheme.onSurface, m) },
                    { m -> BigNumber("$percent%", stringResource(R.string.tc_share), s.suspicious.content, m) },
                )
                if (inRow) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) { stats.forEach { it(Modifier.weight(1f)) } }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) { stats.forEach { it(Modifier.fillMaxWidth()) } }
                }
            }
            HourChart(today)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                Legend(MaterialTheme.colorScheme.outlineVariant, stringResource(R.string.legend_queries))
                Legend(MaterialTheme.colorScheme.primary, stringResource(R.string.entry_blocked), MaterialTheme.colorScheme.tertiary)
            }
            footer?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun BigNumber(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        io.github.jack4b.shield.ui.components.TechLabel(label)
        Text(value, style = io.github.jack4b.shield.ui.theme.TechType.number, color = color, maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun Legend(color: androidx.compose.ui.graphics.Color, label: String, bottom: androidx.compose.ui.graphics.Color = color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(color, bottom))))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun HourChart(today: DayStats) {
    val totalColor = MaterialTheme.colorScheme.outlineVariant
    val blockedTop = MaterialTheme.colorScheme.primary
    val blockedBottom = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val max = (today.total.maxOrNull() ?: 0).coerceAtLeast(1)
    val chartDesc = stringResource(R.string.chart_day_desc, today.blockedSum, today.totalSum)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(98.dp).semantics {
                contentDescription = chartDesc
            },
        ) {
            val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            drawLine(gridColor, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1.dp.toPx(), pathEffect = dash)
            drawLine(gridColor, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), strokeWidth = 1.dp.toPx())
            val slot = size.width / 24f
            val bar = slot * 0.62f
            val radius = CornerRadius(bar / 3, bar / 3)
            val blockedBrush = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(blockedTop, blockedBottom))
            for (h in 0 until 24) {
                val x = h * slot + (slot - bar) / 2
                val th = size.height * today.total[h] / max
                val bh = size.height * today.blocked[h] / max
                if (th > 0) drawRoundRect(totalColor, Offset(x, size.height - th), Size(bar, th), radius)
                if (bh > 0) drawRoundRect(blockedBrush, Offset(x, size.height - bh), Size(bar, bh), radius)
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
    val unknown = stringResource(R.string.unknown_app)
    val topApps = blocked.groupingBy { it.app ?: unknown }.eachCount().toList().sortedByDescending { it.second }.take(5)
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            Text(stringResource(R.string.log_10), style = MaterialTheme.typography.titleMedium)
            topDomains.forEach { (name, count) -> TopRow(breakableHost(name), count, topDomains.first().second) }
        }
        GroupItem(Modifier.padding(Spacing.l)) {
            Text(stringResource(R.string.log_11), style = MaterialTheme.typography.titleMedium)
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
internal fun LogEntryRow(e: QueryLogEntry, state: AdblockUiState, actions: LogActions) {
    val s = ShieldTheme.status
    val time = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    var menu by remember { mutableStateOf(false) }
    val color = if (e.blocked) s.danger else s.safe
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = Spacing.l, top = Spacing.s, bottom = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 4.dp, height = 36.dp).clip(CircleShape).background(color.content))
            Column(Modifier.weight(1f).padding(start = Spacing.m), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(breakableHost(e.name), style = MaterialTheme.typography.bodyLarge)
                MetaRow(listOfNotNull(time.format(Date(e.time)), e.app, stringResource(if (e.blocked) R.string.entry_blocked else R.string.entry_allowed)).joinToString(" · "))
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.actions_for_desc, e.name)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (e.blocked && actions.onExplain != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.di_menu)) },
                            leadingIcon = { Icon(Icons.Rounded.Info, null) },
                            onClick = { menu = false; actions.onExplain.invoke(e.name, e.packageName, e.app) },
                        )
                    }
                    val cleanName = e.name.substringBefore('/').substringBefore('?').trim().lowercase()
                    if (e.blocked && !state.settings.isUserAllowed(cleanName) && !state.settings.isAllowedInApp(e.packageName, cleanName)) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.hist_25)) }, leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) }, onClick = { menu = false; actions.onAllow(cleanName) })
                    }
                    if (!e.blocked && cleanName !in state.settings.userBlocked) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.log_12)) }, leadingIcon = { Icon(Icons.Rounded.Block, null) }, onClick = { menu = false; actions.onBlock(cleanName) })
                    }
                    e.packageName?.takeIf { it !in state.settings.blockedApps }?.let { pkg ->
                        DropdownMenuItem(text = { Text(stringResource(R.string.log_13)) }, leadingIcon = { Icon(Icons.Rounded.Block, null) }, onClick = { menu = false; actions.onBlockApp(pkg) })
                    }
                    e.packageName?.let { pkg ->
                        DropdownMenuItem(text = { Text(stringResource(R.string.log_14)) }, leadingIcon = { Icon(Icons.Rounded.LockOpen, null) }, onClick = { menu = false; actions.onUnblockApp(pkg, 15) })
                        DropdownMenuItem(text = { Text(stringResource(R.string.log_15)) }, leadingIcon = { Icon(Icons.Rounded.LockOpen, null) }, onClick = { menu = false; actions.onUnblockApp(pkg, 60) })
                    }
                }
            }
        }
    }
}

private fun fmt(n: Int) = "%,d".format(n).replace(',', ' ')
