package io.github.jack4b.shield.feature.adblock

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.History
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
    val onOpenFamily: () -> Unit = {},
    val onOpenSchedule: () -> Unit = {},
    val onOpenUrl: (String) -> Unit = {},
    val onAddDomain: (String, Boolean) -> Unit = { _, _ -> },
    val onRemoveDomain: (String) -> Unit = {},
    val onLog: (Boolean) -> Unit = {},
    val onClearLog: () -> Unit = {},
    val onUpstream: (DnsUpstream) -> Unit = {},
    val onNxdomain: (Boolean) -> Unit = {},
    val onBlockBrowserDoh: (Boolean) -> Unit = {},
    val onIpv6: (Boolean) -> Unit = {},
    val onAutostart: (Boolean) -> Unit = {},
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
    onOpenFamily: () -> Unit = {},
    onOpenSchedule: () -> Unit = {},
) {
    val context = LocalContext.current
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); vm.consumeMessage() }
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
        actions = AdblockActions(
            onOpenFamily = onOpenFamily,
            onOpenSchedule = onOpenSchedule,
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
            onAddDomain = { d, block -> if (block) vm.addDomain(d, true) else gate.guard { vm.addDomain(d, false) } },
            onRemoveDomain = { d -> gate.guard { vm.removeDomain(d) } },
            onLog = vm::setLog,
            onClearLog = vm::clearLog,
            onUpstream = vm::setUpstream,
            onNxdomain = vm::setNxdomain,
            onBlockBrowserDoh = vm::setBlockBrowserDoh,
            onIpv6 = vm::setIpv6,
            onAutostart = vm::setAutostart,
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
fun AdblockContent(state: AdblockUiState, actions: AdblockActions, onBack: () -> Unit, snackbar: SnackbarHostState = remember { SnackbarHostState() }) {
    val s = ShieldTheme.status
    val settings = state.settings
    val vpn = state.vpn
    val on = vpn.status == VpnStatus.ON
    val paused = on && settings.isPaused()
    val time = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.adblock_tile_label)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") } },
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
                val (icon, color, title, subtitle) = when {
                    vpn.status == VpnStatus.ERROR -> Quad(Icons.Rounded.GppBad, s.danger, stringResource(R.string.ab_1), vpn.error ?: stringResource(R.string.ab_2))
                    vpn.status == VpnStatus.STARTING -> Quad(Icons.Rounded.Shield, s.unknown, "Uruchamiam…", stringResource(R.string.ab_3))
                    paused -> Quad(Icons.Rounded.PauseCircle, s.suspicious, stringResource(R.string.ab_paused_until, time.format(Date(settings.pausedUntil))), stringResource(R.string.ab_4))
                    on -> Quad(
                        Icons.Rounded.CheckCircle, s.safe, stringResource(R.string.ab_5),
                        stringResource(R.string.ab_on_text, "%,d".format(state.today.blockedSum).replace(',', '\u00A0'), "%,d".format(state.today.totalSum).replace(',', '\u00A0'), "%,d".format(vpn.blockedDomains).replace(',', '\u00A0')),
                    )
                    else -> Quad(Icons.Rounded.Shield, s.unknown, stringResource(R.string.status_off), stringResource(R.string.ab_6))
                }
                StatusCard(icon = icon, color = color, title = title, subtitle = subtitle) {
                    when {
                        !on -> Button(onClick = actions.onEnable, modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.primaryButtonHeight)) { Text(stringResource(R.string.ab_7)) }
                        paused -> Button(onClick = actions.onResume, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ab_8)) }
                        else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            OutlinedButton(onClick = { actions.onPause(5) }) { Text(stringResource(R.string.ab_9)) }
                            OutlinedButton(onClick = { actions.onPause(60) }) { Text("1 godz.") }
                            TextButton(onClick = actions.onDisable) { Text(stringResource(R.string.ab_10)) }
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

            item { SectionHeader(stringResource(R.string.ab_14)) }
            ListCategory.entries.forEach { category ->
                val lists = settings.allLists.filter { it.category == category }
                if (lists.isEmpty() && category != ListCategory.CUSTOM) return@forEach
                item(key = "cat_${category.name}") {
                    Text(stringResource(category.label), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = Spacing.xs, top = Spacing.s))
                }
                item(key = "lists_${category.name}") {
                    GroupCard {
                        lists.forEach { list -> FilterListRow(list, state, actions) }
                        if (category == ListCategory.CUSTOM) {
                            GroupItem(Modifier.padding(Spacing.l)) {
                                AddCustomList(busy = "custom_new" in state.downloading, onAdd = actions.onAddCustom)
                            }
                        }
                    }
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
                    GroupItem(Modifier.padding(Spacing.l)) {
                        OutlinedButton(onClick = actions.onRefreshLists, enabled = state.downloading.isEmpty()) { Text(stringResource(R.string.ab_17)) }
                    }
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

            item { SectionHeader(stringResource(R.string.ab_32)) }
            item { BrowserTip(actions.onOpenUrl) }

            item { SectionHeader(stringResource(R.string.ab_33)) }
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
                    }
                    SwitchRow(
                        title = stringResource(R.string.ab_35),
                        subtitle = if (settings.upstream.doh == null) {
                            stringResource(R.string.ab_36)
                        } else {
                            stringResource(R.string.ab_37)
                        },
                        checked = settings.encryptedDns && settings.upstream.doh != null,
                        onCheckedChange = actions.onEncryptedDns,
                        enabled = settings.upstream.doh != null,
                    )
                    SwitchRow(
                        title = stringResource(R.string.ab_38),
                        subtitle = stringResource(R.string.ab_39),
                        checked = settings.blockBrowserDoh,
                        onCheckedChange = actions.onBlockBrowserDoh,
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
                    SwitchRow(
                        title = stringResource(R.string.ab_46),
                        subtitle = stringResource(R.string.ab_47),
                        checked = settings.ipv6,
                        onCheckedChange = actions.onIpv6,
                    )
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(stringResource(R.string.ab_48), style = MaterialTheme.typography.titleMedium)
                        Column(Modifier.selectableGroup()) {
                            listOf(0 to stringResource(R.string.ab_49), 60 to "1 minuta", 300 to "5 minut").forEach { (sec, label) ->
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
                        title = stringResource(R.string.ab_50),
                        subtitle = stringResource(R.string.ab_51),
                        checked = settings.nxdomain,
                        onCheckedChange = actions.onNxdomain,
                        icon = Icons.Rounded.Dns,
                    )
                    ListRow(
                        title = stringResource(R.string.ab_52),
                        subtitle = stringResource(R.string.ab_53),
                        leading = { IconBubble(Icons.Rounded.Shield, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenVpnSettings),
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.ab_54) +
                        stringResource(R.string.ab_55),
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

@Composable
private fun FilterListRow(list: FilterList, state: AdblockUiState, actions: AdblockActions) {
    val st = state.lists[list.id]
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            SwitchRow(
                title = FilterListTexts.name(list),
                subtitle = buildString {
                    if (!list.custom) append(FilterListTexts.description(list)).append("\n")
                    append(
                        when {
                            list.id in state.downloading -> stringResource(R.string.ab_63)
                            st != null -> stringResource(R.string.ab_list_entries, "%,d".format(st.entries).replace(',', '\u00A0'), SimpleDateFormat("d.MM", Locale.getDefault()).format(Date(st.updatedAt))) +
                                (if (list.custom) "" else " · ${list.license}")
                            else -> stringResource(R.string.svc_not_downloaded) + (if (list.custom) "" else " · ${list.license}")
                        },
                    )
                    if (list.custom) append("\n").append(breakableHost(list.url.substringAfter("://")))
                },
                checked = list.id in state.settings.lists,
                onCheckedChange = { actions.onList(list, it) },
            )
        }
        if (list.custom) IconButton(onClick = { actions.onRemoveCustom(list) }) { Icon(Icons.Rounded.Close, stringResource(R.string.remove_list_desc, list.displayName)) }
    }
}

/** Dodanie listy z adresu: hosts, same domeny albo reguły AdGuard/uBlock (`||domena^`). */
@Composable
private fun AddCustomList(busy: Boolean, onAdd: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    Text(stringResource(R.string.ab_64), style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(
        value = url, onValueChange = { url = it.trim() }, singleLine = true,
        label = { Text(stringResource(R.string.ab_65)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = name, onValueChange = { name = it }, singleLine = true,
        label = { Text(stringResource(R.string.ab_66)) },
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        stringResource(R.string.ab_67),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FilledTonalButton(onClick = { onAdd(name, url); name = ""; url = "" }, enabled = !busy && url.startsWith("https://")) {
        Text(if (busy) stringResource(R.string.ab_63) else stringResource(R.string.ab_68))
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
