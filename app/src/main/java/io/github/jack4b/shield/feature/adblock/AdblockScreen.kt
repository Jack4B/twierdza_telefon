package io.github.jack4b.shield.feature.adblock

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.jack4b.shield.ui.components.fits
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VpnKey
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.adblock.FilterList
import io.github.jack4b.shield.data.adblock.DnsUpstream
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.SwitchRow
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
    val onSecurity: (Boolean) -> Unit = {},
    /** Sekcja Sieć: aplikacje (zapora), dziennik i statystyki. */
    val onOpenNetwork: (Int) -> Unit = {},
    val onOpenLists: () -> Unit = {},
    val onOpenFamily: () -> Unit = {},
    val onOpenSchedule: () -> Unit = {},
    val onOpenHttpsShield: () -> Unit = {},
    val onOpenDomains: () -> Unit = {},
    val onOpenProtection: () -> Unit = {},
    val onOpenDns: () -> Unit = {},
    val onOpenWireGuard: () -> Unit = {},
    val onOpenBackground: () -> Unit = {},
    val onOpenBanking: () -> Unit = {},
    /** Asystent „Coś nie działa?”. */
    val onOpenTroubleshoot: () -> Unit = {},
    val onProtections: (io.github.jack4b.shield.data.adblock.NetworkProtections) -> Unit = {},
    val onOpenUrl: (String) -> Unit = {},
    val onAddDomain: (String, Boolean) -> Unit = { _, _ -> },
    val onAllowDomainInApp: (String, String) -> Unit = { _, _ -> },
    val onRemoveDomain: (String) -> Unit = {},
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
    val onOpenNetworkSettings: () -> Unit = {},
    val onOpenVpnSettings: () -> Unit = {},
)

/**
 * Stan i akcje wspólne dla ekranu Bloker i jego podstron. Złagodzenie ochrony w trybie rodzinnym prosi o PIN —
 * okno PIN-u rysuje się tutaj, więc podstrona nie musi o nim pamiętać.
 */
@Composable
internal fun rememberAdblockActions(vm: AdblockViewModel, state: AdblockUiState): AdblockActions {
    val context = LocalContext.current
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) vm.start(context)
    }
    // Stałe powiadomienie o działaniu wymaga zgody na powiadomienia (Android 13+).
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val (gate, pinDialog) = rememberPinGate(state.settings.family)
    pinDialog()
    // Włączenie zabezpieczenia od razu, wyłączenie w trybie rodzinnym dopiero po PIN-ie.
    fun guarded(set: (Boolean) -> Unit): (Boolean) -> Unit = { v -> if (v) set(true) else gate.guard { set(false) } }
    return AdblockActions(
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
        onSecurity = guarded(vm::setSecurity),
        onAddDomain = { d, block -> if (block) vm.addDomain(d, true) else gate.guard { vm.addDomain(d, false) } },
        onAllowDomainInApp = { pkg, d -> gate.guard { vm.allowDomainInApp(pkg, d) } },
        onRemoveDomain = { d -> gate.guard { vm.removeDomain(d) } },
        onUpstream = vm::setUpstream,
        onCustomDoh = vm::setCustomDoh,
        onNxdomain = vm::setNxdomain,
        onBlockBrowserDoh = guarded(vm::setBlockBrowserDoh),
        onIpv6 = vm::setIpv6,
        onAutostart = vm::setAutostart,
        onAutoResumeAfterVpn = vm::setAutoResumeAfterVpn,
        onCnameUncloaking = guarded(vm::setCnameUncloaking),
        onDnsRebindingGuard = guarded(vm::setDnsRebindingGuard),
        onPublicWifiGuard = guarded(vm::setPublicWifiGuard),
        onSaveTrustedWifi = vm::saveTrustedWifi,
        onRemoveTrustedWifi = vm::removeTrustedWifi,
        onBlockNewApps = guarded(vm::setBlockNewApps),
        onNrdEnabled = guarded(vm::setNrdEnabled),
        onAnomalyGuard = guarded(vm::setAnomalyGuard),
        onFullFirewall = guarded(vm::setFullFirewall),
        onSniBlocking = guarded(vm::setSniBlocking),
        onBlockQuic = guarded(vm::setBlockQuic),
        onProtections = { next ->
            val now = io.github.jack4b.shield.data.adblock.NetworkProtections.of(state.settings)
            if (now.isLoosenedBy(next)) gate.guard { vm.setProtections(next) } else vm.setProtections(next)
        },
        onStrictDns = vm::setStrictDns,
        onDnsTransport = vm::setDnsTransport,
        onBankingMode = { gate.guard { vm.startBankingMode(context, 5) } },
        onResumeBankingMode = { vm.resumeBankingMode(context) },
        onExcludeBankingApps = { on -> if (on) gate.guard { vm.setExcludeBankingApps(true) } else vm.setExcludeBankingApps(false) },
        onAutoRefresh = vm::setAutoRefresh,
        onNotificationStats = vm::setNotificationStats,
        onCacheSeconds = vm::setCacheSeconds,
        onOpenNetworkSettings = { runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) } },
        onOpenVpnSettings = { runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } },
    )
}

/** Komunikaty z ViewModelu (błąd pobierania, zła domena) jako Snackbar. */
@Composable
internal fun AdblockMessages(vm: AdblockViewModel, message: String?, snackbar: SnackbarHostState) {
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it, withDismissAction = it.length > 80, duration = if (it.length > 80) androidx.compose.material3.SnackbarDuration.Long else androidx.compose.material3.SnackbarDuration.Short)
            vm.consumeMessage()
        }
    }
}

/** Dokąd prowadzą wiersze ekranu Bloker. */
data class AdblockNav(
    val onOpenNetwork: (Int) -> Unit = {},
    val onOpenLists: () -> Unit = {},
    val onOpenDomains: () -> Unit = {},
    val onOpenHttpsShield: () -> Unit = {},
    val onOpenProtection: () -> Unit = {},
    val onOpenDns: () -> Unit = {},
    val onOpenWireGuard: () -> Unit = {},
    val onOpenBanking: () -> Unit = {},
    val onOpenFamily: () -> Unit = {},
    val onOpenSchedule: () -> Unit = {},
    val onOpenBackground: () -> Unit = {},
    val onOpenTroubleshoot: () -> Unit = {},
)

@Composable
fun AdblockScreen(onBack: () -> Unit, nav: AdblockNav = AdblockNav()) {
    val context = LocalContext.current
    val c = context.appContainer
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val appSettings by c.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.settings.AppSettings())
    val catalog by c.appCatalog.apps.collectAsStateWithLifecycle()
    val bankingApps = remember(catalog) { catalog?.count { io.github.jack4b.shield.engine.apps.BankingApps.isBankingOrEid(it.packageName) } }
    val snackbar = remember { SnackbarHostState() }
    AdblockMessages(vm, state.message, snackbar)
    AdblockContent(
        state = state,
        snackbar = snackbar,
        onBack = onBack,
        easyMode = appSettings.isEasy,
        bankingApps = bankingApps,
        actions = rememberAdblockActions(vm, state).copy(
            onOpenNetwork = nav.onOpenNetwork,
            onOpenLists = nav.onOpenLists,
            onOpenDomains = nav.onOpenDomains,
            onOpenHttpsShield = nav.onOpenHttpsShield,
            onOpenProtection = nav.onOpenProtection,
            onOpenDns = nav.onOpenDns,
            onOpenWireGuard = nav.onOpenWireGuard,
            onOpenBanking = nav.onOpenBanking,
            onOpenFamily = nav.onOpenFamily,
            onOpenSchedule = nav.onOpenSchedule,
            onOpenBackground = nav.onOpenBackground,
            onOpenTroubleshoot = nav.onOpenTroubleshoot,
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
    /** Ile zainstalowanych aplikacji bankowych/eID wykryto; null = lista aplikacji jeszcze się wczytuje. */
    bankingApps: Int? = null,
) {
    val s = ShieldTheme.status
    val settings = state.settings
    val vpn = state.vpn
    val on = vpn.status == VpnStatus.ON
    val banking = vpn.isBankingMode()
    val standby = vpn.status == VpnStatus.STANDBY && !banking
    val paused = on && settings.isPaused()
    val time = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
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
                val upstream = settings.customDohHost ?: stringResource(settings.upstream.label)
                val dnsPlain = settings.isDnsEncryptedEffective && vpn.dnsLink == io.github.jack4b.shield.data.adblock.DnsLink.PLAIN_FALLBACK
                val dnsDown = settings.isDnsEncryptedEffective && vpn.dnsLink == io.github.jack4b.shield.data.adblock.DnsLink.ENCRYPTED_DOWN
                io.github.jack4b.shield.ui.components.ModuleHero(
                    stateLabel = when {
                        error -> stringResource(R.string.ab_state_error)
                        starting -> stringResource(R.string.ab_state_starting)
                        banking -> stringResource(R.string.vpn_title_banking, time.format(Date(vpn.bankingModeUntil)))
                        standby -> stringResource(R.string.net_state_standby)
                        paused -> stringResource(R.string.net_state_paused, time.format(Date(settings.pausedUntil)))
                        on && vpn.serverDown -> stringResource(R.string.wg_net_down)
                        on && dnsDown -> stringResource(R.string.net_state_dns_down)
                        on && dnsPlain -> stringResource(R.string.net_state_dns_plain)
                        easyMode && on -> stringResource(R.string.net_state_easy_on)
                        on && vpn.dnsViaServer -> stringResource(R.string.wg_net_on)
                        on && settings.dotHost != null -> stringResource(R.string.net_state_on_dot, upstream)
                        on && settings.dohUrl != null -> stringResource(R.string.net_state_on_doh, upstream)
                        on -> stringResource(R.string.net_state_on, upstream)
                        else -> stringResource(R.string.net_state_off)
                    },
                    color = when {
                        error -> s.danger
                        paused || standby || banking || (on && (dnsDown || dnsPlain || vpn.serverDown)) -> s.suspicious
                        on -> s.safe
                        else -> s.unknown
                    },
                    title = when {
                        error -> stringResource(R.string.ab_1)
                        starting -> stringResource(R.string.ab_starting)
                        banking -> stringResource(R.string.cmd_bank_title)
                        standby -> stringResource(R.string.vpn_title_standby)
                        paused -> stringResource(R.string.ab_paused_until, time.format(Date(settings.pausedUntil)))
                        on && vpn.serverDown -> stringResource(R.string.wg_home_title)
                        on && dnsDown -> stringResource(R.string.ab_dns_down_title)
                        on -> stringResource(R.string.ab_5)
                        else -> stringResource(R.string.status_off)
                    },
                    checked = on || starting || standby || banking,
                    onCheckedChange = { if (it) actions.onEnable() else actions.onDisable() },
                    switchLabel = stringResource(R.string.module_adblock),
                    stats = if (on) {
                        listOf(
                            stringResource(R.string.blk_stat_today) to "%,d".format(state.today.blockedSum).replace(',', '\u00A0'),
                            stringResource(R.string.blk_stat_share) to "${if (state.today.totalSum == 0) 0 else state.today.blockedSum * 100 / state.today.totalSum}%",
                            stringResource(R.string.blk_stat_domains) to io.github.jack4b.shield.feature.home.compact(vpn.blockedDomains),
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
                        else -> PauseButtons(actions)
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
            item { io.github.jack4b.shield.feature.troubleshoot.TroubleshootRow(onClick = actions.onOpenTroubleshoot) }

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

            item { SectionHeader(stringResource(R.string.blk_sec_what)) }
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.ab_14),
                        subtitle = listsSubtitle(state),
                        leading = { IconBubble(Icons.Rounded.FilterList, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenLists),
                    )
                    val inApps = settings.appAllowed.values.sumOf { it.size }
                    ListRow(
                        title = stringResource(R.string.blk_domains),
                        subtitle = if (settings.userBlocked.isEmpty() && settings.userAllowed.isEmpty() && inApps == 0) {
                            stringResource(R.string.blk_domains_empty)
                        } else {
                            stringResource(R.string.blk_domains_sub, settings.userBlocked.size, settings.userAllowed.size, inApps)
                        },
                        leading = { IconBubble(Icons.Rounded.Language, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenDomains),
                    )
                    val httpsProblem = settings.httpsFiltering && on && !vpn.httpsPausedByServer && (!vpn.httpsActive || vpn.httpsBypassedApps.isNotEmpty())
                    ListRow(
                        title = stringResource(R.string.blk_https),
                        subtitle = when {
                            !settings.httpsFiltering -> stringResource(R.string.blk_https_off)
                            on && vpn.httpsPausedByServer -> stringResource(R.string.wg_https_sub)
                            on && !vpn.httpsActive -> stringResource(R.string.blk_https_cert)
                            on && vpn.httpsBypassedApps.isNotEmpty() -> stringResource(R.string.blk_https_skipped)
                            else -> stringResource(R.string.blk_https_on, io.github.jack4b.shield.feature.home.compact(vpn.httpsBlocked))
                        },
                        leading = {
                            IconBubble(
                                Icons.Rounded.CleaningServices,
                                container = if (httpsProblem) s.suspicious.container else MaterialTheme.colorScheme.secondaryContainer,
                                content = if (httpsProblem) s.suspicious.content else MaterialTheme.colorScheme.onSecondaryContainer,
                                size = 40,
                            )
                        },
                        modifier = Modifier.clickable(onClick = actions.onOpenHttpsShield),
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.blk_sec_how)) }
            item {
                GroupCard {
                    val protections = io.github.jack4b.shield.data.adblock.NetworkProtections.of(settings)
                    val level = io.github.jack4b.shield.data.adblock.ProtectionLevel.of(settings)
                    ListRow(
                        title = stringResource(R.string.blk_protect),
                        subtitle = stringResource(R.string.blk_protect_sub, stringResource(level.label()).lowercase(), protections.active, protections.total),
                        leading = { IconBubble(Icons.Rounded.Shield, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenProtection),
                    )
                    val upstream = settings.customDohHost ?: stringResource(settings.upstream.label)
                    val plain = on && settings.isDnsEncryptedEffective && vpn.dnsLink == io.github.jack4b.shield.data.adblock.DnsLink.PLAIN_FALLBACK
                    val down = on && settings.isDnsEncryptedEffective && vpn.dnsLink == io.github.jack4b.shield.data.adblock.DnsLink.ENCRYPTED_DOWN
                    ListRow(
                        title = stringResource(R.string.blk_dns),
                        subtitle = if (on && vpn.dnsViaServer) stringResource(R.string.wg_dns_row) else stringResource(
                            when {
                                down -> R.string.blk_dns_down
                                plain -> R.string.blk_dns_fallback
                                settings.isDnsEncryptedEffective -> R.string.blk_dns_enc
                                else -> R.string.blk_dns_plain
                            },
                            upstream,
                        ),
                        leading = {
                            IconBubble(
                                Icons.Rounded.Dns,
                                container = if (plain || down) s.suspicious.container else MaterialTheme.colorScheme.secondaryContainer,
                                content = if (plain || down) s.suspicious.content else MaterialTheme.colorScheme.onSecondaryContainer,
                                size = 40,
                            )
                        },
                        modifier = Modifier.clickable(onClick = actions.onOpenDns),
                    )
                    val wg = vpn.wireGuard.takeIf { on }
                    ListRow(
                        title = stringResource(R.string.wg_title),
                        subtitle = when {
                            wg == null -> stringResource(R.string.wg_row_off)
                            wg.stopsInternet -> stringResource(R.string.wg_row_down, wg.name)
                            wg.down -> stringResource(R.string.wg_row_down_some, wg.name)
                            wg.link == io.github.jack4b.shield.data.adblock.WgLink.CONNECTED -> stringResource(R.string.wg_row_on, wg.name)
                            else -> stringResource(R.string.wg_row_wait, wg.name)
                        },
                        leading = {
                            val bad = wg?.down == true
                            IconBubble(
                                Icons.Rounded.VpnKey,
                                container = if (bad) s.suspicious.container else MaterialTheme.colorScheme.secondaryContainer,
                                content = if (bad) s.suspicious.content else MaterialTheme.colorScheme.onSecondaryContainer,
                                size = 40,
                            )
                        },
                        modifier = Modifier.clickable(onClick = actions.onOpenWireGuard),
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.blk_sec_who)) }
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.blk_banks),
                        subtitle = stringResource(if (settings.excludeBankingApps) R.string.blk_banks_on else R.string.blk_banks_off) +
                            (bankingApps?.takeIf { it > 0 }?.let { " · " + pluralStringResource(R.plurals.blk_banks_count, it, it) } ?: ""),
                        leading = { IconBubble(Icons.Rounded.AccountBalance, container = s.safe.container, content = s.safe.content, size = 40) },
                        trailing = {
                            val label = stringResource(R.string.blk_banks)
                            Switch(
                                checked = settings.excludeBankingApps,
                                onCheckedChange = actions.onExcludeBankingApps,
                                modifier = Modifier.semantics { contentDescription = label },
                            )
                        },
                        modifier = Modifier.clickable(onClick = actions.onOpenBanking),
                    )
                    ListRow(
                        title = stringResource(R.string.ab_27),
                        subtitle = if (settings.family.enabled) {
                            stringResource(R.string.ab_28) + settings.family.categories.map { stringResource(it.label).lowercase() }.joinToString() + if (settings.family.pin != null) " · PIN" else ""
                        } else {
                            stringResource(R.string.status_off)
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
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.blk_bg),
                        subtitle = stringResource(R.string.blk_bg_sub),
                        leading = { IconBubble(Icons.Rounded.Bolt, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenBackground),
                    )
                }
            }
            item { PrivacyNote(settings) }
        }
    }
}

@StringRes
internal fun io.github.jack4b.shield.data.adblock.ProtectionLevel?.label(): Int = when (this) {
    io.github.jack4b.shield.data.adblock.ProtectionLevel.BASIC -> R.string.prot_basic
    io.github.jack4b.shield.data.adblock.ProtectionLevel.RECOMMENDED -> R.string.prot_recommended
    io.github.jack4b.shield.data.adblock.ProtectionLevel.MAXIMUM -> R.string.prot_max
    null -> R.string.prot_custom
}

/** „6 włączonych · odświeżone: wczoraj” — liczy się najstarsza z włączonych list. */
@Composable
private fun listsSubtitle(state: AdblockUiState): String {
    val onLists = state.settings.allLists.filter { it.id !in state.settings.hiddenLists && it.id in state.settings.lists }
    val oldest = onLists.mapNotNull { state.lists[it.id]?.updatedAt }.minOrNull()
        ?: return stringResource(R.string.blk_lists_none, onLists.size)
    val zone = java.time.ZoneId.systemDefault()
    val days = java.time.temporal.ChronoUnit.DAYS.between(java.time.Instant.ofEpochMilli(oldest).atZone(zone).toLocalDate(), java.time.LocalDate.now(zone)).toInt()
    val age = when {
        days <= 0 -> stringResource(R.string.day_today)
        days == 1 -> stringResource(R.string.day_yesterday)
        else -> stringResource(R.string.days_ago, days)
    }
    return stringResource(R.string.blk_lists_sub, onLists.size, age)
}

/** „Wstrzymaj…” (5 min / godzina) i „Bank 5 min” — obok siebie, a gdy się nie mieszczą, jeden pod drugim. */
@Composable
private fun PauseButtons(actions: AdblockActions) {
    var menu by remember { mutableStateOf(false) }
    val pause: @Composable (Modifier) -> Unit = { m ->
        Box(m) {
            OutlinedButton(onClick = { menu = true }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Pause, null, Modifier.size(18.dp))
                Text(stringResource(R.string.blk_pause), modifier = Modifier.padding(start = Spacing.s))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                listOf(5 to R.string.blk_pause_5, 60 to R.string.blk_pause_60).forEach { (min, label) ->
                    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { menu = false; actions.onPause(min) })
                }
            }
        }
    }
    val bank: @Composable (Modifier) -> Unit = { m ->
        OutlinedButton(onClick = actions.onBankingMode, shape = MaterialTheme.shapes.medium, modifier = m.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Rounded.AccountBalance, null, Modifier.size(18.dp), tint = ShieldTheme.status.safe.content)
            Text(stringResource(R.string.bank_mode_5m_short), modifier = Modifier.padding(start = Spacing.s))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (fits(maxWidth, 310.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) { pause(Modifier.weight(1f)); bank(Modifier.weight(1f)) }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) { pause(Modifier.fillMaxWidth()); bank(Modifier) }
        }
    }
}

/** Co Tarcza widzi, zależy od włączonych funkcji — opis musi to mówić wprost. */
@Composable
private fun PrivacyNote(settings: io.github.jack4b.shield.data.adblock.AdblockSettings) {
    Text(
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

/** Firefox + uBlock Origin: tam działają też reguły ukrywające elementy stron, których DNS nie obejmuje. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BrowserTip(onOpenUrl: (String) -> Unit) {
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

/** Adres własnego serwera DoH — zapis po „Zapisz”, z walidacją (https, host, bez parametrów zapytania). */
@Composable
internal fun CustomDohField(saved: String, onSave: (String) -> Unit) {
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

