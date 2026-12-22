package io.github.jack4b.shield.feature.troubleshoot

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.feature.adblock.AdblockMessages
import io.github.jack4b.shield.feature.adblock.AdblockSubpage
import io.github.jack4b.shield.feature.adblock.AdblockUiState
import io.github.jack4b.shield.feature.adblock.AdblockViewModel
import io.github.jack4b.shield.feature.adblock.BrowserTip
import io.github.jack4b.shield.feature.adblock.rememberAdblockActions
import io.github.jack4b.shield.feature.adblock.rememberPinGate
import io.github.jack4b.shield.feature.network.QuickTroubleshooterContent
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

data class TroubleshootNav(
    val onOpenBanks: () -> Unit = {},
    val onOpenDns: () -> Unit = {},
    val onOpenWireGuard: () -> Unit = {},
    val onOpenLists: () -> Unit = {},
    val onOpenHttps: () -> Unit = {},
    val onOpenApps: () -> Unit = {},
    val onOpenDiagnostics: () -> Unit = {},
)

data class TroubleshootActions(
    val onProblem: (Problem?) -> Unit = {},
    val onFix: (TroubleFix) -> Unit = {},
    val onAllowDomain: (String) -> Unit = {},
    val onAllowInApp: (String, String) -> Unit = { _, _ -> },
    val onOpenUrl: (String) -> Unit = {},
)

/** Wiersz „Coś nie działa?” — ten sam na Starcie, w Blokerze i w Sieci, zawsze do tego samego asystenta. */
@Composable
internal fun TroubleshootRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    GroupCard(modifier) {
        ListRow(
            title = stringResource(R.string.trouble_title),
            subtitle = stringResource(R.string.tr_row_sub),
            leading = {
                val c = ShieldTheme.status.suspicious
                IconBubble(Icons.Rounded.Build, container = c.container, content = c.content, size = 40)
            },
            modifier = Modifier.clickable(onClick = onClick),
        )
    }
}

/** Jeden asystent zamiast kilku: pytanie o objaw → ustalenia z bieżącego stanu → naprawa przyciskiem. */
@Composable
fun TroubleshootScreen(initial: Problem? = null, onBack: () -> Unit, nav: TroubleshootNav) {
    val context = LocalContext.current
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    AdblockMessages(vm, state.message, snackbar)
    val actions = rememberAdblockActions(vm, state)
    val (gate, pinDialog) = rememberPinGate(state.settings.family)
    pinDialog()
    var problem by rememberSaveable { mutableStateOf(initial) }
    // „Wstecz” z odpowiedzi wraca do pytania, chyba że weszliśmy od razu w konkretny objaw (np. z wyszukiwarki).
    val back: () -> Unit = { if (problem != null && initial == null) problem = null else onBack() }
    BackHandler(enabled = problem != null && initial == null) { problem = null }
    TroubleshootContent(
        state = state,
        problem = problem,
        actions = TroubleshootActions(
            onProblem = { problem = it },
            onFix = { fix ->
                when (fix) {
                    TroubleFix.PANIC_OFF -> gate.guard { vm.setLockdownMode(false) }
                    TroubleFix.ENABLE -> actions.onEnable()
                    TroubleFix.RESUME -> actions.onResume()
                    TroubleFix.PAUSE -> actions.onPause(5)
                    TroubleFix.FIREWALL_OFF -> actions.onFullFirewall(false)
                    TroubleFix.BANK_MODE -> actions.onBankingMode()
                    TroubleFix.BANKS_BYPASS -> actions.onExcludeBankingApps(true)
                    TroubleFix.OPEN_BANKS -> nav.onOpenBanks()
                    TroubleFix.OPEN_DNS -> nav.onOpenDns()
                    TroubleFix.OPEN_WIREGUARD -> nav.onOpenWireGuard()
                    TroubleFix.WIREGUARD_OFF -> scope.launch { context.appContainer.wireGuardStore.setEnabled(false) }
                    TroubleFix.OPEN_LISTS -> nav.onOpenLists()
                    TroubleFix.OPEN_HTTPS, TroubleFix.CHECK_HTTPS -> nav.onOpenHttps()
                    TroubleFix.OPEN_APPS -> nav.onOpenApps()
                    TroubleFix.PHONE_NETWORK -> runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
                    TroubleFix.SELF_TEST -> nav.onOpenDiagnostics()
                }
            },
            onAllowDomain = { d -> actions.onAddDomain(d, false) },
            onAllowInApp = actions.onAllowDomainInApp,
            onOpenUrl = actions.onOpenUrl,
        ),
        onBack = back,
        snackbar = snackbar,
    )
}

@Composable
fun TroubleshootContent(
    state: AdblockUiState,
    problem: Problem?,
    actions: TroubleshootActions,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    nowMs: Long? = null,
) {
    AdblockSubpage(stringResource(problem?.title ?: R.string.trouble_title), onBack, snackbar) {
        if (problem == null) {
            item { SectionHeader(stringResource(R.string.tr_question)) }
            item {
                GroupCard {
                    Problem.entries.forEach { p ->
                        ListRow(
                            title = stringResource(p.title),
                            subtitle = stringResource(p.subtitle),
                            leading = { IconBubble(p.icon(), size = 40) },
                            modifier = Modifier.clickable { actions.onProblem(p) },
                        )
                    }
                }
            }
            return@AdblockSubpage
        }

        val findings = Troubleshooter.diagnose(problem, state)
        findings.forEach { f -> item(key = f.title) { FindingCard(f, primary = f === findings.first(), onFix = actions.onFix) } }

        if (problem == Problem.APP) {
            item(key = "recent") {
                QuickTroubleshooterContent(
                    log = state.recentBlocks.ifEmpty { state.log },
                    userAllowed = state.settings.userAllowed,
                    appAllowed = state.settings.appAllowed,
                    onAllowDomain = actions.onAllowDomain,
                    onAllowInApp = actions.onAllowInApp,
                    onStartBankingMode = { actions.onFix(TroubleFix.BANK_MODE) },
                    onPause5m = { actions.onFix(TroubleFix.PAUSE) },
                    nowMs = nowMs,
                )
            }
        }
        if (problem == Problem.ADS) item(key = "ubo") { BrowserTip(actions.onOpenUrl) }
        if (problem != Problem.SILENT) {
            item(key = "still") {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.tr_still),
                        subtitle = stringResource(R.string.tr_still_sub),
                        leading = { IconBubble(Icons.Rounded.MonitorHeart, size = 40) },
                        modifier = Modifier.clickable { actions.onFix(TroubleFix.SELF_TEST) },
                    )
                }
            }
        }
    }
}

private fun Problem.icon(): ImageVector = when (this) {
    Problem.APP -> Icons.Rounded.Apps
    Problem.BANK -> Icons.Rounded.AccountBalance
    Problem.NO_INTERNET -> Icons.Rounded.WifiOff
    Problem.ADS -> Icons.Rounded.Campaign
    Problem.BATTERY -> Icons.Rounded.BatteryAlert
    Problem.SILENT -> Icons.Rounded.NotificationsOff
}

/** Ustalenie z jednym przyciskiem naprawy; tylko pierwsze ma przycisk wypełniony, żeby było wiadomo, od czego zacząć. */
@Composable
private fun FindingCard(f: Finding, primary: Boolean, onFix: (TroubleFix) -> Unit) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val (icon, color) = when (f.kind) {
        Finding.Kind.CAUSE -> Icons.Rounded.Warning to s.suspicious
        Finding.Kind.TRY -> Icons.Rounded.Search to io.github.jack4b.shield.ui.components.TileAccents.primary
        Finding.Kind.INFO -> Icons.Rounded.Info to s.unknown
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, if (f.kind == Finding.Kind.CAUSE) color.content.copy(alpha = 0.5f) else scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                IconBubble(icon, container = color.container, content = color.content, size = 36)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(f.title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(f.text), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            f.fix?.let { fix ->
                val m = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                if (primary) {
                    Button(onClick = { onFix(fix) }, shape = MaterialTheme.shapes.medium, modifier = m) { Text(stringResource(fix.label)) }
                } else {
                    OutlinedButton(onClick = { onFix(fix) }, shape = MaterialTheme.shapes.medium, modifier = m) { Text(stringResource(fix.label)) }
                }
            }
        }
    }
}
