package io.github.jack4b.shield.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Sos
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.BuildConfig
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.VpnState
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.settings.ThemeMode
import io.github.jack4b.shield.data.shizuku.ShizukuStatus
import io.github.jack4b.shield.feature.adblock.setPageCleaning
import io.github.jack4b.shield.feature.home.HomeUiState
import io.github.jack4b.shield.feature.home.HomeViewModel
import io.github.jack4b.shield.feature.home.compact
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.TileAccents
import io.github.jack4b.shield.ui.components.TileGrid
import io.github.jack4b.shield.ui.components.TopLevelScaffold
import io.github.jack4b.shield.ui.navigation.AdblockRoute
import io.github.jack4b.shield.ui.navigation.CallGuardRoute
import io.github.jack4b.shield.ui.navigation.FamilyRoute
import io.github.jack4b.shield.data.family.Family
import androidx.compose.material.icons.rounded.Diversity1
import io.github.jack4b.shield.ui.navigation.CallShieldRoute
import io.github.jack4b.shield.ui.navigation.DiagnosticsRoute
import io.github.jack4b.shield.ui.navigation.HardeningRoute
import io.github.jack4b.shield.ui.navigation.HelpRoute
import io.github.jack4b.shield.ui.navigation.HttpsShieldRoute
import io.github.jack4b.shield.ui.navigation.LinkShieldRoute
import io.github.jack4b.shield.ui.navigation.MessageShieldRoute
import io.github.jack4b.shield.ui.navigation.NotificationsRoute
import io.github.jack4b.shield.ui.navigation.PanicRoute
import io.github.jack4b.shield.ui.navigation.RulesRoute
import io.github.jack4b.shield.ui.navigation.ScamGuideRoute
import io.github.jack4b.shield.ui.navigation.ScanRoute
import io.github.jack4b.shield.ui.navigation.SecurityToolsRoute
import io.github.jack4b.shield.ui.navigation.SettingsSearchRoute
import io.github.jack4b.shield.ui.navigation.SettingsSectionRoute
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

/** Stan czyszczenia stron (HTTPS) na kafelku — bez certyfikatu przełącznik prowadzi do ekranu z instrukcją. */
enum class PageCleaning { ON, OFF, NEEDS_SETUP, BROKEN, PAUSED }

data class ProtectionUi(
    val settings: SettingsUiState = SettingsUiState(),
    val modules: HomeUiState = HomeUiState(),
    val toggles: Map<SettingToggle, Boolean> = emptyMap(),
    val pageCleaning: PageCleaning = PageCleaning.OFF,
    val shizuku: ShizukuStatus = ShizukuStatus.NotInstalled,
    val family: Family = Family(),
)

data class ProtectionActions(
    /** Trasa z [io.github.jack4b.shield.ui.navigation]. */
    val onOpen: (Any) -> Unit = {},
    val onToggle: (SettingToggle, Boolean) -> Unit = { _, _ -> },
    val onPageCleaning: (Boolean) -> Unit = {},
    val onShizuku: () -> Unit = {},
)

internal fun pageCleaning(enabled: Boolean, certInstalled: Boolean, vpn: VpnState): PageCleaning = when {
    enabled && !certInstalled -> PageCleaning.BROKEN
    enabled && vpn.httpsPausedByServer -> PageCleaning.PAUSED
    enabled && vpn.status == VpnStatus.ON && !vpn.httpsActive -> PageCleaning.BROKEN
    enabled -> PageCleaning.ON
    certInstalled -> PageCleaning.OFF
    else -> PageCleaning.NEEDS_SETUP
}

/** Ochrona: co jest włączone, stan telefonu i ustawienia. Każdy moduł ma przełącznik na kafelku. */
@Composable
fun ProtectionScreen(onOpen: (Any) -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val settingsVm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
    val settings by settingsVm.uiState.collectAsStateWithLifecycle()
    val home: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
    val modules by home.uiState.collectAsStateWithLifecycle()
    val callAccess = io.github.jack4b.shield.feature.calls.rememberCallShieldAccess(onRoleGranted = {})
    val messageAccess = io.github.jack4b.shield.feature.messages.rememberMessageAccess()
    val shizuku = c.shizukuManager
    val shizukuStatus by shizuku.status.collectAsStateWithLifecycle()
    val ca by c.httpsShieldManager.status.collectAsStateWithLifecycle()
    val toggles = rememberToggles()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { shizuku.refresh() }
    val family by c.familyStore.family.collectAsStateWithLifecycle(initialValue = Family())
    val cleaning = pageCleaning(toggles.adblock.settings.httpsFiltering, ca.installedInSystem, toggles.adblock.vpn)
    ProtectionContent(
        ui = ProtectionUi(
            family = family,
            settings = settings,
            modules = modules.copy(callRoleHeld = callAccess.roleHeld, messageAccessGranted = messageAccess.granted),
            toggles = toggles.values,
            pageCleaning = cleaning,
            shizuku = shizukuStatus,
        ),
        actions = ProtectionActions(
            onOpen = onOpen,
            onToggle = toggles.onToggle,
            // Bez certyfikatu nie ma czego włączyć — prowadzi do ekranu, który go tworzy i instaluje.
            onPageCleaning = { on ->
                if (on && !ca.installedInSystem) onOpen(HttpsShieldRoute)
                else scope.launch { setPageCleaning(context, on, toggles.adblock.settings, toggles.adblock.vpn) }
            },
            onShizuku = {
                when (shizukuStatus) {
                    ShizukuStatus.NeedsPermission -> shizuku.requestPermission()
                    ShizukuStatus.NotRunning -> shizuku.openShizukuApp()
                    else -> shizuku.refresh()
                }
            },
        ),
    )
}

private data class ModuleSpec(
    val icon: ImageVector,
    val title: Int,
    val sub: String,
    val on: Boolean,
    val warn: Boolean,
    val route: Any,
    val onToggle: (Boolean) -> Unit,
)

@Composable
fun ProtectionContent(ui: ProtectionUi, actions: ProtectionActions) {
    val easy = ui.settings.settings.isEasy
    val modules = moduleSpecs(ui, actions, easy)
    TopLevelScaffold(
        title = stringResource(R.string.nav_settings),
        subtitle = stringResource(R.string.och_count, modules.count { it.on && !it.warn }, modules.size),
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = Spacing.l + io.github.jack4b.shield.ui.components.LocalBarSpace.current),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { SearchEntryField { actions.onOpen(SettingsSearchRoute) } }
            item { TileGrid(modules.map { spec -> { m -> ModuleTile(spec, { actions.onOpen(spec.route) }, m) } }, columns = 2, wideColumns = 3, wideColumnsFrom = 600.dp) }
            item { SectionHeader(stringResource(R.string.och_phone)) }
            item { PhoneGroup(ui, actions, easy) }
            item { SectionHeader(stringResource(R.string.och_settings)) }
            item { SettingsGroup(ui, actions, easy) }
            item { SectionHeader(stringResource(R.string.och_emergency)) }
            item { EmergencyGroup(actions, easy) }
            item { SectionHeader(stringResource(R.string.set_about)) }
            item { AppGroup(actions, easy) }
        }
    }
}

@Composable
private fun moduleSpecs(ui: ProtectionUi, actions: ProtectionActions, easy: Boolean): List<ModuleSpec> {
    val m = ui.modules
    fun on(t: SettingToggle) = ui.toggles[t] == true
    val toggle = { t: SettingToggle -> { v: Boolean -> actions.onToggle(t, v) } }
    val adOn = on(SettingToggle.ADBLOCK)
    val callsOn = on(SettingToggle.CALLS)
    val msgsOn = on(SettingToggle.MESSAGES)
    val scanOn = on(SettingToggle.SCAN_NEW)
    val cleaning = ui.pageCleaning
    return buildList {
        add(
            ModuleSpec(
                Icons.Rounded.Block, R.string.module_adblock,
                when {
                    !adOn -> stringResource(R.string.och_ads_off)
                    m.adblockStandby -> stringResource(R.string.vpn_standby_short)
                    m.adblockPaused -> stringResource(R.string.mod_adblock_paused)
                    else -> stringResource(R.string.och_ads_sub, compact(m.adblockBlockedToday))
                },
                adOn, adOn && (m.adblockStandby || m.adblockPaused), AdblockRoute, toggle(SettingToggle.ADBLOCK),
            ),
        )
        add(
            ModuleSpec(
                Icons.Rounded.Link, R.string.module_links,
                if (m.feedEntries > 0) stringResource(R.string.och_links_sub, compact(m.feedEntries)) else stringResource(R.string.och_links_heur),
                on(SettingToggle.LINKS), false, LinkShieldRoute, toggle(SettingToggle.LINKS),
            ),
        )
        add(
            ModuleSpec(
                Icons.Rounded.Call, R.string.module_calls,
                if (callsOn && !m.callRoleHeld) stringResource(R.string.och_calls_setup) else stringResource(R.string.och_calls_sub, m.blockedToday),
                callsOn, callsOn && !m.callRoleHeld, CallShieldRoute, toggle(SettingToggle.CALLS),
            ),
        )
        add(
            ModuleSpec(
                Icons.Rounded.Sms, R.string.module_messages,
                if (msgsOn && !m.messageAccessGranted) stringResource(R.string.och_msgs_setup) else stringResource(R.string.och_msgs_sub, m.flaggedToday),
                msgsOn, msgsOn && !m.messageAccessGranted, MessageShieldRoute(), toggle(SettingToggle.MESSAGES),
            ),
        )
        add(
            ModuleSpec(
                Icons.Rounded.BugReport, R.string.module_scanner,
                stringResource(
                    when {
                        m.signatures == 0 -> R.string.och_scan_setup
                        scanOn -> R.string.och_scan_on
                        else -> R.string.och_scan_off
                    },
                ),
                scanOn, scanOn && m.signatures == 0, ScanRoute, toggle(SettingToggle.SCAN_NEW),
            ),
        )
        if (!easy) {
            add(
                ModuleSpec(
                    Icons.Rounded.CleaningServices, R.string.och_https,
                    stringResource(
                        when (cleaning) {
                            PageCleaning.NEEDS_SETUP -> R.string.och_https_setup
                            PageCleaning.BROKEN -> R.string.och_https_bad
                            PageCleaning.PAUSED -> R.string.och_https_paused
                            else -> R.string.och_https_on
                        },
                    ),
                    cleaning == PageCleaning.ON || cleaning == PageCleaning.BROKEN || cleaning == PageCleaning.PAUSED, cleaning == PageCleaning.BROKEN, HttpsShieldRoute, actions.onPageCleaning,
                ),
            )
        }
    }
}

/** Kafelek modułu: cały prowadzi do ekranu, przełącznik działa od razu. Bursztynowy = włączony, ale czegoś mu brakuje. */
@Composable
private fun ModuleTile(spec: ModuleSpec, onOpen: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val warn = ShieldTheme.status.suspicious
    val title = stringResource(spec.title)
    val switchLabel = stringResource(R.string.och_toggle_cd, title)
    val (container, content) = when {
        spec.warn -> warn.container to warn.content
        spec.on -> scheme.primaryContainer to scheme.primary
        else -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, if (spec.warn) warn.content.copy(alpha = 0.55f) else scheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(Modifier.padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                IconBubble(spec.icon, container = container, content = content, size = 36)
                Spacer(Modifier.weight(1f))
                Switch(spec.on, spec.onToggle, modifier = Modifier.semantics { contentDescription = switchLabel })
            }
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(spec.sub, style = MaterialTheme.typography.bodySmall, color = if (spec.warn) warn.content else scheme.onSurfaceVariant)
        }
    }
}

/** Wygląda jak pole, ale otwiera ekran wyszukiwarki — klawiatura nie zasłania wtedy kafelków. */
@Composable
private fun SearchEntryField(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = Spacing.s),
        ) {
            Icon(Icons.Rounded.Search, null, tint = ShieldTheme.muted, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.och_search_hint), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PhoneGroup(ui: ProtectionUi, actions: ProtectionActions, easy: Boolean) {
    val warn = ShieldTheme.status.suspicious
    val missing = ui.modules.missingModules
    GroupCard {
        ListRow(
            title = stringResource(R.string.home_selftest),
            subtitle = if (missing.isEmpty()) stringResource(R.string.och_test_ok) else stringResource(R.string.och_test_fix, missing.map { stringResource(it) }.joinToString()),
            leading = {
                if (missing.isEmpty()) IconBubble(Icons.Rounded.MonitorHeart, size = 40)
                else IconBubble(Icons.Rounded.MonitorHeart, container = warn.container, content = warn.content, size = 40)
            },
            modifier = Modifier.clickable { actions.onOpen(DiagnosticsRoute) },
        )
        if (!easy) {
            NavRow(Icons.Rounded.VerifiedUser, R.string.och_system, stringResource(R.string.och_system_sub)) { actions.onOpen(HardeningRoute) }
        }
        NavRow(
            Icons.Rounded.PhoneInTalk, R.string.cg_title,
            stringResource(if (ui.settings.settings.callGuard) R.string.cg_row_on else R.string.cg_row_off),
        ) { actions.onOpen(CallGuardRoute) }
        NavRow(Icons.Rounded.Diversity1, R.string.fam_title, familySub(ui.family)) { actions.onOpen(FamilyRoute) }
        NavRow(Icons.Rounded.Handyman, R.string.tools_chip_label, stringResource(R.string.och_tools_sub)) { actions.onOpen(SecurityToolsRoute) }
        if (!easy) ShizukuRow(ui.shizuku, actions.onShizuku)
    }
}

@Composable
private fun familySub(family: Family): String = when {
    family.hasPerson && family.hasPassword -> stringResource(R.string.fam_row_full, family.label)
    family.hasPerson -> stringResource(R.string.fam_row_no_password, family.label)
    family.hasPassword -> stringResource(R.string.fam_row_password)
    else -> stringResource(R.string.fam_row_none)
}

@Composable
private fun SettingsGroup(ui: ProtectionUi, actions: ProtectionActions, easy: Boolean) {
    val settings = ui.settings.settings
    fun section(s: SettingsSection) = { actions.onOpen(SettingsSectionRoute(s.name)) }
    GroupCard {
        if (!easy) {
            NavRow(Icons.AutoMirrored.Rounded.Rule, R.string.och_rules, stringResource(R.string.och_rules_sub)) { actions.onOpen(RulesRoute) }
            val keys = ui.settings.savedKeys.size
            NavRow(Icons.Rounded.Key, R.string.set_services, pluralStringResource(R.plurals.prot_keys, keys, keys), section(SettingsSection.SERVICES))
        }
        NavRow(Icons.Rounded.Notifications, R.string.onb_perm_notifications, stringResource(R.string.set_t_notifications)) { actions.onOpen(NotificationsRoute) }
        val theme = stringResource(
            when (settings.themeMode) {
                ThemeMode.DARK -> R.string.theme_dark
                ThemeMode.LIGHT -> R.string.theme_light
                ThemeMode.SYSTEM -> R.string.theme_system
            },
        )
        NavRow(Icons.Rounded.Palette, R.string.set_appearance, stringResource(paletteLabelRes(settings.themePalette)) + " · " + theme.lowercase(), section(SettingsSection.APPEARANCE))
        NavRow(
            Icons.Rounded.Fingerprint, R.string.och_privacy,
            stringResource(if (settings.appLockEnabled) R.string.och_privacy_lock_on else R.string.och_privacy_lock_off), section(SettingsSection.PRIVACY),
        )
        NavRow(Icons.Rounded.Download, R.string.set_backup, stringResource(R.string.prot_backup_sub), section(SettingsSection.BACKUP))
    }
}

@Composable
private fun EmergencyGroup(actions: ProtectionActions, easy: Boolean) {
    val danger = ShieldTheme.status.danger
    GroupCard {
        ListRow(
            title = stringResource(R.string.sg_title),
            subtitle = stringResource(R.string.sg_row_sub),
            leading = { IconBubble(Icons.Rounded.Sos, container = danger.container, content = danger.content, size = 40) },
            modifier = Modifier.clickable { actions.onOpen(ScamGuideRoute) },
        )
        if (!easy) {
            ListRow(
                title = stringResource(R.string.panic_title),
                subtitle = stringResource(R.string.sg_panic_sub),
                leading = { IconBubble(Icons.Rounded.GppBad, container = danger.container, content = danger.content, size = 40) },
                modifier = Modifier.clickable { actions.onOpen(PanicRoute) },
            )
        }
    }
}

@Composable
private fun AppGroup(actions: ProtectionActions, easy: Boolean) {
    fun section(s: SettingsSection) = { actions.onOpen(SettingsSectionRoute(s.name)) }
    GroupCard {
        NavRow(Icons.Rounded.Person, R.string.mode_card_title, stringResource(if (easy) R.string.mode_easy_short else R.string.mode_expert_short), section(SettingsSection.MODE))
        NavRow(Icons.AutoMirrored.Rounded.HelpOutline, R.string.help_title, stringResource(R.string.och_help_sub)) { actions.onOpen(HelpRoute) }
        NavRow(Icons.Rounded.SystemUpdate, R.string.set_updates, stringResource(R.string.och_updates_sub, BuildConfig.VERSION_NAME), section(SettingsSection.UPDATES))
        NavRow(Icons.Rounded.VerifiedUser, R.string.set_about, stringResource(R.string.set_license), section(SettingsSection.ABOUT))
    }
}

@Composable
private fun NavRow(icon: ImageVector, title: Int, sub: String, onClick: () -> Unit) {
    ListRow(
        title = stringResource(title),
        subtitle = sub,
        leading = { IconBubble(icon, size = 40) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun ShizukuRow(status: ShizukuStatus, onClick: () -> Unit) {
    val ready = status is ShizukuStatus.Ready
    val safe = TileAccents.safe
    ListRow(
        title = stringResource(R.string.shizuku_title),
        subtitle = when (status) {
            is ShizukuStatus.Ready -> if (status.isRoot) stringResource(R.string.shizuku_status_ready_root) else stringResource(R.string.shizuku_status_ready, status.uid)
            ShizukuStatus.NeedsPermission -> stringResource(R.string.shizuku_status_perm)
            ShizukuStatus.NotRunning -> stringResource(R.string.shizuku_status_stopped)
            ShizukuStatus.NotInstalled -> stringResource(R.string.shizuku_status_missing)
        },
        leading = {
            if (ready) IconBubble(Icons.Rounded.AdminPanelSettings, container = safe.container, content = safe.content, size = 40)
            else IconBubble(Icons.Rounded.AdminPanelSettings, size = 40)
        },
        trailing = null,
        modifier = Modifier.clickable(onClick = onClick),
    )
}
