package io.github.jack4b.shield.feature.scan

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import io.github.jack4b.shield.appContainer
import androidx.compose.foundation.clickable
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.scan.Detection
import io.github.jack4b.shield.data.scan.ScanProgress
import io.github.jack4b.shield.data.scan.ScanTarget
import io.github.jack4b.shield.data.services.OnlineVerdict
import io.github.jack4b.shield.feature.links.UrlOpener
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

data class WatchState(
    val folder: String? = null,
    val lastCheck: Long = 0,
    val found: Int = 0,
    val mode: io.github.jack4b.shield.data.scan.FolderWatcher.LiveMode = io.github.jack4b.shield.data.scan.FolderWatcher.LiveMode.NONE,
    val fullAccess: Boolean = false,
    /** Pobrane pilnowane po ścieżce, ale pełny dostęp do plików został cofnięty. */
    val needsFullAccess: Boolean = false,
)

data class ScanActions(
    val onScanApps: () -> Unit = {},
    val onScanFolder: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onIncludeSystem: (Boolean) -> Unit = {},
    val onScanNewApps: (Boolean) -> Unit = {},
    val onUninstall: (Detection) -> Unit = {},
    val onDelete: (Detection) -> Unit = {},
    val onCheckOnline: (Detection) -> Unit = {},
    val onAutoFileCheck: (Boolean) -> Unit = {},
    val onOpenServices: () -> Unit = {},
    val onOpenUrl: (String) -> Unit = {},
    val onManageSignatures: () -> Unit = {},
    val onOpenAudit: () -> Unit = {},
    val onOpenTrackerRadar: () -> Unit = {},
    val onWatchFolder: () -> Unit = {},
    val onStopWatching: () -> Unit = {},
    /** Systemowe okno „Dostęp do wszystkich plików” (sprawdzanie w chwili zapisu). */
    val onFullAccess: () -> Unit = {},
    /** Pilnuj folderu Pobrane (Android 11+ nie pozwala wybrać go w oknie systemowym). */
    val onWatchDownloads: () -> Unit = {},
    /** Inny folder przez okno systemowe. */
    val onWatchOther: () -> Unit = {},
)

@Composable
fun ScanScreen(
    onBack: () -> Unit,
    onManageSignatures: () -> Unit,
    onOpenAudit: () -> Unit = {},
    onOpenTrackerRadar: () -> Unit = {},
    onOpenServices: () -> Unit = {},
) {
    val viewModel: ScanViewModel = viewModel(factory = ScanViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val appSettings by context.appContainer.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.settings.AppSettings())
    val easyMode = appSettings.isEasy
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel::scanFolder)
    }
    val watcher = context.appContainer.folderWatcher
    val alertStore = context.appContainer.scanAlertStore
    val alerts by alertStore.alerts.collectAsStateWithLifecycle()
    var watch by remember { mutableStateOf(watcher.state()) }
    // Powrót z ustawień systemu (np. po nadaniu dostępu do wszystkich plików) — przełącz tryb i odśwież stan.
    // Wybrano „Pobrane” bez pełnego dostępu → po powrocie z ustawień systemu ustaw pilnowanie automatycznie.
    var pendingDownloads by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        if (pendingDownloads && watcher.hasFullAccess) watcher.watchDownloads()
        pendingDownloads = false
        watcher.refreshLive()
        watch = watcher.state()
        onPauseOrDispose {}
    }
    val watchPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { watcher.setFolder(uri) }
            watch = watcher.state()
        }
    }
    ScanContent(
        state = state,
        onBack = onBack,
        easyMode = easyMode,
        actions = ScanActions(
            onScanApps = viewModel::scanApps,
            onScanFolder = { folderPicker.launch(null) },
            onCancel = viewModel::cancel,
            onIncludeSystem = viewModel::setIncludeSystem,
            onScanNewApps = viewModel::setScanNewApps,
            onUninstall = { d ->
                val pkg = (d.target as? ScanTarget.App)?.packageName ?: return@ScanActions
                context.startActivity(Intent(Intent.ACTION_DELETE, "package:$pkg".toUri()))
                viewModel.markRemoved(d)
            },
            onDelete = { viewModel.deleteDocument(context.contentResolver, it) },
            onCheckOnline = viewModel::checkOnline,
            onAutoFileCheck = viewModel::setAutoFileCheck,
            onOpenServices = onOpenServices,
            onOpenUrl = { UrlOpener.open(context, it) },
            onManageSignatures = onManageSignatures,
            onOpenAudit = onOpenAudit,
            onOpenTrackerRadar = onOpenTrackerRadar,
            onWatchOther = { watchPicker.launch(null) },
            onWatchDownloads = {
                when {
                    watcher.watchDownloads() -> watch = watcher.state()
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R -> {
                        pendingDownloads = true
                        runCatching { context.startActivity(io.github.jack4b.shield.data.scan.FolderWatcher.fullAccessIntent(context)) }
                    }
                }
            },
            onFullAccess = {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    runCatching { context.startActivity(io.github.jack4b.shield.data.scan.FolderWatcher.fullAccessIntent(context)) }
                }
            },
            onStopWatching = {
                watcher.setFolder(null)
                watch = WatchState()
            },
        ),
        watch = watch,
        alerts = alerts,
        onDismissAlert = { alertStore.remove(it) },
        onClearAlerts = { alertStore.clear() },
        onDeleteAlertFile = { alert ->
            val file = io.github.jack4b.shield.data.scan.ScanAlertStore.fileFor(alert)
            if (file != null && runCatching { file.delete() }.getOrDefault(false)) {
                alertStore.remove(alert.id)
                android.widget.Toast.makeText(context, context.getString(R.string.scan_alert_file_deleted), android.widget.Toast.LENGTH_SHORT).show()
            }
        },
        onUninstallAlertApp = { pkg ->
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:$pkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanContent(
    state: ScanUiState,
    actions: ScanActions,
    onBack: () -> Unit,
    watch: WatchState = WatchState(),
    alerts: List<io.github.jack4b.shield.data.scan.ScanAlert> = emptyList(),
    onDismissAlert: (Long) -> Unit = {},
    onClearAlerts: () -> Unit = {},
    onDeleteAlertFile: (io.github.jack4b.shield.data.scan.ScanAlert) -> Unit = {},
    onUninstallAlertApp: (String) -> Unit = {},
    easyMode: Boolean = false,
) {
    val s = ShieldTheme.status
    var choose by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (choose) {
        WatchFolderDialog(
            onDownloads = { choose = false; actions.onWatchDownloads() },
            onOther = { choose = false; actions.onWatchOther() },
            onDismiss = { choose = false },
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.onb_feat_scanner)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            if (alerts.isNotEmpty()) {
                item {
                    val fmt = remember { java.text.SimpleDateFormat("d.MM, HH:mm", java.util.Locale.getDefault()) }
                    GroupCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.s, top = Spacing.m),
                        ) {
                            Text(
                                stringResource(R.string.scan_alerts_title, alerts.size),
                                style = MaterialTheme.typography.titleMedium,
                                color = s.danger.content,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onClearAlerts) {
                                Text(stringResource(R.string.scan_alerts_clear))
                            }
                        }
                        alerts.take(15).forEach { alert ->
                            val danger = alert.verdict == "DANGEROUS"
                            val color = if (danger) s.danger else s.suspicious
                            val loc = stringResource(
                                if (alert.isApp) R.string.scan_alert_pkg else R.string.scan_alert_path,
                                alert.location,
                            )
                            val canDeleteFile = !alert.isApp && io.github.jack4b.shield.data.scan.ScanAlertStore.fileFor(alert) != null
                            GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                                ) {
                                    IconBubble(
                                        Icons.Rounded.GppMaybe,
                                        container = color.container,
                                        content = color.onContainer,
                                        size = 36,
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(alert.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            loc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            "${alert.summary} · ${fmt.format(java.util.Date(alert.timestamp))}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = color.content,
                                        )
                                        if (alert.sha256.isNotBlank()) {
                                            Text(
                                                "SHA-256: ${alert.sha256.take(16)}…",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                                    modifier = Modifier.padding(top = Spacing.xs),
                                ) {
                                    if (alert.isApp) {
                                        OutlinedButton(onClick = { onUninstallAlertApp(alert.location) }) {
                                            Text(stringResource(R.string.action_uninstall))
                                        }
                                    } else if (canDeleteFile) {
                                        OutlinedButton(onClick = { onDeleteAlertFile(alert) }) {
                                            Text(stringResource(R.string.scan_alert_delete_file))
                                        }
                                    }
                                    TextButton(onClick = { onDismissAlert(alert.id) }) {
                                        Text(stringResource(R.string.action_delete))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                StatusCard(
                    icon = if (state.signatures > 0) Icons.Rounded.Security else Icons.Rounded.GppMaybe,
                    color = if (state.signatures > 0) s.safe else s.suspicious,
                    title = if (state.signatures > 0) stringResource(R.string.scan_db_n, state.signatures) else stringResource(R.string.scan_1),
                    subtitle = if (state.signatures > 0) {
                        stringResource(R.string.scan_2)
                    } else {
                        stringResource(R.string.scan_3)
                    },
                ) {
                    if (state.signatures == 0) {
                        Button(onClick = actions.onManageSignatures, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.scan_4)) }
                    } else {
                        TextButton(onClick = actions.onManageSignatures) { Text(stringResource(R.string.scan_5)) }
                    }
                }
            }

            item {
                val t = io.github.jack4b.shield.ui.components.TileAccents
                val ready = state.signatures > 0 && !state.running
                val tiles: List<@Composable (Modifier) -> Unit> = buildList {
                    add { m ->
                        io.github.jack4b.shield.ui.components.ActionTile(
                            Icons.Rounded.Apps, stringResource(R.string.scan_t_apps_title),
                            stringResource(if (state.includeSystem) R.string.scan_t_apps_all else R.string.scan_t_apps_user),
                            t.tertiary, actions.onScanApps, m, enabled = ready,
                        )
                    }
                    add { m ->
                        io.github.jack4b.shield.ui.components.ActionTile(
                            Icons.Rounded.FolderOpen, stringResource(R.string.scan_t_folder_title), stringResource(R.string.scan_t_folder),
                            t.secondary, actions.onScanFolder, m, enabled = ready,
                        )
                    }
                    if (!easyMode) {
                        add { m ->
                            io.github.jack4b.shield.ui.components.ActionTile(
                                Icons.Rounded.Visibility, stringResource(R.string.scan_t_watch),
                                watch.folder ?: stringResource(R.string.tile_off),
                                if (watch.needsFullAccess) t.warn else if (watch.folder != null) t.safe else t.neutral, { choose = true }, m,
                            )
                        }
                        add { m ->
                            io.github.jack4b.shield.ui.components.ActionTile(
                                Icons.Rounded.Security, stringResource(R.string.scan_15), stringResource(R.string.scan_t_audit),
                                t.warn, actions.onOpenAudit, m,
                            )
                        }
                    }
                }
                io.github.jack4b.shield.ui.components.TileGrid(tiles, columns = 2, wideColumns = if (easyMode) 2 else 4, wideColumnsFrom = 600.dp)
            }

            if (!easyMode) {
                item {
                    GroupCard {
                        ListRow(
                            title = stringResource(R.string.tr_title),
                            subtitle = stringResource(R.string.tools_radar_sub),
                            leading = {
                                IconBubble(
                                    Icons.Rounded.Security,
                                    container = MaterialTheme.colorScheme.primaryContainer,
                                    content = MaterialTheme.colorScheme.primary,
                                    size = 40,
                                )
                            },
                            modifier = Modifier.clickable(onClick = actions.onOpenTrackerRadar),
                        )
                    }
                }
            }

            if (!easyMode && watch.folder != null) {
                item {
                    GroupCard {
                        ListRow(
                            title = stringResource(R.string.scan_watched, watch.folder),
                            subtitle = if (watch.needsFullAccess) stringResource(R.string.scan_watch_needs_access) else stringResource(
                                when (watch.mode) {
                                    io.github.jack4b.shield.data.scan.FolderWatcher.LiveMode.FILES -> R.string.scan_watch_files
                                    io.github.jack4b.shield.data.scan.FolderWatcher.LiveMode.MEDIASTORE -> R.string.scan_watch_live
                                    io.github.jack4b.shield.data.scan.FolderWatcher.LiveMode.NONE -> R.string.scan_watch_job
                                },
                            ) + " " + stringResource(R.string.scan_14) +
                                (if (watch.lastCheck > 0) stringResource(R.string.scan_watch_last, java.text.SimpleDateFormat("d.MM, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(watch.lastCheck))) else "") +
                                (if (watch.found > 0) stringResource(R.string.scan_watch_found, watch.found) else ""),
                            leading = { IconBubble(Icons.Rounded.Visibility, size = 40) },
                            trailing = { TextButton(onClick = actions.onStopWatching) { Text(stringResource(R.string.ab_10)) } },
                        )
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            ListRow(
                                title = stringResource(R.string.scan_full_title),
                                subtitle = stringResource(if (watch.fullAccess) R.string.scan_full_on else R.string.scan_full_off),
                                leading = {
                                    IconBubble(
                                        Icons.Rounded.Bolt,
                                        container = if (watch.fullAccess) s.safe.container else MaterialTheme.colorScheme.secondaryContainer,
                                        content = if (watch.fullAccess) s.safe.onContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                        size = 40,
                                    )
                                },
                                modifier = Modifier.clickable(onClick = actions.onFullAccess),
                            )
                        }
                    }
                }
            }

            item {
                GroupCard {
                    if (!easyMode) {
                        SwitchRow(
                            title = stringResource(R.string.scan_8),
                            subtitle = stringResource(R.string.scan_9),
                            checked = state.includeSystem,
                            onCheckedChange = actions.onIncludeSystem,
                            enabled = !state.running,
                        )
                    }
                    SwitchRow(
                        title = stringResource(R.string.scan_10),
                        subtitle = stringResource(R.string.scan_11),
                        checked = state.scanNewApps,
                        onCheckedChange = actions.onScanNewApps,
                    )
                    // 1.1.0: nowe aplikacje i ryzykowne pliki nieznane lokalnej bazie — też online (tylko w trybie Ekspert).
                    if (!easyMode) {
                        val ready = state.onlineSources.isNotEmpty()
                        if (ready) {
                            SwitchRow(
                                title = stringResource(R.string.rep_auto_title),
                                subtitle = stringResource(R.string.rep_auto_on, state.onlineSources.joinToString(", ")),
                                checked = state.autoFileCheck,
                                onCheckedChange = actions.onAutoFileCheck,
                            )
                        } else {
                            ListRow(
                                title = stringResource(R.string.rep_auto_title),
                                subtitle = stringResource(R.string.rep_auto_none),
                                modifier = Modifier.clickable(onClick = actions.onOpenServices),
                            )
                        }
                    }
                }
            }

            when (val p = state.progress) {
                is ScanProgress.Running -> item { RunningCard(p, state.scanKind, actions) }
                is ScanProgress.Done -> {
                    item { ResultSummary(p, state.scanKind) }
                    if (p.detections.isNotEmpty()) {
                        item { SectionHeader(stringResource(R.string.scan_detections_n, p.detections.size)) }
                        items(p.detections, key = { it.sha256 + it.target.label }) { d ->
                            DetectionCard(d, state, actions)
                        }
                    }
                }
                null -> Unit
            }

            item {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
                    Row(Modifier.padding(Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        Icon(Icons.Rounded.CloudOff, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            stringResource(R.string.scan_17) +
                                stringResource(R.string.scan_18),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RunningCard(p: ScanProgress.Running, kind: String, actions: ScanActions) {
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            Text(if (p.total == 0) stringResource(R.string.scan_19) else stringResource(if (kind == "files") R.string.scan_running_files else R.string.scan_running_apps, p.done, p.total), style = MaterialTheme.typography.titleMedium)
            if (p.total == 0) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
            }
            Text(p.current, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = actions.onCancel) { Text(stringResource(R.string.action_cancel)) }
        }
    }
}

@Composable
private fun ResultSummary(p: ScanProgress.Done, kind: String) {
    val s = ShieldTheme.status
    val clean = p.detections.isEmpty()
    StatusCard(
        icon = if (clean) Icons.Rounded.VerifiedUser else Icons.Rounded.GppBad,
        color = if (clean) s.safe else s.danger,
        title = if (clean) stringResource(R.string.scan_20) else stringResource(R.string.scan_found_n, p.detections.size),
        subtitle = stringResource(if (kind == "files") R.string.scan_done_files else R.string.scan_done_apps, p.scanned, "%.1f".format(p.durationMs / 1000.0)) +
            if (p.skipped > 0) stringResource(R.string.scan_skipped, p.skipped) else "",
    )
}

@Composable
private fun DetectionCard(d: Detection, state: ScanUiState, actions: ScanActions) {
    val s = ShieldTheme.status
    val removed = d.sha256 in state.removed
    GroupCard {
        ListRow(
            title = d.target.label,
            subtitle = listOfNotNull(
                (d.target as? ScanTarget.App)?.packageName,
                d.family?.let { stringResource(R.string.scan_family, it) },
                stringResource(R.string.scan_source, runCatching { io.github.jack4b.shield.data.feeds.FeedSource.valueOf(d.source).service.displayName }.getOrDefault(d.source)),
            ).joinToString(" · "),
            leading = { IconBubble(Icons.Rounded.BugReport, container = s.danger.container, content = s.danger.onContainer, size = 40) },
            trailing = null,
        )
        GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
            // Przyciski jeden pod drugim — „Sprawdź online (N)” obok „Odinstaluj” łamał słowa na wąskim ekranie.
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                when {
                    removed -> Text(stringResource(R.string.scan_21), style = MaterialTheme.typography.labelLarge, color = s.safe.content)
                    d.target is ScanTarget.App -> Button(onClick = { actions.onUninstall(d) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.DeleteForever, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.scan_22))
                    }
                    else -> Button(onClick = { actions.onDelete(d) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.DeleteForever, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.scan_23))
                    }
                }
                if (state.onlineSources.isNotEmpty()) {
                    FilledTonalButton(onClick = { actions.onCheckOnline(d) }, enabled = !state.online.containsKey(d.sha256), modifier = Modifier.fillMaxWidth()) {
                        if (state.online.containsKey(d.sha256) && state.online[d.sha256] == null) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Text(stringResource(R.string.rep_check, state.onlineSources.size))
                        }
                    }
                }
            }
            state.online[d.sha256]?.let { report -> ReputationCard(report, actions.onOpenUrl) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Info, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(" SHA-256: ${d.sha256.take(16)}…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Wybór pilnowanego folderu: Pobrane (po ścieżce, pełny dostęp do plików) albo inny przez okno systemowe. */
@Composable
internal fun WatchFolderDialog(onDownloads: () -> Unit, onOther: () -> Unit, onDismiss: () -> Unit, inline: Boolean = false) {
    io.github.jack4b.shield.ui.components.ShieldAlertDialog(
        inline = inline,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.scan_watch_choose)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.scan_watch_downloads),
                        subtitle = stringResource(R.string.scan_watch_downloads_text),
                        leading = { IconBubble(Icons.Rounded.Visibility, size = 40) },
                        modifier = Modifier.clickable(onClick = onDownloads),
                    )
                    ListRow(
                        title = stringResource(R.string.scan_watch_other),
                        subtitle = stringResource(R.string.scan_watch_other_text),
                        leading = { IconBubble(Icons.Rounded.FolderOpen, size = 40) },
                        modifier = Modifier.clickable(onClick = onOther),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
