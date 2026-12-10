package io.github.jack4b.shield.feature.network

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShieldMoon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.data.adblock.NetworkInsights
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.engine.dns.DataSaved
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

/** Przedziały czasu w asystencie „Ostatnie blokady”. */
enum class RecentBlockWindow(val windowMs: Long?, @StringRes val labelRes: Int) {
    SEC_30(30_000L, R.string.fix_win_30s),
    MIN_2(120_000L, R.string.fix_win_2m),
    MIN_10(600_000L, R.string.fix_win_10m),
    ALL(null, R.string.fix_win_all),
}

data class RecentBlockCandidate(
    val domain: String,
    val appLabel: String,
    val packageName: String?,
    val timestampMs: Long,
    val withinWindow: Boolean,
    val reason: String = "",
    val count: Int = 1,
    val looksLikeTelemetry: Boolean = false,
)

/** Zablokowane domeny zgrupowane pod jedną aplikacją (posortowane od najświeższej). */
data class AppRecentBlocks(
    val key: String,
    val packageName: String?,
    val appLabel: String,
    val latestMs: Long,
    val totalBlockedHits: Int,
    val domains: List<RecentBlockCandidate>,
)

/** Prosta heurystyka odróżniająca typową telemetrię/reklamę od właściwej domeny sklepu/serwisu. */
internal fun looksLikeTelemetryOrAd(domain: String, reason: String): Boolean {
    val d = domain.lowercase()
    val r = reason.lowercase()
    if ("telemetry" in r || "analytics" in r || "easyprivacy" in r || "oem" in r || "tracker" in r) return true
    return TELEMETRY_TOKENS.any { it in d }
}

private val TELEMETRY_TOKENS = listOf(
    "telemetry", "analytics", "metrics", "stats.", "stat.", "tracker", "tracking",
    "doubleclick", "googlesyndication", "googleadservices", "app-measurement",
    "crashlytics", "logservice", "hiapplovink", "adservice", "adsystem",
    "ads.", ".ads.", "adserver", "adjust.com", "appsflyer", "branch.io",
    "amplitude", "mixpanel", "sentry.io", "bugsnag", "gemius", "adocean",
    "taboola", "outbrain", "facebook.com/tr", "pixel.", "beacon.",
)

/** Wyciąga czysty host (usuwa ewentualną ścieżkę z blokad HTTPS Proxy typu `host/ads.js`). */
private fun cleanHost(raw: String): String =
    raw.trim().substringBefore('/').substringBefore('?').lowercase()

/**
 * Zwraca unikalne ostatnio zablokowane domeny (płaska lista — zachowana dla kompatybilności).
 * Najpierw domeny z ostatnich [windowMs] (domyślnie 30 s); jeśli takich brak, ostatnie [limit] z sesji.
 */
internal fun recentBlockedDomains(
    log: List<QueryLogEntry>,
    nowMs: Long,
    windowMs: Long = 30_000L,
    limit: Int = 5,
    alreadyAllowed: Set<String> = emptySet(),
): List<RecentBlockCandidate> {
    val blocked = log.asSequence()
        .filter { it.blocked && it.name.isNotBlank() }
        .sortedByDescending { it.time }
        .toList()
    if (blocked.isEmpty()) return emptyList()
    val cutoff = nowMs - windowMs
    val seen = LinkedHashSet<String>()
    val inWindow = mutableListOf<RecentBlockCandidate>()
    val fallback = mutableListOf<RecentBlockCandidate>()
    for (entry in blocked) {
        val host = cleanHost(entry.name)
        if (host.isBlank() || io.github.jack4b.shield.data.adblock.AdblockSettings.matchDomainInSet(host, alreadyAllowed) != null) continue
        if (!seen.add(host)) continue
        val cand = RecentBlockCandidate(
            domain = host,
            appLabel = entry.app?.takeIf { it.isNotBlank() } ?: entry.packageName.orEmpty(),
            packageName = entry.packageName,
            timestampMs = entry.time,
            withinWindow = entry.time >= cutoff,
            reason = entry.reason,
            count = 1,
            looksLikeTelemetry = looksLikeTelemetryOrAd(host, entry.reason),
        )
        if (cand.withinWindow) {
            inWindow += cand
            if (inWindow.size >= limit) break
        } else if (fallback.size < limit) {
            fallback += cand
        }
    }
    return if (inWindow.isNotEmpty()) inWindow else fallback
}

/**
 * Grupuje ostatnie blokady według aplikacji (z licznikiem trafień per domena i czasem ostatniej blokady).
 * Użytkownik widzi dokładnie: która aplikacja (np. przeglądarka vs apka w tle) → jakie domeny zablokowano
 * oraz czy dana domena wygląda na telemetrię/reklamę czy na normalny adres strony/sklepu.
 */
internal fun recentBlockedByApp(
    entries: List<QueryLogEntry>,
    nowMs: Long,
    windowMs: Long?,
    alreadyAllowedGlobal: Set<String> = emptySet(),
    alreadyAllowedPerApp: Map<String, Set<String>> = emptyMap(),
    unknownAppLabel: String = "",
    maxApps: Int = 12,
    maxDomainsPerApp: Int = 12,
): List<AppRecentBlocks> {
    val cutoff = if (windowMs != null) nowMs - windowMs else Long.MIN_VALUE
    val filtered = entries.asSequence()
        .filter { it.blocked && it.name.isNotBlank() && it.time >= cutoff }
        .sortedByDescending { it.time }
        .toList()
    if (filtered.isEmpty()) return emptyList()

    data class DomainAcc(
        val domain: String,
        var latestMs: Long,
        var count: Int,
        var reason: String,
    )
    data class AppAcc(
        val key: String,
        val pkg: String?,
        val label: String,
        var latestMs: Long,
        var totalHits: Int,
        val domains: LinkedHashMap<String, DomainAcc> = LinkedHashMap(),
    )

    val byApp = LinkedHashMap<String, AppAcc>()
    for (e in filtered) {
        val host = cleanHost(e.name)
        if (host.isBlank() || io.github.jack4b.shield.data.adblock.AdblockSettings.matchDomainInSet(host, alreadyAllowedGlobal) != null) continue
        val pkg = e.packageName?.takeIf { it.isNotBlank() }
        val perAppSet = pkg?.let { alreadyAllowedPerApp[it] }
        if (perAppSet != null && io.github.jack4b.shield.data.adblock.AdblockSettings.matchDomainInSet(host, perAppSet) != null) continue
        val key = pkg ?: e.app?.takeIf { it.isNotBlank() } ?: "?"
        val label = e.app?.takeIf { it.isNotBlank() } ?: pkg ?: unknownAppLabel
        val acc = byApp.getOrPut(key) { AppAcc(key, pkg, label, e.time, 0) }
        if (e.time > acc.latestMs) acc.latestMs = e.time
        acc.totalHits++
        val dAcc = acc.domains[host]
        if (dAcc != null) {
            dAcc.count++
            if (e.time > dAcc.latestMs) {
                dAcc.latestMs = e.time
                if (e.reason.isNotBlank()) dAcc.reason = e.reason
            }
        } else if (acc.domains.size < maxDomainsPerApp) {
            acc.domains[host] = DomainAcc(host, e.time, 1, e.reason)
        }
    }

    return byApp.values
        .filter { it.domains.isNotEmpty() }
        .sortedByDescending { it.latestMs }
        .take(maxApps)
        .map { acc ->
            val doms = acc.domains.values
                .sortedByDescending { it.latestMs }
                .map { d ->
                    RecentBlockCandidate(
                        domain = d.domain,
                        appLabel = acc.label,
                        packageName = acc.pkg,
                        timestampMs = d.latestMs,
                        withinWindow = true,
                        reason = d.reason,
                        count = d.count,
                        looksLikeTelemetry = looksLikeTelemetryOrAd(d.domain, d.reason),
                    )
                }
            AppRecentBlocks(
                key = acc.key,
                packageName = acc.pkg,
                appLabel = acc.label,
                latestMs = acc.latestMs,
                totalBlockedHits = acc.totalHits,
                domains = doms,
            )
        }
}

/** Wybiera najkrótsze niepuste okno czasu przy otwarciu arkusza (30 s → 2 min → 10 min → Sesja). */
internal fun pickInitialRecentWindow(
    entries: List<QueryLogEntry>,
    nowMs: Long,
    alreadyAllowedGlobal: Set<String> = emptySet(),
    alreadyAllowedPerApp: Map<String, Set<String>> = emptyMap(),
): RecentBlockWindow {
    for (win in RecentBlockWindow.entries) {
        val found = recentBlockedByApp(
            entries = entries,
            nowMs = nowMs,
            windowMs = win.windowMs,
            alreadyAllowedGlobal = alreadyAllowedGlobal,
            alreadyAllowedPerApp = alreadyAllowedPerApp,
            maxApps = 1,
            maxDomainsPerApp = 1,
        )
        if (found.isNotEmpty()) return win
    }
    return RecentBlockWindow.SEC_30
}

/** Zwięzła karta „Coś nie działa?” uruchamiająca asystenta ostatnich blokad według aplikacji. */
@Composable
internal fun QuickFixTriggerButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m),
        ) {
            IconBubble(
                Icons.Rounded.Build,
                container = scheme.primaryContainer,
                content = scheme.primary,
                size = 38,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.fix_btn), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.fix_title_v2),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Wysuwany arkusz „Ostatnie blokady” pogrupowany po aplikacjach.
 *
 * Ważne dla stabilności UX i animacji:
 * - Arkusz ma stałą wysokość (84% ekranu) i wewnętrzny [LazyColumn] ze stabilnymi kluczami —
 *   rozwijanie kart aplikacji ani zmiana okna czasu nie zmienia wysokości [ModalBottomSheet], więc
 *   nie uruchamia ponownie sprężynowych kotwic M3 (zero „trzęsienia jak galaretka”).
 * - Lista jest zamrażana jako zrzut w chwili otwarcia (z ręcznym przyciskiem Odśwież +N),
 *   dzięki czemu domeny nie znikają ani nie przeskakują spod palca podczas czytania.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickTroubleshooterSheet(
    log: List<QueryLogEntry>,
    userAllowed: Set<String>,
    appAllowed: Map<String, Set<String>> = emptyMap(),
    onAllowDomain: (String) -> Unit,
    onAllowInApp: (String, String) -> Unit = { _, d -> onAllowDomain(d) },
    onStartBankingMode: () -> Unit,
    onPause5m: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        QuickTroubleshooterContent(
            log = log,
            userAllowed = userAllowed,
            appAllowed = appAllowed,
            onAllowDomain = onAllowDomain,
            onAllowInApp = onAllowInApp,
            onStartBankingMode = {
                onStartBankingMode()
                onDismiss()
            },
            onPause5m = {
                onPause5m()
                onDismiss()
            },
            inModalSheet = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickTroubleshooterContent(
    log: List<QueryLogEntry>,
    userAllowed: Set<String>,
    appAllowed: Map<String, Set<String>> = emptyMap(),
    onAllowDomain: (String) -> Unit,
    onAllowInApp: (String, String) -> Unit = { _, d -> onAllowDomain(d) },
    onStartBankingMode: () -> Unit,
    onPause5m: () -> Unit,
    nowMs: Long? = null,
    inModalSheet: Boolean = false,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val unknownLabel = stringResource(R.string.unknown_app)

    // Zamrożony zrzut z chwili otwarcia arkusza: blokady w tle nie przesuwają wierszy pod palcem.
    var snapshotLog by remember { mutableStateOf(log) }
    var snapshotNowMs by remember { mutableStateOf(nowMs ?: System.currentTimeMillis()) }

    var window by rememberSaveable {
        mutableStateOf(pickInitialRecentWindow(snapshotLog, snapshotNowMs, userAllowed, appAllowed))
    }

    val groups = remember(snapshotLog, userAllowed, appAllowed, window, snapshotNowMs, unknownLabel) {
        recentBlockedByApp(
            entries = snapshotLog,
            nowMs = snapshotNowMs,
            windowMs = window.windowMs,
            alreadyAllowedGlobal = userAllowed,
            alreadyAllowedPerApp = appAllowed,
            unknownAppLabel = unknownLabel,
        )
    }
    val hasAnyInSession = remember(snapshotLog, userAllowed, appAllowed, snapshotNowMs, unknownLabel) {
        if (groups.isNotEmpty()) true
        else recentBlockedByApp(
            entries = snapshotLog,
            nowMs = snapshotNowMs,
            windowMs = null,
            alreadyAllowedGlobal = userAllowed,
            alreadyAllowedPerApp = appAllowed,
            unknownAppLabel = unknownLabel,
            maxApps = 1,
            maxDomainsPerApp = 1,
        ).isNotEmpty()
    }

    // Stabilny zbiór rozwiniętych kart (klucze aplikacji — nie zależy od zmieniającego się indeksu).
    var expandedKeys by remember {
        mutableStateOf(groups.take(2).mapTo(LinkedHashSet()) { it.key }.toSet())
    }

    val latestSnapshotTime = remember(snapshotLog) { snapshotLog.maxOfOrNull { it.time } ?: 0L }
    val newBlocksCount = remember(log, latestSnapshotTime) {
        if (log === snapshotLog) 0 else log.count { it.blocked && it.time > latestSnapshotTime }
    }

    fun selectWindow(next: RecentBlockWindow) {
        window = next
        val nextGroups = recentBlockedByApp(
            entries = snapshotLog,
            nowMs = snapshotNowMs,
            windowMs = next.windowMs,
            alreadyAllowedGlobal = userAllowed,
            alreadyAllowedPerApp = appAllowed,
            unknownAppLabel = unknownLabel,
            maxApps = 2,
            maxDomainsPerApp = 1,
        )
        if (nextGroups.isNotEmpty() && nextGroups.none { it.key in expandedKeys }) {
            expandedKeys = expandedKeys + nextGroups.first().key
        }
    }

    fun refreshSnapshot() {
        val freshNow = nowMs ?: System.currentTimeMillis()
        snapshotLog = log
        snapshotNowMs = freshNow
        val freshGroups = recentBlockedByApp(
            entries = log,
            nowMs = freshNow,
            windowMs = window.windowMs,
            alreadyAllowedGlobal = userAllowed,
            alreadyAllowedPerApp = appAllowed,
            unknownAppLabel = unknownLabel,
            maxApps = 2,
            maxDomainsPerApp = 1,
        )
        if (freshGroups.isNotEmpty() && freshGroups.none { it.key in expandedKeys }) {
            expandedKeys = expandedKeys + freshGroups.first().key
        }
    }

    val handleAllowInApp: (String, String, String) -> Unit = { pkg, domain, appLabel ->
        onAllowInApp(pkg, domain)
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.fix_allowed_app_toast, domain, appLabel),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
    val handleAllowGlobal: (String) -> Unit = { domain ->
        onAllowDomain(domain)
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.fix_allowed_toast, domain),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    val rootModifier = if (inModalSheet) {
        Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.84f)
            .navigationBarsPadding()
            .padding(horizontal = Spacing.screen)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(bottom = Spacing.l)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = rootModifier,
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.fix_title_v2), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.fix_sub_v2),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            if (newBlocksCount > 0) {
                FilledTonalButton(
                    onClick = { refreshSnapshot() },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp).padding(end = 4.dp))
                    Text("+$newBlocksCount", maxLines = 1, softWrap = false)
                }
            } else {
                IconButton(onClick = { refreshSnapshot() }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.fix_refresh))
                }
            }
        }

        // Wybór przedziału czasu: 30 s | 2 min | 10 min | Sesja (FlowRow nie ucina etykiet przy 130% czcionki)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.fillMaxWidth(),
        ) {
            RecentBlockWindow.entries.forEach { opt ->
                FilterChip(
                    selected = window == opt,
                    onClick = { selectWindow(opt) },
                    label = { Text(stringResource(opt.labelRes), maxLines = 1, softWrap = false) },
                )
            }
        }

        if (inModalSheet) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                contentPadding = PaddingValues(vertical = Spacing.xs),
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                if (groups.isEmpty()) {
                    item(key = "empty") {
                        QuickTroubleshooterEmptyCard(
                            hasAnyInSession = hasAnyInSession,
                            window = window,
                            onShowAll = { selectWindow(RecentBlockWindow.ALL) },
                        )
                    }
                } else {
                    items(groups, key = { it.key }) { group ->
                        val isExpanded = group.key in expandedKeys
                        AppRecentBlockCard(
                            group = group,
                            isExpanded = isExpanded,
                            nowMs = snapshotNowMs,
                            onToggle = {
                                expandedKeys = if (isExpanded) expandedKeys - group.key else expandedKeys + group.key
                            },
                            onAllowInApp = handleAllowInApp,
                            onAllowGlobal = handleAllowGlobal,
                        )
                    }
                }
            }
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (groups.isEmpty()) {
                    QuickTroubleshooterEmptyCard(
                        hasAnyInSession = hasAnyInSession,
                        window = window,
                        onShowAll = { selectWindow(RecentBlockWindow.ALL) },
                    )
                } else {
                    groups.forEach { group ->
                        key(group.key) {
                            val isExpanded = group.key in expandedKeys
                            AppRecentBlockCard(
                                group = group,
                                isExpanded = isExpanded,
                                nowMs = snapshotNowMs,
                                onToggle = {
                                    expandedKeys = if (isExpanded) expandedKeys - group.key else expandedKeys + group.key
                                },
                                onAllowInApp = handleAllowInApp,
                                onAllowGlobal = handleAllowGlobal,
                            )
                        }
                    }
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxWidth().padding(bottom = if (inModalSheet) Spacing.m else 0.dp),
        ) {
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilledTonalButton(
                    onClick = onStartBankingMode,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Icon(Icons.Rounded.ShieldMoon, null, modifier = Modifier.size(18.dp).padding(end = 6.dp))
                    Text(stringResource(R.string.fix_bank_5m), maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onPause5m,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Icon(Icons.Rounded.Pause, null, modifier = Modifier.size(18.dp).padding(end = 6.dp))
                    Text(stringResource(R.string.fix_pause_5m), maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun QuickTroubleshooterEmptyCard(
    hasAnyInSession: Boolean,
    window: RecentBlockWindow,
    onShowAll: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = scheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.padding(Spacing.m),
        ) {
            Text(
                stringResource(if (hasAnyInSession && window != RecentBlockWindow.ALL) R.string.fix_empty_window else R.string.fix_empty_all),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            if (hasAnyInSession && window != RecentBlockWindow.ALL) {
                FilledTonalButton(onClick = onShowAll) {
                    Text(stringResource(R.string.fix_expand_window), maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppRecentBlockCard(
    group: AppRecentBlocks,
    isExpanded: Boolean,
    nowMs: Long,
    onToggle: () -> Unit,
    onAllowInApp: (pkg: String, domain: String, appLabel: String) -> Unit,
    onAllowGlobal: (domain: String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val ago = formatAgo(nowMs - group.latestMs)
    val domainsText = pluralStringResource(R.plurals.fix_app_domains, group.domains.size, group.domains.size)
    val realPkg = group.packageName?.takeIf { isRealPackage(it) }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, if (isExpanded) scheme.primary.copy(alpha = 0.35f) else scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = Spacing.m, vertical = Spacing.s),
            ) {
                io.github.jack4b.shield.data.apps.AppIcon(group.packageName ?: "?", 32.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        group.appLabel,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(R.string.fix_app_meta_v2, domainsText, ago),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Icon(
                    if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = ShieldTheme.muted,
                )
            }
            if (isExpanded) {
                group.domains.forEach { item ->
                    key(item.domain) {
                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.s),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    breakableHost(item.domain),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                if (item.count > 1) {
                                    Text(
                                        "×${item.count}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ShieldTheme.status.danger.content,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                            val itemAgo = formatAgo(nowMs - item.timestampMs)
                            val meta = buildString {
                                if (item.looksLikeTelemetry) {
                                    append(stringResource(R.string.fix_tag_telemetry))
                                }
                                if (item.reason.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(item.reason)
                                }
                                if (isNotEmpty()) append(" · ")
                                append(itemAgo)
                            }
                            Text(
                                meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.looksLikeTelemetry) ShieldTheme.status.suspicious.content else scheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (realPkg != null) {
                                    FilledTonalButton(
                                        onClick = { onAllowInApp(realPkg, item.domain, group.appLabel) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp).padding(end = 4.dp))
                                        Text(stringResource(R.string.fix_allow_in_app), maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        onClick = { onAllowGlobal(item.domain) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(stringResource(R.string.fix_allow_global), maxLines = 1, softWrap = false)
                                    }
                                } else {
                                    FilledTonalButton(
                                        onClick = { onAllowGlobal(item.domain) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    ) {
                                        Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp).padding(end = 4.dp))
                                        Text(stringResource(R.string.fix_allow_btn), maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun formatAgo(deltaMs: Long): String {
    val sec = (deltaMs.coerceAtLeast(0L) / 1_000L).toInt()
    return if (sec < 60) {
        stringResource(R.string.fix_ago_sec, sec.coerceAtLeast(1))
    } else {
        stringResource(R.string.fix_ago_min, (sec / 60).coerceAtLeast(1))
    }
}

/**
 * Karta „Podsumowanie prywatności” (7 / 30 dni): zatrzymane zapytania, szacowany zaoszczędzony transfer,
 * top 3 najbardziej gadatliwe zainstalowane aplikacje oraz udostępnianie bez wrażliwych danych.
 */
@Composable
internal fun PrivacySummaryCard(
    week: List<DayReport>,
    month: List<DayReport>,
    installedPkgs: Set<String>?,
    onOpenApp: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    var thirtyDays by rememberSaveable { mutableStateOf(false) }
    val period = if (thirtyDays && month.isNotEmpty()) month else week
    val daysCount = if (thirtyDays) 30 else 7
    val totalBlocked = remember(period) { period.sumOf { it.blocked.toLong() } }
    val savedText = remember(totalBlocked) { DataSaved.formatBytes(DataSaved.estimateBytesForCount(totalBlocked)) }
    val blockedFmt = remember(totalBlocked) { "%,d".format(totalBlocked).replace(',', '\u00A0') }
    val chattiest = remember(period, installedPkgs) {
        NetworkInsights.apps(period)
            .filter { it.total > 0 && isRealPackage(it.packageName) && (installedPkgs == null || it.packageName in installedPkgs) }
            .take(3)
    }
    val scheme = MaterialTheme.colorScheme
    val shareBody = stringResource(R.string.priv_sum_share_text, blockedFmt, savedText, daysCount)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.padding(Spacing.l),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconBubble(Icons.Rounded.Shield, container = scheme.primaryContainer, content = scheme.primary, size = 36)
                Text(
                    stringResource(R.string.priv_sum_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
            }

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val options = listOf(false to stringResource(R.string.priv_sum_7d), true to stringResource(R.string.priv_sum_30d))
                options.forEachIndexed { i, (is30, label) ->
                    SegmentedButton(
                        selected = thirtyDays == is30,
                        onClick = { thirtyDays = is30 },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    ) {
                        Text(label, maxLines = 1, softWrap = false)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.priv_sum_blocked), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                        Text(blockedFmt, style = MaterialTheme.typography.titleLarge, color = scheme.primary, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.priv_sum_saved), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                        Text(savedText, style = MaterialTheme.typography.titleLarge, color = ShieldTheme.status.safe.content, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (chattiest.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        stringResource(R.string.priv_sum_chattiest),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    chattiest.forEachIndexed { idx, app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenApp(app.packageName) }
                                .padding(vertical = 4.dp),
                        ) {
                            Text("${idx + 1}.", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                            io.github.jack4b.shield.data.apps.AppIcon(app.packageName, 24.dp)
                            Text(
                                app.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                NetworkInsights.fmt(app.total),
                                style = MaterialTheme.typography.labelLarge,
                                color = ShieldTheme.status.danger.content,
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { onShare(shareBody) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            ) {
                Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp).padding(end = 6.dp))
                Text(stringResource(R.string.priv_sum_share), maxLines = 1, softWrap = false)
            }
        }
    }
}
