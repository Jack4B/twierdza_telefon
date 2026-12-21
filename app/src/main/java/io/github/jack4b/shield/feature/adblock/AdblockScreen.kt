package io.github.jack4b.shield.feature.adblock

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.adblock.FilterList
import io.github.jack4b.shield.data.adblock.ListCategory
import io.github.jack4b.shield.data.adblock.DnsUpstream
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.MetaRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AdblockActions(
    val onEnable: () -> Unit = {},
    val onDisable: () -> Unit = {},
    val onPause: (Int) -> Unit = {},
    val onResume: () -> Unit = {},
    val onList: (FilterList, Boolean) -> Unit = { _, _ -> },
    val onAddCustom: (String, String) -> Unit = { _, _ -> },
    val onRemoveCustom: (FilterList) -> Unit = {},
    val onRefreshLists: () -> Unit = {},
    val onSecurity: (Boolean) -> Unit = {},
    /** Sekcja Sieć: aplikacje (zapora), dziennik i statystyki. */
    val onOpenNetwork: (Int) -> Unit = {},
    val onOpenLists: () -> Unit = {},
    val onOpenFamily: () -> Unit = {},
    val onOpenSchedule: () -> Unit = {},
    val onOpenHttpsShield: () -> Unit = {},
    val onOpenUrl: (String) -> Unit = {},
    val onAddDomain: (String, Boolean) -> Unit = { _, _ -> },
    val onAllowDomainInApp: (String, String) -> Unit = { _, _ -> },
    val onRemoveDomain: (String) -> Unit = {},
    val onLog: (Boolean) -> Unit = {},
    val onClearLog: () -> Unit = {},
    val onUpstream: (DnsUpstream) -> Unit = {},
    val onCustomDoh: (String) -> Unit = {},
    val onNxdomain: (Boolean) -> Unit = {},
    val onBlockBrowserDoh: (Boolean) -> Unit = {},
    val onIpv6: (Boolean) -> Unit = {},
    val onAutostart: (Boolean) -> Unit = {},
    val onAutoResumeAfterVpn: (Boolean) -> Unit = {},
    val onCnameUncloaking: (Boolean) -> Unit = {},
    val onDnsRebindingGuard: (Boolean) -> Unit = {},
    val onPublicWifiGuard: (Boolean) -> Unit = {},
    val onTrustedWifi: (String, Boolean) -> Unit = { _, _ -> },
    val onSaveTrustedWifi: (id: String, ssid: String, note: String, replaceRaw: String?) -> Unit = { _, _, _, _ -> },
    val onRemoveTrustedWifi: (String) -> Unit = {},
    val onBlockNewApps: (Boolean) -> Unit = {},
    val onNrdEnabled: (Boolean) -> Unit = {},
    val onAnomalyGuard: (Boolean) -> Unit = {},
    val onFullFirewall: (Boolean) -> Unit = {},
    val onSniBlocking: (Boolean) -> Unit = {},
    val onBlockQuic: (Boolean) -> Unit = {},
    val onStrictDns: (Boolean) -> Unit = {},
    val onDnsTransport: (io.github.jack4b.shield.data.adblock.DnsTransport) -> Unit = {},
    val onBankingMode: () -> Unit = {},
    val onResumeBankingMode: () -> Unit = {},
    val onExcludeBankingApps: (Boolean) -> Unit = {},
    val onAutoRefresh: (Boolean) -> Unit = {},
    val onNotificationStats: (Boolean) -> Unit = {},
    val onCacheSeconds: (Int) -> Unit = {},
    val onEncryptedDns: (Boolean) -> Unit = {},
    val onOpenNetworkSettings: () -> Unit = {},
    val onOpenVpnSettings: () -> Unit = {},
)

@Composable
fun AdblockScreen(
    onBack: () -> Unit,
    onOpenNetwork: (Int) -> Unit = {},
    onOpenLists: () -> Unit = {},
    onOpenFamily: () -> Unit = {},
    onOpenSchedule: () -> Unit = {},
    onOpenHttpsShield: () -> Unit = {},
) {
    val context = LocalContext.current
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val appSettings by context.appContainer.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.settings.AppSettings())
    val easyMode = appSettings.isEasy
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it, withDismissAction = it.length > 80, duration = if (it.length > 80) androidx.compose.material3.SnackbarDuration.Long else androidx.compose.material3.SnackbarDuration.Short); vm.consumeMessage() }
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) vm.start(context)
    }
    // Stałe powiadomienie o działaniu wymaga zgody na powiadomienia (Android 13+).
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val (gate, pinDialog) = rememberPinGate(state.settings.family)
    pinDialog()
    AdblockContent(
        state = state,
        snackbar = snackbar,
        onBack = onBack,
        easyMode = easyMode,
        actions = AdblockActions(
            onOpenFamily = onOpenFamily,
            onOpenSchedule = onOpenSchedule,
            onOpenHttpsShield = onOpenHttpsShield,
            onOpenUrl = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
            onEnable = {
                if (android.os.Build.VERSION.SDK_INT >= 33 &&
                    androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
                val intent = VpnService.prepare(context)
                if (intent != null) consent.launch(intent) else vm.start(context)
            },
            onDisable = { gate.guard { vm.stop(context) } },
            onPause = { m -> gate.guard { vm.pause(m) } },
            onResume = vm::resume,
            onList = vm::setList,
            onAddCustom = vm::addCustomList,
            onRemoveCustom = vm::removeCustomList,
            onRefreshLists = vm::refreshLists,
            onSecurity = vm::setSecurity,
            onOpenNetwork = onOpenNetwork,
            onOpenLists = onOpenLists,
            onAddDomain = { d, block -> if (block) vm.addDomain(d, true) else gate.guard { vm.addDomain(d, false) } },
            onAllowDomainInApp = { pkg, d -> gate.guard { vm.allowDomainInApp(pkg, d) } },
            onRemoveDomain = { d -> gate.guard { vm.removeDomain(d) } },
            onLog = vm::setLog,
            onClearLog = vm::clearLog,
            onUpstream = vm::setUpstream,
            onCustomDoh = vm::setCustomDoh,
            onNxdomain = vm::setNxdomain,
            onBlockBrowserDoh = vm::setBlockBrowserDoh,
            onIpv6 = vm::setIpv6,
            onAutostart = vm::setAutostart,
            onAutoResumeAfterVpn = vm::setAutoResumeAfterVpn,
            onCnameUncloaking = vm::setCnameUncloaking,
            onDnsRebindingGuard = vm::setDnsRebindingGuard,
            onPublicWifiGuard = vm::setPublicWifiGuard,
            onTrustedWifi = vm::setTrustedWifi,
            onSaveTrustedWifi = vm::saveTrustedWifi,
            onRemoveTrustedWifi = vm::removeTrustedWifi,
            onBlockNewApps = vm::setBlockNewApps,
            onNrdEnabled = vm::setNrdEnabled,
            onAnomalyGuard = vm::setAnomalyGuard,
            onFullFirewall = vm::setFullFirewall,
            onSniBlocking = vm::setSniBlocking,
            onBlockQuic = vm::setBlockQuic,
            onStrictDns = vm::setStrictDns,
            onDnsTransport = vm::setDnsTransport,
            onBankingMode = { gate.guard { vm.startBankingMode(context, 5) } },
            onResumeBankingMode = { vm.resumeBankingMode(context) },
            onExcludeBankingApps = { on -> if (on) gate.guard { vm.setExcludeBankingApps(true) } else vm.setExcludeBankingApps(false) },
            onAutoRefresh = vm::setAutoRefresh,
            onNotificationStats = vm::setNotificationStats,
            onCacheSeconds = vm::setCacheSeconds,
            onEncryptedDns = vm::setEncryptedDns,
            onOpenNetworkSettings = { runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) } },
            onOpenVpnSettings = { runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdblockContent(
    state: AdblockUiState,
    actions: AdblockActions,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    easyMode: Boolean = false,
) {
    val s = ShieldTheme.status
    val settings = state.settings
    val vpn = state.vpn
    val on = vpn.status == VpnStatus.ON
    val banking = vpn.isBankingMode()
    val standby = vpn.status == VpnStatus.STANDBY && !banking
    val paused = on && settings.isPaused()
    val time = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    var quickFixOpen by rememberSaveable { mutableStateOf(false) }
    if (quickFixOpen) {
        io.github.jack4b.shield.feature.network.QuickTroubleshooterSheet(
            log = state.recentBlocks.ifEmpty { state.log },
            userAllowed = settings.userAllowed,
            appAllowed = settings.appAllowed,
            onAllowDomain = { d -> actions.onAddDomain(d, false) },
            onAllowInApp = actions.onAllowDomainInApp,
            onStartBankingMode = actions.onBankingMode,
            onPause5m = { actions.onPause(5) },
            onDismiss = { quickFixOpen = false },
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.adblock_tile_label)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                // Kafelek modułu: stan + przełącznik + liczby dnia (z obsługą Trybu Bankowego i stanu gotowości).
                val starting = vpn.status == VpnStatus.STARTING
                val error = vpn.status == VpnStatus.ERROR
                val upstream = stringResource(settings.upstream.label)
                val dnsPlain = settings.isDnsEncryptedEffective && vpn.dnsLink == io.github.jack4b.shield.data.adblock.DnsLink.PLAIN_FALLBACK
                val dnsDown = settings.isDnsEncryptedEffective && vpn.dnsLink == io.github.jack4b.shield.data.adblock.DnsLink.ENCRYPTED_DOWN
                io.github.jack4b.shield.ui.components.ModuleHero(
                    stateLabel = when {
                        error -> stringResource(R.string.ab_state_error)
                        starting -> stringResource(R.string.ab_state_starting)
                        banking -> stringResource(R.string.vpn_title_banking, time.format(Date(vpn.bankingModeUntil)))
                        standby -> stringResource(R.string.net_state_standby)
                        paused -> stringResource(R.string.net_state_paused, time.format(Date(settings.pausedUntil)))
                        on && dnsDown -> stringResource(R.string.net_state_dns_down)
                        on && dnsPlain -> stringResource(R.string.net_state_dns_plain)
                        easyMode && on -> stringResource(R.string.net_state_easy_on)
                        on && settings.dotHost != null -> "$upstream · DoT"
                        on && settings.dohUrl != null -> stringResource(R.string.net_state_on_doh, upstream)
                        on -> stringResource(R.string.net_state_on, upstream)
                        else -> stringResource(R.string.net_state_off)
                    },
                    color = when {
                        error -> s.danger
                        paused || standby || banking || (on && (dnsDown || dnsPlain)) -> s.suspicious
                        on -> s.safe
                        else -> s.unknown
                    },
                    title = when {
                        error -> stringResource(R.string.ab_1)
                        starting -> stringResource(R.string.ab_starting)
                        banking -> stringResource(R.string.cmd_bank_title)
                        standby -> stringResource(R.string.vpn_title_standby)
                        paused -> stringResource(R.string.ab_paused_until, time.format(Date(settings.pausedUntil)))
                        on && dnsDown -> stringResource(R.string.ab_dns_down_title)
                        on -> stringResource(R.string.ab_5)
                        else -> stringResource(R.string.status_off)
                    },
                    checked = on || starting || standby || banking,
                    onCheckedChange = { if (it) actions.onEnable() else actions.onDisable() },
                    switchLabel = stringResource(R.string.module_adblock),
                    stats = if (on) {
                        listOf(
                            stringResource(R.string.tc_blocked) to "%,d".format(state.today.blockedSum).replace(',', '\u00A0'),
                            stringResource(R.string.tc_queries) to "%,d".format(state.today.totalSum).replace(',', '\u00A0'),
                            stringResource(R.string.ab_stat_domains) to io.github.jack4b.shield.feature.home.compact(vpn.blockedDomains),
                        )
                    } else {
                        emptyList()
                    },
                ) {
                    when {
                        error -> Text(vpn.error ?: stringResource(R.string.ab_2), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        starting -> Text(stringResource(R.string.ab_3), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        banking -> {
                            Text(stringResource(R.string.vpn_text_banking), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick = actions.onResumeBankingMode, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.vpn_resume_now))
                            }
                        }
                        standby -> Text(stringResource(R.string.vpn_text_standby), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        !on -> Text(stringResource(R.string.ab_6), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        paused -> Button(onClick = actions.onResume, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ab_8)) }
                        else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            FilledTonalButton(onClick = actions.onBankingMode, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.bank_mode_5m_short)) }
                            OutlinedButton(onClick = { actions.onPause(5) }, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.ab_9)) }
                            OutlinedButton(onClick = { actions.onPause(60) }, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.ab_pause_hour)) }
                        }
                    }
                    if (on) {
                        io.github.jack4b.shield.feature.network.lifetimeText(state.lifetime)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (state.downloading.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            if (on && vpn.privateDnsBypass) {
                item {
                    StatusCard(
                        icon = Icons.Rounded.Warning, color = s.suspicious, title = stringResource(R.string.ab_11),
                        subtitle = stringResource(R.string.ab_12),
                    ) { FilledTonalButton(onClick = actions.onOpenNetworkSettings) { Text(stringResource(R.string.ab_13)) } }
                }
            }
            item { io.github.jack4b.shield.feature.network.QuickFixTriggerButton(onClick = { quickFixOpen = true }) }

            if (easyMode) {
                item {
                    GroupCard {
                        SwitchRow(
                            title = stringResource(R.string.bank_card_title),
                            subtitle = stringResource(R.string.ab_easy_bank_sub),
                            checked = settings.excludeBankingApps,
                            onCheckedChange = actions.onExcludeBankingApps,
                            icon = Icons.Rounded.AccountBalance,
                        )
                        SwitchRow(
                            title = stringResource(R.string.ab_40),
                            subtitle = stringResource(R.string.ab_41),
                            checked = settings.autostart,
                            onCheckedChange = actions.onAutostart,
                        )
                        ListRow(
                            title = stringResource(R.string.net_easy_apps_title),
                            subtitle = stringResource(R.string.net_easy_apps_desc),
                            leading = { IconBubble(Icons.Rounded.Apps, size = 40) },
                            modifier = Modifier.clickable { actions.onOpenNetwork(2) },
                        )
                    }
                }
                item {
                    Text(
                        stringResource(R.string.ab_easy_expert_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s),
                    )
                }
                return@LazyColumn
            }

            item { SectionHeader(stringResource(R.string.ab_14)) }
            item {
                val visible = settings.allLists.filter { it.id !in settings.hiddenLists }
                val onLists = visible.filter { it.id in settings.lists }
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.ab_14),
                        subtitle = stringResource(R.string.lists_row_sub, onLists.size, "%,d".format(onLists.sumOf { state.lists[it.id]?.entries ?: 0 }).replace(',', '\u00A0')),
                        leading = { IconBubble(Icons.Rounded.FilterList, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenLists),
                    )
                }
            }
            item {
                GroupCard {
                    SwitchRow(
                        title = stringResource(R.string.ab_15),
                        subtitle = stringResource(R.string.ab_16),
                        checked = settings.securityFeeds,
                        onCheckedChange = actions.onSecurity,
                        icon = Icons.Rounded.Security,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_banking_title),
                        subtitle = stringResource(R.string.ab_banking_desc),
                        checked = settings.excludeBankingApps,
                        onCheckedChange = actions.onExcludeBankingApps,
                        icon = Icons.Rounded.AccountBalance,
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.nav_network)) }
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.ab_18),
                        subtitle = state.appsToday.values.flatMap { it.domains.entries }.groupBy({ it.key }, { it.value })
                            .mapValues { it.value.sum() }.entries.filter { it.key != io.github.jack4b.shield.data.adblock.AppStatsCollector.OTHER }
                            .sortedByDescending { it.value }.take(3).map { it.key }
                            .takeIf { it.isNotEmpty() }?.let { stringResource(R.string.ab_19) + it.joinToString() }
                            ?: stringResource(R.string.ab_20),
                        leading = { IconBubble(Icons.Rounded.Insights, size = 40) },
                        modifier = Modifier.clickable { actions.onOpenNetwork(0) },
                    )
                    ListRow(
                        title = stringResource(R.string.ab_21),
                        subtitle = if (settings.excludedApps.isEmpty() && settings.blockedApps.isEmpty()) {
                            stringResource(R.string.ab_22)
                        } else {
                            stringResource(R.string.ab_apps_counts, settings.excludedApps.size, settings.blockedApps.size)
                        },
                        leading = { IconBubble(Icons.Rounded.Apps, size = 40) },
                        modifier = Modifier.clickable { actions.onOpenNetwork(2) },
                    )
                    ListRow(
                        title = stringResource(R.string.net_tab_log),
                        subtitle = if (settings.logEnabled) stringResource(R.string.ab_23) else stringResource(R.string.ab_24),
                        leading = { IconBubble(Icons.Rounded.History, size = 40) },
                        modifier = Modifier.clickable { actions.onOpenNetwork(3) },
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.ab_25)) }
            item { DomainEditor(settings.userBlocked, settings.userAllowed, actions) }

            item { SectionHeader(stringResource(R.string.ab_26)) }
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.ab_27),
                        subtitle = if (settings.family.enabled) {
                            stringResource(R.string.ab_28) + settings.family.categories.map { stringResource(it.label).lowercase() }.joinToString() + if (settings.family.pin != null) " · PIN" else ""
                        } else {
                            stringResource(R.string.ab_29)
                        },
                        leading = { IconBubble(Icons.Rounded.FamilyRestroom, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenFamily),
                    )
                    ListRow(
                        title = stringResource(R.string.ab_30),
                        subtitle = if (settings.schedules.isEmpty()) stringResource(R.string.ab_31) else {
                            val active = settings.schedules.filter { it.isActive() }.map { it.name }
                            stringResource(R.string.rules_count, settings.schedules.size) + if (active.isNotEmpty()) stringResource(R.string.ab_schedule_active, active.joinToString()) else ""
                        },
                        leading = { IconBubble(Icons.Rounded.Schedule, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenSchedule),
                    )
                }
            }

            // Grupa 1: Tarcze sieciowe 3.0
            item { SectionHeader(stringResource(R.string.ab_sec_shields)) }
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.https_title),
                        subtitle = if (vpn.httpsActive) {
                            stringResource(R.string.https_entry_sub_on, vpn.httpsBlocked, vpn.httpsPagesCleaned, vpn.httpsParamsCleaned)
                        } else {
                            stringResource(R.string.https_entry_sub_off)
                        },
                        leading = {
                            IconBubble(
                                Icons.Rounded.Security,
                                container = if (vpn.httpsActive) s.safe.container else MaterialTheme.colorScheme.secondaryContainer,
                                content = if (vpn.httpsActive) s.safe.onContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                size = 40,
                            )
                        },
                        modifier = Modifier.clickable(onClick = actions.onOpenHttpsShield),
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_full_fw_title),
                        subtitle = stringResource(R.string.ab_full_fw_desc),
                        checked = settings.fullFirewall,
                        onCheckedChange = actions.onFullFirewall,
                    )
                    if (settings.fullFirewall) {
                        SwitchRow(
                            title = stringResource(R.string.ab_sni_title),
                            subtitle = stringResource(R.string.ab_sni_desc),
                            checked = settings.sniBlocking,
                            onCheckedChange = actions.onSniBlocking,
                        )
                        SwitchRow(
                            title = stringResource(R.string.ab_quic_title),
                            subtitle = stringResource(R.string.ab_quic_desc),
                            checked = settings.blockQuic,
                            onCheckedChange = actions.onBlockQuic,
                        )
                    }
                    SwitchRow(
                        title = stringResource(R.string.ab_rebind_title),
                        subtitle = stringResource(R.string.ab_rebind_desc),
                        checked = settings.dnsRebindingGuard,
                        onCheckedChange = actions.onDnsRebindingGuard,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_anomaly_title),
                        subtitle = stringResource(R.string.ab_anomaly_desc),
                        checked = settings.anomalyGuard,
                        onCheckedChange = actions.onAnomalyGuard,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_nrd_title),
                        subtitle = stringResource(R.string.ab_nrd_desc),
                        checked = "hagezi_nrd" in settings.lists,
                        onCheckedChange = actions.onNrdEnabled,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_wifi_guard_title),
                        subtitle = stringResource(R.string.ab_wifi_guard_desc),
                        checked = settings.publicWifiGuard,
                        onCheckedChange = actions.onPublicWifiGuard,
                    )
                    if (settings.publicWifiGuard) {
                        val currentWifi = vpn.currentWifiId
                        val trustedEntries = remember(settings.trustedWifiNetworks) { settings.trustedWifiEntries }
                        var wifiDialogEntry by remember { mutableStateOf<io.github.jack4b.shield.data.adblock.TrustedWifiEntry?>(null) }
                        var showWifiDialog by remember { mutableStateOf(false) }

                        if (showWifiDialog) {
                            TrustedWifiDialog(
                                initial = wifiDialogEntry,
                                onDismiss = { showWifiDialog = false },
                                onSave = { id, ssid, note, replaceRaw ->
                                    actions.onSaveTrustedWifi(id, ssid, note, replaceRaw)
                                    showWifiDialog = false
                                },
                                onRemove = wifiDialogEntry?.raw?.takeIf { it.isNotEmpty() }?.let { raw ->
                                    {
                                        actions.onRemoveTrustedWifi(raw)
                                        showWifiDialog = false
                                    }
                                },
                            )
                        }

                        GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s)) {
                            Text(stringResource(R.string.wg_trusted_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.wg_trusted_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!currentWifi.isNullOrBlank() && !settings.isTrustedWifi(currentWifi)) {
                                FilledTonalButton(
                                    onClick = {
                                        val isTechOnly = currentWifi.startsWith("Wi-Fi ", ignoreCase = true)
                                        wifiDialogEntry = io.github.jack4b.shield.data.adblock.TrustedWifiEntry(
                                            id = currentWifi,
                                            ssid = if (isTechOnly) "" else currentWifi,
                                        )
                                        showWifiDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(R.string.wg_trust_current, currentWifi), maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    wifiDialogEntry = io.github.jack4b.shield.data.adblock.TrustedWifiEntry(id = "")
                                    showWifiDialog = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.wg_add_manual), maxLines = 1)
                            }
                            if (trustedEntries.isEmpty()) {
                                Text(
                                    stringResource(R.string.wg_trusted_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    trustedEntries.forEach { entry ->
                                        val activeNow = currentWifi != null && entry.matches(currentWifi)
                                        val label = entry.displayLabel()
                                        val tech = entry.technicalSubtitle()
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    wifiDialogEntry = entry
                                                    showWifiDialog = true
                                                }
                                                .padding(vertical = Spacing.xs),
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = if (activeNow) s.safe.content else MaterialTheme.colorScheme.onSurface,
                                                )
                                                if (tech != null) {
                                                    Text(
                                                        text = tech,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { actions.onRemoveTrustedWifi(entry.raw.ifEmpty { entry.id }) },
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    stringResource(R.string.wg_remove_cd, label),
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    SwitchRow(
                        title = stringResource(R.string.ab_block_new_title),
                        subtitle = stringResource(R.string.ab_block_new_desc),
                        checked = settings.blockNewApps,
                        onCheckedChange = actions.onBlockNewApps,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_cname_title),
                        subtitle = stringResource(R.string.ab_cname_desc),
                        checked = settings.cnameUncloaking,
                        onCheckedChange = actions.onCnameUncloaking,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_38),
                        subtitle = stringResource(R.string.ab_39),
                        checked = settings.blockBrowserDoh,
                        onCheckedChange = actions.onBlockBrowserDoh,
                    )
                }
            }

            // Grupa 2: Serwer i transport DNS (DoH / DoT / UDP)
            item { SectionHeader(stringResource(R.string.ab_sec_dns)) }
            item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(stringResource(R.string.ab_34), style = MaterialTheme.typography.titleMedium)
                        Column(Modifier.selectableGroup()) {
                            DnsUpstream.entries.forEach { u ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                        .selectable(selected = settings.upstream == u, role = Role.RadioButton) { actions.onUpstream(u) }
                                        .padding(vertical = Spacing.xs),
                                ) {
                                    RadioButton(selected = settings.upstream == u, onClick = null)
                                    Column(Modifier.padding(start = Spacing.m)) {
                                        Text(stringResource(u.label), style = MaterialTheme.typography.bodyLarge)
                                        Text(stringResource(u.description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        if (settings.upstream == DnsUpstream.CUSTOM) CustomDohField(settings.customDoh, actions.onCustomDoh)
                    }
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(stringResource(R.string.ab_dns_transport_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.ab_dns_transport_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val supportsEncrypted = settings.upstream.doh != null || settings.upstream == DnsUpstream.CUSTOM
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            io.github.jack4b.shield.data.adblock.DnsTransport.entries.forEach { tr ->
                                val allowed = when (tr) {
                                    io.github.jack4b.shield.data.adblock.DnsTransport.UDP -> true
                                    io.github.jack4b.shield.data.adblock.DnsTransport.DOH -> supportsEncrypted
                                    io.github.jack4b.shield.data.adblock.DnsTransport.DOT -> settings.upstream.dotHost != null
                                }
                                androidx.compose.material3.FilterChip(
                                    selected = settings.dnsTransport == tr && allowed,
                                    enabled = allowed,
                                    onClick = { actions.onDnsTransport(tr) },
                                    label = { Text(stringResource(tr.label)) },
                                )
                            }
                        }
                    }
                    if (settings.isDnsEncryptedEffective) {
                        SwitchRow(
                            title = stringResource(R.string.ab_strict_dns_title),
                            subtitle = stringResource(R.string.ab_strict_dns_desc),
                            checked = settings.strictEncryptedDns,
                            onCheckedChange = actions.onStrictDns,
                            icon = Icons.Rounded.Lock,
                        )
                    }
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(stringResource(R.string.ab_48), style = MaterialTheme.typography.titleMedium)
                        Column(Modifier.selectableGroup()) {
                            listOf(
                                0 to stringResource(R.string.ab_49),
                                60 to stringResource(R.string.ab_cache_1m),
                                300 to stringResource(R.string.ab_cache_5m),
                            ).forEach { (sec, label) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                        .selectable(selected = settings.cacheSeconds == sec, role = Role.RadioButton) { actions.onCacheSeconds(sec) }
                                        .padding(vertical = Spacing.xs),
                                ) {
                                    RadioButton(selected = settings.cacheSeconds == sec, onClick = null)
                                    Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = Spacing.m))
                                }
                            }
                        }
                    }
                    SwitchRow(
                        title = stringResource(R.string.ab_46),
                        subtitle = stringResource(R.string.ab_47),
                        checked = settings.ipv6,
                        onCheckedChange = actions.onIpv6,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_50),
                        subtitle = stringResource(R.string.ab_51),
                        checked = settings.nxdomain,
                        onCheckedChange = actions.onNxdomain,
                        icon = Icons.Rounded.Dns,
                    )
                }
            }

            // Grupa 3: Działanie w tle
            item { SectionHeader(stringResource(R.string.ab_sec_bg)) }
            item {
                GroupCard {
                    SwitchRow(
                        title = stringResource(R.string.ab_auto_resume_title),
                        subtitle = stringResource(R.string.ab_auto_resume_desc),
                        checked = settings.autoResumeAfterVpn,
                        onCheckedChange = actions.onAutoResumeAfterVpn,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_40),
                        subtitle = stringResource(R.string.ab_41),
                        checked = settings.autostart,
                        onCheckedChange = actions.onAutostart,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_42),
                        subtitle = stringResource(R.string.ab_43),
                        checked = settings.autoRefresh,
                        onCheckedChange = actions.onAutoRefresh,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_44),
                        subtitle = stringResource(R.string.ab_45),
                        checked = settings.notificationStats,
                        onCheckedChange = actions.onNotificationStats,
                    )
                    ListRow(
                        title = stringResource(R.string.ab_52),
                        subtitle = stringResource(R.string.ab_53),
                        leading = { IconBubble(Icons.Rounded.Shield, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenVpnSettings),
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.ab_32)) }
            item { BrowserTip(actions.onOpenUrl) }
            item {
                Text(
                    // Co Tarcza widzi, zależy od włączonych funkcji — opis musi to mówić wprost.
                    stringResource(
                        when {
                            settings.fullFirewall && settings.httpsFiltering -> R.string.ab_privacy_https
                            settings.fullFirewall -> R.string.ab_privacy_firewall
                            else -> R.string.ab_54
                        },
                    ) + stringResource(R.string.ab_55),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s),
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

/** Firefox + uBlock Origin: tam działają też reguły ukrywające elementy stron, których DNS nie obejmuje. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrowserTip(onOpenUrl: (String) -> Unit) {
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            Text(stringResource(R.string.ab_56), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.ab_57) +
                    stringResource(R.string.ab_58),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.ab_59),
                style = MaterialTheme.typography.bodyMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedButton(onClick = { onOpenUrl("https://f-droid.org/packages/org.mozilla.fennec_fdroid/") }) { Text(stringResource(R.string.ab_60)) }
                OutlinedButton(onClick = { onOpenUrl("https://play.google.com/store/apps/details?id=org.mozilla.firefox") }) { Text(stringResource(R.string.ab_61)) }
                OutlinedButton(onClick = { onOpenUrl("https://addons.mozilla.org/pl/android/addon/ublock-origin/") }) { Text(stringResource(R.string.ab_62)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DomainEditor(blocked: Set<String>, allowed: Set<String>, actions: AdblockActions) {
    var input by rememberSaveable { mutableStateOf("") }
    val s = ShieldTheme.status
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.ab_69)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (input.isNotBlank()) { actions.onAddDomain(input, true); input = "" } }),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                FilledTonalButton(onClick = { actions.onAddDomain(input, true); input = "" }, enabled = input.isNotBlank()) {
                    Icon(Icons.Rounded.Block, null); Text(stringResource(R.string.ab_70))
                }
                OutlinedButton(onClick = { actions.onAddDomain(input, false); input = "" }, enabled = input.isNotBlank()) {
                    Icon(Icons.Rounded.CheckCircle, null); Text(stringResource(R.string.ab_71))
                }
            }
            Text(stringResource(R.string.ab_72), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        (blocked.sorted().map { it to true } + allowed.sorted().map { it to false }).forEach { (domain, isBlocked) ->
            GroupItem(Modifier.padding(start = Spacing.l, top = Spacing.xs, bottom = Spacing.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(breakableHost(domain), style = MaterialTheme.typography.bodyLarge)
                        StatusBadge(
                            if (isBlocked) StatusVisual(stringResource(R.string.ab_73), Icons.Rounded.Block, s.danger)
                            else StatusVisual(stringResource(R.string.ab_74), Icons.Rounded.CheckCircle, s.safe),
                        )
                    }
                    IconButton(onClick = { actions.onRemoveDomain(domain) }) { Icon(Icons.Rounded.Close, stringResource(R.string.remove_item_desc, domain)) }
                }
            }
        }
    }
}

@Suppress("unused")
private val unusedIcons = listOf(Icons.Rounded.GppMaybe)

/** Adres własnego serwera DoH — zapis po „Zapisz”, z walidacją (https, host, bez parametrów zapytania). */
@Composable
private fun CustomDohField(saved: String, onSave: (String) -> Unit) {
    var text by androidx.compose.runtime.saveable.rememberSaveable(saved) { androidx.compose.runtime.mutableStateOf(saved) }
    val valid = io.github.jack4b.shield.data.adblock.DohClient.isValidUrl(text)
    Column(Modifier.padding(top = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        androidx.compose.material3.OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(R.string.dns_custom_label)) },
            placeholder = { Text("https://dns.example/dns-query") },
            singleLine = true,
            isError = text.isNotBlank() && !valid,
            supportingText = { Text(stringResource(if (text.isNotBlank() && !valid) R.string.dns_custom_invalid else R.string.dns_custom_hint)) },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        androidx.compose.material3.FilledTonalButton(onClick = { onSave(text) }, enabled = valid && text.trim() != saved) {
            Text(stringResource(R.string.action_save))
        }
    }
}

/**
 * Dialog dodawania / edycji zaufanej sieci Wi-Fi z nazwą (SSID) i odręczną notatką (np. Dom, Praca, Hotel, Teść).
 * Dzięki notatce i SSID użytkownik od razu odróżnia sieci nawet gdy Android bez lokalizacji zwraca samo `Wi-Fi 192.168.1.1`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrustedWifiDialog(
    initial: io.github.jack4b.shield.data.adblock.TrustedWifiEntry?,
    onDismiss: () -> Unit,
    onSave: (id: String, ssid: String, note: String, replaceRaw: String?) -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val isEdit = initial?.raw?.isNotEmpty() == true
    val techId = initial?.id.orEmpty().trim()
    var ssid by rememberSaveable(initial?.raw, techId) {
        mutableStateOf(
            initial?.ssid?.takeIf { it.isNotBlank() }
                ?: techId.takeIf { it.isNotBlank() && !it.startsWith("Wi-Fi ", ignoreCase = true) }
                ?: "",
        )
    }
    var note by rememberSaveable(initial?.raw, techId) { mutableStateOf(initial?.note.orEmpty()) }
    val presets = listOf(
        stringResource(R.string.wg_note_preset_home),
        stringResource(R.string.wg_note_preset_work),
        stringResource(R.string.wg_note_preset_hotel),
        stringResource(R.string.wg_note_preset_family),
    )
    val canSave = techId.isNotBlank() || ssid.isNotBlank() || note.isNotBlank()

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (isEdit) R.string.wg_dialog_edit_title else R.string.wg_dialog_add_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                if (techId.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.wg_dialog_tech_id, techId),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedTextField(
                    value = ssid,
                    onValueChange = { ssid = it },
                    label = { Text(stringResource(R.string.wg_dialog_ssid_label)) },
                    placeholder = { Text(stringResource(R.string.wg_dialog_ssid_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.wg_dialog_note_label)) },
                    placeholder = { Text(stringResource(R.string.wg_dialog_note_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    presets.forEach { preset ->
                        androidx.compose.material3.FilterChip(
                            selected = note.trim().equals(preset, ignoreCase = true),
                            onClick = { note = preset },
                            label = { Text(preset) },
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.wg_dialog_hint_android),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val effectiveId = techId.ifBlank { ssid.trim().ifBlank { note.trim() } }
                    onSave(effectiveId, ssid.trim(), note.trim(), initial?.raw?.takeIf { it.isNotEmpty() })
                },
                enabled = canSave,
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (onRemove != null) {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.wg_dialog_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )
}

