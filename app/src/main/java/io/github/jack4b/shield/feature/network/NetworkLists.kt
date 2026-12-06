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
    SCREEN_OFF(R.string.cat_screen_off),
    BLOCKED(R.string.mode_blocked),
    WIFI_ONLY(R.string.mode_wifi_only),
    BYPASS(R.string.mode_bypass),
    ALL(R.string.cat_all),
}

enum class AppsSort(@androidx.annotation.StringRes val label: Int) {
    MOST_BLOCKED(R.string.sort_most_blocked),
    NAME(R.string.sort_name),
    MOST_TRACKERS(R.string.sort_most_trackers),
}

@androidx.annotation.StringRes
internal fun appGroupLabelRes(group: io.github.jack4b.shield.engine.apps.AppGroup): Int = when (group) {
    io.github.jack4b.shield.engine.apps.AppGroup.SHOPPING -> R.string.grp_shopping
    io.github.jack4b.shield.engine.apps.AppGroup.SOCIAL -> R.string.grp_social
    io.github.jack4b.shield.engine.apps.AppGroup.GAMES -> R.string.grp_games
    io.github.jack4b.shield.engine.apps.AppGroup.MEDIA -> R.string.grp_media
    io.github.jack4b.shield.engine.apps.AppGroup.NEWS -> R.string.grp_news
    io.github.jack4b.shield.engine.apps.AppGroup.MESSAGING -> R.string.grp_messaging
    io.github.jack4b.shield.engine.apps.AppGroup.BANKING -> R.string.grp_banking
    io.github.jack4b.shield.engine.apps.AppGroup.OTHER -> R.string.grp_other
}

private data class AppLine(
    val packageName: String,
    val label: String,
    val system: Boolean,
    val today: Int,
    val week: Int,
    val group: io.github.jack4b.shield.engine.apps.AppGroup,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppsTab(data: NetworkData, actions: NetworkActions) {
    val settings = data.state.settings
    val weeks = remember(data.week) { NetworkInsights.apps(data.week).associateBy { it.packageName } }
    val liveToday = data.state.appsToday
    var category by rememberSaveable { mutableStateOf(if (weeks.isEmpty()) AppsCategory.ALL else AppsCategory.TRACKERS) }
    var selectedGroupName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedGroup = selectedGroupName?.let { runCatching { io.github.jack4b.shield.engine.apps.AppGroup.valueOf(it) }.getOrNull() }
    var sort by rememberSaveable { mutableStateOf(AppsSort.MOST_BLOCKED) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    var shown by rememberSaveable(category, selectedGroupName, sort, query, showSystem) { mutableIntStateOf(PAGE) }

    val installed = data.apps.orEmpty().associateBy { it.packageName }
    val unknownLabel = stringResource(R.string.unknown_app)
    val lines = remember(data.apps, weeks, liveToday, unknownLabel) {
        val pkgs = installed.keys + weeks.keys
        pkgs.map { pkg ->
            val a = installed[pkg]
            val w = weeks[pkg]
            val label = if (pkg == "?") unknownLabel else a?.label ?: w?.label ?: pkg
            val group = io.github.jack4b.shield.engine.apps.AppCategoryClassifier.classify(
                packageName = pkg,
                label = label,
                androidCategory = a?.androidCategory ?: io.github.jack4b.shield.engine.apps.AppCategoryClassifier.ANDROID_CATEGORY_UNDEFINED,
            )
            AppLine(
                pkg, label, a?.system ?: false,
                liveToday[pkg]?.blocked ?: w?.today ?: 0, w?.total ?: 0, group,
            )
        }
    }
    fun inCategory(l: AppLine, c: AppsCategory) = when (c) {
        AppsCategory.TRACKERS -> l.week > 0 || l.today > 0
        AppsCategory.SCREEN_OFF -> l.packageName in settings.screenOffBlockedApps
        AppsCategory.BLOCKED -> modeOf(settings, l.packageName) == AppMode.BLOCKED
        AppsCategory.WIFI_ONLY -> modeOf(settings, l.packageName) == AppMode.WIFI_ONLY
        AppsCategory.BYPASS -> modeOf(settings, l.packageName) == AppMode.BYPASS
        AppsCategory.ALL -> showSystem || !l.system || modeOf(settings, l.packageName) != AppMode.FILTERED || l.packageName in settings.screenOffBlockedApps
    }
    val userLines = remember(lines, showSystem) { lines.filter { showSystem || !it.system } }
    val groupCounts = remember(userLines) {
        io.github.jack4b.shield.engine.apps.AppGroup.entries.associateWith { g ->
            userLines.count { it.group == g && isRealPackage(it.packageName) }
        }
    }
    val comparator = remember(sort, data.trackers) {
        when (sort) {
            AppsSort.MOST_BLOCKED -> compareByDescending<AppLine> { it.week }.thenByDescending { it.today }.thenBy { it.label.lowercase() }
            AppsSort.NAME -> compareBy<AppLine> { it.label.lowercase() }
            AppsSort.MOST_TRACKERS -> compareByDescending<AppLine> { data.trackers[it.packageName]?.trackers?.size ?: -1 }
                .thenByDescending { it.week }
                .thenBy { it.label.lowercase() }
        }
    }
    val visible = lines
        .filter { inCategory(it, category) }
        .filter { selectedGroup == null || it.group == selectedGroup }
        .filter { query.isBlank() || it.label.contains(query.trim(), true) || it.packageName.contains(query.trim(), true) }
        .sortedWith(comparator)
    val max = visible.maxOfOrNull { maxOf(it.week, it.today) }?.coerceAtLeast(1) ?: 1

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
        // 1. Filtry stanu (Z trackerami, Zgaszony ekran, Bez internetu, Tylko Wi-Fi, Bez filtra, Wszystkie)
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                AppsCategory.entries.forEach { c ->
                    val n = if (c == AppsCategory.ALL) null else lines.count { inCategory(it, c) }
                    FilterChip(
                        selected = category == c,
                        onClick = { category = c },
                        label = { Text(if (n == null) stringResource(c.label) else stringResource(R.string.chip_count, stringResource(c.label), n)) },
                    )
                }
                if (category == AppsCategory.ALL) {
                    FilterChip(selected = showSystem, onClick = { showSystem = !showSystem }, label = { Text(stringResource(R.string.netl_4)) })
                }
            }
        }
        // 2. Kategorie tematyczne (Zakupy, Społecznościowe, Gry, Wideo i muzyka, Wiadomości…) — do hurtowego blokowania
        val availableGroups = io.github.jack4b.shield.engine.apps.AppGroup.entries.filter { (groupCounts[it] ?: 0) > 0 || it == selectedGroup }
        if (availableGroups.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    io.github.jack4b.shield.ui.components.TechLabel(stringResource(R.string.net_groups_header))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        FilterChip(
                            selected = selectedGroup == null,
                            onClick = { selectedGroupName = null },
                            label = { Text(stringResource(R.string.grp_all)) },
                        )
                        availableGroups.forEach { g ->
                            val cnt = groupCounts[g] ?: 0
                            FilterChip(
                                selected = selectedGroup == g,
                                onClick = {
                                    if (selectedGroup == g) {
                                        selectedGroupName = null
                                    } else {
                                        selectedGroupName = g.name
                                        // Po wyborze kategorii (np. Zakupy) pokazujemy wszystkie apki tej kategorii, żeby można było je hurtowo zablokować.
                                        if (category != AppsCategory.ALL && category != AppsCategory.SCREEN_OFF) {
                                            category = AppsCategory.ALL
                                        }
                                    }
                                },
                                label = { Text(stringResource(R.string.chip_count, stringResource(appGroupLabelRes(g)), cnt)) },
                            )
                        }
                    }
                }
            }
        }
        // 3. Hurtowa akcja 1-tap „Blokuj przy zgaszonym ekranie” dla wybranej kategorii tematycznej
        if (selectedGroup != null) {
            val eligible = visible.filter {
                isRealPackage(it.packageName) &&
                    modeOf(settings, it.packageName).let { m -> m != AppMode.BYPASS && m != AppMode.BLOCKED }
            }
            if (eligible.isNotEmpty()) {
                item {
                    BulkScreenOffCard(
                        group = selectedGroup,
                        eligible = eligible,
                        screenOffBlocked = settings.screenOffBlockedApps,
                        onBulkScreenOff = actions.apps.onBulkScreenOff,
                    )
                }
            }
        }
        // 4. Sortowanie listy (Najwięcej blokad / A–Z / Trackery)
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                io.github.jack4b.shield.ui.components.TechLabel(stringResource(R.string.sort_label))
                AppsSort.entries.forEach { sOpt ->
                    FilterChip(
                        selected = sort == sOpt,
                        onClick = { sort = sOpt },
                        label = { Text(stringResource(sOpt.label)) },
                    )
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
                    AppsCategory.SCREEN_OFF -> stringResource(R.string.netl_screen_off_hint)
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
                val screenOffOn = l.packageName in settings.screenOffBlockedApps
                val canScreenOff = isRealPackage(l.packageName) && mode != AppMode.BYPASS && mode != AppMode.BLOCKED
                AppLineRow(
                    l = l,
                    mode = mode,
                    tempUntil = settings.tempExcluded[l.packageName],
                    max = max,
                    showBar = sort == AppsSort.MOST_BLOCKED || category == AppsCategory.TRACKERS,
                    quiet = quietNow.firstOrNull { isRealPackage(l.packageName) && mode != AppMode.BYPASS && it.cuts(l.packageName, l.system) }?.name,
                    autoBanking = settings.isAutoExcludedBanking(l.packageName),
                    screenOffBlocked = screenOffOn,
                    trackerResult = data.trackers[l.packageName],
                    onToggleScreenOff = if (canScreenOff) ({ actions.apps.onScreenOff(l.packageName, !screenOffOn) }) else null,
                    onToggleInternet = if (isRealPackage(l.packageName)) {
                        { actions.apps.onMode(l.packageName, if (mode == AppMode.BLOCKED) AppMode.FILTERED else AppMode.BLOCKED) }
                    } else null,
                ) { actions.onOpenApp(l.packageName) }
            }
        }
    }
}

/** Karta hurtowego blokowania przy zgaszonym ekranie dla wybranej kategorii (np. Zakupy: Allegro, AliExpress, Temu…). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BulkScreenOffCard(
    group: io.github.jack4b.shield.engine.apps.AppGroup,
    eligible: List<AppLine>,
    screenOffBlocked: Set<String>,
    onBulkScreenOff: (Collection<String>, Boolean) -> Unit,
) {
    val s = ShieldTheme.status
    val pkgs = eligible.map { it.packageName }
    val blockedCount = pkgs.count { it in screenOffBlocked }
    val unblockedPkgs = pkgs.filter { it !in screenOffBlocked }
    val blockedPkgs = pkgs.filter { it in screenOffBlocked }
    val preview = eligible.take(4).joinToString(", ") { it.label } +
        if (eligible.size > 4) " +" + (eligible.size - 4) else ""
    val sensitive = group == io.github.jack4b.shield.engine.apps.AppGroup.MESSAGING ||
        group == io.github.jack4b.shield.engine.apps.AppGroup.BANKING

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (blockedCount == pkgs.size) s.safe.content.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                IconBubble(
                    Icons.Rounded.Bedtime,
                    size = 38,
                    container = if (blockedCount > 0) s.suspicious.container else MaterialTheme.colorScheme.primaryContainer,
                    content = if (blockedCount > 0) s.suspicious.onContainer else MaterialTheme.colorScheme.primary,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.bulk_screenoff_title, stringResource(appGroupLabelRes(group)), eligible.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(preview, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (sensitive) {
                Text(
                    stringResource(R.string.bulk_screenoff_warn),
                    style = MaterialTheme.typography.bodySmall,
                    color = s.suspicious.content,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (unblockedPkgs.isNotEmpty()) {
                    androidx.compose.material3.FilledTonalButton(onClick = { onBulkScreenOff(unblockedPkgs, true) }) {
                        Text(stringResource(R.string.bulk_screenoff_block_btn, unblockedPkgs.size))
                    }
                }
                if (blockedPkgs.isNotEmpty()) {
                    OutlinedButton(onClick = { onBulkScreenOff(blockedPkgs, false) }) {
                        Text(stringResource(R.string.bulk_screenoff_unblock_btn, blockedPkgs.size))
                    }
                }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppLineRow(
    l: AppLine,
    mode: AppMode,
    tempUntil: Long?,
    max: Int,
    showBar: Boolean,
    quiet: String? = null,
    autoBanking: Boolean = false,
    screenOffBlocked: Boolean = false,
    trackerResult: io.github.jack4b.shield.data.privacy.CachedTrackerResult? = null,
    onToggleScreenOff: (() -> Unit)? = null,
    onToggleInternet: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val s = ShieldTheme.status
    val until = tempUntil?.takeIf { it > System.currentTimeMillis() }
    val countMax = maxOf(l.week, l.today)
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable(onClickLabel = stringResource(R.string.hist_17), onClick = onClick).padding(horizontal = Spacing.l, vertical = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            io.github.jack4b.shield.data.apps.AppIcon(l.packageName, 36.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(l.label, style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (l.week > 0 || l.today > 0) stringResource(R.string.net_app_counts, NetworkInsights.fmt(l.today), NetworkInsights.fmt(l.week)) else stringResource(R.string.netl_15),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (showBar && countMax > 0) Bar(countMax / max.toFloat(), s.danger.content)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    when {
                        until != null -> Pill(stringResource(R.string.unblocked_until, SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(until))), s.suspicious)
                        mode == AppMode.BLOCKED -> Pill(stringResource(mode.label), s.danger)
                        mode == AppMode.WIFI_ONLY -> Pill(stringResource(mode.label), s.safe)
                        quiet != null -> Pill(stringResource(R.string.netl_11), s.suspicious)
                        autoBanking -> Pill(stringResource(R.string.bank_pill_auto), s.safe)
                        mode == AppMode.BYPASS -> Pill(stringResource(mode.label), s.suspicious)
                        else -> Unit
                    }
                    if (screenOffBlocked && mode != AppMode.BLOCKED && mode != AppMode.BYPASS) {
                        Pill(stringResource(R.string.cat_screen_off), s.suspicious)
                    }
                }
            }
            trackerResult?.let { tr ->
                io.github.jack4b.shield.feature.scan.PrivacyGradeBadge(tr.grade)
            }
            if (onToggleScreenOff != null) {
                IconButton(onClick = onToggleScreenOff) {
                    Icon(
                        Icons.Rounded.Bedtime,
                        stringResource(if (screenOffBlocked) R.string.screenoff_disable_desc else R.string.screenoff_enable_desc, l.label),
                        tint = if (screenOffBlocked) s.suspicious.content else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    )
                }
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
