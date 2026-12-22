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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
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
        contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.m, bottom = Spacing.m + io.github.jack4b.shield.ui.components.LocalBarSpace.current),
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
                allowed = data.state.settings.isUserAllowed(d.first),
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
    io.github.jack4b.shield.engine.apps.AppGroup.DELIVERY_FOOD -> R.string.grp_delivery_food
    io.github.jack4b.shield.engine.apps.AppGroup.SOCIAL -> R.string.grp_social
    io.github.jack4b.shield.engine.apps.AppGroup.MESSAGING -> R.string.grp_messaging
    io.github.jack4b.shield.engine.apps.AppGroup.MEDIA -> R.string.grp_media
    io.github.jack4b.shield.engine.apps.AppGroup.GAMES -> R.string.grp_games
    io.github.jack4b.shield.engine.apps.AppGroup.NEWS -> R.string.grp_news
    io.github.jack4b.shield.engine.apps.AppGroup.TRAVEL_MAPS -> R.string.grp_travel_maps
    io.github.jack4b.shield.engine.apps.AppGroup.BANKING -> R.string.grp_banking
    io.github.jack4b.shield.engine.apps.AppGroup.FINANCE_CRYPTO -> R.string.grp_finance_crypto
    io.github.jack4b.shield.engine.apps.AppGroup.BROWSERS_EMAIL -> R.string.grp_browsers_email
    io.github.jack4b.shield.engine.apps.AppGroup.SMART_HOME -> R.string.grp_smart_home
    io.github.jack4b.shield.engine.apps.AppGroup.WORK_CLOUD -> R.string.grp_work_cloud
    io.github.jack4b.shield.engine.apps.AppGroup.HEALTH_SPORT -> R.string.grp_health_sport
    io.github.jack4b.shield.engine.apps.AppGroup.PHOTO_TOOLS -> R.string.grp_photo_tools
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

/**
 * Zwraca pakiety do wyświetlenia w zakładce Sieć → Aplikacje:
 * - gdy [installed] jest załadowane: wyłącznie aktualnie zainstalowane aplikacje (+ ewentualny zbiorczy ruch „?”/„uid:…”);
 *   odinstalowane pakiety z 7-dniowej historii DNS są odfiltrowywane.
 * - gdy [installed] == null (pierwsze indeksowanie): tymczasowo pakiety z historii tygodnia.
 */
internal fun activeAppPackages(installed: Set<String>?, weekPackages: Set<String>): Set<String> {
    if (installed == null) return weekPackages
    val out = LinkedHashSet<String>(installed.size + 2)
    out.addAll(installed)
    for (pkg in weekPackages) {
        if (!isRealPackage(pkg)) out.add(pkg)
    }
    return out
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun AppsTab(data: NetworkData, actions: NetworkActions) {
    val settings = data.state.settings
    val weeks = remember(data.week) { NetworkInsights.apps(data.week).associateBy { it.packageName } }
    val liveToday = data.state.appsToday
    var category by rememberSaveable { mutableStateOf(AppsCategory.ALL) }
    var selectedGroupName by rememberSaveable { mutableStateOf<String?>(null) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    val selectedGroup = selectedGroupName?.let { runCatching { io.github.jack4b.shield.engine.apps.AppGroup.valueOf(it) }.getOrNull() }
    var sort by rememberSaveable { mutableStateOf(AppsSort.MOST_BLOCKED) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    var shown by rememberSaveable(category, selectedGroupName, favoritesOnly, sort, query, showSystem) { mutableIntStateOf(PAGE) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var filterSheetOpen by remember { mutableStateOf(false) }

    val installed = remember(data.apps) { data.apps?.associateBy { it.packageName } }
    val unknownLabel = stringResource(R.string.unknown_app)
    val lines = remember(installed, weeks, liveToday, unknownLabel) {
        val pkgs = activeAppPackages(installed?.keys, weeks.keys)
        pkgs.map { pkg ->
            val a = installed?.get(pkg)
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
    val favoriteCount = remember(lines, settings.favoriteApps) {
        lines.count { it.packageName in settings.favoriteApps }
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
        .filter { !favoritesOnly || it.packageName in settings.favoriteApps }
        .filter { selectedGroup == null || favoritesOnly || it.group == selectedGroup }
        .filter { query.isBlank() || it.label.contains(query.trim(), true) || it.packageName.contains(query.trim(), true) }
        .sortedWith(comparator)
    val max = visible.maxOfOrNull { maxOf(it.week, it.today) }?.coerceAtLeast(1) ?: 1
    val activeFilters = (if (category != AppsCategory.ALL) 1 else 0) + (if (showSystem) 1 else 0)

    val orphanedCount = remember(installed, settings) {
        installed?.keys?.let { settings.orphanedAppCount(it) } ?: 0
    }

    if (filterSheetOpen) {
        AppsFilterSheet(
            category = category,
            showSystem = showSystem,
            counts = AppsCategory.entries.associateWith { c ->
                if (c == AppsCategory.ALL) null else lines.count { inCategory(it, c) }
            },
            orphanedCount = orphanedCount,
            onCleanOrphaned = {
                filterSheetOpen = false
                actions.onCleanOrphanedRules()
            },
            onSelectCategory = { category = it },
            onShowSystem = { showSystem = it },
            onClear = {
                category = AppsCategory.ALL
                showSystem = false
            },
            onOpenSchedule = {
                filterSheetOpen = false
                actions.onOpenSchedule()
            },
            onOpenTrackerRadar = {
                filterSheetOpen = false
                actions.onOpenTrackerRadar()
            },
            onDismiss = { filterSheetOpen = false },
        )
    }

    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = data.refreshingApps,
        onRefresh = actions.onRefreshApps,
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(
        contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = Spacing.m + io.github.jack4b.shield.ui.components.LocalBarSpace.current),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
        modifier = Modifier.fillMaxSize(),
    ) {
        // 1. Zwarty pasek narzędzi (1 wiersz): Szukaj + Odśwież + Sortuj + Filtry (Bottom Sheet)
        item(key = "toolbar") {
            AppsToolbar(
                query = query,
                onQuery = { query = it },
                sort = sort,
                sortMenuOpen = sortMenuOpen,
                onSortMenu = { sortMenuOpen = it },
                onSort = { sort = it; sortMenuOpen = false },
                activeFilters = activeFilters,
                onOpenFilters = { filterSheetOpen = true },
                refreshing = data.refreshingApps,
                onRefresh = actions.onRefreshApps,
            )
        }
        // 2. Jednowierszowy, przewijany poziomo pasek kategorii tematycznych (posortowany od najliczniejszych, Inne na końcu) + Ulubione
        val availableGroups = io.github.jack4b.shield.engine.apps.AppGroup.entries
            .filter { (groupCounts[it] ?: 0) > 0 || it == selectedGroup }
            .sortedWith(
                compareBy<io.github.jack4b.shield.engine.apps.AppGroup> { it == io.github.jack4b.shield.engine.apps.AppGroup.OTHER }
                    .thenByDescending { groupCounts[it] ?: 0 },
            )
        if (availableGroups.isNotEmpty() || favoriteCount > 0) {
            item(key = "categories") {
                androidx.compose.foundation.lazy.LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item(key = "all") {
                        val totalReal = userLines.count { isRealPackage(it.packageName) }
                        FilterChip(
                            selected = selectedGroup == null && !favoritesOnly,
                            onClick = {
                                selectedGroupName = null
                                favoritesOnly = false
                            },
                            label = {
                                Text(
                                    if (totalReal > 0) stringResource(R.string.chip_count, stringResource(R.string.grp_all), totalReal)
                                    else stringResource(R.string.grp_all),
                                )
                            },
                        )
                    }
                    if (favoriteCount > 0) {
                        item(key = "fav") {
                            FilterChip(
                                selected = favoritesOnly,
                                onClick = {
                                    favoritesOnly = !favoritesOnly
                                    if (favoritesOnly) selectedGroupName = null
                                },
                                label = { Text(stringResource(R.string.chip_count, stringResource(R.string.net_apps_fav_chip), favoriteCount)) },
                            )
                        }
                    }
                    items(availableGroups, key = { it.name }) { g ->
                        val cnt = groupCounts[g] ?: 0
                        FilterChip(
                            selected = selectedGroup == g && !favoritesOnly,
                            onClick = {
                                favoritesOnly = false
                                selectedGroupName = if (selectedGroup == g) null else g.name
                            },
                            label = { Text(stringResource(R.string.chip_count, stringResource(appGroupLabelRes(g)), cnt)) },
                        )
                    }
                }
            }
        }
        // 3. Kontekstowy pasek masowych akcji dla wybranej kategorii (Zgaszony ekran, Tylko Wi-Fi, Omiń filtr, Shizuku)
        if (selectedGroup != null && !favoritesOnly) {
            val categoryApps = visible.filter { isRealPackage(it.packageName) }
            val eligible = categoryApps.filter {
                modeOf(settings, it.packageName).let { m -> m != AppMode.BYPASS && m != AppMode.BLOCKED }
            }
            if (categoryApps.isNotEmpty()) {
                item(key = "bulk_screen_off") {
                    BulkScreenOffBar(
                        group = selectedGroup,
                        eligible = eligible,
                        allCategoryApps = categoryApps,
                        screenOffBlocked = settings.screenOffBlockedApps,
                        cellularBlocked = settings.cellularBlockedApps,
                        excludedApps = settings.excludedApps,
                        onBulkScreenOff = actions.apps.onBulkScreenOff,
                        onBulkWifiOnly = actions.apps.onBulkWifiOnly,
                        onBulkBypass = actions.apps.onBulkBypass,
                        shizukuReady = data.shizukuReady,
                        onShizukuSleep = actions.onShizukuSleepCategory,
                    )
                }
            }
        }
        // 4. Informacja o aktywnych filtrach ze stanu (widoczna tylko gdy użytkownik zawęził listę)
        if (activeFilters > 0) {
            item(key = "active_filter_bar") {
                val parts = buildList {
                    if (category != AppsCategory.ALL) add(stringResource(category.label))
                    if (showSystem) add(stringResource(R.string.netl_4))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
                ) {
                    Text(
                        stringResource(R.string.net_apps_filter_active, parts.joinToString(" · ")),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.material3.TextButton(
                        onClick = {
                            category = AppsCategory.ALL
                            showSystem = false
                        },
                        contentPadding = PaddingValues(horizontal = Spacing.s, vertical = 0.dp),
                    ) {
                        Text(stringResource(R.string.net_apps_filter_clear))
                    }
                }
            }
        }
        // 5. Lista aplikacji — widoczna od razu nad linią zgięcia!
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
}

/** Zwarty pasek: pole wyszukiwania + odśwież + przycisk sortowania z menu + przycisk filtrów (otwiera Bottom Sheet). */
@Composable
private fun AppsToolbar(
    query: String,
    onQuery: (String) -> Unit,
    sort: AppsSort,
    sortMenuOpen: Boolean,
    onSortMenu: (Boolean) -> Unit,
    onSort: (AppsSort) -> Unit,
    activeFilters: Int,
    onOpenFilters: () -> Unit,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        modifier = Modifier.fillMaxWidth(),
    ) {
        androidx.compose.foundation.text.BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(scheme.primary),
            modifier = Modifier.weight(1f),
            decorationBox = { field ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = scheme.surfaceContainer,
                    border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Search, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    stringResource(R.string.net_apps_search_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                            }
                            field()
                        }
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQuery("") }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    Icons.Rounded.Close,
                                    stringResource(R.string.net_apps_clear_search),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            },
        )
        Surface(
            onClick = onRefresh,
            enabled = !refreshing,
            shape = MaterialTheme.shapes.large,
            color = scheme.surfaceContainer,
            border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.size(48.dp),
        ) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                if (refreshing) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        androidx.compose.material.icons.Icons.Rounded.Refresh,
                        stringResource(R.string.net_apps_refresh_desc),
                        tint = scheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        androidx.compose.foundation.layout.Box {
            Surface(
                onClick = { onSortMenu(true) },
                shape = MaterialTheme.shapes.large,
                color = if (sort != AppsSort.MOST_BLOCKED) scheme.primaryContainer else scheme.surfaceContainer,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (sort != AppsSort.MOST_BLOCKED) scheme.primary.copy(alpha = 0.45f) else scheme.outlineVariant,
                ),
                modifier = Modifier.size(48.dp),
            ) {
                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Sort,
                        stringResource(R.string.net_apps_sort_desc),
                        tint = if (sort != AppsSort.MOST_BLOCKED) scheme.primary else scheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            androidx.compose.material3.DropdownMenu(
                expanded = sortMenuOpen,
                onDismissRequest = { onSortMenu(false) },
            ) {
                AppsSort.entries.forEach { opt ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(stringResource(opt.label)) },
                        trailingIcon = if (sort == opt) {
                            { Icon(Icons.Rounded.Check, null, tint = scheme.primary) }
                        } else null,
                        onClick = { onSort(opt) },
                    )
                }
            }
        }
        Surface(
            onClick = onOpenFilters,
            shape = MaterialTheme.shapes.large,
            color = if (activeFilters > 0) scheme.primaryContainer else scheme.surfaceContainer,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (activeFilters > 0) scheme.primary.copy(alpha = 0.45f) else scheme.outlineVariant,
            ),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                Icon(
                    Icons.Rounded.Tune,
                    stringResource(R.string.net_apps_filter_desc),
                    tint = if (activeFilters > 0) scheme.primary else scheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
                if (activeFilters > 0) {
                    Text(
                        activeFilters.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** Wysuwany arkusz filtrów stanu (Bottom Sheet) dla zakładki Sieć → Aplikacje. */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AppsFilterSheet(
    category: AppsCategory,
    showSystem: Boolean,
    counts: Map<AppsCategory, Int?>,
    orphanedCount: Int = 0,
    onCleanOrphaned: () -> Unit = {},
    onSelectCategory: (AppsCategory) -> Unit,
    onShowSystem: (Boolean) -> Unit,
    onClear: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenTrackerRadar: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.xxl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.net_apps_filter_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (category != AppsCategory.ALL || showSystem) {
                    androidx.compose.material3.TextButton(onClick = onClear) {
                        Text(stringResource(R.string.net_apps_filter_clear))
                    }
                }
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.net_apps_filter_done))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                io.github.jack4b.shield.ui.components.TechLabel(stringResource(R.string.net_apps_filter_status))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    AppsCategory.entries.forEach { c ->
                        val n = counts[c]
                        FilterChip(
                            selected = category == c,
                            onClick = { onSelectCategory(c) },
                            label = { Text(if (n == null) stringResource(c.label) else stringResource(R.string.chip_count, stringResource(c.label), n)) },
                        )
                    }
                }
            }
            io.github.jack4b.shield.ui.components.GroupCard {
                io.github.jack4b.shield.ui.components.SwitchRow(
                    title = stringResource(R.string.netl_4),
                    subtitle = null,
                    checked = showSystem,
                    onCheckedChange = onShowSystem,
                )
            }
            if (orphanedCount > 0) {
                val scheme = MaterialTheme.colorScheme
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = scheme.surfaceContainerHigh,
                    border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                        modifier = Modifier.padding(Spacing.m),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.orphan_clean_title, orphanedCount), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.orphan_clean_sub), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = onCleanOrphaned,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(stringResource(R.string.orphan_clean_btn), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onOpenSchedule, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.netl_11))
                }
                OutlinedButton(onClick = onOpenTrackerRadar, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.tr_title))
                }
            }
        }
    }
}

/** Zwarty pasek masowych akcji dla wybranej kategorii: Zgaszony ekran, Tylko Wi-Fi, Omiń filtr i Shizuku. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BulkScreenOffBar(
    group: io.github.jack4b.shield.engine.apps.AppGroup,
    eligible: List<AppLine>,
    allCategoryApps: List<AppLine> = eligible,
    screenOffBlocked: Set<String>,
    cellularBlocked: Set<String> = emptySet(),
    excludedApps: Set<String> = emptySet(),
    onBulkScreenOff: (Collection<String>, Boolean) -> Unit,
    onBulkWifiOnly: (Collection<String>, Boolean) -> Unit = { _, _ -> },
    onBulkBypass: (Collection<String>, Boolean) -> Unit = { _, _ -> },
    shizukuReady: Boolean = false,
    onShizukuSleep: (Collection<String>) -> Unit = {},
) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val pkgs = eligible.map { it.packageName }
    val allPkgs = allCategoryApps.map { it.packageName }
    val blockedCount = pkgs.count { it in screenOffBlocked }
    val unblockedPkgs = pkgs.filter { it !in screenOffBlocked }
    val notWifiOnlyPkgs = allPkgs.filter { it !in cellularBlocked }
    val notBypassPkgs = allPkgs.filter { it !in excludedApps }
    val sensitive = group == io.github.jack4b.shield.engine.apps.AppGroup.MESSAGING ||
        group == io.github.jack4b.shield.engine.apps.AppGroup.BANKING

    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.primaryContainer.copy(alpha = 0.55f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (unblockedPkgs.isEmpty() && pkgs.isNotEmpty()) s.safe.content.copy(alpha = 0.45f) else scheme.primary.copy(alpha = 0.35f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                Icon(
                    Icons.Rounded.Bedtime,
                    null,
                    tint = if (blockedCount > 0) s.suspicious.content else scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.bulk_screenoff_title, stringResource(appGroupLabelRes(group)), allCategoryApps.size),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (pkgs.isNotEmpty()) {
                        Text(
                            stringResource(R.string.bulk_screenoff_status, blockedCount, pkgs.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (pkgs.isNotEmpty()) {
                    if (unblockedPkgs.isNotEmpty()) {
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { onBulkScreenOff(unblockedPkgs, true) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(stringResource(R.string.bulk_screenoff_all_btn, unblockedPkgs.size), maxLines = 1, softWrap = false)
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onBulkScreenOff(pkgs, false) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(stringResource(R.string.bulk_screenoff_clear_btn), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (notWifiOnlyPkgs.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onBulkWifiOnly(notWifiOnlyPkgs, true) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(stringResource(R.string.bulk_wifi_only_btn, notWifiOnlyPkgs.size), maxLines = 1, softWrap = false)
                    }
                } else {
                    OutlinedButton(
                        onClick = { onBulkWifiOnly(allPkgs, false) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(stringResource(R.string.bulk_wifi_clear_btn), maxLines = 1, softWrap = false)
                    }
                }
                if (notBypassPkgs.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onBulkBypass(notBypassPkgs, true) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(stringResource(R.string.bulk_bypass_btn, notBypassPkgs.size), maxLines = 1, softWrap = false)
                    }
                } else {
                    OutlinedButton(
                        onClick = { onBulkBypass(allPkgs, false) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(stringResource(R.string.bulk_bypass_clear_btn), maxLines = 1, softWrap = false)
                    }
                }
            }
            if (shizukuReady && !sensitive && pkgs.isNotEmpty()) {
                OutlinedButton(
                    onClick = { onShizukuSleep(pkgs) },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(stringResource(R.string.shizuku_sleep_cat_btn))
                }
            }
            if (sensitive) {
                Text(
                    stringResource(R.string.bulk_screenoff_warn),
                    style = MaterialTheme.typography.bodySmall,
                    color = s.suspicious.content,
                )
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
internal fun TrackerRadarBanner(scannedCount: Int, onOpen: () -> Unit) {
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
