package io.github.jack4b.shield.feature.diagnostics

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.scan.MalwareScanner
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.feature.calls.CallScreeningRole
import io.github.jack4b.shield.feature.messages.NotificationAccess
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

@Composable
fun DiagnosticsScreen(
    onBack: () -> Unit,
    onOpenService: (ExternalService) -> Unit,
    onOpenLinks: () -> Unit,
    onOpenCallShield: () -> Unit,
    onOpenAdblock: () -> Unit = {},
    onOpenHttps: () -> Unit = {},
    onOpenWireGuard: () -> Unit = {},
    onOpenGuard: () -> Unit = {},
    onOpenKeepAlive: () -> Unit = {},
) {
    val context = LocalContext.current
    val strings = androidx.compose.ui.platform.LocalResources.current
    val viewModel: DiagnosticsViewModel = viewModel(factory = DiagnosticsViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    val refreshLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.refresh() }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refresh() }
    val saveTestFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(MalwareScanner.TEST_CONTENT.toByteArray()) } }
            Toast.makeText(context, strings.getString(R.string.dg_test_saved), Toast.LENGTH_LONG).show()
        }
    }

    fun launchFirst(intents: List<Intent>) {
        for (intent in intents) {
            try {
                refreshLauncher.launch(intent)
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
    }

    val onFix: (Fix) -> Unit = { fix ->
        when (fix) {
            Fix.TRY_LINK -> context.startActivity(SystemChecks.tryLinkIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Fix.DOWNLOAD_CERT, Fix.DOWNLOAD_SIGNATURES -> DiagnosticsViewModel.serviceFor(fix)?.let(onOpenService)
            Fix.LINK_SETTINGS -> onOpenLinks()
            Fix.DEFAULT_BROWSER -> launchFirst(SystemChecks.browserRoleIntents(context))
            Fix.CALL_ROLE -> launchFirst(listOf(CallScreeningRole.requestIntent(context)))
            Fix.OPEN_CALLS -> onOpenCallShield()
            Fix.OPEN_GUARD -> onOpenGuard()
            Fix.NOTIFICATIONS ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    launchFirst(listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)))
                }
            Fix.NOTIFICATION_ACCESS -> launchFirst(listOf(NotificationAccess.settingsIntent(context), NotificationAccess.listIntent()))
            Fix.REBIND -> viewModel.reconnectListener()
            Fix.NOTIFICATION_SETTINGS ->
                launchFirst(listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)))
            Fix.RUN_MESSAGE_TEST -> viewModel.runMessageTest()
            Fix.BATTERY -> onOpenKeepAlive()
            Fix.SAVE_TEST_FILE -> saveTestFile.launch("tarcza-test.txt")
            Fix.ENABLE_SCAN_NEW -> viewModel.enableScanNewApps()
            Fix.OPEN_ADBLOCK -> onOpenAdblock()
            Fix.OPEN_HTTPS -> onOpenHttps()
            Fix.OPEN_WIREGUARD -> onOpenWireGuard()
            Fix.NETWORK_SETTINGS -> launchFirst(listOf(Intent(Settings.ACTION_WIRELESS_SETTINGS)))
        }
    }

    DiagnosticsContent(state = state, onBack = onBack, onRunAll = viewModel::runAll, onFix = onFix)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsContent(
    state: DiagnosticsUiState,
    onBack: () -> Unit,
    onRunAll: () -> Unit,
    onFix: (Fix) -> Unit,
) {
    val s = ShieldTheme.status
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_selftest)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
                actions = { IconButton(onClick = onRunAll, enabled = !state.running) { Icon(Icons.Rounded.Refresh, stringResource(R.string.dg_2)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                val (icon, color, title, subtitle) = when {
                    state.running && state.results.isEmpty() -> Summary(Icons.Rounded.Refresh, s.unknown, "Sprawdzam…", stringResource(R.string.dg_3))
                    state.problems > 0 -> Summary(
                        Icons.Rounded.Error, s.danger, stringResource(R.string.dg_to_fix, state.problems),
                        stringResource(R.string.dg_4),
                    )
                    state.warnings > 0 -> Summary(
                        Icons.Rounded.Warning, s.suspicious, stringResource(R.string.dg_to_improve, state.warnings),
                        stringResource(R.string.dg_5),
                    )
                    else -> Summary(Icons.Rounded.CheckCircle, s.safe, stringResource(R.string.dg_6), stringResource(R.string.dg_7))
                }
                StatusCard(icon = icon, color = color, title = title, subtitle = subtitle) {
                    Button(onClick = onRunAll, enabled = !state.running) {
                        if (state.running) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.dg_8))
                        } else {
                            Text(stringResource(R.string.dg_2))
                        }
                    }
                }
            }
            CheckGroup.entries.forEach { group ->
                val checks = CheckId.entries.filter { it.group == group }
                item(key = "h_${group.name}") { SectionHeader(stringResource(group.label)) }
                item(key = "g_${group.name}") {
                    GroupCard {
                        checks.forEach { id ->
                            val result = state.results[id]
                            CheckItem(id, result, onFix)
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.dg_9)) }
            item {
                GroupCard {
                    ManualStep(stringResource(R.string.onb_feat_calls), stringResource(R.string.dg_10))
                    ManualStep(stringResource(R.string.module_sms), stringResource(R.string.dg_manual_sms, SystemChecks.TEST_LINK))
                    ManualStep("Linki", stringResource(R.string.dg_11))
                    ManualStep("Skaner", stringResource(R.string.dg_12))
                }
            }
            item { Text("", Modifier.padding(bottom = Spacing.xl)) }
        }
    }
}

private data class Summary(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val color: io.github.jack4b.shield.ui.theme.StatusColor,
    val title: String,
    val subtitle: String,
)

@Composable
private fun CheckItem(id: CheckId, result: CheckResult?, onFix: (Fix) -> Unit) {
    val s = ShieldTheme.status
    GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(stringResource(id.title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            when (result?.state) {
                null, CheckState.RUNNING -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                CheckState.OK -> StatusBadge(StatusVisual("OK", Icons.Rounded.CheckCircle, s.safe))
                CheckState.WARN -> StatusBadge(StatusVisual(stringResource(R.string.pa_8), Icons.Rounded.Warning, s.suspicious))
                CheckState.FAIL -> StatusBadge(StatusVisual(stringResource(R.string.dg_13), Icons.Rounded.Error, s.danger))
                CheckState.INFO -> StatusBadge(StatusVisual(stringResource(R.string.dg_14), Icons.Rounded.Info, s.unknown))
            }
        }
        if (result != null) {
            Text(result.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val fix = result.fix
            if (fix != null && result.state != CheckState.RUNNING) {
                if (result.state == CheckState.FAIL || result.state == CheckState.WARN) {
                    FilledTonalButton(onClick = { onFix(fix) }) { Text(stringResource(fix.label)) }
                } else {
                    OutlinedButton(onClick = { onFix(fix) }) { Text(stringResource(fix.label)) }
                }
            }
        }
    }
}

@Composable
private fun ManualStep(title: String, text: String) {
    GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.Top) {
            Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, tint = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
