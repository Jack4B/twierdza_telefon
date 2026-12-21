package io.github.jack4b.shield.feature.network

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShieldMoon
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.role
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.AppContainer
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AppWeek
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.data.adblock.Insight
import io.github.jack4b.shield.data.adblock.NetworkInsights
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.feature.adblock.AdblockLogContent
import io.github.jack4b.shield.feature.adblock.AdblockUiState
import io.github.jack4b.shield.feature.adblock.AdblockViewModel
import io.github.jack4b.shield.feature.adblock.AppEntry
import io.github.jack4b.shield.feature.adblock.AppMode
import io.github.jack4b.shield.feature.adblock.AppsActions
import io.github.jack4b.shield.feature.adblock.LogActions
import io.github.jack4b.shield.feature.adblock.TodayCard
import io.github.jack4b.shield.feature.adblock.WeekCard
import io.github.jack4b.shield.feature.adblock.toEntry
import androidx.compose.runtime.LaunchedEffect
import io.github.jack4b.shield.feature.adblock.rememberPinGate
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.components.TopLevelScaffold
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class NetworkTab(@androidx.annotation.StringRes val label: Int) { OVERVIEW(R.string.net_tab_overview), DOMAINS(R.string.net_tab_domains), APPS(R.string.net_tab_apps), LOG(R.string.net_tab_log) }

/** Dane sekcji Sieć: stan blokera (na żywo), 7 i 30 dni raportu (dziś na żywo), lista aplikacji i wyniki Tracker Radar. */
data class NetworkData(
    val state: AdblockUiState = AdblockUiState(),
    val week: List<DayReport> = emptyList(),
    val apps: List<AppEntry>? = null,
    val trackers: Map<String, io.github.jack4b.shield.data.privacy.CachedTrackerResult> = emptyMap(),
    val shizukuReady: Boolean = false,
    val refreshingApps: Boolean = false,
    val month: List<DayReport> = emptyList(),
)

data class NetworkActions(
    val onOpenBlocker: () -> Unit = {},
    /** 1-tap uruchomienie blokera z karty stanu na ekranie Sieć. */
    val onQuickEnable: (() -> Unit)? = null,
    val onOpenApp: (String) -> Unit = {},
    val onOpenSchedule: () -> Unit = {},
    val onOpenLists: () -> Unit = {},
    val onOpenFamily: () -> Unit = {},
    val onOpenTrackerRadar: () -> Unit = {},
    val onPause: () -> Unit = {},
    val onPause5m: () -> Unit = {},
    val onResume: () -> Unit = {},
    val onAllowDomain: (String) -> Unit = {},
    val onAllowDomainInApp: (String, String) -> Unit = { _, _ -> },
    /** „Dlaczego zablokowana?” dla domeny (opcjonalnie w kontekście aplikacji). */
    val onExplain: (DomainTarget) -> Unit = {},
    /** Ulubione aplikacje: dodaj / usuń. */
    val onFavorite: (String, Boolean) -> Unit = { _, _ -> },
    val onExcludeBankingApps: (Boolean) -> Unit = {},
    val onToggleBankingApp: (String, Boolean) -> Unit = { _, _ -> },
    val onStartBankingMode: () -> Unit = {},
    val onResumeBankingMode: () -> Unit = {},
    val onDismissAnomaly: () -> Unit = {},
    val onBlockAnomalyApp: (String) -> Unit = {},
    val onTrustWifi: (String) -> Unit = {},
    val onApplyTravelProfile: () -> Unit = {},
    val onCleanOrphanedRules: () -> Unit = {},
    val onShareSummary: (String) -> Unit = {},
    val onShizukuSleepCategory: (Collection<String>) -> Unit = {},
    val onStats: (Boolean) -> Unit = {},
    val onClearStats: () -> Unit = {},
    /** Ręczne odświeżenie katalogu zainstalowanych aplikacji (przycisk + Pull-to-Refresh). */
    val onRefreshApps: () -> Unit = {},
    val log: LogActions = LogActions(),
    val apps: AppsActions = AppsActions(),
)

/**
 * Sieć — osobna sekcja dolnego paska: analityka (Przegląd), zapora aplikacji (Aplikacje) i Dziennik.
 * Ustawienia samego blokera (listy, DNS, tryb rodzinny) zostają na ekranie Bloker reklam.
 */
@Composable
fun NetworkScreen(
    initialTab: Int = 0,
    onOpenBlocker: () -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenSchedule: () -> Unit = {},
    onOpenLists: () -> Unit = {},
    onOpenFamily: () -> Unit = {},
    onOpenTrackerRadar: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val c = context.appContainer
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val appSettings by c.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.settings.AppSettings())
    val easyMode = appSettings.isEasy
    val trackers by c.trackerRadar.results.collectAsStateWithLifecycle()
    val shizukuStatus by c.shizukuManager.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var refreshingApps by remember { mutableStateOf(false) }
    val month = rememberLiveDays(c, reload, 30)
    val week = remember(month) { month.takeLast(7) }
    val catalog by c.appCatalog.apps.collectAsStateWithLifecycle()
    fun refreshApps(userInitiated: Boolean) {
        if (refreshingApps) return
        scope.launch {
            refreshingApps = true
            val before = c.appCatalog.apps.value?.mapTo(HashSet()) { it.packageName }
            try {
                val fresh = runCatching { c.appCatalog.refresh(force = userInitiated) }.getOrNull()
                if (userInitiated && fresh != null) {
                    val after = fresh.mapTo(HashSet()) { it.packageName }
                    runCatching { c.trackerRadar.pruneUninstalled(after) }
                    val removed = if (before != null) (before - after).size else 0
                    val msg = if (removed > 0) {
                        context.getString(R.string.net_apps_refreshed_removed, removed)
                    } else {
                        context.getString(R.string.net_apps_refreshed_ok)
                    }
                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                }
            } finally {
                refreshingApps = false
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { c.appCatalog.refresh() } }
    // Po powrocie do aplikacji (np. po odinstalowaniu gry w systemie) automatycznie usuń zniknięte aplikacje.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        scope.launch { runCatching { c.appCatalog.refresh() } }
        onPauseOrDispose {}
    }
    val apps = remember(catalog) { catalog?.map { it.toEntry() } }
    val (gate, pinDialog) = rememberPinGate(state.settings.family)
    pinDialog()
    var tab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, NetworkTab.entries.lastIndex)) }
    val activeTab = if (easyMode && tab != NetworkTab.OVERVIEW.ordinal && tab != NetworkTab.APPS.ordinal) {
        NetworkTab.OVERVIEW
    } else {
        NetworkTab.entries[tab]
    }
    val appActions = rememberAppModeActions(state.settings, gate)
    val (explain, domainSheet) = rememberDomainInfo(state.settings, gate)
    domainSheet()
    var pendingTrustWifi by remember { mutableStateOf<String?>(null) }
    pendingTrustWifi?.let { netId ->
        val isTechOnly = netId.startsWith("Wi-Fi ", ignoreCase = true)
        io.github.jack4b.shield.feature.adblock.TrustedWifiDialog(
            initial = io.github.jack4b.shield.data.adblock.TrustedWifiEntry(
                id = netId,
                ssid = if (isTechOnly) "" else netId,
            ),
            onDismiss = { pendingTrustWifi = null },
            onSave = { id, ssid, note, replaceRaw ->
                vm.saveTrustedWifi(id, ssid, note, replaceRaw)
                val label = io.github.jack4b.shield.data.adblock.TrustedWifiEntry(id, ssid, note).displayLabel()
                android.widget.Toast.makeText(context, context.getString(R.string.wg_trusted_toast, label), android.widget.Toast.LENGTH_SHORT).show()
                pendingTrustWifi = null
            },
        )
    }
    NetworkContent(
        data = NetworkData(
            state = state,
            week = week,
            apps = apps,
            trackers = trackers,
            shizukuReady = shizukuStatus is io.github.jack4b.shield.data.shizuku.ShizukuStatus.Ready,
            refreshingApps = refreshingApps,
            month = month,
        ),
        tab = activeTab,
        onTab = { tab = it.ordinal },
        easyMode = easyMode,
        actions = NetworkActions(
            onOpenBlocker = onOpenBlocker,
            onQuickEnable = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                runCatching { context.startActivity(io.github.jack4b.shield.feature.adblock.VpnResumeActivity.intent(context)) }
            },
            onOpenApp = onOpenApp,
            onOpenSchedule = onOpenSchedule,
            onOpenLists = onOpenLists,
            onOpenFamily = onOpenFamily,
            onOpenTrackerRadar = onOpenTrackerRadar,
            onPause = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                vm.pause(60)
            },
            onPause5m = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                gate.guard { vm.pause(5) }
            },
            onResume = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                vm.resume()
            },
            onAllowDomain = { d -> gate.guard { vm.addDomain(d, false) } },
            onAllowDomainInApp = { pkg, d -> gate.guard { vm.allowDomainInApp(pkg, d) } },
            onExplain = explain,
            onFavorite = { pkg, on -> scope.launch { c.adblockRepository.setFavorite(pkg, on) } },
            onExcludeBankingApps = { on -> if (on) gate.guard { vm.setExcludeBankingApps(true) } else vm.setExcludeBankingApps(false) },
            onToggleBankingApp = { pkg, bypass ->
                if (bypass) gate.guard { vm.setBankingForceFiltered(pkg, false) }
                else vm.setBankingForceFiltered(pkg, true)
            },
            onStartBankingMode = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                gate.guard { vm.startBankingMode(context, 5) }
            },
            onResumeBankingMode = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                vm.resumeBankingMode(context)
            },
            onDismissAnomaly = vm::dismissAnomalyAlert,
            onBlockAnomalyApp = { pkg ->
                vm.blockApp(pkg)
                vm.dismissAnomalyAlert()
            },
            onTrustWifi = { netId -> pendingTrustWifi = netId },
            onApplyTravelProfile = {
                scope.launch {
                    c.profileManager.applyProfile(io.github.jack4b.shield.engine.backup.ProtectionProfile.TRAVEL)
                    android.widget.Toast.makeText(context, context.getString(R.string.prof_travel), android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            onCleanOrphanedRules = {
                scope.launch {
                    val fresh = runCatching { c.appCatalog.refresh() }.getOrNull() ?: return@launch
                    val installedSet = fresh.mapTo(HashSet()) { it.packageName }
                    val n1 = c.adblockRepository.pruneUninstalledApps(installedSet)
                    val n2 = c.trackerRadar.pruneUninstalled(installedSet)
                    val total = maxOf(n1, n2)
                    if (total > 0) {
                        android.widget.Toast.makeText(context, context.getString(R.string.orphan_cleaned_toast, total), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onShareSummary = { text ->
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, text)
                }
                runCatching {
                    context.startActivity(android.content.Intent.createChooser(send, context.getString(R.string.priv_sum_share)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            onRefreshApps = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                refreshApps(userInitiated = true)
            },
            onShizukuSleepCategory = { pkgs ->
                scope.launch {
                    val count = c.shizukuManager.setBackgroundRestrictedBulk(pkgs, true)
                    if (count > 0) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.shizuku_sleep_cat_toast, count),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            },
            onStats = { v -> scope.launch { c.adblockRepository.setStatsEnabled(v) } },
            onClearStats = {
                scope.launch {
                    withContext(Dispatchers.IO) { c.adblockStats.clear() }
                    c.adblockRuntime.appStats.clear()
                    c.adblockRuntime.domainCounter.clear()
                    c.adblockRuntime.publishApps()
                    reload++
                }
            },
            log = LogActions(
                onEnableLog = { vm.setLog(true) },
                onClear = vm::clearLog,
                onAllow = { d -> gate.guard { vm.addDomain(d, false) } },
                onBlock = { vm.addDomain(it, true) },
                onUnblockApp = { pkg, m -> gate.guard { vm.unblockApp(pkg, m) } },
                onBlockApp = vm::blockApp,
                onExplain = { d, pkg, label -> explain(DomainTarget(d, pkg?.takeIf(::isRealPackage), label)) },
                onExportCsv = {
                    scope.launch {
                        exportDnsLogCsv(context, state.log)
                    }
                },
            ),
            apps = appActions.copy(onOpenApp = onOpenApp),
        ),
    )
}

private suspend fun exportDnsLogCsv(context: android.content.Context, entries: List<io.github.jack4b.shield.data.adblock.QueryLogEntry>) {
    if (entries.isEmpty()) return
    val uri = withContext(Dispatchers.IO) {
        val dir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
        val out = java.io.File(dir, "tarcza-dns-log.csv")
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        fun esc(s: String?) = "\"" + (s ?: "").replace("\"", "\"\"") + "\""
        out.bufferedWriter().use { w ->
            w.appendLine("time,domain,verdict,reason,app,package")
            entries.forEach { e ->
                w.appendLine(
                    listOf(
                        esc(fmt.format(java.util.Date(e.time))),
                        esc(e.name),
                        if (e.blocked) "BLOCKED" else "ALLOWED",
                        esc(e.reason),
                        esc(e.app),
                        esc(e.packageName),
                    ).joinToString(","),
                )
            }
        }
        androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", out)
    }
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(android.content.Intent.createChooser(send, context.getString(R.string.log_export_csv)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** [days] dni z plików + dziś z usługi na żywo (pliki zapisują się co minutę). */
@Composable
internal fun rememberLiveDays(c: AppContainer, reload: Int, days: Int): List<DayReport> {
    val today by c.adblockRuntime.today.collectAsStateWithLifecycle()
    val appsToday by c.adblockRuntime.appToday.collectAsStateWithLifecycle()
    val domainsToday by c.adblockRuntime.domainsToday.collectAsStateWithLifecycle()
    val stored by produceState(emptyList<DayReport>(), reload, days) {
        value = withContext(Dispatchers.IO) { c.adblockStats.days(days) }
    }
    return stored.map { d ->
        if (d.date == LocalDate.now() && (today.totalSum > 0 || appsToday.isNotEmpty())) {
            DayReport(d.date, today.totalSum, today.blockedSum, appsToday, domainsToday)
        } else {
            d
        }
    }
}

/** 7 dni z plików + dziś z usługi na żywo (pliki zapisują się co minutę). */
@Composable
internal fun rememberLiveWeek(c: AppContainer, reload: Int): List<DayReport> = rememberLiveDays(c, reload, 7)

/** Zmiana trybu aplikacji (zapora) — złagodzenie w trybie rodzinnym wymaga PIN-u. */
@Composable
internal fun rememberAppModeActions(
    settings: io.github.jack4b.shield.data.adblock.AdblockSettings,
    gate: io.github.jack4b.shield.feature.adblock.PinGate,
): AppsActions {
    val repo = LocalContext.current.appContainer.adblockRepository
    val scope = rememberCoroutineScope()
    return AppsActions(
        onMode = { pkg, mode ->
            val apply: () -> Unit = {
                scope.launch {
                    repo.applyAppMode(
                        pkg = pkg,
                        bypass = mode == AppMode.BYPASS,
                        blocked = mode == AppMode.BLOCKED,
                        wifiOnly = mode == AppMode.WIFI_ONLY,
                    )
                }
            }
            val current = modeOf(settings, pkg)
            val loosening = mode == AppMode.BYPASS ||
                (current == AppMode.BLOCKED && mode != AppMode.BLOCKED) ||
                (current == AppMode.WIFI_ONLY && mode == AppMode.FILTERED)
            if (loosening) gate.guard(apply) else apply()
        },
        onUnblockFor = { pkg, minutes ->
            if (minutes == 0) scope.launch { repo.unblockAppFor(pkg, 0) } else gate.guard { scope.launch { repo.unblockAppFor(pkg, minutes) } }
        },
        onScreenOff = { pkg, block ->
            if (block) scope.launch { repo.setAppScreenOffBlocked(pkg, true) }
            else gate.guard { scope.launch { repo.setAppScreenOffBlocked(pkg, false) } }
        },
        onBulkScreenOff = { pkgs, block ->
            if (block) scope.launch { repo.setAppsScreenOffBlocked(pkgs, true) }
            else gate.guard { scope.launch { repo.setAppsScreenOffBlocked(pkgs, false) } }
        },
        onBulkWifiOnly = { pkgs, block ->
            if (block) scope.launch { repo.setAppsCellularBlocked(pkgs, true) }
            else gate.guard { scope.launch { repo.setAppsCellularBlocked(pkgs, false) } }
        },
        onBulkBypass = { pkgs, bypass ->
            if (bypass) gate.guard { scope.launch { repo.setAppsExcluded(pkgs, true) } }
            else scope.launch { repo.setAppsExcluded(pkgs, false) }
        },
    )
}

internal fun modeOf(settings: io.github.jack4b.shield.data.adblock.AdblockSettings, pkg: String) = when {
    pkg in settings.blockedApps -> AppMode.BLOCKED
    pkg in settings.cellularBlockedApps -> AppMode.WIFI_ONLY
    pkg in settings.excludedApps || settings.isAutoExcludedBanking(pkg) -> AppMode.BYPASS
    else -> AppMode.FILTERED
}

@Composable
fun NetworkContent(
    data: NetworkData,
    tab: NetworkTab,
    onTab: (NetworkTab) -> Unit,
    actions: NetworkActions,
    easyMode: Boolean = false,
) {
    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(if (tab == NetworkTab.LOG) stringResource(R.string.net_1) else stringResource(R.string.net_2)) },
            text = {
                Text(
                    if (tab == NetworkTab.LOG) stringResource(R.string.net_3)
                    else stringResource(R.string.net_4),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    if (tab == NetworkTab.LOG) actions.log.onClear() else actions.onClearStats()
                }) { Text(stringResource(R.string.hist_8)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    val st = data.state
    val on = st.vpn.status == VpnStatus.ON
    val standby = st.vpn.status == VpnStatus.STANDBY
    val paused = on && st.settings.isPaused()
    val upstream = stringResource(st.settings.upstream.label)
    TopLevelScaffold(
        title = stringResource(R.string.nav_network),
        subtitle = when {
            standby -> stringResource(R.string.net_state_standby)
            paused -> stringResource(R.string.net_state_paused, java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(st.settings.pausedUntil)))
            on && st.settings.isDnsEncryptedEffective && st.vpn.dnsLink == io.github.jack4b.shield.data.adblock.DnsLink.ENCRYPTED_DOWN ->
                stringResource(R.string.net_state_dns_down)
            on && st.settings.isDnsEncryptedEffective && st.vpn.dnsLink == io.github.jack4b.shield.data.adblock.DnsLink.PLAIN_FALLBACK ->
                stringResource(R.string.net_state_dns_plain)
            easyMode && on -> stringResource(R.string.net_state_easy_on)
            on && st.settings.dohUrl != null -> stringResource(R.string.net_state_on_doh, upstream) + if (st.vpn.fullFirewallActive) " · SNI" else ""
            on -> stringResource(R.string.net_state_on, upstream) + if (st.vpn.fullFirewallActive) " · SNI" else ""
            else -> stringResource(R.string.net_state_off)
        },
        actions = {
            // Wstrzymaj na godzinę / wznów — w nagłówku, jak w makiecie (z PIN-em trybu rodzinnego przez ekran blokera).
            if (on && !st.settings.family.locked) {
                androidx.compose.material3.OutlinedButton(
                    onClick = if (paused) actions.onResume else actions.onPause,
                    shape = MaterialTheme.shapes.medium,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = Spacing.m),
                ) {
                    Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
                    Text(" " + stringResource(if (paused) R.string.action_resume else R.string.net_pause_1h), color = MaterialTheme.colorScheme.onSurface)
                }
            }
            val canClear = !easyMode && when (tab) {
                NetworkTab.LOG -> data.state.log.isNotEmpty()
                NetworkTab.OVERVIEW, NetworkTab.DOMAINS -> data.week.any { it.total > 0 || it.apps.isNotEmpty() }
                NetworkTab.APPS -> false
            }
            if (canClear) {
                IconButton(onClick = { confirmClear = true }) {
                    Icon(Icons.Rounded.DeleteSweep, if (tab == NetworkTab.LOG) stringResource(R.string.net_5) else stringResource(R.string.net_6))
                }
            }
            if (!easyMode) {
                IconButton(onClick = actions.onOpenBlocker) { Icon(Icons.Rounded.Tune, stringResource(R.string.net_7)) }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TechTabs(
                tab = tab,
                onTab = onTab,
                tabs = if (easyMode) listOf(NetworkTab.OVERVIEW, NetworkTab.APPS) else NetworkTab.entries,
            )
            when (tab) {
                NetworkTab.OVERVIEW -> Overview(data, actions, onTab, easyMode = easyMode)
                NetworkTab.DOMAINS -> DomainsTab(data, actions)
                NetworkTab.APPS -> AppsTab(data, actions)
                NetworkTab.LOG -> AdblockLogContent(state = data.state, actions = actions.log, onBack = {}, embedded = true)
            }
        }
    }
}

/**
 * Zakładki w stylu technicznym (0.35): kafelek z segmentami, etykiety mono w wersalikach, wybrany na jaśniejszym tle.
 * Przy wąskim ekranie / dużej czcionce segmenty przewijają się zamiast ucinać.
 */
@Composable
private fun TechTabs(tab: NetworkTab, onTab: (NetworkTab) -> Unit, tabs: List<NetworkTab> = NetworkTab.entries) {
    val scheme = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.xs)) {
        val equal = tabs.size <= 2 || io.github.jack4b.shield.ui.components.fits(maxWidth, 380.dp)
        Surface(
            shape = MaterialTheme.shapes.large,
            color = scheme.surfaceContainer,
            border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .padding(4.dp)
                    .then(if (equal) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                    .selectableGroup(),
            ) {
                tabs.forEach { t ->
                    val selected = t == tab
                    Surface(
                        selected = selected,
                        onClick = { onTab(t) },
                        shape = MaterialTheme.shapes.medium,
                        color = if (selected) scheme.surfaceContainerHighest else Color.Transparent,
                        modifier = (if (equal) Modifier.weight(1f) else Modifier).heightIn(min = 40.dp).semantics { role = androidx.compose.ui.semantics.Role.Tab },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = Spacing.s, vertical = Spacing.s)) {
                            io.github.jack4b.shield.ui.components.TechLabel(
                                stringResource(t.label),
                                color = if (selected) scheme.onSurface else ShieldTheme.muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Przegląd: krótki — szczegóły są w zakładkach Domeny / Aplikacje / Dziennik. */
@Composable
private fun Overview(data: NetworkData, actions: NetworkActions, onTab: (NetworkTab) -> Unit, easyMode: Boolean = false) {
    var allInsights by rememberSaveable { mutableStateOf(false) }
    var quickFixOpen by rememberSaveable { mutableStateOf(false) }
    val state = data.state
    val today = listOfNotNull(data.week.lastOrNull())
    val domains = NetworkInsights.topDomains(today, 5)
    val installedPkgs = remember(data.apps) { data.apps?.mapTo(HashSet()) { it.packageName } }
    val apps = NetworkInsights.apps(data.week)
        .filter { it.today > 0 && (installedPkgs == null || !isRealPackage(it.packageName) || it.packageName in installedPkgs) }
        .sortedByDescending { it.today }
    val insights = remember(data.week, state.today) { NetworkInsights.build(data.week, state.today) }
    if (quickFixOpen) {
        QuickTroubleshooterSheet(
            log = state.recentBlocks.ifEmpty { state.log },
            userAllowed = state.settings.userAllowed,
            appAllowed = state.settings.appAllowed,
            onAllowDomain = actions.onAllowDomain,
            onAllowInApp = actions.onAllowDomainInApp,
            onStartBankingMode = actions.onStartBankingMode,
            onPause5m = actions.onPause5m,
            onDismiss = { quickFixOpen = false },
        )
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Tryb Bankowy (5 min): tunel tun0 całkowicie zamknięty dla restrykcyjnych banków (TSB UK / AppShield).
        if (state.vpn.isBankingMode()) {
            item {
                val st = ShieldTheme.status
                val untilStr = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(state.vpn.bankingModeUntil))
                io.github.jack4b.shield.ui.components.StatusCard(
                    icon = Icons.Rounded.ShieldMoon,
                    color = st.suspicious,
                    title = stringResource(R.string.vpn_title_banking, untilStr),
                    subtitle = stringResource(R.string.vpn_text_banking),
                ) {
                    FilledTonalButton(onClick = actions.onResumeBankingMode) {
                        Text(stringResource(R.string.vpn_resume_now))
                    }
                }
            }
        } else if (state.vpn.status != VpnStatus.ON) {
            // Bloker wyłączony lub w gotowości — karta stanu z 1-tap „Włącz bloker”.
            item { BlockerStatus(state, actions.onQuickEnable ?: actions.onOpenBlocker, actions.onOpenBlocker) }
        }
        // Detektor anomalii DNS (DGA / malware): nagła lawina losowych domen z jednej aplikacji.
        state.vpn.anomalyAlert?.let { anomaly ->
            item {
                val st = ShieldTheme.status
                io.github.jack4b.shield.ui.components.StatusCard(
                    icon = Icons.Rounded.Warning,
                    color = st.danger,
                    title = stringResource(R.string.dns_anomaly_title, anomaly.appLabel),
                    subtitle = stringResource(R.string.dns_anomaly_text, anomaly.uniqueSuspiciousCount, anomaly.sampleDomain),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        FilledTonalButton(onClick = { actions.onBlockAnomalyApp(anomaly.packageName) }) {
                            Text(stringResource(R.string.dns_anomaly_block_btn))
                        }
                        TextButton(onClick = { actions.onOpenApp(anomaly.packageName) }) {
                            Text(stringResource(R.string.dns_anomaly_inspect_btn))
                        }
                        TextButton(onClick = actions.onDismissAnomaly) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                }
            }
        }
        // Public Hotspot Guard: alert dla otwartego Wi-Fi, portalu logowania lub podejrzanego DNS + Zaufaj sieci / Profil Podróż.
        state.vpn.wifiAlert?.let { alert ->
            item {
                val st = ShieldTheme.status
                val (title, text) = when (alert.kind) {
                    io.github.jack4b.shield.data.adblock.WifiAlertKind.OPEN_WIFI ->
                        stringResource(R.string.wg_alert_open_title) to stringResource(R.string.wg_alert_open_text)
                    io.github.jack4b.shield.data.adblock.WifiAlertKind.CAPTIVE_PORTAL ->
                        stringResource(R.string.wg_alert_portal_title) to stringResource(R.string.wg_alert_portal_text)
                    io.github.jack4b.shield.data.adblock.WifiAlertKind.SUSPICIOUS_DNS ->
                        stringResource(R.string.wg_alert_dns_title) to stringResource(R.string.wg_alert_dns_text, alert.detail)
                }
                io.github.jack4b.shield.ui.components.StatusCard(
                    icon = Icons.Rounded.Warning,
                    color = st.danger,
                    title = title,
                    subtitle = text,
                ) {
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        FilledTonalButton(onClick = actions.onApplyTravelProfile) {
                            Text(stringResource(R.string.wg_travel_btn), maxLines = 1, softWrap = false)
                        }
                        if (alert.networkId.isNotBlank()) {
                            TextButton(onClick = { actions.onTrustWifi(alert.networkId) }) {
                                Text(stringResource(R.string.wg_trust_btn), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
        item { QuickFixTriggerButton(onClick = { quickFixOpen = true }) }
        val favorites = favoriteEntries(data.apps, state.settings)
        if (!easyMode && favorites.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.fav_title)) }
            item { FavoritesCard(favorites, state.settings, actions.apps, actions.onOpenApp) }
        }
        item { TodayCard(state.today, lifetimeText(state.lifetime)) }
        item { DataSavedCard(state, data.week) }
        if (data.week.isNotEmpty() || data.month.isNotEmpty()) {
            item {
                PrivacySummaryCard(
                    week = data.week,
                    month = data.month,
                    installedPkgs = installedPkgs,
                    onOpenApp = actions.onOpenApp,
                    onShare = actions.onShareSummary,
                )
            }
        }
        item { BankingProfileCard(data, actions) }
        if (!easyMode) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader(stringResource(R.string.net_9), Modifier.weight(1f))
                    TextButton(onClick = { onTab(NetworkTab.DOMAINS) }) { Text(stringResource(R.string.recent_all)) }
                }
            }
            if (domains.isEmpty()) {
                item { Hint(stringResource(R.string.net_10)) }
            } else {
                item {
                    DomainsCard(
                        domains,
                        allowedLabel = { d -> if (d in state.settings.userAllowed) stringResource(R.string.hist_24) else null },
                        onOpen = { actions.onExplain(DomainTarget(it)) },
                    )
                }
            }
            item { Bento(data, apps, actions, onTab) }
            item { QuietHoursCard(state.settings.schedules, actions.onOpenSchedule) }
            item { TrackerRadarBanner(scannedCount = data.trackers.size, onOpen = actions.onOpenTrackerRadar) }
            item { SectionHeader(stringResource(R.string.net_8)) }
            item { InsightsCard(if (allInsights) insights else insights.take(3)) }
            if (!allInsights && insights.size > 3) {
                item { TextButton(onClick = { allInsights = true }) { Text(stringResource(R.string.net_all_insights, insights.size)) } }
            }
        }
        if (data.week.isNotEmpty()) item { WeekCard(data.week) }
        if (easyMode) {
            item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(stringResource(R.string.net_easy_apps_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.net_easy_apps_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(onClick = { onTab(NetworkTab.APPS) }) {
                            Text(stringResource(R.string.net_easy_apps_btn))
                        }
                    }
                }
            }
        } else {
            item { SectionHeader(stringResource(R.string.net_12)) }
            if (!state.settings.statsEnabled) {
                item { Hint(stringResource(R.string.net_13)) }
            } else if (apps.isEmpty()) {
                item { Hint(stringResource(R.string.net_14)) }
            } else {
                val max = apps.first().today.coerceAtLeast(1)
                items(apps.take(5), key = { it.packageName }) { a ->
                    AppRow(a, false, max, modeOf(state.settings, a.packageName)) { actions.onOpenApp(a.packageName) }
                }
            }
            item { TextButton(onClick = { onTab(NetworkTab.APPS) }) { Text(stringResource(R.string.net_15)) } }
            item { SectionHeader(stringResource(R.string.net_16)) }
            item {
                GroupCard {
                    SwitchRow(
                        title = stringResource(R.string.net_17),
                        subtitle = stringResource(R.string.net_18),
                        checked = state.settings.statsEnabled,
                        onCheckedChange = actions.onStats,
                    )
                }
            }
        }
    }
}

/**
 * Karta „Oszczędzony transfer” (1.4.0): pierścień skuteczności blokowania (%) + szacowany transfer
 * oszczędzony dziś, w 7 dni, od początku oraz zaoszczędzony czas ładowania.
 */
@Composable
private fun DataSavedCard(state: AdblockUiState, week: List<DayReport>) {
    val scheme = MaterialTheme.colorScheme
    val todayDomains = week.lastOrNull()?.domains.orEmpty()
    val todayBytes = io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForDomains(todayDomains, state.today.blockedSum.toLong())
    val weekBytes = week.sumOf { d ->
        io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForDomains(d.domains, d.blocked.toLong())
    }.coerceAtLeast(todayBytes)
    val lifetimeBlocked = state.lifetime.blocked.coerceAtLeast(state.today.blockedSum.toLong())
    val lifetimeBytes = io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForCount(lifetimeBlocked).coerceAtLeast(weekBytes)
    val timeSaved = io.github.jack4b.shield.engine.dns.DataSaved.formatDuration(
        io.github.jack4b.shield.engine.dns.DataSaved.estimateTimeSavedMs(state.today.blockedSum.toLong()),
        polish = java.util.Locale.getDefault().language == "pl",
    )
    val pct = if (state.today.totalSum == 0) 0 else (state.today.blockedSum * 100 / state.today.totalSum).coerceIn(0, 100)
    val fmtBytes = { b: Long -> io.github.jack4b.shield.engine.dns.DataSaved.formatBytes(b) }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, scheme.primary.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier
                .background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        0f to scheme.primaryContainer.copy(alpha = 0.45f),
                        0.6f to scheme.surfaceContainer,
                        1f to scheme.tertiaryContainer.copy(alpha = 0.22f),
                    ),
                )
                .padding(horizontal = Spacing.l, vertical = 14.dp),
        ) {
            io.github.jack4b.shield.ui.components.TechLabel(
                stringResource(R.string.net_saved_title),
                color = scheme.primary,
            )
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = io.github.jack4b.shield.ui.components.fits(maxWidth, 300.dp)
                val gauge: @Composable () -> Unit = {
                    val gaugeDesc = stringResource(R.string.net_saved_gauge_desc, pct)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(84.dp).semantics { contentDescription = gaugeDesc },
                    ) {
                        val track = scheme.surfaceContainerHighest
                        val c1 = scheme.primary
                        val c2 = scheme.tertiary
                        Canvas(Modifier.fillMaxSize()) {
                            val stroke = 7.dp.toPx()
                            val inset = stroke / 2f + 2.dp.toPx()
                            val s = Size(size.width - inset * 2, size.height - inset * 2)
                            val tl = Offset(inset, inset)
                            drawArc(
                                color = track,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = tl,
                                size = s,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                            )
                            if (pct > 0) {
                                drawArc(
                                    brush = androidx.compose.ui.graphics.Brush.sweepGradient(listOf(c1, c2, c1)),
                                    startAngle = -90f,
                                    sweepAngle = (360f * pct / 100f).coerceAtLeast(10f),
                                    useCenter = false,
                                    topLeft = tl,
                                    size = s,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$pct%", style = io.github.jack4b.shield.ui.theme.TechType.number, color = scheme.onSurface, maxLines = 1, softWrap = false)
                            io.github.jack4b.shield.ui.components.TechLabel(stringResource(R.string.net_saved_ratio))
                        }
                    }
                }
                val metrics: @Composable (Modifier) -> Unit = { m ->
                    Column(m, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), modifier = Modifier.fillMaxWidth()) {
                            SavedMetric(stringResource(R.string.net_saved_today), fmtBytes(todayBytes), scheme.primary, Modifier.weight(1f))
                            SavedMetric(stringResource(R.string.net_saved_week), fmtBytes(weekBytes), scheme.tertiary, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), modifier = Modifier.fillMaxWidth()) {
                            SavedMetric(stringResource(R.string.net_saved_lifetime), fmtBytes(lifetimeBytes), scheme.onSurface, Modifier.weight(1f))
                            SavedMetric(stringResource(R.string.net_saved_time), timeSaved, scheme.onSurfaceVariant, Modifier.weight(1f))
                        }
                    }
                }
                if (wide) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                        gauge()
                        metrics(Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        gauge()
                        metrics(Modifier.fillMaxWidth())
                    }
                }
            }
            Text(
                stringResource(R.string.net_saved_note),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SavedMetric(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        io.github.jack4b.shield.ui.components.TechLabel(label)
        Text(value, style = io.github.jack4b.shield.ui.theme.TechType.number, color = color, maxLines = 1, softWrap = false)
    }
}

/** Kafelki „bento”: aplikacje z trackerami, listy filtrów, harmonogram, tryb rodzinny — każdy prowadzi dalej. */
@Composable
private fun Bento(data: NetworkData, apps: List<AppWeek>, actions: NetworkActions, onTab: (NetworkTab) -> Unit) {
    val st = data.state
    val s = st.settings
    val enabledLists = s.allLists.filter { it.id in s.lists }
    val domains = enabledLists.sumOf { st.lists[it.id]?.entries ?: 0 }
    val mb = enabledLists.sumOf { st.lists[it.id]?.bytes ?: 0L } / 1_048_576.0
    val firstRule = s.schedules.firstOrNull { it.enabled }
    fun hm(m: Int) = "%d:%02d".format(m / 60, m % 60)
    val tiles: List<@Composable (Modifier) -> Unit> = listOf(
        { m ->
            io.github.jack4b.shield.ui.components.CounterTile(
                stringResource(R.string.net_tab_apps), NetworkInsights.fmt(apps.size),
                apps.firstOrNull()?.let { stringResource(R.string.net_b_apps_top, it.label, NetworkInsights.fmt(it.today)) } ?: stringResource(R.string.net_b_apps_none),
                null, { onTab(NetworkTab.APPS) }, m,
            )
        },
        { m ->
            io.github.jack4b.shield.ui.components.CounterTile(
                stringResource(R.string.net_b_lists), compactCount(domains),
                stringResource(R.string.net_b_lists_sub, enabledLists.size, "%.1f".format(mb)),
                null, actions.onOpenLists, m,
            )
        },
        { m ->
            io.github.jack4b.shield.ui.components.CounterTile(
                stringResource(R.string.sch_1),
                firstRule?.let { "${hm(it.startMinute)}–${hm(it.endMinute)}" } ?: stringResource(R.string.tile_off),
                firstRule?.name ?: stringResource(R.string.net_b_schedule_none),
                null, actions.onOpenSchedule, m, textValue = true,
            )
        },
        { m ->
            io.github.jack4b.shield.ui.components.CounterTile(
                stringResource(R.string.net_b_family),
                stringResource(if (s.family.enabled) R.string.status_active else R.string.tile_off),
                s.family.categories.map { stringResource(it.label) }.joinToString(", "),
                if (s.family.enabled) MaterialTheme.colorScheme.primary else null,
                actions.onOpenFamily, m, textValue = true,
            )
        },
    )
    io.github.jack4b.shield.ui.components.TileGrid(tiles, columns = 2, wideColumns = 4, wideColumnsFrom = 600.dp)
}

@Composable
private fun compactCount(n: Int): String = when {
    n >= 1_000_000 -> stringResource(R.string.num_millions, "%.1f".format(n / 1_000_000.0))
    n >= 10_000 -> stringResource(R.string.num_thousands, (n + 500) / 1000)
    else -> NetworkInsights.fmt(n)
}

@Composable
private fun BlockerStatus(state: AdblockUiState, onEnable: () -> Unit, onOpenBlocker: () -> Unit) {
    val s = ShieldTheme.status
    val paused = state.settings.isPaused()
    val on = state.vpn.status == VpnStatus.ON
    val standby = state.vpn.status == VpnStatus.STANDBY
    val (icon, color, title, subtitle) = when {
        standby -> Quad(Icons.Rounded.PauseCircle, s.suspicious, stringResource(R.string.vpn_title_standby), stringResource(R.string.vpn_text_standby))
        on && paused -> Quad(Icons.Rounded.PauseCircle, s.suspicious, stringResource(R.string.net_19), stringResource(R.string.net_20))
        on -> Quad(
            Icons.Rounded.Shield, s.safe, stringResource(R.string.net_21),
            stringResource(R.string.net_blocker_on_text, NetworkInsights.fmt(state.vpn.blockedDomains), NetworkInsights.fmt(state.today.blockedSum)) +
                lifetimeText(state.lifetime)?.let { "\n$it" }.orEmpty(),
        )
        else -> Quad(Icons.Rounded.ShieldMoon, s.unknown, stringResource(R.string.net_22), stringResource(R.string.net_23))
    }
    StatusCard(icon = icon, color = color, title = title, subtitle = subtitle) {
        FilledTonalButton(onClick = if (on || standby) onOpenBlocker else onEnable) {
            Text(if (on || standby) stringResource(R.string.net_7) else stringResource(R.string.net_24))
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

/** „Łącznie od 24.11: 1,2 mln” — licznik od początku działania blokera. */
@Composable
internal fun lifetimeText(l: io.github.jack4b.shield.data.adblock.AdblockLifetime.Lifetime): String? {
    if (l.blocked <= 0 || l.since == null) return null
    val n = l.blocked
    val value = when {
        n >= 1_000_000 -> stringResource(R.string.num_millions, "%.1f".format(n / 1_000_000.0))
        n >= 10_000 -> stringResource(R.string.num_thousands, ((n + 500) / 1000).toInt())
        else -> "%,d".format(n).replace(',', '\u00A0')
    }
    return stringResource(R.string.lifetime_text, l.since.format(java.time.format.DateTimeFormatter.ofPattern("d.MM.yyyy")), value)
}

@Composable
private fun InsightsCard(insights: List<Insight>) {
    val s = ShieldTheme.status
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            insights.forEach { i ->
                val (icon, color) = when (i.kind) {
                    Insight.Kind.GOOD -> Icons.Rounded.CheckCircle to s.safe.content
                    Insight.Kind.WARN -> Icons.Rounded.WarningAmber to s.suspicious.content
                    Insight.Kind.INFO -> Icons.Rounded.Lightbulb to MaterialTheme.colorScheme.primary
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.Top) {
                    Icon(icon, null, tint = color, modifier = Modifier.padding(top = 2.dp).size(20.dp))
                    Text(i.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Ranking domen z paskami i szybkim „Zezwól”. */
/**
 * Top zablokowanych domen. Tapnięcie wiersza → „Dlaczego zablokowana?” (listy, akcje). [allowedLabel] = opis,
 * gdy domena jest dozwolona (wszędzie albo w tej aplikacji), inaczej null.
 */
@Composable
internal fun DomainsCard(domains: List<Pair<String, Int>>, allowedLabel: @Composable (String) -> String?, onOpen: (String) -> Unit) {
    val s = ShieldTheme.status
    val max = domains.firstOrNull()?.second?.coerceAtLeast(1) ?: 1
    GroupCard {
        domains.forEachIndexed { i, (domain, count) ->
            val allowed = allowedLabel(domain)
            val openLabel = stringResource(R.string.di_open, domain)
            GroupItem(Modifier.clickable(onClickLabel = openLabel) { onOpen(domain) }.padding(start = Spacing.l, top = Spacing.s, bottom = Spacing.s)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            Text("${i + 1}.", style = io.github.jack4b.shield.ui.theme.TechType.value, color = ShieldTheme.muted)
                            Text(breakableHost(domain), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(NetworkInsights.fmt(count), style = io.github.jack4b.shield.ui.theme.TechType.value, color = s.danger.content)
                        }
                        Bar(count / max.toFloat(), if (allowed != null) s.safe.content else s.danger.content)
                        if (allowed != null) {
                            Text(allowed, style = MaterialTheme.typography.labelMedium, color = s.safe.content)
                        }
                    }
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        if (allowed != null) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = s.safe.content)
                        } else {
                            Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(a: AppWeek, week: Boolean, max: Int, mode: AppMode, onClick: () -> Unit) {
    val s = ShieldTheme.status
    val value = if (week) a.total else a.today
    GroupCard {
        GroupItem(Modifier.clickable(onClickLabel = stringResource(R.string.hist_17), onClick = onClick).padding(Spacing.l)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Column(Modifier.weight(1f)) {
                    Text(a.label, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${NetworkInsights.servers(a.servers)}" + if (mode != AppMode.FILTERED) " · " + stringResource(mode.label).lowercase() else "",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(NetworkInsights.fmt(value), style = MaterialTheme.typography.titleMedium, color = s.danger.content)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Box(Modifier.weight(1f)) { Bar(value / max.toFloat(), s.danger.content) }
                Sparkline(a.perDay, s.danger.content, Modifier.size(width = 56.dp, height = 18.dp))
            }
        }
    }
}

@Composable
internal fun Bar(fraction: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).clip(CircleShape).background(color))
    }
}

/** Mini wykres 7 dni (słupki). */
@Composable
internal fun Sparkline(values: List<Int>, color: Color, modifier: Modifier) {
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val chartDesc = stringResource(R.string.chart_days_desc, values.joinToString())
    Canvas(modifier.semantics { contentDescription = chartDesc }) {
        if (values.isEmpty()) return@Canvas
        val slot = size.width / values.size
        val bar = slot * 0.6f
        values.forEachIndexed { i, v ->
            val x = i * slot + (slot - bar) / 2
            val h = (size.height * v / max).coerceAtLeast(2f)
            drawRoundRect(if (v == 0) base else color, Offset(x, size.height - h), Size(bar, h), CornerRadius(bar / 3, bar / 3))
        }
    }
}

@Composable
internal fun Hint(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.xs),
    )
}
