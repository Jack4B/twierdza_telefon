package io.github.jack4b.shield.feature.settings

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.ui.components.fits
import androidx.compose.foundation.layout.BoxWithConstraints
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.BuildConfig
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.KeyRequirement
import io.github.jack4b.shield.data.services.ServiceArea
import io.github.jack4b.shield.data.services.ServiceKind
import io.github.jack4b.shield.data.settings.ThemeMode
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import androidx.compose.material.icons.rounded.FilterAlt
import io.github.jack4b.shield.ui.components.TileGrid
import io.github.jack4b.shield.ui.components.ActionTile
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.components.TopLevelScaffold
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

@Composable
fun SettingsScreen(
    onOpenService: (ExternalService) -> Unit,
    onOpenCallShield: () -> Unit,
    onOpenMessageShield: () -> Unit,
    onOpenScanner: () -> Unit = {},
    onOpenLinks: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenAdblock: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenRules: () -> Unit = {},
    onOpenTools: () -> Unit = {},
    onOpenPanic: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onScanQr: () -> Unit = {},
    section: SettingsSection? = null,
    onOpenSection: (SettingsSection) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Stan modułów (jak na Starcie): rola filtra połączeń i dostęp do powiadomień odświeżane przy powrocie.
    val home: io.github.jack4b.shield.feature.home.HomeViewModel = viewModel(factory = io.github.jack4b.shield.feature.home.HomeViewModel.Factory)
    val homeState by home.uiState.collectAsStateWithLifecycle()
    val callAccess = io.github.jack4b.shield.feature.calls.rememberCallShieldAccess(onRoleGranted = {})
    val messageAccess = io.github.jack4b.shield.feature.messages.rememberMessageAccess()
    val context = androidx.compose.ui.platform.LocalContext.current
    val shizuku = context.appContainer.shizukuManager
    val shizukuStatus by shizuku.status.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { shizuku.refresh() }
    SettingsContent(
        state = state,
        modules = homeState.copy(callRoleHeld = callAccess.roleHeld, messageAccessGranted = messageAccess.granted),
        section = section,
        onOpenSection = onOpenSection,
        onBack = onBack,
        onOpenService = onOpenService,
        onOpenCallShield = onOpenCallShield,
        onOpenMessageShield = onOpenMessageShield,
        onOpenScanner = onOpenScanner,
        onOpenLinks = onOpenLinks,
        onOpenDiagnostics = onOpenDiagnostics,
        onOpenAdblock = onOpenAdblock,
        onOpenNotifications = onOpenNotifications,
        onOpenRules = onOpenRules,
        onOpenTools = onOpenTools,
        onOpenPanic = onOpenPanic,
        onOpenHardening = onOpenHardening,
        onOpenHelp = onOpenHelp,
        autoRefresh = { AutoRefreshCardConnected(state.settings) },
        backup = { BackupSection(onScanQr = onScanQr) },
        onThemeMode = viewModel::setThemeMode,
        onThemePalette = viewModel::setThemePalette,
        onDynamicColor = viewModel::setDynamicColor,
        onCustomAccent = viewModel::setCustomAccentColor,
        onAmoledBlack = viewModel::setAmoledBlack,
        onHeroTitleColor = viewModel::setHeroTitleColor,
        onHeroBarColor = viewModel::setHeroBarColor,
        onHeroRingColor = viewModel::setHeroRingColor,
        onResetHeroColors = viewModel::resetHeroColors,
        onHideRecents = viewModel::setHideRecents,
        onAppLock = viewModel::setAppLockEnabled,
        onUiMode = viewModel::setUiMode,
        onLinkShield = viewModel::setLinkShieldEnabled,
        onToggleRebinding = home::setDnsRebindingGuard,
        onToggleWifiGuard = home::setPublicWifiGuard,
        onToggleBlockNew = home::setBlockNewApps,
        shizukuStatus = shizukuStatus,
        onShizukuAction = {
            when (shizukuStatus) {
                io.github.jack4b.shield.data.shizuku.ShizukuStatus.NeedsPermission -> shizuku.requestPermission()
                io.github.jack4b.shield.data.shizuku.ShizukuStatus.NotRunning -> shizuku.openShizukuApp()
                else -> shizuku.refresh()
            }
        },
    )
}

@Composable
fun SettingsContent(
    state: SettingsUiState,
    onOpenService: (ExternalService) -> Unit,
    modules: io.github.jack4b.shield.feature.home.HomeUiState = io.github.jack4b.shield.feature.home.HomeUiState(),
    section: SettingsSection? = null,
    onOpenSection: (SettingsSection) -> Unit = {},
    onBack: () -> Unit = {},
    onOpenCallShield: () -> Unit = {},
    onOpenMessageShield: () -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onOpenLinks: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenAdblock: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenRules: () -> Unit = {},
    onOpenTools: () -> Unit = {},
    onOpenPanic: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    autoRefresh: (@Composable () -> Unit)? = null,
    backup: (@Composable () -> Unit)? = null,
    onThemeMode: (ThemeMode) -> Unit,
    onThemePalette: (io.github.jack4b.shield.data.settings.ThemePalette) -> Unit = {},
    onDynamicColor: (Boolean) -> Unit,
    onCustomAccent: (Int) -> Unit = {},
    onAmoledBlack: (Boolean) -> Unit = {},
    onHeroTitleColor: (Int) -> Unit = {},
    onHeroBarColor: (Int) -> Unit = {},
    onHeroRingColor: (Int) -> Unit = {},
    onResetHeroColors: () -> Unit = {},
    onHideRecents: (Boolean) -> Unit = {},
    onAppLock: (Boolean) -> Unit = {},
    onUiMode: (io.github.jack4b.shield.data.settings.UiExperienceMode) -> Unit = {},
    onLinkShield: (Boolean) -> Unit,
    onToggleRebinding: (Boolean) -> Unit = {},
    onToggleWifiGuard: (Boolean) -> Unit = {},
    onToggleBlockNew: (Boolean) -> Unit = {},
    shizukuStatus: io.github.jack4b.shield.data.shizuku.ShizukuStatus = io.github.jack4b.shield.data.shizuku.ShizukuStatus.NotInstalled,
    onShizukuAction: () -> Unit = {},
) {
    val settings = state.settings
    val easy = settings.isEasy
    var heroSheetOpen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (heroSheetOpen) {
        io.github.jack4b.shield.feature.home.HeroAppearanceSheet(
            heroTitleColor = settings.heroTitleColor,
            heroBarColor = settings.heroBarColor,
            heroRingColor = settings.heroRingColor,
            heroAccentColor = settings.heroAccentColor,
            heroTintTitle = settings.heroTintTitle,
            onTitleColor = onHeroTitleColor,
            onBarColor = onHeroBarColor,
            onRingColor = onHeroRingColor,
            onResetAll = onResetHeroColors,
            onDismiss = { heroSheetOpen = false },
        )
    }
    TopLevelScaffold(
        title = stringResource(section?.title ?: R.string.nav_settings),
        subtitle = if (section == null) stringResource(if (easy) R.string.prot_sub_easy else R.string.prot_sub) else null,
        onBack = if (section == null) null else onBack,
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
          if (section == null) {
            // 0. Poziom zaawansowania: Łatwy / Ekspert (zawsze na górze, natychmiastowa zmiana)
            item {
                ExperienceModeCard(
                    mode = settings.uiMode,
                    onSelect = onUiMode,
                )
            }
            // 1. Szybkie ustawienia (w trybie Łatwym tylko główny przełącznik Ochrony linków)
            item { SectionHeader(stringResource(R.string.prot_quick_settings)) }
            item {
                GroupCard {
                    io.github.jack4b.shield.ui.components.SwitchRow(
                        title = stringResource(R.string.module_links),
                        subtitle = stringResource(R.string.qs_links_sub),
                        checked = settings.linkShieldEnabled,
                        onCheckedChange = onLinkShield,
                        icon = Icons.Rounded.Link,
                    )
                    if (!easy) {
                        io.github.jack4b.shield.ui.components.SwitchRow(
                            title = stringResource(R.string.ab_rebind_title),
                            subtitle = stringResource(R.string.qs_rebind_sub),
                            checked = modules.dnsRebindingGuard,
                            onCheckedChange = onToggleRebinding,
                            icon = Icons.Rounded.Dns,
                        )
                        io.github.jack4b.shield.ui.components.SwitchRow(
                            title = stringResource(R.string.ab_wifi_guard_title),
                            subtitle = stringResource(R.string.qs_wifi_sub),
                            checked = modules.publicWifiGuard,
                            onCheckedChange = onToggleWifiGuard,
                            icon = Icons.Rounded.Shield,
                        )
                        io.github.jack4b.shield.ui.components.SwitchRow(
                            title = stringResource(R.string.ab_block_new_title),
                            subtitle = stringResource(R.string.qs_block_new_sub),
                            checked = modules.blockNewApps,
                            onCheckedChange = onToggleBlockNew,
                            icon = Icons.Rounded.Lock,
                        )
                    }
                }
            }
            // 2. Moduły ochrony
            item { SectionHeader(stringResource(R.string.prot_modules_header)) }
            item { ModuleGrid(modules, settings.linkShieldEnabled, easy, onOpenLinks, onOpenCallShield, onOpenMessageShield, onOpenAdblock, onOpenScanner, onOpenRules) }
            // 3. Centrum Bezpieczeństwa / Narzędzia i Pomoc
            item { SectionHeader(stringResource(if (easy) R.string.prot_tools_help_header else R.string.prot_center_header)) }
            item {
                val a = io.github.jack4b.shield.ui.components.TileAccents
                val tiles: List<@Composable (Modifier) -> Unit> = if (easy) {
                    listOf(
                        { m ->
                            ActionTile(
                                Icons.Rounded.Shield,
                                stringResource(R.string.tools_chip_label),
                                stringResource(R.string.cmd_tools_sub),
                                a.primary,
                                onOpenTools,
                                m,
                            )
                        },
                        { m ->
                            ActionTile(
                                androidx.compose.material.icons.Icons.AutoMirrored.Rounded.HelpOutline,
                                stringResource(R.string.help_title),
                                stringResource(R.string.help_tile_sub),
                                a.safe,
                                onOpenHelp,
                                m,
                            )
                        },
                    )
                } else {
                    listOf(
                        { m ->
                            ActionTile(
                                androidx.compose.material.icons.Icons.Rounded.GppBad,
                                stringResource(R.string.panic_title),
                                stringResource(R.string.cmd_panic_sub),
                                a.danger,
                                onOpenPanic,
                                m,
                            )
                        },
                        { m ->
                            ActionTile(
                                androidx.compose.material.icons.Icons.Rounded.VerifiedUser,
                                stringResource(R.string.hardening_tile_short),
                                stringResource(R.string.hardening_tile_sub),
                                a.safe,
                                onOpenHardening,
                                m,
                            )
                        },
                        { m ->
                            ActionTile(
                                Icons.Rounded.Shield,
                                stringResource(R.string.tools_chip_label),
                                stringResource(R.string.cmd_tools_sub),
                                a.primary,
                                onOpenTools,
                                m,
                            )
                        },
                        { m ->
                            ActionTile(
                                Icons.Rounded.MonitorHeart,
                                stringResource(R.string.home_selftest),
                                stringResource(R.string.set_t_selftest),
                                a.tertiary,
                                onOpenDiagnostics,
                                m,
                            )
                        },
                    )
                }
                TileGrid(tiles, columns = 2)
            }
            if (!easy) {
                item {
                    val shizukuSub = when (shizukuStatus) {
                        is io.github.jack4b.shield.data.shizuku.ShizukuStatus.Ready ->
                            if (shizukuStatus.isRoot) stringResource(R.string.shizuku_status_ready_root)
                            else stringResource(R.string.shizuku_status_ready, shizukuStatus.uid)
                        io.github.jack4b.shield.data.shizuku.ShizukuStatus.NeedsPermission -> stringResource(R.string.shizuku_status_perm)
                        io.github.jack4b.shield.data.shizuku.ShizukuStatus.NotRunning -> stringResource(R.string.shizuku_status_stopped)
                        io.github.jack4b.shield.data.shizuku.ShizukuStatus.NotInstalled -> stringResource(R.string.shizuku_status_missing)
                    }
                    val shizukuReady = shizukuStatus is io.github.jack4b.shield.data.shizuku.ShizukuStatus.Ready
                    GroupCard {
                        ListRow(
                            title = stringResource(R.string.shizuku_title),
                            subtitle = shizukuSub,
                            leading = {
                                IconBubble(
                                    Icons.Rounded.VerifiedUser,
                                    size = 36,
                                    container = if (shizukuReady) ShieldTheme.status.safe.container else MaterialTheme.colorScheme.secondaryContainer,
                                    content = if (shizukuReady) ShieldTheme.status.safe.content else MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            },
                            trailing = when (shizukuStatus) {
                                io.github.jack4b.shield.data.shizuku.ShizukuStatus.NeedsPermission -> {
                                    {
                                        androidx.compose.material3.FilledTonalButton(onClick = onShizukuAction) {
                                            Text(stringResource(R.string.shizuku_grant_btn), maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                io.github.jack4b.shield.data.shizuku.ShizukuStatus.NotRunning -> {
                                    {
                                        androidx.compose.material3.OutlinedButton(onClick = onShizukuAction) {
                                            Text(stringResource(R.string.shizuku_open_btn), maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                else -> null
                            },
                            modifier = Modifier.clickable(onClick = onShizukuAction),
                        )
                    }
                }
            }
            // 4. Ustawienia aplikacji (czytelna lista z ikonami)
            item { SectionHeader(stringResource(R.string.prot_settings)) }
            item {
                val theme = stringResource(
                    when (settings.themeMode) {
                        ThemeMode.DARK -> R.string.theme_dark
                        ThemeMode.LIGHT -> R.string.theme_light
                        ThemeMode.SYSTEM -> R.string.theme_system
                    },
                )
                val pal = stringResource(paletteLabelRes(settings.themePalette))
                data class SettingNavRow(val icon: ImageVector, val title: Int, val value: String, val onClick: () -> Unit)
                val rows = buildList {
                    add(SettingNavRow(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.HelpOutline, R.string.help_title, stringResource(R.string.help_row_sub), onOpenHelp))
                    if (!easy) {
                        add(SettingNavRow(Icons.Rounded.Cloud, R.string.set_services, pluralStringResource(R.plurals.prot_keys, state.savedKeys.size, state.savedKeys.size)) { onOpenSection(SettingsSection.SERVICES) })
                    }
                    add(SettingNavRow(Icons.Rounded.Notifications, R.string.onb_perm_notifications, stringResource(R.string.set_t_notifications), onOpenNotifications))
                    add(SettingNavRow(Icons.Rounded.Palette, R.string.set_appearance, "$theme · $pal") { onOpenSection(SettingsSection.APPEARANCE) })
                    if (!easy) {
                        add(SettingNavRow(Icons.Rounded.Download, R.string.set_backup, stringResource(R.string.prot_backup_sub)) { onOpenSection(SettingsSection.BACKUP) })
                    }
                    add(SettingNavRow(Icons.Rounded.TaskAlt, R.string.set_updates, stringResource(R.string.set_updates_sub, BuildConfig.VERSION_NAME)) { onOpenSection(SettingsSection.UPDATES) })
                    add(SettingNavRow(Icons.Rounded.Shield, R.string.set_about, "v" + BuildConfig.VERSION_NAME) { onOpenSection(SettingsSection.ABOUT) })
                }
                GroupCard {
                    rows.forEach { row ->
                        ListRow(
                            title = stringResource(row.title),
                            leading = { IconBubble(row.icon, size = 36) },
                            supporting = { Text(row.value, style = io.github.jack4b.shield.ui.theme.TechType.value, color = ShieldTheme.muted) },
                            modifier = Modifier.clickable(onClick = row.onClick),
                        )
                    }
                }
            }
            item { Text("", modifier = Modifier.padding(bottom = Spacing.xl)) }
          }
          if (section == SettingsSection.SERVICES) {
            item { SectionHeader(stringResource(R.string.set_services)) }
            item {
                Text(
                    stringResource(R.string.set_services_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                )
            }
            autoRefresh?.let { slot -> item(key = "auto_refresh") { slot() } }
            ServiceKind.entries.forEach { kind ->
                val services = ExternalService.entries.filter { it.kind == kind }
                item(key = "kind_${kind.name}") {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.padding(top = Spacing.s)) {
                        Text(stringResource(kind.label), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = Spacing.xs))
                        Text(
                            stringResource(kind.explanation),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Spacing.xs),
                        )
                    }
                }
                item(key = "list_${kind.name}") {
                  BoxWithConstraints {
                    // Wąski ekran / duża czcionka: status pod nazwą, żeby nazwy serwisów nie łamały się w środku słowa.
                    val wide = fits(maxWidth, 380.dp)
                    SettingsCard {
                        services.forEachIndexed { index, service ->
                            if (index > 0) Divider()
                            val status = serviceStatus(
                                service,
                                service in state.savedKeys,
                                service in settings.serviceConsent,
                                state.feedEntries[service],
                            )
                            ListRow(
                                title = service.displayName,
                                subtitle = serviceSubtitle(service, state.feedEntries[service]),
                                leading = { IconBubble(service.icon(), size = 40) },
                                trailing = if (wide) ({ StatusBadge(status) }) else null,
                                supporting = if (wide) null else ({ StatusBadge(status, Modifier.padding(top = Spacing.xs)) }),
                                modifier = Modifier.clickable { onOpenService(service) },
                            )
                        }
                    }
                  }
                }
            }

          }
          if (section == SettingsSection.APPEARANCE) {
            item {
                SettingsCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(stringResource(R.string.set_theme), style = MaterialTheme.typography.titleMedium)
                        val modes = listOf(ThemeMode.DARK to stringResource(R.string.theme_dark), ThemeMode.SYSTEM to stringResource(R.string.theme_system), ThemeMode.LIGHT to stringResource(R.string.theme_light))
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            if (fits(maxWidth, 330.dp)) {
                                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                    modes.forEachIndexed { i, (mode, label) ->
                                        SegmentedButton(
                                            selected = settings.themeMode == mode,
                                            onClick = { onThemeMode(mode) },
                                            shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                                        ) { Text(label, maxLines = 1, softWrap = false) }
                                    }
                                }
                            } else {
                                // Wąsko / duża czcionka: wiersze wyboru zamiast łamania „Systemowy”.
                                Column(Modifier.selectableGroup()) {
                                    modes.forEach { (mode, label) ->
                                        androidx.compose.foundation.layout.Row(
                                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .selectable(selected = settings.themeMode == mode, role = androidx.compose.ui.semantics.Role.RadioButton) { onThemeMode(mode) }
                                                .padding(vertical = Spacing.xs),
                                        ) {
                                            androidx.compose.material3.RadioButton(selected = settings.themeMode == mode, onClick = null)
                                            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = Spacing.s))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (settings.themeMode != ThemeMode.LIGHT) {
                        Divider()
                        ListRow(
                            title = stringResource(R.string.set_amoled),
                            subtitle = stringResource(R.string.set_amoled_text),
                            leading = { IconBubble(Icons.Rounded.DarkMode, size = 40) },
                            trailing = { Switch(settings.amoledBlack, onCheckedChange = onAmoledBlack) },
                            modifier = Modifier.clickable { onAmoledBlack(!settings.amoledBlack) },
                        )
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Divider()
                        ListRow(
                            title = stringResource(R.string.set_dynamic),
                            subtitle = stringResource(R.string.set_dynamic_text),
                            leading = { IconBubble(Icons.Rounded.Palette, size = 40) },
                            trailing = { Switch(settings.dynamicColor, onCheckedChange = onDynamicColor) },
                            modifier = Modifier.clickable { onDynamicColor(!settings.dynamicColor) },
                        )
                    }
                    Divider()
                    GroupItem(Modifier.padding(Spacing.l)) {
                        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                        Text(stringResource(R.string.set_palette), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.set_palette_text),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val tiles: List<@Composable (Modifier) -> Unit> = io.github.jack4b.shield.data.settings.ThemePalette.entries.map { pal ->
                            { m ->
                                val selected = settings.themePalette == pal && !settings.dynamicColor
                                val (c1, c2) = io.github.jack4b.shield.ui.theme.paletteSwatches(pal, settings.customAccentColor)
                                androidx.compose.material3.Surface(
                                    selected = selected,
                                    onClick = {
                                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                        if (settings.dynamicColor) onDynamicColor(false)
                                        onThemePalette(pal)
                                    },
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = androidx.compose.foundation.BorderStroke(
                                        if (selected) 1.5.dp else 1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    modifier = m,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                                        modifier = Modifier.padding(horizontal = Spacing.m, vertical = 10.dp),
                                    ) {
                                        androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
                                            drawCircle(color = c1)
                                            drawArc(
                                                color = c2,
                                                startAngle = -45f,
                                                sweepAngle = 180f,
                                                useCenter = true,
                                            )
                                        }
                                        Text(
                                            stringResource(paletteLabelRes(pal)),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                        TileGrid(tiles, columns = 2)
                    }
                    if (settings.themePalette == io.github.jack4b.shield.data.settings.ThemePalette.CUSTOM && !settings.dynamicColor) {
                        Divider()
                        CustomAccentPicker(
                            argb = settings.customAccentColor,
                            onChange = onCustomAccent,
                        )
                    }
                    Divider()
                    val heroPreview = io.github.jack4b.shield.feature.home.resolveHeroColors(
                        heroTitleColor = settings.heroTitleColor,
                        heroBarColor = settings.heroBarColor,
                        heroRingColor = settings.heroRingColor,
                        heroAccentColor = settings.heroAccentColor,
                        heroTintTitle = settings.heroTintTitle,
                        scheme = MaterialTheme.colorScheme,
                    )
                    ListRow(
                        title = stringResource(R.string.hero_style_title),
                        subtitle = stringResource(R.string.hero_style_row_sub),
                        leading = { IconBubble(Icons.Rounded.Palette, size = 40) },
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                listOf(heroPreview.titleColor, heroPreview.barStart, heroPreview.ringStart).forEach { dot ->
                                    androidx.compose.foundation.layout.Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(androidx.compose.foundation.shape.CircleShape)
                                            .background(dot)
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, androidx.compose.foundation.shape.CircleShape),
                                    )
                                }
                                Icon(
                                    androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                        modifier = Modifier.clickable { heroSheetOpen = true },
                    )
                }
            }
            item { SectionHeader(stringResource(R.string.set_app_privacy_sec)) }
            item {
                val context = androidx.compose.ui.platform.LocalContext.current
                SettingsCard {
                    ListRow(
                        title = stringResource(R.string.set_hide_recents),
                        subtitle = stringResource(R.string.set_hide_recents_text),
                        leading = { IconBubble(Icons.Rounded.Lock, size = 40) },
                        trailing = { Switch(settings.hideRecents, onCheckedChange = onHideRecents) },
                        modifier = Modifier.clickable { onHideRecents(!settings.hideRecents) },
                    )
                    Divider()
                    val toggleLock: (Boolean) -> Unit = { want ->
                        if (want) {
                            val km = context.getSystemService(android.app.KeyguardManager::class.java)
                            if (km?.isDeviceSecure == true) {
                                onAppLock(true)
                            } else {
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.set_app_lock_no_cred),
                                    android.widget.Toast.LENGTH_LONG,
                                ).show()
                            }
                        } else {
                            onAppLock(false)
                        }
                    }
                    ListRow(
                        title = stringResource(R.string.set_app_lock),
                        subtitle = stringResource(R.string.set_app_lock_text),
                        leading = { IconBubble(Icons.Rounded.Shield, size = 40) },
                        trailing = { Switch(settings.appLockEnabled, onCheckedChange = toggleLock) },
                        modifier = Modifier.clickable { toggleLock(!settings.appLockEnabled) },
                    )
                }
            }

          }
          if (section == SettingsSection.BACKUP) {
            backup?.let { slot -> item { slot() } }
          }
          if (section == SettingsSection.UPDATES) {
            item { UpdateSection() }
          }
          if (section == SettingsSection.ABOUT) {
            item { SectionHeader(stringResource(R.string.set_privacy)) }
            item {
                SettingsCard {
                    ListRow(
                        title = stringResource(R.string.set_no_telemetry),
                        subtitle = stringResource(R.string.set_no_telemetry_text),
                        leading = { IconBubble(Icons.Rounded.CloudOff, size = 40) },
                        trailing = null,
                    )
                    Divider()
                    ListRow(
                        title = stringResource(R.string.set_no_cloud),
                        subtitle = stringResource(R.string.set_no_cloud_text),
                        leading = { IconBubble(Icons.Rounded.Lock, size = 40) },
                        trailing = null,
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.set_about)) }
            item {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                SettingsCard {
                    ListRow(
                        title = stringResource(R.string.set_version, BuildConfig.VERSION_NAME),
                        subtitle = stringResource(R.string.set_license),
                        leading = { IconBubble(Icons.Rounded.Shield, size = 40) },
                        trailing = null,
                    )
                    Divider()
                    ListRow(
                        title = stringResource(R.string.set_updates),
                        subtitle = stringResource(R.string.upd_check_sub),
                        leading = { IconBubble(Icons.Rounded.Cloud, size = 40) },
                        modifier = Modifier.clickable { onOpenSection(SettingsSection.UPDATES) },
                    )
                    Divider()
                    ListRow(
                        title = stringResource(R.string.set_source),
                        subtitle = "github.com/Jack4B/twierdza_telefon",
                        leading = { IconBubble(Icons.Rounded.Code, size = 40) },
                        modifier = Modifier.clickable { io.github.jack4b.shield.feature.links.UrlOpener.open(ctx, io.github.jack4b.shield.data.update.AppUpdater.REPO_URL) },
                    )
                }
            }
          }
        }
    }
}

/** Podstrony Ochrony (lista ustawień). Powiadomienia mają własny ekran. */
enum class SettingsSection(@androidx.annotation.StringRes val title: Int) {
    SERVICES(R.string.set_services),
    APPEARANCE(R.string.set_appearance),
    BACKUP(R.string.set_backup),
    UPDATES(R.string.set_updates),
    ABOUT(R.string.set_about),
}

/** Przełącznik poziomu zaawansowania: Łatwy / Ekspert (z natychmiastową zmianą UI). */
@Composable
private fun ExperienceModeCard(
    mode: io.github.jack4b.shield.data.settings.UiExperienceMode,
    onSelect: (io.github.jack4b.shield.data.settings.UiExperienceMode) -> Unit,
) {
    val options = listOf(
        io.github.jack4b.shield.data.settings.UiExperienceMode.EASY to stringResource(R.string.mode_easy_short),
        io.github.jack4b.shield.data.settings.UiExperienceMode.EXPERT to stringResource(R.string.mode_expert_short),
    )
    SettingsCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            Text(stringResource(R.string.mode_card_title), style = MaterialTheme.typography.titleMedium)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (fits(maxWidth, 260.dp)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        options.forEachIndexed { i, (m, label) ->
                            SegmentedButton(
                                selected = mode == m,
                                onClick = { onSelect(m) },
                                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                            ) { Text(label, maxLines = 1, softWrap = false) }
                        }
                    }
                } else {
                    Column(Modifier.selectableGroup()) {
                        options.forEach { (m, label) ->
                            androidx.compose.foundation.layout.Row(
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(selected = mode == m, role = androidx.compose.ui.semantics.Role.RadioButton) { onSelect(m) }
                                    .padding(vertical = Spacing.xs),
                            ) {
                                androidx.compose.material3.RadioButton(selected = mode == m, onClick = null)
                                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = Spacing.s))
                            }
                        }
                    }
                }
            }
            Text(
                stringResource(if (mode == io.github.jack4b.shield.data.settings.UiExperienceMode.EASY) R.string.mode_easy_desc else R.string.mode_expert_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Kafelki modułów (0.35): ikona, stan (● wł. / ▲ uwaga / ○ wył.) i jedna linia danych. „Uwaga” = moduł włączony,
 * ale bez uprawnienia albo bazy — tapnięcie prowadzi do ekranu modułu, który prowadzi przez konfigurację.
 */
@Composable
private fun ModuleGrid(
    m: io.github.jack4b.shield.feature.home.HomeUiState,
    linksOn: Boolean,
    easy: Boolean,
    onLinks: () -> Unit,
    onCalls: () -> Unit,
    onMessages: () -> Unit,
    onAdblock: () -> Unit,
    onScanner: () -> Unit,
    onRules: () -> Unit,
) {
    fun state(st: io.github.jack4b.shield.feature.home.ModuleStatus) = when (st) {
        io.github.jack4b.shield.feature.home.ModuleStatus.ACTIVE -> ModuleState.ON
        io.github.jack4b.shield.feature.home.ModuleStatus.NEEDS_SETUP -> ModuleState.WARN
        else -> ModuleState.OFF
    }
    val compact: @Composable (Int) -> String = { n -> io.github.jack4b.shield.feature.home.compact(n) }
    val tiles: List<@Composable (Modifier) -> Unit> = buildList {
        add { mod ->
            ModuleTile(
                Icons.Rounded.Link, stringResource(R.string.module_links),
                if (m.feedEntries > 0) stringResource(R.string.mod_links_db, compact(m.feedEntries)) else stringResource(R.string.mod_links_heur),
                if (linksOn) ModuleState.ON else ModuleState.OFF, onLinks, mod,
            )
        }
        add { mod ->
            ModuleTile(
                Icons.Rounded.Call, stringResource(R.string.module_calls),
                if (m.callShield == io.github.jack4b.shield.feature.home.ModuleStatus.NEEDS_SETUP) stringResource(R.string.mod_calls_setup) else stringResource(R.string.mod_calls_today, m.blockedToday),
                state(m.callShield), onCalls, mod,
            )
        }
        add { mod ->
            ModuleTile(
                Icons.Rounded.Sms, stringResource(R.string.module_messages),
                if (m.messageShield == io.github.jack4b.shield.feature.home.ModuleStatus.NEEDS_SETUP) stringResource(R.string.mod_msgs_setup) else stringResource(R.string.mod_msgs_today, m.flaggedToday),
                state(m.messageShield), onMessages, mod,
            )
        }
        add { mod ->
            ModuleTile(
                Icons.Rounded.Block, stringResource(R.string.module_adblock),
                when {
                    m.adblockStandby -> stringResource(R.string.vpn_standby_short)
                    m.adblockOn && m.adblockPaused -> stringResource(R.string.mod_adblock_paused)
                    m.adblockOn -> stringResource(R.string.mod_adblock_on, compact(m.adblockBlockedToday))
                    else -> stringResource(R.string.prot_adblock_off)
                },
                when {
                    m.adblockStandby || (m.adblockOn && m.adblockPaused) -> ModuleState.WARN
                    m.adblockOn -> ModuleState.ON
                    else -> ModuleState.OFF
                },
                onAdblock, mod,
            )
        }
        add { mod ->
            ModuleTile(
                Icons.Rounded.BugReport, stringResource(R.string.module_scanner),
                if (m.signatures > 0) stringResource(R.string.mod_scanner_sigs, compact(m.signatures)) else stringResource(R.string.mod_scanner_setup),
                state(m.scanner), onScanner, mod,
            )
        }
        if (!easy) {
            add { mod -> ModuleTile(Icons.Rounded.FilterAlt, stringResource(R.string.nav_rules), stringResource(R.string.set_t_rules), ModuleState.NONE, onRules, mod) }
        }
    }
    TileGrid(tiles, columns = 2, wideColumns = 3, wideColumnsFrom = 600.dp)
}

private enum class ModuleState { ON, WARN, OFF, NONE }

@Composable
private fun ModuleTile(icon: ImageVector, title: String, detail: String, state: ModuleState, onClick: () -> Unit, modifier: Modifier) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val (accent, container, label) = when (state) {
        ModuleState.ON -> Triple(scheme.primary, scheme.primaryContainer, stringResource(R.string.prot_on))
        ModuleState.WARN -> Triple(s.suspicious.content, s.suspicious.container, stringResource(R.string.prot_warn))
        ModuleState.OFF -> Triple(ShieldTheme.muted, scheme.surfaceContainerHighest, stringResource(R.string.prot_off))
        ModuleState.NONE -> Triple(scheme.onSurfaceVariant, scheme.surfaceContainerHighest, null)
    }
    androidx.compose.material3.Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (state == ModuleState.WARN) s.suspicious.container else scheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                IconBubble(icon, container = container, content = accent, size = 34)
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                label?.let { io.github.jack4b.shield.ui.components.TechLabel(it, color = accent) }
            }
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = io.github.jack4b.shield.ui.theme.TechType.value, color = if (state == ModuleState.WARN) s.suspicious.content else scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) = GroupCard(content = content)

@Composable
private fun Divider() = Unit

fun ExternalService.icon(): ImageVector = when {
    area == ServiceArea.CALLS -> Icons.Rounded.Call
    area == ServiceArea.IP -> Icons.Rounded.Dns
    kind == ServiceKind.FEED -> Icons.Rounded.RssFeed
    else -> Icons.Rounded.Cloud
}

@Composable
private fun serviceSubtitle(service: ExternalService, feedEntries: Int?): String {
    val key = when (service.keyRequirement) {
        KeyRequirement.REQUIRED -> stringResource(R.string.key_required)
        KeyRequirement.OPTIONAL -> stringResource(R.string.key_optional)
        KeyRequirement.NONE -> stringResource(R.string.key_none)
    }
    val size = feedEntries?.let { stringResource(R.string.entries_count, "%,d".format(it).replace(',', ' ')) }.orEmpty()
    return "${stringResource(service.area.label)} · $key$size"
}

/** Status serwisu — wspólny dla listy i ekranu szczegółów. */
@Composable
fun serviceStatus(service: ExternalService, hasKey: Boolean, consent: Boolean, feedEntries: Int? = null): StatusVisual {
    val s = ShieldTheme.status
    return when {
        service.feed && !(service.keyRequirement == KeyRequirement.REQUIRED && !hasKey) && feedEntries == null ->
            StatusVisual(stringResource(R.string.svc_not_downloaded), Icons.Rounded.Download, s.unknown)
        service.keyRequirement == KeyRequirement.REQUIRED && !hasKey -> StatusVisual(stringResource(R.string.svc_no_key), Icons.Rounded.Key, s.unknown)
        consent -> StatusVisual(stringResource(R.string.status_active), Icons.Rounded.Cloud, s.safe)
        else -> StatusVisual(stringResource(R.string.status_off), Icons.Rounded.CloudOff, s.suspicious)
    }
}

@androidx.annotation.StringRes
private fun paletteLabelRes(palette: io.github.jack4b.shield.data.settings.ThemePalette): Int = when (palette) {
    io.github.jack4b.shield.data.settings.ThemePalette.SAPPHIRE -> R.string.pal_sapphire
    io.github.jack4b.shield.data.settings.ThemePalette.AMETHYST -> R.string.pal_amethyst
    io.github.jack4b.shield.data.settings.ThemePalette.EMBER -> R.string.pal_ember
    io.github.jack4b.shield.data.settings.ThemePalette.TEAL -> R.string.pal_teal
    io.github.jack4b.shield.data.settings.ThemePalette.CUSTOM -> R.string.pal_custom
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomAccentPicker(argb: Int, onChange: (Int) -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val (initialH, initialS, _) = remember(argb) { io.github.jack4b.shield.ui.theme.rgbToHsv(argb) }
    var hue by remember { mutableStateOf(initialH) }
    var sat by remember { mutableStateOf(initialS.coerceIn(0.35f, 1f)) }
    var hexInput by remember { mutableStateOf(io.github.jack4b.shield.ui.theme.formatHexColor(argb)) }
    var hexError by remember { mutableStateOf(false) }

    LaunchedEffect(argb) {
        val (h, s, _) = io.github.jack4b.shield.ui.theme.rgbToHsv(argb)
        hue = h
        sat = s.coerceIn(0.35f, 1f)
        hexInput = io.github.jack4b.shield.ui.theme.formatHexColor(argb)
        hexError = false
    }

    val scheme = MaterialTheme.colorScheme
    val hueSpectrum = remember {
        listOf(
            Color(0xFFFF3B30),
            Color(0xFFFFCC00),
            Color(0xFF34C759),
            Color(0xFF00C7BE),
            Color(0xFF007AFF),
            Color(0xFFAF52DE),
            Color(0xFFFF2D55),
            Color(0xFFFF3B30),
        )
    }

    GroupItem(Modifier.padding(Spacing.l)) {
        Text(stringResource(R.string.set_custom_color), style = MaterialTheme.typography.titleMedium)

        // 12 gotowych szybkich „kropel” kolorów
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxWidth(),
        ) {
            io.github.jack4b.shield.ui.theme.CUSTOM_ACCENT_PRESETS.forEach { preset ->
                val hex = io.github.jack4b.shield.ui.theme.formatHexColor(preset)
                val selected = (preset and 0x00FFFFFF) == (argb and 0x00FFFFFF)
                val cd = stringResource(R.string.set_custom_preset_cd, hex)
                val dotColor = Color(preset)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) scheme.onSurface else scheme.outlineVariant,
                            shape = CircleShape,
                        )
                        .semantics { contentDescription = cd }
                        .clickable {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onChange(preset)
                        },
                ) {
                    if (selected) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = if (dotColor.luminance() > 0.45f) Color(0xFF101318) else Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Suwak Barwa (Hue 0–360°) nad tęczowym paskiem
        val hueLabel = stringResource(R.string.set_custom_hue)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(hueLabel, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text("${hue.toInt()}°", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Brush.horizontalGradient(hueSpectrum)),
            )
            Slider(
                value = hue,
                onValueChange = { next ->
                    hue = next
                    onChange(io.github.jack4b.shield.ui.theme.hsvToArgb(next, sat, 0.96f))
                },
                valueRange = 0f..359f,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = hueLabel },
            )
        }

        // Suwak Nasycenie (Saturation 35–100%)
        val satLabel = stringResource(R.string.set_custom_sat)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(satLabel, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text("${(sat * 100f).toInt()}%", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.hsv(hue, 0.35f, 0.92f),
                                Color.hsv(hue, 1f, 0.96f),
                            ),
                        ),
                    ),
            )
            Slider(
                value = sat,
                onValueChange = { next ->
                    sat = next
                    onChange(io.github.jack4b.shield.ui.theme.hsvToArgb(hue, next, 0.96f))
                },
                valueRange = 0.35f..1f,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = satLabel },
            )
        }

        // Własny kod HEX (#RRGGBB)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = hexInput,
                onValueChange = { raw ->
                    val trimmed = raw.take(7)
                    hexInput = trimmed
                    val parsed = io.github.jack4b.shield.ui.theme.parseHexColor(trimmed)
                    hexError = parsed == null && trimmed.length >= 6
                    if (parsed != null) onChange(parsed)
                },
                singleLine = true,
                isError = hexError,
                label = { Text(stringResource(R.string.set_custom_hex_label)) },
                supportingText = if (hexError) ({ Text(stringResource(R.string.set_custom_hex_err)) }) else null,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = {
                    val parsed = io.github.jack4b.shield.ui.theme.parseHexColor(hexInput)
                    if (parsed != null) {
                        hexError = false
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        onChange(parsed)
                    } else {
                        hexError = true
                    }
                },
            ) {
                Text(stringResource(R.string.set_custom_hex_apply), maxLines = 1, softWrap = false)
            }
        }

        // Podgląd na żywo wybranego akcentu
        androidx.compose.material3.Surface(
            shape = MaterialTheme.shapes.medium,
            color = scheme.primaryContainer,
            border = androidx.compose.foundation.BorderStroke(1.dp, scheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s),
            ) {
                Box(
                    Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(scheme.primary),
                )
                Text(
                    stringResource(R.string.set_custom_preview),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    io.github.jack4b.shield.ui.theme.formatHexColor(argb),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
