package io.github.jack4b.shield.feature.adblock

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
import androidx.compose.material.icons.rounded.History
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
import io.github.jack4b.shield.data.adblock.AdblockList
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
    val onList: (AdblockList, Boolean) -> Unit = { _, _ -> },
    val onRefreshLists: () -> Unit = {},
    val onSecurity: (Boolean) -> Unit = {},
    val onOpenApps: () -> Unit = {},
    val onAddDomain: (String, Boolean) -> Unit = { _, _ -> },
    val onRemoveDomain: (String) -> Unit = {},
    val onLog: (Boolean) -> Unit = {},
    val onClearLog: () -> Unit = {},
    val onUpstream: (DnsUpstream) -> Unit = {},
    val onNxdomain: (Boolean) -> Unit = {},
    val onOpenNetworkSettings: () -> Unit = {},
    val onOpenVpnSettings: () -> Unit = {},
)

@Composable
fun AdblockScreen(onBack: () -> Unit, onOpenApps: () -> Unit) {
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
    AdblockContent(
        state = state,
        snackbar = snackbar,
        onBack = onBack,
        actions = AdblockActions(
            onEnable = {
                val intent = VpnService.prepare(context)
                if (intent != null) consent.launch(intent) else vm.start(context)
            },
            onDisable = { vm.stop(context) },
            onPause = vm::pause,
            onResume = vm::resume,
            onList = vm::setList,
            onRefreshLists = vm::refreshLists,
            onSecurity = vm::setSecurity,
            onOpenApps = onOpenApps,
            onAddDomain = vm::addDomain,
            onRemoveDomain = vm::removeDomain,
            onLog = vm::setLog,
            onClearLog = vm::clearLog,
            onUpstream = vm::setUpstream,
            onNxdomain = vm::setNxdomain,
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
                title = { Text("Bloker reklam") },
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
                    vpn.status == VpnStatus.ERROR -> Quad(Icons.Rounded.GppBad, s.danger, "Nie działa", vpn.error ?: "Błąd uruchomienia VPN")
                    vpn.status == VpnStatus.STARTING -> Quad(Icons.Rounded.Shield, s.unknown, "Uruchamiam…", "Wczytuję listy filtrów")
                    paused -> Quad(Icons.Rounded.PauseCircle, s.suspicious, "Wstrzymany do ${time.format(Date(settings.pausedUntil))}", "Reklamy chwilowo nie są blokowane")
                    on -> Quad(
                        Icons.Rounded.CheckCircle, s.safe, "Blokowanie działa",
                        "Zablokowano ${"%,d".format(vpn.blocked).replace(',', '\u00A0')} z ${"%,d".format(vpn.total).replace(',', '\u00A0')} zapytań · ${"%,d".format(vpn.blockedDomains).replace(',', '\u00A0')} domen na listach",
                    )
                    else -> Quad(Icons.Rounded.Shield, s.unknown, "Wyłączony", "Reklamy, trackery i strony oszustów blokowane w każdej aplikacji — przez lokalny VPN tylko dla DNS.")
                }
                StatusCard(icon = icon, color = color, title = title, subtitle = subtitle) {
                    when {
                        !on -> Button(onClick = actions.onEnable, modifier = Modifier.fillMaxWidth().heightIn(min = Spacing.primaryButtonHeight)) { Text("Włącz blokowanie") }
                        paused -> Button(onClick = actions.onResume, modifier = Modifier.fillMaxWidth()) { Text("Wznów teraz") }
                        else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            OutlinedButton(onClick = { actions.onPause(5) }) { Text("Wstrzymaj 5 min") }
                            OutlinedButton(onClick = { actions.onPause(60) }) { Text("1 godz.") }
                            TextButton(onClick = actions.onDisable) { Text("Wyłącz") }
                        }
                    }
                    if (state.downloading.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            if (on && vpn.privateDnsBypass) {
                item {
                    StatusCard(
                        icon = Icons.Rounded.Warning, color = s.suspicious, title = "Prywatny DNS omija blokowanie",
                        subtitle = "W ustawieniach sieci jest wpisany serwer Prywatnego DNS. Ustaw „Automatycznie” lub „Wyłączony”, żeby filtr działał.",
                    ) { FilledTonalButton(onClick = actions.onOpenNetworkSettings) { Text("Ustawienia sieci") } }
                }
            }

            item { SectionHeader("Listy filtrów") }
            item {
                GroupCard {
                    AdblockList.entries.forEach { list ->
                        val st = state.lists[list]
                        SwitchRow(
                            title = list.displayName,
                            subtitle = buildString {
                                append(list.description)
                                append("\n")
                                append(
                                    when {
                                        list in state.downloading -> "Pobieram…"
                                        st != null -> "${"%,d".format(st.entries).replace(',', '\u00A0')} domen · ${SimpleDateFormat("d.MM", Locale.getDefault()).format(Date(st.updatedAt))} · ${list.license}"
                                        else -> "Nie pobrano · ${list.license}"
                                    },
                                )
                            },
                            checked = list in settings.lists,
                            onCheckedChange = { actions.onList(list, it) },
                        )
                    }
                    SwitchRow(
                        title = "Bazy bezpieczeństwa Tarczy",
                        subtitle = "Strony oszustów z CERT Polska, KAD, HaGeZi i innych pobranych baz — zablokowane w każdej aplikacji",
                        checked = settings.securityFeeds,
                        onCheckedChange = actions.onSecurity,
                        icon = Icons.Rounded.Security,
                    )
                    GroupItem(Modifier.padding(Spacing.l)) {
                        OutlinedButton(onClick = actions.onRefreshLists, enabled = state.downloading.isEmpty()) { Text("Odśwież włączone listy") }
                    }
                }
            }

            item { SectionHeader("Aplikacje") }
            item {
                GroupCard {
                    ListRow(
                        title = "Pomijane aplikacje",
                        subtitle = if (settings.excludedApps.isEmpty()) "Żadna — np. bank, Android Auto, gra, która nie działa" else "Pomijanych: ${settings.excludedApps.size}",
                        leading = { IconBubble(Icons.Rounded.Apps, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenApps),
                    )
                }
            }

            item { SectionHeader("Własne domeny") }
            item { DomainEditor(settings.userBlocked, settings.userAllowed, actions) }

            item { SectionHeader("Dziennik zapytań") }
            item {
                GroupCard {
                    SwitchRow(
                        title = "Zapisuj zapytania",
                        subtitle = "Ostatnie 300, tylko w pamięci telefonu. Przydatne, gdy coś nie działa — od razu zezwolisz domenie.",
                        checked = settings.logEnabled,
                        onCheckedChange = actions.onLog,
                        icon = Icons.Rounded.History,
                    )
                }
            }
            if (settings.logEnabled) {
                if (state.log.isEmpty()) {
                    item { Text("Brak zapytań — otwórz dowolną aplikację.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Spacing.xs)) }
                } else {
                    item { TextButton(onClick = actions.onClearLog) { Text("Wyczyść dziennik") } }
                    items(state.log.take(100), key = { it.time.toString() + it.name }) { e -> LogRow(e, settings, actions) }
                }
            }

            item { SectionHeader("Zaawansowane") }
            item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text("Serwer DNS dla dozwolonych zapytań", style = MaterialTheme.typography.titleMedium)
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
                                        Text(u.label, style = MaterialTheme.typography.bodyLarge)
                                        Text(u.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    SwitchRow(
                        title = "Odpowiadaj „domena nie istnieje”",
                        subtitle = "NXDOMAIN zamiast 0.0.0.0 — niektóre aplikacje szybciej rezygnują z reklamy",
                        checked = settings.nxdomain,
                        onCheckedChange = actions.onNxdomain,
                        icon = Icons.Rounded.Dns,
                    )
                    ListRow(
                        title = "Zawsze włączony VPN",
                        subtitle = "Ustawienia → VPN → Tarcza → „Zawsze włączony VPN”: blokowanie wraca samo po restarcie, a system go nie usypia",
                        leading = { IconBubble(Icons.Rounded.Shield, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenVpnSettings),
                    )
                }
            }
            item {
                Text(
                    "Przez Tarczę przechodzą tylko zapytania DNS (nazwy stron). Treść połączeń nie jest odczytywana ani zapisywana. " +
                        "Reklam z tych samych serwerów co treść (np. YouTube) nie da się zablokować przez DNS. Działa jeden VPN naraz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s),
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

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
                label = { Text("Domena, np. reklamy.example.pl") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (input.isNotBlank()) { actions.onAddDomain(input, true); input = "" } }),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                FilledTonalButton(onClick = { actions.onAddDomain(input, true); input = "" }, enabled = input.isNotBlank()) {
                    Icon(Icons.Rounded.Block, null); Text("  Blokuj")
                }
                OutlinedButton(onClick = { actions.onAddDomain(input, false); input = "" }, enabled = input.isNotBlank()) {
                    Icon(Icons.Rounded.CheckCircle, null); Text("  Zezwól")
                }
            }
            Text("Reguła obejmuje też subdomeny. „Zezwól” wygrywa z każdą listą.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        (blocked.sorted().map { it to true } + allowed.sorted().map { it to false }).forEach { (domain, isBlocked) ->
            GroupItem(Modifier.padding(start = Spacing.l, top = Spacing.xs, bottom = Spacing.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(breakableHost(domain), style = MaterialTheme.typography.bodyLarge)
                        StatusBadge(
                            if (isBlocked) StatusVisual("Blokowana", Icons.Rounded.Block, s.danger)
                            else StatusVisual("Dozwolona", Icons.Rounded.CheckCircle, s.safe),
                        )
                    }
                    IconButton(onClick = { actions.onRemoveDomain(domain) }) { Icon(Icons.Rounded.Close, "Usuń $domain") }
                }
            }
        }
    }
}

@Composable
private fun LogRow(e: QueryLogEntry, settings: io.github.jack4b.shield.data.adblock.AdblockSettings, actions: AdblockActions) {
    val s = ShieldTheme.status
    val time = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    GroupCard {
        GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Icon(
                    if (e.blocked) Icons.Rounded.Block else Icons.Rounded.CheckCircle, null,
                    tint = if (e.blocked) s.danger.content else s.safe.content,
                )
                Text(breakableHost(e.name), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            }
            MetaRow(listOfNotNull(time.format(Date(e.time)), e.app, e.reason.takeIf { it.isNotBlank() }).joinToString(" · ")) {
                when {
                    e.blocked && e.name !in settings.userAllowed -> TextButton(onClick = { actions.onAddDomain(e.name, false) }) { Text("Zezwól") }
                    !e.blocked && e.name !in settings.userBlocked -> TextButton(onClick = { actions.onAddDomain(e.name, true) }) { Text("Blokuj") }
                }
            }
        }
    }
}

@Suppress("unused")
private val unusedIcons = listOf(Icons.Rounded.GppMaybe)
