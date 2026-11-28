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
    val onOpenApps: () -> Unit = {},
    val onOpenLog: () -> Unit = {},
    val onOpenReport: () -> Unit = {},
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
    onOpenApps: () -> Unit,
    onOpenLog: () -> Unit = {},
    onOpenReport: () -> Unit = {},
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
            onOpenReport = onOpenReport,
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
            onOpenApps = { gate.guard(onOpenApps) },
            onOpenLog = onOpenLog,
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
                        "Dziś zablokowano ${"%,d".format(state.today.blockedSum).replace(',', '\u00A0')} z ${"%,d".format(state.today.totalSum).replace(',', '\u00A0')} zapytań · ${"%,d".format(vpn.blockedDomains).replace(',', '\u00A0')} domen na listach",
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
            ListCategory.entries.forEach { category ->
                val lists = settings.allLists.filter { it.category == category }
                if (lists.isEmpty() && category != ListCategory.CUSTOM) return@forEach
                item(key = "cat_${category.name}") {
                    Text(category.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = Spacing.xs, top = Spacing.s))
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
                        title = "Aplikacje",
                        subtitle = if (settings.excludedApps.isEmpty() && settings.blockedApps.isEmpty()) {
                            "Wyłącz filtr dla banku albo odetnij wybranej aplikacji internet"
                        } else {
                            "Bez filtra: ${settings.excludedApps.size} · bez internetu: ${settings.blockedApps.size}"
                        },
                        leading = { IconBubble(Icons.Rounded.Apps, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenApps),
                    )
                }
            }

            item { SectionHeader("Własne domeny") }
            item { DomainEditor(settings.userBlocked, settings.userAllowed, actions) }

            item { SectionHeader("Kontrola i raporty") }
            item {
                GroupCard {
                    ListRow(
                        title = "Raport aplikacji",
                        subtitle = "Które aplikacje łączą się z reklamami i trackerami — dziś i przez 7 dni",
                        leading = { IconBubble(Icons.Rounded.Insights, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenReport),
                    )
                    ListRow(
                        title = "Tryb rodzinny",
                        subtitle = if (settings.family.enabled) {
                            "Włączony: " + settings.family.categories.joinToString { it.label.lowercase() } + if (settings.family.pin != null) " · PIN" else ""
                        } else {
                            "Hazard, treści dla dorosłych, zakupy — z PIN-em do wyłączenia"
                        },
                        leading = { IconBubble(Icons.Rounded.FamilyRestroom, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenFamily),
                    )
                    ListRow(
                        title = "Harmonogram",
                        subtitle = if (settings.schedules.isEmpty()) "Np. media społecznościowe zablokowane w godzinach pracy" else {
                            val active = settings.schedules.filter { it.isActive() }.map { it.name }
                            "Reguł: ${settings.schedules.size}" + if (active.isNotEmpty()) " · teraz: ${active.joinToString()}" else ""
                        },
                        leading = { IconBubble(Icons.Rounded.Schedule, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenSchedule),
                    )
                }
            }

            item { SectionHeader("Dziennik") }
            item {
                GroupCard {
                    ListRow(
                        title = "Dziennik i statystyki",
                        subtitle = state.appsToday.values.flatMap { it.domains.entries }.groupBy({ it.key }, { it.value })
                            .mapValues { it.value.sum() }.entries.filter { it.key != io.github.jack4b.shield.data.adblock.AppStatsCollector.OTHER }
                            .sortedByDescending { it.value }.take(3).map { it.key }
                            .takeIf { it.isNotEmpty() }?.let { "Dziś najczęściej: " + it.joinToString() }
                            ?: "Wykres dnia, najczęściej blokowane domeny i aplikacje, szybkie odblokowanie",
                        leading = { IconBubble(Icons.Rounded.History, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenLog),
                    )
                    SwitchRow(
                        title = "Zapisuj zapytania",
                        subtitle = "Ostatnie 300, tylko w pamięci telefonu. Przydatne, gdy coś nie działa — od razu zezwolisz domenie.",
                        checked = settings.logEnabled,
                        onCheckedChange = actions.onLog,
                    )
                }
            }

            item { SectionHeader("Jeszcze lepiej w przeglądarce") }
            item { BrowserTip(actions.onOpenUrl) }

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
                        title = "Szyfrowany DNS (przez HTTPS)",
                        subtitle = if (settings.upstream.doh == null) {
                            "Wybierz serwer inny niż „Sieć”, żeby szyfrować zapytania"
                        } else {
                            "Operator i Wi-Fi nie widzą, o jakie strony pyta telefon. Przy błędzie — zwykły DNS."
                        },
                        checked = settings.encryptedDns && settings.upstream.doh != null,
                        onCheckedChange = actions.onEncryptedDns,
                        enabled = settings.upstream.doh != null,
                    )
                    SwitchRow(
                        title = "Blokuj „bezpieczny DNS” przeglądarek",
                        subtitle = "Chrome, Firefox, Edge potrafią same szyfrować DNS i omijać filtr. Tarcza blokuje ich serwery DoH — przeglądarka wraca do zwykłego DNS",
                        checked = settings.blockBrowserDoh,
                        onCheckedChange = actions.onBlockBrowserDoh,
                    )
                    SwitchRow(
                        title = "Włączaj po restarcie telefonu",
                        subtitle = "Bloker wraca sam, jeśli był włączony",
                        checked = settings.autostart,
                        onCheckedChange = actions.onAutostart,
                    )
                    SwitchRow(
                        title = "Odświeżaj listy automatycznie",
                        subtitle = "Co 7 dni, tylko przez Wi-Fi",
                        checked = settings.autoRefresh,
                        onCheckedChange = actions.onAutoRefresh,
                    )
                    SwitchRow(
                        title = "Licznik w powiadomieniu",
                        subtitle = "„Dziś zablokowano …” w stałym powiadomieniu",
                        checked = settings.notificationStats,
                        onCheckedChange = actions.onNotificationStats,
                    )
                    SwitchRow(
                        title = "Filtruj także IPv6",
                        subtitle = "Wyłącz tylko, gdy sieć ma problemy z IPv6",
                        checked = settings.ipv6,
                        onCheckedChange = actions.onIpv6,
                    )
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text("Pamięć podręczna DNS", style = MaterialTheme.typography.titleMedium)
                        Column(Modifier.selectableGroup()) {
                            listOf(0 to "Wyłączona", 60 to "1 minuta", 300 to "5 minut").forEach { (sec, label) ->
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

/** Firefox + uBlock Origin: tam działają też reguły ukrywające elementy stron, których DNS nie obejmuje. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrowserTip(onOpenUrl: (String) -> Unit) {
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            Text("Firefox + uBlock Origin", style = MaterialTheme.typography.titleMedium)
            Text(
                "DNS blokuje serwery reklam, ale nie ukryje pustych ramek ani reklam z serwera strony. " +
                    "uBlock Origin w Firefoksie robi to w przeglądarce — razem z Tarczą to najpełniejsza ochrona.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "1. Zainstaluj Firefoksa.\n2. Dodaj uBlock Origin.\n3. uBlock → Panel → Listy filtrów → Regiony → zaznacz „POL: Oficjalne Polskie Filtry” (MajkiIT) → Zastosuj zmiany.",
                style = MaterialTheme.typography.bodyMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedButton(onClick = { onOpenUrl("https://f-droid.org/packages/org.mozilla.fennec_fdroid/") }) { Text("Firefox (F-Droid)") }
                OutlinedButton(onClick = { onOpenUrl("https://play.google.com/store/apps/details?id=org.mozilla.firefox") }) { Text("Firefox (Sklep Play)") }
                OutlinedButton(onClick = { onOpenUrl("https://addons.mozilla.org/pl/android/addon/ublock-origin/") }) { Text("uBlock Origin") }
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
                title = list.displayName,
                subtitle = buildString {
                    if (!list.custom) append(list.description).append("\n")
                    append(
                        when {
                            list.id in state.downloading -> "Pobieram…"
                            st != null -> "${"%,d".format(st.entries).replace(',', '\u00A0')} domen · ${SimpleDateFormat("d.MM", Locale.getDefault()).format(Date(st.updatedAt))}" +
                                (if (list.custom) "" else " · ${list.license}")
                            else -> "Nie pobrano" + (if (list.custom) "" else " · ${list.license}")
                        },
                    )
                    if (list.custom) append("\n").append(breakableHost(list.url.substringAfter("://")))
                },
                checked = list.id in state.settings.lists,
                onCheckedChange = { actions.onList(list, it) },
            )
        }
        if (list.custom) IconButton(onClick = { actions.onRemoveCustom(list) }) { Icon(Icons.Rounded.Close, "Usuń listę ${list.displayName}") }
    }
}

/** Dodanie listy z adresu: hosts, same domeny albo reguły AdGuard/uBlock (`||domena^`). */
@Composable
private fun AddCustomList(busy: Boolean, onAdd: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    Text("Dodaj listę z adresu", style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(
        value = url, onValueChange = { url = it.trim() }, singleLine = true,
        label = { Text("Adres https://…") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = name, onValueChange = { name = it }, singleLine = true,
        label = { Text("Nazwa (opcjonalnie)") },
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        "Format: plik hosts, jedna domena w linii albo reguły AdGuard/uBlock (||domena^). Reguły kosmetyczne są pomijane. Tarcza najpierw pobierze listę i sprawdzi, czy zawiera domeny.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FilledTonalButton(onClick = { onAdd(name, url); name = ""; url = "" }, enabled = !busy && url.startsWith("https://")) {
        Text(if (busy) "Pobieram…" else "Dodaj listę")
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

@Suppress("unused")
private val unusedIcons = listOf(Icons.Rounded.GppMaybe)
