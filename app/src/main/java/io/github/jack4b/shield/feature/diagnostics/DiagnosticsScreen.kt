package io.github.jack4b.shield.feature.diagnostics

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
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DiagnosticsScreen(
    onBack: () -> Unit,
    onOpenService: (ExternalService) -> Unit,
    onOpenLinks: () -> Unit,
    onOpenCallShield: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: DiagnosticsViewModel = viewModel(factory = DiagnosticsViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    val refreshLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.refresh() }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refresh() }
    val saveTestFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(MalwareScanner.TEST_CONTENT.toByteArray()) } }
            Toast.makeText(context, "Zapisano. Teraz Skaner → Skanuj folder… i wybierz ten folder.", Toast.LENGTH_LONG).show()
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
            Fix.NOTIFICATIONS ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    launchFirst(listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)))
                }
            Fix.NOTIFICATION_ACCESS -> launchFirst(listOf(NotificationAccess.settingsIntent(context), NotificationAccess.listIntent()))
            Fix.REBIND -> {
                SystemChecks.requestListenerRebind(context)
                scope.launch {
                    delay(1_500)
                    viewModel.refresh()
                    viewModel.runMessageTest()
                }
            }
            Fix.RUN_MESSAGE_TEST -> viewModel.runMessageTest()
            Fix.BATTERY -> launchFirst(SystemChecks.batteryIntents(context))
            Fix.SAVE_TEST_FILE -> saveTestFile.launch("tarcza-test.txt")
            Fix.ENABLE_SCAN_NEW -> viewModel.enableScanNewApps()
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
                title = { Text("Test działania") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") } },
                actions = { IconButton(onClick = onRunAll, enabled = !state.running) { Icon(Icons.Rounded.Refresh, "Uruchom ponownie") } },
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
                    state.running && state.results.isEmpty() -> Summary(Icons.Rounded.Refresh, s.unknown, "Sprawdzam…", "To potrwa kilka sekund.")
                    state.problems > 0 -> Summary(
                        Icons.Rounded.Error, s.danger, "Do naprawy: ${state.problems}",
                        "Przy każdym problemie jest przycisk, który prowadzi prosto do właściwego ustawienia.",
                    )
                    state.warnings > 0 -> Summary(
                        Icons.Rounded.Warning, s.suspicious, "Działa, do poprawy: ${state.warnings}",
                        "Ochrona działa, ale można ją wzmocnić.",
                    )
                    else -> Summary(Icons.Rounded.CheckCircle, s.safe, "Wszystko działa", "Każdy moduł przeszedł test na tym telefonie.")
                }
                StatusCard(icon = icon, color = color, title = title, subtitle = subtitle) {
                    Button(onClick = onRunAll, enabled = !state.running) {
                        if (state.running) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("  Trwa test…")
                        } else {
                            Text("Uruchom ponownie")
                        }
                    }
                }
            }
            CheckGroup.entries.forEach { group ->
                val checks = CheckId.entries.filter { it.group == group }
                item(key = "h_${group.name}") { SectionHeader(group.label) }
                item(key = "g_${group.name}") {
                    GroupCard {
                        checks.forEach { id ->
                            val result = state.results[id]
                            CheckItem(id, result, onFix)
                        }
                    }
                }
            }
            item { SectionHeader("Sprawdź w prawdziwym życiu") }
            item {
                GroupCard {
                    ManualStep("Połączenia", "Reguły → zablokuj swój drugi numer (lub prefiks) → zadzwoń z niego. Połączenie zostanie odrzucone, a Tarcza pokaże powiadomienie z „Odblokuj”.")
                    ManualStep("SMS", "Wyślij sobie z drugiego telefonu: „Dopłać 1,99 zł do paczki: ${SystemChecks.TEST_LINK}”. Przyjdzie ostrzeżenie Tarczy.")
                    ManualStep("Linki", "Dotknij linku w SMS-ie lub poczcie → „Otwórz za pomocą” → Tarcza (albo ustaw Tarczę jako domyślną przeglądarkę).")
                    ManualStep("Skaner", "„Zapisz plik testowy” powyżej → Skaner → Skanuj folder… → Pobrane. Wynik: „Plik testowy Tarczy”.")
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
            Text(id.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            when (result?.state) {
                null, CheckState.RUNNING -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                CheckState.OK -> StatusBadge(StatusVisual("OK", Icons.Rounded.CheckCircle, s.safe))
                CheckState.WARN -> StatusBadge(StatusVisual("Uwaga", Icons.Rounded.Warning, s.suspicious))
                CheckState.FAIL -> StatusBadge(StatusVisual("Problem", Icons.Rounded.Error, s.danger))
                CheckState.INFO -> StatusBadge(StatusVisual("Opcja", Icons.Rounded.Info, s.unknown))
            }
        }
        if (result != null) {
            Text(result.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val fix = result.fix
            if (fix != null && result.state != CheckState.RUNNING) {
                if (result.state == CheckState.FAIL || result.state == CheckState.WARN) {
                    FilledTonalButton(onClick = { onFix(fix) }) { Text(fix.label) }
                } else {
                    OutlinedButton(onClick = { onFix(fix) }) { Text(fix.label) }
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
