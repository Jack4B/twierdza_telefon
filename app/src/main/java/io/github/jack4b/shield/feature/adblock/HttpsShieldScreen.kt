package io.github.jack4b.shield.feature.adblock

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Https
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Phishing
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.FilterCatalog
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.engine.web.CaMode
import io.github.jack4b.shield.engine.web.LocalCa
import io.github.jack4b.shield.engine.web.LocalHttpsProxy
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.ModuleHero
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tarcza 3.0.0 — Lokalna Tarcza HTTPS:
 * 3-krokowy kreator lokalnego CA z krytycznymi Name Constraints + kosmetyka CSS + ClearURLs + Anty-Phishing HTML.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HttpsShieldScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = remember(context) { context.appContainer }
    val repo = container.adblockRepository
    val runtime = container.adblockRuntime
    val httpsMgr = container.httpsShieldManager

    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.adblock.AdblockSettings())
    val vpn by runtime.state.collectAsStateWithLifecycle()
    val caStatus by httpsMgr.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val s = ShieldTheme.status

    var domainInput by remember { mutableStateOf("") }
    var bypassDomainInput by remember { mutableStateOf("") }
    var userRuleInput by remember { mutableStateOf("") }
    var selfTestResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingAutoResume by remember { mutableStateOf(false) }

    val saveCertLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/x-x509-ca-cert"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) { httpsMgr.exportToUri(uri) }
                if (res.isSuccess) {
                    snackbar.showSnackbar(context.getString(R.string.https_saved_file_toast))
                } else {
                    snackbar.showSnackbar(res.exceptionOrNull()?.message ?: context.getString(R.string.https_install_err_toast))
                }
            }
        }
    }

    // Automatyczne odświeżenie statusu instalacji CA po powrocie z systemowego instalatora Androida
    // oraz czyste wznowienie Tarczy HTTPS z wyczyszczonym auto-bypass po instalacji nowego certyfikatu!
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            val st = withContext(Dispatchers.IO) {
                httpsMgr.refresh(settings.httpsSites, settings.httpsCaMode)
            }
            if (st.installedInSystem) {
                ShieldVpnService.clearHttpsAutoBypass(runtime)
                runtime.update { it.copy(httpsLastError = null) }
                if (pendingAutoResume) {
                    pendingAutoResume = false
                    repo.setFullFirewall(true)
                    repo.setHttpsFiltering(true)
                    if (vpn.status == VpnStatus.ON) {
                        ShieldVpnService.restartHttpsProxy(context.applicationContext)
                    } else if (settings.enabled) {
                        ShieldVpnService.start(context.applicationContext)
                    }
                    snackbar.showSnackbar(context.getString(R.string.https_ca_resumed_toast))
                } else if (settings.httpsFiltering && !vpn.httpsActive && vpn.status == VpnStatus.ON) {
                    repo.setFullFirewall(true)
                    ShieldVpnService.restartHttpsProxy(context.applicationContext)
                }
            }
        }
    }
    LaunchedEffect(settings.httpsSites, settings.httpsCaMode) {
        withContext(Dispatchers.IO) {
            httpsMgr.refresh(settings.httpsSites, settings.httpsCaMode)
        }
    }

    val modeLabel = stringResource(
        if (caStatus.mode == CaMode.PORTALS) R.string.https_mode_portals else R.string.https_mode_broad,
    )

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.https_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    },
                )
                if (busy) {
                    androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            // 1. Karta główna (Hero) + statystyki na żywo
            item {
                val active = vpn.httpsActive && settings.httpsFiltering
                val ready = caStatus.generated && caStatus.installedInSystem
                ModuleHero(
                    stateLabel = when {
                        active -> stringResource(R.string.https_state_on, modeLabel)
                        ready -> stringResource(R.string.https_state_ready)
                        else -> stringResource(R.string.https_state_setup)
                    },
                    color = when {
                        active -> s.safe
                        ready -> s.suspicious
                        else -> s.unknown
                    },
                    title = if (active) stringResource(R.string.https_hero_on) else stringResource(R.string.https_hero_off),
                    checked = settings.httpsFiltering,
                    onCheckedChange = { wantOn ->
                        if (wantOn && !caStatus.installedInSystem) {
                            scope.launch { snackbar.showSnackbar(context.getString(R.string.https_need_install_toast)) }
                        } else {
                            scope.launch {
                                if (wantOn) {
                                    ShieldVpnService.clearHttpsAutoBypass(runtime)
                                    runtime.update { it.copy(httpsLastError = null) }
                                    if (!settings.fullFirewall) repo.setFullFirewall(true)
                                }
                                repo.setHttpsFiltering(wantOn)
                                if (wantOn) {
                                    if (vpn.status == VpnStatus.ON && !vpn.httpsActive) {
                                        ShieldVpnService.restartHttpsProxy(context.applicationContext)
                                    } else if (vpn.status != VpnStatus.ON && settings.enabled) {
                                        ShieldVpnService.start(context.applicationContext)
                                    }
                                }
                            }
                        }
                    },
                    switchLabel = stringResource(R.string.https_title),
                    stats = if (active || vpn.httpsBlocked + vpn.httpsPagesCleaned + vpn.httpsParamsCleaned > 0) {
                        listOf(
                            stringResource(R.string.https_stat_ads) to vpn.httpsBlocked.toString(),
                            stringResource(R.string.https_stat_pages) to vpn.httpsPagesCleaned.toString(),
                            stringResource(R.string.https_stat_params) to vpn.httpsParamsCleaned.toString(),
                            stringResource(R.string.https_stat_phish) to vpn.httpsPhishingBlocked.toString(),
                        )
                    } else {
                        emptyList()
                    },
                ) {
                    Text(
                        stringResource(if (active) R.string.https_hero_desc_on else R.string.https_hero_desc_off),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 2. Kreator konfiguracji w 3 krokach
            item { SectionHeader(stringResource(R.string.https_sec_wizard)) }
            item {
                GroupCard {
                    // Krok 1: Wybór trybu Name Constraints + generowanie lokalnego CA
                    GroupItem(Modifier.padding(Spacing.l)) {
                        val step1Ok = caStatus.generated && !caStatus.needsRegeneration
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                        ) {
                            IconBubble(
                                if (step1Ok) Icons.Rounded.CheckCircle else Icons.Rounded.Key,
                                container = if (step1Ok) s.safe.container else MaterialTheme.colorScheme.secondaryContainer,
                                content = if (step1Ok) s.safe.onContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                size = 36,
                            )
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.https_step1_title), style = MaterialTheme.typography.titleMedium)
                                val sub = when {
                                    caStatus.needsRegeneration -> stringResource(R.string.https_step1_regen)
                                    caStatus.generated && caStatus.sha256Short != null ->
                                        stringResource(R.string.https_step1_ready, caStatus.sha256Short!!)
                                    else -> stringResource(R.string.https_step1_missing)
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (caStatus.needsRegeneration) s.suspicious.content else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = if (step1Ok) FontFamily.Monospace else FontFamily.Default,
                                )
                            }
                        }

                        Column(Modifier.selectableGroup().padding(top = Spacing.s)) {
                            listOf(
                                Triple(CaMode.PORTALS, R.string.https_mode_portals, R.string.https_mode_portals_desc),
                                Triple(CaMode.BROAD, R.string.https_mode_broad, R.string.https_mode_broad_desc),
                            ).forEach { (mode, titleRes, descRes) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .selectable(selected = settings.httpsCaMode == mode, role = Role.RadioButton) {
                                            scope.launch { repo.setHttpsCaMode(mode) }
                                        }
                                        .padding(vertical = Spacing.xs),
                                ) {
                                    RadioButton(selected = settings.httpsCaMode == mode, onClick = null)
                                    Column(Modifier.padding(start = Spacing.s)) {
                                        Text(stringResource(titleRes), style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            stringResource(descRes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                if (busy) return@Button
                                busy = true
                                scope.launch {
                                    val wasFiltering = settings.httpsFiltering
                                    if (wasFiltering) {
                                        // Zatrzymaj MITM zanim podmienimy CA w pamięci — przeglądarki nie dostaną UNKNOWN_CA
                                        // przed zainstalowaniem nowego pliku tarcza-ca.crt w Ustawieniach!
                                        pendingAutoResume = true
                                        repo.setHttpsFiltering(false)
                                    }
                                    ShieldVpnService.clearHttpsAutoBypass(runtime)
                                    runtime.update { it.copy(httpsLastError = null) }
                                    withContext(Dispatchers.IO) {
                                        httpsMgr.generate(settings.httpsSites, settings.httpsCaMode)
                                        // Od razu eksportujemy świeży plik tarcza-ca.crt do folderu Pobrane (Downloads).
                                        httpsMgr.exportToDownloads()
                                    }
                                    selfTestResult = null
                                    busy = false
                                    snackbar.showSnackbar(context.getString(R.string.https_ca_generated_toast))
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().padding(top = Spacing.s),
                        ) {
                            Text(stringResource(if (caStatus.generated) R.string.https_regen_btn else R.string.https_gen_btn))
                        }
                    }

                    // Krok 2: Eksport do Pobrane/tarcza-ca.crt + instalacja CA w Ustawieniach Androida 11–16
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                        ) {
                            IconBubble(
                                if (caStatus.installedInSystem) Icons.Rounded.VerifiedUser else Icons.Rounded.InstallMobile,
                                container = if (caStatus.installedInSystem) s.safe.container else MaterialTheme.colorScheme.secondaryContainer,
                                content = if (caStatus.installedInSystem) s.safe.onContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                size = 36,
                            )
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.https_step2_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = stringResource(if (caStatus.installedInSystem) R.string.https_step2_installed else R.string.https_step2_missing),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (caStatus.installedInSystem) s.safe.content else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.https_install_steps),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = Spacing.s),
                        )
                        Text(
                            stringResource(R.string.https_browsers_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = Spacing.xs),
                        )
                        if (caStatus.detectedBrowserEntries.isNotEmpty()) {
                            Text(
                                stringResource(R.string.https_browsers_toggle_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = Spacing.s),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                modifier = Modifier.padding(top = Spacing.xs),
                            ) {
                                caStatus.detectedBrowserEntries.forEach { (pkg, label) ->
                                    val activeBrowser = pkg !in settings.httpsExcludedBrowsers
                                    FilterChip(
                                        selected = activeBrowser,
                                        onClick = {
                                            scope.launch {
                                                repo.toggleHttpsExcludedBrowser(pkg)
                                                ShieldVpnService.clearHttpsAutoBypass(runtime)
                                            }
                                        },
                                        label = { Text(label) },
                                        leadingIcon = if (activeBrowser) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                if (busy) return@FilledTonalButton
                                busy = true
                                scope.launch {
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                                        val exported = withContext(Dispatchers.IO) { httpsMgr.exportToDownloads() }
                                        busy = false
                                        if (exported.isSuccess) {
                                            android.widget.Toast.makeText(
                                                context,
                                                context.getString(R.string.https_saved_downloads_toast),
                                                android.widget.Toast.LENGTH_LONG,
                                            ).show()
                                            runCatching { context.startActivity(httpsMgr.openSecuritySettingsIntent()) }
                                                .onFailure {
                                                    snackbar.showSnackbar(context.getString(R.string.https_install_err_toast))
                                                }
                                        } else {
                                            snackbar.showSnackbar(
                                                exported.exceptionOrNull()?.message ?: context.getString(R.string.https_install_err_toast),
                                            )
                                        }
                                    } else {
                                        busy = false
                                        val intent = httpsMgr.createInstallIntent()
                                        if (intent != null) {
                                            runCatching { context.startActivity(intent) }
                                                .onFailure {
                                                    snackbar.showSnackbar(context.getString(R.string.https_install_err_toast))
                                                }
                                        }
                                    }
                                }
                            },
                            enabled = caStatus.generated && !busy,
                            modifier = Modifier.fillMaxWidth().padding(top = Spacing.s),
                        ) {
                            Text(stringResource(R.string.https_install_btn))
                        }
                        OutlinedButton(
                            onClick = { saveCertLauncher.launch(io.github.jack4b.shield.data.adblock.HttpsShieldManager.EXPORT_FILE_NAME) },
                            enabled = caStatus.generated && !busy,
                            modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
                        ) {
                            Text(stringResource(R.string.https_save_other_btn))
                        }
                    }

                    // Krok 3: Lokalny offline self-test TLS + diagnostyka błędów na żywo
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                        ) {
                            IconBubble(Icons.Rounded.Https, size = 36)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.https_step3_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.https_step3_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                if (busy) return@OutlinedButton
                                busy = true
                                scope.launch {
                                    val testHost = httpsMgr.ca.sites().firstOrNull() ?: "wp.pl"
                                    val res = withContext(Dispatchers.IO) {
                                        if (vpn.httpsActive) {
                                            ShieldVpnService.runHttpsSelfTest(testHost)
                                        } else {
                                            // Offline self-test także przy wyłączonym VPN: uruchamia chwilowy serwer loopback i weryfikuje CA!
                                            val tmp = LocalHttpsProxy(ca = httpsMgr.ca)
                                            try {
                                                tmp.start()
                                                tmp.selfTest(testHost)
                                            } finally {
                                                tmp.stop()
                                            }
                                        }
                                    }
                                    selfTestResult = res.isSuccess to (res.getOrNull() ?: res.exceptionOrNull()?.message.orEmpty())
                                    busy = false
                                }
                            },
                            enabled = caStatus.generated && !busy,
                            modifier = Modifier.fillMaxWidth().padding(top = Spacing.s),
                        ) {
                            Text(stringResource(R.string.https_selftest_btn))
                        }
                        selfTestResult?.let { (ok, msg) ->
                            StatusCard(
                                icon = if (ok) Icons.Rounded.GppGood else Icons.Rounded.Warning,
                                color = if (ok) s.safe else s.danger,
                                title = if (ok) "TLS OK" else "TLS Error",
                                subtitle = msg,
                                modifier = Modifier.padding(top = Spacing.s),
                            )
                        }
                        vpn.httpsLastError?.let { diag ->
                            StatusCard(
                                icon = Icons.Rounded.Warning,
                                color = s.suspicious,
                                title = stringResource(R.string.https_diag_err_title),
                                subtitle = diag,
                                modifier = Modifier.padding(top = Spacing.s),
                            )
                            val lowerDiag = diag.lowercase()
                            if ("unknown_ca" in lowerDiag &&
                                ("ironfox" in lowerDiag || "firefox" in lowerDiag || "fenix" in lowerDiag || "fennec" in lowerDiag)
                            ) {
                                Text(
                                    stringResource(R.string.https_diag_gecko_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = Spacing.xs),
                                )
                            }
                            OutlinedButton(
                                onClick = { runtime.update { it.copy(httpsLastError = null) } },
                                modifier = Modifier.padding(top = Spacing.xs),
                            ) {
                                Text(stringResource(R.string.https_diag_clear))
                            }
                        }
                    }
                }
            }

            // 3. Ochrona w locie (Kosmetyka CSS + ClearURLs + Anty-Phishing HTML + pełny pakiet filtrów HTTPS)
            item { SectionHeader(stringResource(R.string.https_sec_features)) }
            item {
                val listStatus by repo.listStatus.collectAsStateWithLifecycle()
                val rodoOn = "pl_cookies" in settings.lists
                val fullPackReady = remember(settings.lists, listStatus) {
                    io.github.jack4b.shield.data.adblock.AdblockRepository.HTTPS_CORE_LISTS.all {
                        it in settings.lists && it in listStatus
                    }
                }
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(
                            stringResource(
                                R.string.https_rules_loaded,
                                vpn.httpsNetworkRules,
                                vpn.httpsCosmeticRules,
                                vpn.httpsProceduralRules,
                                vpn.httpsScriptletRules + vpn.httpsHtmlScriptRules,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (vpn.httpsRulesCount >= 1000) s.safe.content else s.suspicious.content,
                        )
                        Text(
                            stringResource(if (fullPackReady) R.string.https_pack_ready else R.string.https_pack_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = Spacing.xs),
                        )
                        if (!fullPackReady) {
                            FilledTonalButton(
                                onClick = {
                                    if (busy) return@FilledTonalButton
                                    busy = true
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            repo.ensureHttpsFilterLists(enableCorePack = true)
                                            ShieldVpnService.reloadHttpsWebFilter(repo, runtime)
                                        }
                                        busy = false
                                        val total = runtime.state.value.httpsRulesCount
                                        snackbar.showSnackbar(context.getString(R.string.https_pack_done_toast, total))
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().padding(top = Spacing.s),
                            ) {
                                Text(stringResource(R.string.https_pack_btn))
                            }
                        }
                    }
                    SwitchRow(
                        title = stringResource(R.string.https_css_title),
                        subtitle = stringResource(R.string.https_css_desc),
                        checked = settings.httpsCosmeticCss,
                        onCheckedChange = { scope.launch { repo.setHttpsCosmeticCss(it) } },
                        icon = Icons.Rounded.Style,
                    )
                    SwitchRow(
                        title = stringResource(R.string.https_clearurls_title),
                        subtitle = stringResource(R.string.https_clearurls_desc),
                        checked = settings.httpsClearUrls,
                        onCheckedChange = { scope.launch { repo.setHttpsClearUrls(it) } },
                        icon = Icons.Rounded.Security,
                    )
                    SwitchRow(
                        title = stringResource(R.string.https_phish_title),
                        subtitle = stringResource(R.string.https_phish_desc),
                        checked = settings.httpsPhishingGuard,
                        onCheckedChange = { scope.launch { repo.setHttpsPhishingGuard(it) } },
                        icon = Icons.Rounded.Phishing,
                    )
                    ListRow(
                        title = stringResource(R.string.https_rodo_title),
                        subtitle = stringResource(if (rodoOn) R.string.https_rodo_on else R.string.https_rodo_off),
                        leading = {
                            IconBubble(
                                if (rodoOn) Icons.Rounded.CheckCircle else Icons.Rounded.Add,
                                container = if (rodoOn) s.safe.container else MaterialTheme.colorScheme.secondaryContainer,
                                content = if (rodoOn) s.safe.onContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                size = 36,
                            )
                        },
                        modifier = Modifier.clickable {
                            if (busy) return@clickable
                            busy = true
                            scope.launch {
                                val next = !rodoOn
                                repo.setList("pl_cookies", next)
                                if (next) {
                                    withContext(Dispatchers.IO) {
                                        FilterCatalog.byId("pl_cookies")?.let { repo.download(it) }
                                    }
                                }
                                withContext(Dispatchers.IO) {
                                    ShieldVpnService.reloadHttpsWebFilter(repo, runtime)
                                }
                                busy = false
                            }
                        },
                    )
                }
            }

            // 4. Lista portali (w trybie PORTALS)
            if (settings.httpsCaMode == CaMode.PORTALS) {
                item { SectionHeader(stringResource(R.string.https_sec_sites, settings.httpsSites.size)) }
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedTextField(
                                    value = domainInput,
                                    onValueChange = { domainInput = it },
                                    singleLine = true,
                                    placeholder = { Text(stringResource(R.string.https_add_site_hint)) },
                                    modifier = Modifier.weight(1f),
                                )
                                FilledTonalButton(
                                    onClick = {
                                        val clean = LocalCa.normalizeSites(setOf(domainInput)).firstOrNull()
                                        if (clean != null) {
                                            domainInput = ""
                                            scope.launch { repo.setHttpsSites(settings.httpsSites + clean) }
                                        }
                                    },
                                ) {
                                    Text(stringResource(R.string.https_add_site_btn))
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                modifier = Modifier.padding(top = Spacing.s),
                            ) {
                                settings.httpsSites.sorted().forEach { site ->
                                    InputChip(
                                        selected = false,
                                        onClick = {
                                            if (settings.httpsSites.size > 1) {
                                                scope.launch { repo.setHttpsSites(settings.httpsSites - site) }
                                            }
                                        },
                                        label = { Text(site) },
                                        trailingIcon = {
                                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                    )
                                }
                            }

                            val missingCdns = remember(settings.httpsSites) {
                                listOf("ocdn.eu", "wpcdn.pl", "iplsc.com", "im-g.pl").filter { it !in settings.httpsSites }
                            }
                            if (missingCdns.isNotEmpty()) {
                                Text(
                                    stringResource(R.string.https_cdn_suggestions),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = Spacing.s),
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                    modifier = Modifier.padding(top = Spacing.xs),
                                ) {
                                    missingCdns.forEach { cdn ->
                                        InputChip(
                                            selected = false,
                                            onClick = { scope.launch { repo.setHttpsSites(settings.httpsSites + cdn) } },
                                            label = { Text("+ $cdn") },
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = { scope.launch { repo.setHttpsSites(LocalCa.DEFAULT_PORTAL_SITES) } },
                                modifier = Modifier.padding(top = Spacing.s),
                            ) {
                                Text(stringResource(R.string.https_reset_sites_btn))
                            }
                        }
                    }
                }
            }

            // 4b. 1-tap wykluczenia domen HTTPS (bez przebudowy certyfikatu CA) + własne reguły kosmetyczne
            item { SectionHeader(stringResource(R.string.https_bypass_domains_title, settings.httpsBypassDomains.size)) }
            item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(
                            stringResource(R.string.https_bypass_domains_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                            modifier = Modifier.fillMaxWidth().padding(top = Spacing.s),
                        ) {
                            OutlinedTextField(
                                value = bypassDomainInput,
                                onValueChange = { bypassDomainInput = it },
                                singleLine = true,
                                placeholder = { Text(stringResource(R.string.https_bypass_domains_hint)) },
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(
                                onClick = {
                                    val raw = bypassDomainInput.trim()
                                    scope.launch {
                                        if (repo.addHttpsBypassDomain(raw)) {
                                            bypassDomainInput = ""
                                        } else {
                                            snackbar.showSnackbar(context.getString(R.string.https_bypass_domain_invalid_toast))
                                        }
                                    }
                                },
                                enabled = bypassDomainInput.isNotBlank(),
                            ) {
                                Text(stringResource(R.string.https_add_site_btn))
                            }
                        }
                        if (settings.httpsBypassDomains.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                modifier = Modifier.padding(top = Spacing.s),
                            ) {
                                settings.httpsBypassDomains.sorted().forEach { domain ->
                                    InputChip(
                                        selected = false,
                                        onClick = { scope.launch { repo.removeHttpsBypassDomain(domain) } },
                                        label = { Text(domain) },
                                        trailingIcon = {
                                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.https_user_rules_title, settings.httpsUserRules.size)) }
            item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(
                            stringResource(R.string.https_user_rules_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                            modifier = Modifier.fillMaxWidth().padding(top = Spacing.s),
                        ) {
                            OutlinedTextField(
                                value = userRuleInput,
                                onValueChange = { userRuleInput = it },
                                singleLine = true,
                                placeholder = { Text(stringResource(R.string.https_user_rules_hint)) },
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(
                                onClick = {
                                    val raw = userRuleInput.trim()
                                    scope.launch {
                                        if (repo.addHttpsUserRule(raw)) {
                                            userRuleInput = ""
                                            withContext(Dispatchers.IO) {
                                                ShieldVpnService.reloadHttpsWebFilter(repo, runtime)
                                            }
                                            snackbar.showSnackbar(context.getString(R.string.https_user_rules_added_toast))
                                        } else {
                                            snackbar.showSnackbar(context.getString(R.string.https_user_rules_invalid_toast))
                                        }
                                    }
                                },
                                enabled = userRuleInput.isNotBlank(),
                            ) {
                                Text(stringResource(R.string.https_add_site_btn))
                            }
                        }
                        if (settings.httpsUserRules.isNotEmpty()) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                modifier = Modifier.fillMaxWidth().padding(top = Spacing.s),
                            ) {
                                settings.httpsUserRules.sorted().forEach { rule ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = rule,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    repo.removeHttpsUserRule(rule)
                                                    withContext(Dispatchers.IO) {
                                                        ShieldVpnService.reloadHttpsWebFilter(repo, runtime)
                                                    }
                                                }
                                            },
                                        ) {
                                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Bezpieczeństwo, automatyczne obejścia (Certificate Pinning) i usuwanie CA
            item { SectionHeader(stringResource(R.string.https_sec_safety)) }
            item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(
                            stringResource(R.string.https_audit_safe_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (vpn.httpsBypassedHosts.isNotEmpty()) {
                            Text(
                                stringResource(R.string.https_bypass_title, vpn.httpsBypassedHosts.size),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = Spacing.m),
                            )
                            Text(
                                stringResource(R.string.https_bypass_desc) + " (" + vpn.httpsBypassedHosts.sorted().joinToString() + ")",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = { ShieldVpnService.clearHttpsAutoBypass(runtime) },
                                modifier = Modifier.padding(top = Spacing.xs),
                            ) {
                                Text(stringResource(R.string.https_bypass_clear))
                            }
                        }
                        if (caStatus.generated) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        repo.setHttpsFiltering(false)
                                        withContext(Dispatchers.IO) { httpsMgr.delete() }
                                        selfTestResult = null
                                        snackbar.showSnackbar(context.getString(R.string.https_delete_ca_toast))
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = Spacing.m),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.padding(end = Spacing.xs))
                                Text(stringResource(R.string.https_delete_ca_btn))
                            }
                        }
                    }
                }
            }
        }
    }
}
