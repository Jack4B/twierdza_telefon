package io.github.jack4b.shield.feature.network

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.data.adblock.NetworkInsights
import io.github.jack4b.shield.feature.adblock.AppMode
import io.github.jack4b.shield.feature.adblock.describe
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ile wierszy pokazujemy naraz — dalej przycisk „Pokaż kolejne”, zamiast przewijania w nieskończoność. */
internal const val PAGE = 20

/** Pierwsze [shown] elementów i przycisk „Pokaż kolejne N (zostało M)”. */
internal fun <T> LazyListScope.paged(
    list: List<T>,
    shown: Int,
    onMore: () -> Unit,
    key: (T) -> Any,
    page: Int = PAGE,
    row: @Composable (Int, T) -> Unit,
) {
    val visible = list.take(shown)
    items(visible.size, key = { key(visible[it]) }) { i -> row(i, visible[i]) }
    val left = list.size - visible.size
    if (left > 0) {
        item(key = "more") {
            OutlinedButton(onClick = onMore, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.show_more, minOf(page, left), left))
            }
        }
    }
}

// ---------- Domeny ----------

@Composable
internal fun DomainsTab(data: NetworkData, actions: NetworkActions) {
    var weekMode by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable(weekMode, query) { mutableIntStateOf(PAGE) }
    val period = if (weekMode) data.week else listOfNotNull(data.week.lastOrNull())
    val all = remember(period) { NetworkInsights.topDomains(period, Int.MAX_VALUE) }
    val ranked = all.mapIndexed { i, d -> i to d }
    val filtered = if (query.isBlank()) ranked else ranked.filter { it.second.first.contains(query.trim(), true) }
    val appsByDomain = remember(period) {
        val m = HashMap<String, MutableSet<String>>()
        period.forEach { day -> day.apps.values.forEach { st -> st.domains.keys.forEach { d -> m.getOrPut(d) { sortedSetOf() } += st.label } } }
        m
    }
    val max = all.firstOrNull()?.second?.coerceAtLeast(1) ?: 1
    LazyColumn(
        contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to stringResource(R.string.period_today), true to stringResource(R.string.period_7days)).forEachIndexed { i, (w, label) ->
                    SegmentedButton(selected = weekMode == w, onClick = { weekMode = w }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
        }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                label = { Text(stringResource(R.string.netl_1)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Hint(
                if (all.isEmpty()) stringResource(R.string.netl_2)
                else stringResource(R.string.net_domains_hint, NetworkInsights.servers(all.size)),
            )
        }
        paged(filtered, shown, onMore = { shown += PAGE }, key = { it.second.first }) { _, (rank, d) ->
            DomainRow(
                rank = rank + 1, domain = d.first, count = d.second, max = max,
                apps = appsByDomain[d.first].orEmpty(),
                allowed = d.first in data.state.settings.userAllowed,
                onOpen = { actions.onExplain(DomainTarget(d.first)) },
            )
        }
    }
}

@Composable
private fun DomainRow(rank: Int, domain: String, count: Int, max: Int, apps: Set<String>, allowed: Boolean, onOpen: () -> Unit) {
    val s = ShieldTheme.status
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = Spacing.l, top = Spacing.s, bottom = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text("$rank.", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(breakableHost(domain), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(NetworkInsights.fmt(count), style = MaterialTheme.typography.labelLarge, color = s.danger.content)
                }
                Bar(count / max.toFloat(), s.danger.content)
                val sub = when {
                    allowed -> stringResource(R.string.hist_24)
                    apps.isNotEmpty() -> apps.take(3).joinToString() + if (apps.size > 3) stringResource(R.string.and_n_more, apps.size - 3) else ""
                    else -> null
                }
                sub?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = if (allowed) s.safe.content else MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Icon(
                if (allowed) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                stringResource(R.string.di_open, domain),
                tint = if (allowed) s.safe.content else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

// ---------- Aplikacje ----------

enum class AppsCategory(@androidx.annotation.StringRes val label: Int) {
    TRACKERS(R.string.cat_trackers),
    BLOCKED(R.string.mode_blocked),
    WIFI_ONLY(R.string.mode_wifi_only),
    BYPASS(R.string.mode_bypass),
    ALL(R.string.cat_all),
}

private data class AppLine(
    val packageName: String,
    val label: String,
    val system: Boolean,
    val today: Int,
    val week: Int,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppsTab(data: NetworkData, actions: NetworkActions) {
    val settings = data.state.settings
    val weeks = remember(data.week) { NetworkInsights.apps(data.week).associateBy { it.packageName } }
    val liveToday = data.state.appsToday
    var category by rememberSaveable { mutableStateOf(if (weeks.isEmpty()) AppsCategory.ALL else AppsCategory.TRACKERS) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    var shown by rememberSaveable(category, query, showSystem) { mutableIntStateOf(PAGE) }

    val installed = data.apps.orEmpty().associateBy { it.packageName }
    val unknownLabel = stringResource(R.string.unknown_app)
    val lines = remember(data.apps, weeks, liveToday, unknownLabel) {
        val pkgs = installed.keys + weeks.keys
        pkgs.map { pkg ->
            val a = installed[pkg]
            val w = weeks[pkg]
            AppLine(
                pkg, if (pkg == "?") unknownLabel else a?.label ?: w?.label ?: pkg, a?.system ?: false,
                liveToday[pkg]?.blocked ?: w?.today ?: 0, w?.total ?: 0,
            )
        }
    }
    fun inCategory(l: AppLine, c: AppsCategory) = when (c) {
        AppsCategory.TRACKERS -> l.week > 0 || l.today > 0
        AppsCategory.BLOCKED -> modeOf(settings, l.packageName) == AppMode.BLOCKED
        AppsCategory.WIFI_ONLY -> modeOf(settings, l.packageName) == AppMode.WIFI_ONLY
        AppsCategory.BYPASS -> modeOf(settings, l.packageName) == AppMode.BYPASS
        AppsCategory.ALL -> showSystem || !l.system || modeOf(settings, l.packageName) != AppMode.FILTERED
    }
    val visible = lines
        .filter { inCategory(it, category) }
        .filter { query.isBlank() || it.label.contains(query.trim(), true) || it.packageName.contains(query.trim(), true) }
        .sortedWith(
            if (category == AppsCategory.TRACKERS) compareByDescending<AppLine> { it.week }.thenByDescending { it.today }
            else compareBy<AppLine> { it.label.lowercase() },
        )
    val max = visible.maxOfOrNull { it.week }?.coerceAtLeast(1) ?: 1

    val favorites = favoriteEntries(data.apps, settings)
    LazyColumn(
        contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
        modifier = Modifier.fillMaxSize(),
    ) {
        item { io.github.jack4b.shield.ui.components.SectionHeader(stringResource(R.string.fav_title)) }
        if (favorites.isEmpty()) {
            item { FavoritesHint() }
        } else {
            item { FavoritesCard(favorites, settings, actions.apps, actions.apps.onOpenApp ?: {}) }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                AppsCategory.entries.forEach { c ->
                    val n = if (c == AppsCategory.ALL) null else lines.count { inCategory(it, c) }
                    FilterChip(selected = category == c, onClick = { category = c }, label = { Text(if (n == null) stringResource(c.label) else stringResource(R.string.chip_count, stringResource(c.label), n)) })
                }
                if (category == AppsCategory.ALL) {
                    FilterChip(selected = showSystem, onClick = { showSystem = !showSystem }, label = { Text(stringResource(R.string.netl_4)) })
                }
            }
        }
        item { QuietHoursCard(settings.schedules, actions.onOpenSchedule) }
        item { TrackerRadarBanner(scannedCount = data.trackers.size, onOpen = actions.onOpenTrackerRadar) }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                label = { Text(stringResource(R.string.netl_5)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Hint(
                when (category) {
                    AppsCategory.TRACKERS -> stringResource(R.string.netl_6)
                    AppsCategory.BLOCKED -> stringResource(R.string.netl_7)
                    AppsCategory.WIFI_ONLY -> stringResource(R.string.netl_wifi_only)
                    AppsCategory.BYPASS -> stringResource(R.string.netl_8)
                    AppsCategory.ALL -> stringResource(R.string.netl_9)
                },
            )
        }
        if (data.apps == null) {
            item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        } else if (visible.isEmpty()) {
            item { Hint(if (category == AppsCategory.TRACKERS && weeks.isEmpty()) stringResource(R.string.net_14) else stringResource(R.string.netl_10)) }
        } else {
            val quietNow = settings.schedules.filter { it.cutsInternet && it.isActive() }
            paged(visible, shown, onMore = { shown += PAGE }, key = { it.packageName }) { _, l ->
                val mode = modeOf(settings, l.packageName)
                AppLineRow(
                    l, mode, settings.tempExcluded[l.packageName], max, category == AppsCategory.TRACKERS,
                    quiet = quietNow.firstOrNull { isRealPackage(l.packageName) && mode != AppMode.BYPASS && it.cuts(l.packageName, l.system) }?.name,
                    autoBanking = settings.isAutoExcludedBanking(l.packageName),
                    trackerResult = data.trackers[l.packageName],
                    onToggleInternet = if (isRealPackage(l.packageName)) {
                        { actions.apps.onMode(l.packageName, if (mode == AppMode.BLOCKED) AppMode.FILTERED else AppMode.BLOCKED) }
                    } else null,
                ) { actions.onOpenApp(l.packageName) }
            }
        }
    }
}

/** Prawdziwa aplikacja (nie „nieustalona” ani usługa systemowa bez pakietu). */
internal fun isRealPackage(pkg: String) = pkg != "?" && !pkg.startsWith("uid:")

@Composable
internal fun QuietHoursCard(rules: List<io.github.jack4b.shield.data.adblock.ScheduleRule>, onOpen: () -> Unit) {
    val s = ShieldTheme.status
    val quiet = rules.filter { it.cutsInternet }
    val active = quiet.filter { it.isActive() }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable(onClick = onOpen).padding(horizontal = Spacing.l, vertical = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            IconBubble(
                Icons.Rounded.Bedtime, size = 40,
                container = if (active.isNotEmpty()) s.suspicious.container else MaterialTheme.colorScheme.secondaryContainer,
                content = if (active.isNotEmpty()) s.suspicious.onContainer else MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.netl_11), style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        active.isNotEmpty() -> stringResource(R.string.netl_12) + active.joinToString { it.name }
                        quiet.isNotEmpty() -> quiet.filter { it.enabled }.map { it.describe() }.joinToString(" · ").ifBlank { stringResource(R.string.netl_13) }
                        else -> stringResource(R.string.netl_14)
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
    }
}

@Composable
private fun TrackerRadarBanner(scannedCount: Int, onOpen: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable(onClick = onOpen).padding(horizontal = Spacing.l, vertical = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            IconBubble(
                Icons.Rounded.Search, size = 40,
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tr_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (scannedCount > 0) stringResource(R.string.tr_banner_scanned, scannedCount)
                    else stringResource(R.string.tr_banner_idle),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
    }
}

@Composable
private fun AppLineRow(
    l: AppLine,
    mode: AppMode,
    tempUntil: Long?,
    max: Int,
    showBar: Boolean,
    quiet: String? = null,
    autoBanking: Boolean = false,
    trackerResult: io.github.jack4b.shield.data.privacy.CachedTrackerResult? = null,
    onToggleInternet: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val s = ShieldTheme.status
    val until = tempUntil?.takeIf { it > System.currentTimeMillis() }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable(onClickLabel = stringResource(R.string.hist_17), onClick = onClick).padding(horizontal = Spacing.l, vertical = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            io.github.jack4b.shield.data.apps.AppIcon(l.packageName, 36.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(l.label, style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (l.week > 0 || l.today > 0) stringResource(R.string.net_app_counts, NetworkInsights.fmt(l.today), NetworkInsights.fmt(l.week)) else stringResource(R.string.netl_15),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (showBar && l.week > 0) Bar(l.week / max.toFloat(), s.danger.content)
                when {
                    until != null -> Pill(stringResource(R.string.unblocked_until, SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(until))), s.suspicious)
                    mode == AppMode.BLOCKED -> Pill(stringResource(mode.label), s.danger)
                    mode == AppMode.WIFI_ONLY -> Pill(stringResource(mode.label), s.safe)
                    quiet != null -> Pill(stringResource(R.string.netl_11), s.suspicious)
                    autoBanking -> Pill(stringResource(R.string.bank_pill_auto), s.safe)
                    mode == AppMode.BYPASS -> Pill(stringResource(mode.label), s.suspicious)
                    else -> Unit
                }
            }
            trackerResult?.let { tr ->
                io.github.jack4b.shield.feature.scan.PrivacyGradeBadge(tr.grade)
            }
            if (onToggleInternet != null) {
                val off = mode == AppMode.BLOCKED
                IconButton(onClick = onToggleInternet) {
                    Icon(
                        if (off) Icons.Rounded.WifiOff else Icons.Rounded.Wifi,
                        stringResource(if (off) R.string.restore_internet_desc else R.string.cut_internet_desc, l.label),
                        tint = if (off) s.danger.content else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
            }
        }
    }
}

@Composable
private fun Pill(text: String, color: io.github.jack4b.shield.ui.theme.StatusColor) {
    Surface(shape = CircleShape, color = color.container, contentColor = color.onContainer) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
    }
}
