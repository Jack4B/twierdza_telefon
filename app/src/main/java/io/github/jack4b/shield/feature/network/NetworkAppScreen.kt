package io.github.jack4b.shield.feature.network

import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import kotlinx.coroutines.launch

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AppWeek
import io.github.jack4b.shield.data.adblock.NetworkInsights
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.feature.adblock.AdblockUiState
import io.github.jack4b.shield.feature.adblock.AdblockViewModel
import io.github.jack4b.shield.feature.adblock.AppEntry
import io.github.jack4b.shield.feature.adblock.AppMode
import io.github.jack4b.shield.feature.adblock.AppsActions
import io.github.jack4b.shield.feature.adblock.LogActions
import io.github.jack4b.shield.feature.adblock.LogEntryRow
import io.github.jack4b.shield.feature.adblock.rememberPinGate
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.MetaRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Szczegóły aplikacji: zapora (tryb), tymczasowe odblokowanie, 7 dni blokad, domeny, ostatnie zapytania. */
@Composable
fun NetworkAppScreen(packageName: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val week = rememberLiveWeek(c, 0)
    val app by produceState<AppEntry?>(null, packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val info = pm.getApplicationInfo(packageName, 0)
                AppEntry(packageName, pm.getApplicationLabel(info).toString(), false, runCatching { info.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull())
            }.getOrNull()
        }
    }
    val (gate, pinDialog) = rememberPinGate(state.settings.family)
    pinDialog()
    val (explain, domainSheet) = rememberDomainInfo(state.settings, gate)
    domainSheet()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val trackerResult by produceState<io.github.jack4b.shield.data.privacy.CachedTrackerResult?>(null, packageName) {
        value = if (isRealPackage(packageName)) c.trackerRadar.scanPackage(packageName) else null
    }
    val shizukuStatus by c.shizukuManager.status.collectAsStateWithLifecycle()
    val shizukuReady = shizukuStatus is io.github.jack4b.shield.data.shizuku.ShizukuStatus.Ready
    var shizukuReload by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val appOps by produceState<io.github.jack4b.shield.data.shizuku.ShizukuAppOps?>(null, packageName, shizukuReady, shizukuReload) {
        value = if (shizukuReady && isRealPackage(packageName)) c.shizukuManager.inspectAppOps(packageName) else null
    }
    NetworkAppContent(
        packageName = packageName,
        app = app,
        appWeek = NetworkInsights.appWeek(week, packageName),
        state = state,
        appActions = rememberAppModeActions(state.settings, gate),
        logActions = LogActions(
            onEnableLog = { vm.setLog(true) },
            onAllow = { d -> gate.guard { vm.addDomain(d, false) } },
            onBlock = { vm.addDomain(it, true) },
            onUnblockApp = { pkg, m -> gate.guard { vm.unblockApp(pkg, m) } },
            onBlockApp = vm::blockApp,
            onExplain = { d, pkg, label -> explain(DomainTarget(d, pkg?.takeIf(::isRealPackage), label)) },
        ),
        onBack = onBack,
        onExplain = explain,
        onAllowDomainInApp = { domain ->
            gate.guard {
                scope.launch {
                    val ok = c.adblockRepository.setAppAllowed(packageName, domain, true)
                    if (!ok) {
                        android.widget.Toast.makeText(context, context.getString(R.string.neta_app_allowed_invalid), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        },
        onRemoveDomainInApp = { domain ->
            scope.launch { c.adblockRepository.setAppAllowed(packageName, domain, false) }
        },
        onFavorite = { on -> scope.launch { c.adblockRepository.setFavorite(packageName, on) } },
        onScreenOffBlocked = { block ->
            if (!block) gate.guard { vm.setAppScreenOffBlocked(packageName, false) }
            else vm.setAppScreenOffBlocked(packageName, true)
        },
        trackerResult = trackerResult,
        shizukuOps = appOps,
        onShizukuBackground = { restrict ->
            scope.launch {
                c.shizukuManager.setBackgroundRestricted(packageName, restrict)
                shizukuReload++
            }
        },
        onShizukuClipboard = { block ->
            scope.launch {
                c.shizukuManager.setClipboardBlocked(packageName, block)
                shizukuReload++
            }
        },
        onShizukuOverlay = { block ->
            scope.launch {
                c.shizukuManager.setOverlayBlocked(packageName, block)
                shizukuReload++
            }
        },
        onShizukuForceStop = {
            scope.launch {
                if (c.shizukuManager.forceStop(packageName)) {
                    android.widget.Toast.makeText(context, context.getString(R.string.shizuku_forcestop_toast), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NetworkAppContent(
    packageName: String,
    app: AppEntry?,
    appWeek: AppWeek?,
    state: AdblockUiState,
    appActions: AppsActions,
    logActions: LogActions,
    onBack: () -> Unit,
    onExplain: (DomainTarget) -> Unit = {},
    onAllowDomainInApp: (String) -> Unit = {},
    onRemoveDomainInApp: (String) -> Unit = {},
    onFavorite: (Boolean) -> Unit = {},
    onScreenOffBlocked: (Boolean) -> Unit = {},
    trackerResult: io.github.jack4b.shield.data.privacy.CachedTrackerResult? = null,
    shizukuOps: io.github.jack4b.shield.data.shizuku.ShizukuAppOps? = null,
    onShizukuBackground: (Boolean) -> Unit = {},
    onShizukuClipboard: (Boolean) -> Unit = {},
    onShizukuOverlay: (Boolean) -> Unit = {},
    onShizukuForceStop: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val s = ShieldTheme.status
    val settings = state.settings
    val mode = modeOf(settings, packageName)
    val until = settings.tempExcluded[packageName]?.takeIf { it > System.currentTimeMillis() }
    val real = isRealPackage(packageName)
    val label = if (packageName == "?") stringResource(R.string.unknown_app) else app?.label ?: appWeek?.label ?: packageName
    val recent: List<QueryLogEntry> = state.log.filter { it.packageName == packageName }.take(30)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(label, maxLines = 1) },
                actions = {
                    if (real) {
                        IconButton(
                            onClick = {
                                val intent = android.content.Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.fromParts("package", packageName, null),
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(intent) }
                            },
                        ) {
                            Icon(
                                androidx.compose.material.icons.Icons.Rounded.Settings,
                                stringResource(R.string.neta_open_system_info),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val fav = packageName in settings.favoriteApps
                        IconButton(onClick = { onFavorite(!fav) }) {
                            Icon(
                                if (fav) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                stringResource(if (fav) R.string.fav_remove else R.string.fav_add),
                                tint = if (fav) s.suspicious.content else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                            app?.icon?.let { Image(it, null, Modifier.size(48.dp)) } ?: IconBubble(Icons.Rounded.Apps, size = 48)
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.titleLarge)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = if (real) {
                                        Modifier.clickable {
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("package", packageName))
                                            android.widget.Toast.makeText(context, context.getString(R.string.neta_pkg_copied), android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    } else Modifier,
                                ) {
                                    MetaRow(packageName, modifier = Modifier.weight(1f, fill = false))
                                    if (real) {
                                        Icon(
                                            androidx.compose.material.icons.Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            }
                            trackerResult?.let { io.github.jack4b.shield.feature.scan.PrivacyGradeBadge(it.grade) }
                        }
                        if (!real) {
                            Text(
                                if (packageName == "?") {
                                    stringResource(R.string.neta_1) +
                                        stringResource(R.string.neta_2)
                                } else {
                                    stringResource(R.string.neta_3)
                                },
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            val bankMatch = io.github.jack4b.shield.engine.apps.BankingApps.match(packageName)
                            if (bankMatch != null) {
                                Text(
                                    stringResource(
                                        R.string.neta_banking_note,
                                        bankMatch.region.name,
                                        stringResource(bankingCategoryLabel(bankMatch.category)),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = s.safe.content,
                                )
                            }
                            Text(
                                when (mode) {
                                    AppMode.FILTERED -> stringResource(R.string.neta_4)
                                    AppMode.WIFI_ONLY -> stringResource(R.string.neta_wifi_only)
                                    AppMode.BYPASS -> stringResource(R.string.neta_5)
                                    AppMode.BLOCKED -> stringResource(R.string.neta_6)
                                },
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        until?.let {
                            Text(
                                stringResource(R.string.temp_unblocked_until, SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it))),
                                style = MaterialTheme.typography.labelLarge, color = s.suspicious.content,
                            )
                        }
                    }
                }
            }
            if (real) item { SectionHeader(stringResource(R.string.neta_7)) }
            if (real) item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            AppMode.entries.forEach { m ->
                                FilterChip(selected = mode == m, onClick = { appActions.onMode(packageName, m) }, label = { Text(stringResource(m.label)) })
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            when {
                                until != null -> Button(onClick = { appActions.onUnblockFor(packageName, 0) }) { Text(stringResource(R.string.neta_8)) }
                                mode != AppMode.BYPASS -> {
                                    val restricted = mode == AppMode.BLOCKED || mode == AppMode.WIFI_ONLY
                                    OutlinedButton(onClick = { appActions.onUnblockFor(packageName, 15) }) { Text(stringResource(if (restricted) R.string.let_in_15 else R.string.no_filter_15)) }
                                    OutlinedButton(onClick = { appActions.onUnblockFor(packageName, 60) }) { Text(stringResource(if (restricted) R.string.let_in_60 else R.string.no_filter_60)) }
                                }
                            }
                        }
                    }
                    io.github.jack4b.shield.ui.components.SwitchRow(
                        title = stringResource(R.string.neta_screen_off_title),
                        subtitle = stringResource(R.string.neta_screen_off_desc),
                        checked = packageName in settings.screenOffBlockedApps,
                        onCheckedChange = onScreenOffBlocked,
                        enabled = mode != AppMode.BYPASS && mode != AppMode.BLOCKED,
                    )
                }
            }
            if (real && shizukuOps != null) {
                item { SectionHeader(stringResource(R.string.shizuku_app_section)) }
                item {
                    GroupCard {
                        io.github.jack4b.shield.ui.components.SwitchRow(
                            title = stringResource(R.string.shizuku_bg_title),
                            subtitle = stringResource(R.string.shizuku_bg_desc),
                            checked = shizukuOps.backgroundRestricted,
                            onCheckedChange = onShizukuBackground,
                        )
                        io.github.jack4b.shield.ui.components.SwitchRow(
                            title = stringResource(R.string.shizuku_clip_title),
                            subtitle = stringResource(R.string.shizuku_clip_desc),
                            checked = shizukuOps.clipboardBlocked,
                            onCheckedChange = onShizukuClipboard,
                        )
                        io.github.jack4b.shield.ui.components.SwitchRow(
                            title = stringResource(R.string.shizuku_overlay_title),
                            subtitle = stringResource(R.string.shizuku_overlay_desc),
                            checked = shizukuOps.overlayBlocked,
                            onCheckedChange = onShizukuOverlay,
                        )
                        GroupItem(Modifier.padding(Spacing.m)) {
                            OutlinedButton(onClick = onShizukuForceStop, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.shizuku_forcestop_btn))
                            }
                        }
                    }
                }
            }
            if (real && trackerResult != null) {
                item { SectionHeader(stringResource(R.string.tr_title)) }
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                                io.github.jack4b.shield.feature.scan.PrivacyGradeBadge(trackerResult.grade)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        stringResource(R.string.tr_grade_label, trackerResult.grade.letter),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        if (trackerResult.trackers.isEmpty()) stringResource(R.string.tr_no_trackers)
                                        else androidx.compose.ui.res.pluralStringResource(R.plurals.tr_count, trackerResult.trackers.size, trackerResult.trackers.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (trackerResult.trackers.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                    trackerResult.trackers.forEach { sig ->
                                        Surface(
                                            shape = androidx.compose.foundation.shape.CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        ) {
                                            Text(
                                                "${sig.name} · ${stringResource(io.github.jack4b.shield.feature.scan.trackerCategoryLabel(sig.category))}",
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.neta_9)) }
            item { AppWeekCard(appWeek) }
            val domains = appWeek?.domains.orEmpty().entries
                .filter { it.key != io.github.jack4b.shield.data.adblock.AppStatsCollector.OTHER }
                .sortedByDescending { it.value }.take(20).map { it.key to it.value }
            if (domains.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.neta_10)) }
                item { Hint(stringResource(R.string.di_app_hint)) }
                item {
                    val inApp = stringResource(R.string.di_allowed_app_short)
                    val everywhere = stringResource(R.string.hist_24)
                    DomainsCard(
                        domains,
                        allowedLabel = { d ->
                            when {
                                settings.isAllowedInApp(packageName, d) -> inApp
                                settings.isUserAllowed(d) -> everywhere
                                else -> null
                            }
                        },
                        onOpen = { onExplain(DomainTarget(it, packageName.takeIf { real }, label)) },
                    )
                }
            }
            if (real) {
                val allowedForApp = settings.appAllowed[packageName].orEmpty().sorted()
                item { SectionHeader(stringResource(R.string.neta_app_allowed_sec)) }
                item {
                    var newDomain by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text(
                                stringResource(R.string.neta_app_allowed_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            allowedForApp.forEach { dom ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        io.github.jack4b.shield.ui.components.breakableHost(dom),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = s.safe.content,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = { onRemoveDomainInApp(dom) }) {
                                        Icon(
                                            androidx.compose.material.icons.Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.neta_app_allowed_remove_cd, dom),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            androidx.compose.material3.OutlinedTextField(
                                value = newDomain,
                                onValueChange = { newDomain = it },
                                singleLine = true,
                                placeholder = { Text(stringResource(R.string.neta_app_allowed_placeholder)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedButton(
                                onClick = {
                                    val candidate = newDomain.trim()
                                    if (candidate.isNotEmpty()) {
                                        onAllowDomainInApp(candidate)
                                        newDomain = ""
                                    }
                                },
                                enabled = newDomain.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.neta_app_allowed_add))
                            }
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.neta_11)) }
            if (!settings.logEnabled) {
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text(
                                stringResource(R.string.neta_12),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(onClick = logActions.onEnableLog) { Text(stringResource(R.string.neta_13)) }
                        }
                    }
                }
            } else if (recent.isEmpty()) {
                item { Hint(stringResource(R.string.neta_14)) }
            } else {
                items(recent, key = { it.id }) { LogEntryRow(it, state, logActions) }
            }
        }
    }
}

@Composable
private fun AppWeekCard(a: AppWeek?) {
    val s = ShieldTheme.status
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = Spacing.l, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            if (a == null) {
                Text(
                    stringResource(R.string.neta_15),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val inRow = fits(maxWidth, 280.dp)
                val numbers: List<@Composable (Modifier) -> Unit> = listOf(
                    { m -> Num(NetworkInsights.fmt(a.today), stringResource(R.string.day_today), s.danger.content, m) },
                    { m -> Num(NetworkInsights.fmt(a.total), stringResource(R.string.stat_in_7_days), s.danger.content, m) },
                    { m -> Num(NetworkInsights.fmt(a.servers), stringResource(R.string.neta_16), s.suspicious.content, m) },
                )
                if (inRow) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) { numbers.forEach { it(Modifier.weight(1f)) } }
                else Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) { numbers.forEach { it(Modifier.fillMaxWidth()) } }
            }
            val color = s.danger.content
            val base = MaterialTheme.colorScheme.surfaceContainerHighest
            val max = (a.perDay.maxOrNull() ?: 0).coerceAtLeast(1)
            val chartDesc = androidx.compose.ui.res.stringResource(R.string.chart_days_desc, a.perDay.joinToString())
            Canvas(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = chartDesc }) {
                val slot = size.width / 7f
                val bar = slot * 0.55f
                a.perDay.forEachIndexed { i, v ->
                    val x = i * slot + (slot - bar) / 2
                    val h = (size.height * v / max).coerceAtLeast(3f)
                    drawRoundRect(if (v == 0) base else color, Offset(x, size.height - h), Size(bar, h), CornerRadius(bar / 4, bar / 4))
                }
            }
            val today = java.time.LocalDate.now()
            Row(Modifier.fillMaxWidth()) {
                (6 downTo 0).forEach { back ->
                    Text(
                        io.github.jack4b.shield.ui.components.dayShort(today.minusDays(back.toLong()).dayOfWeek, androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun Num(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        io.github.jack4b.shield.ui.components.TechLabel(label)
        Text(value, style = io.github.jack4b.shield.ui.theme.TechType.number, color = color, maxLines = 1, softWrap = false)
    }
}
