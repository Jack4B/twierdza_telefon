package io.github.jack4b.shield.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.engine.input.QuickInput
import io.github.jack4b.shield.feature.calls.rememberCallShieldAccess
import io.github.jack4b.shield.feature.messages.rememberMessageAccess
import io.github.jack4b.shield.feature.wireguard.WireGuardControl
import io.github.jack4b.shield.ui.components.GlassCard
import io.github.jack4b.shield.ui.components.LocalBarSpace
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.components.glass
import io.github.jack4b.shield.ui.components.rememberClipboard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

@Composable
fun HomeScreen(
    onCheckLink: (String) -> Unit,
    onOpenCallShield: () -> Unit,
    onOpenMessageShield: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenService: (ExternalService) -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onOpenLinks: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenAdblock: () -> Unit = {},
    onScanQr: () -> Unit = {},
    onOpenRules: () -> Unit = {},
    onCheckNumber: (String) -> Unit = {},
    onCheckMessage: (String) -> Unit = {},
    onOpenCallManager: () -> Unit = {},
    onOpenNetwork: () -> Unit = {},
    onOpenTools: () -> Unit = {},
    onOpenTroubleshoot: () -> Unit = {},
    onOpenWireGuard: () -> Unit = {},
    onOpenPanic: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenTransfer: () -> Unit = {},
    onOpenLog: () -> Unit = {},
    onOpenGuard: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val statsVm: HomeStatsViewModel = viewModel(factory = HomeStatsViewModel.Factory)
    val stats by statsVm.stats.collectAsStateWithLifecycle()
    val liveBlocks = viewModel.live.collectAsStateWithLifecycle()
    val access = rememberCallShieldAccess(onRoleGranted = { viewModel.setCallShieldEnabled(true) })
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val undoLabel = stringResource(R.string.action_undo)
    val messageAccess = rememberMessageAccess()
    HomeContent(
        state = state.copy(callRoleHeld = access.roleHeld, messageAccessGranted = messageAccess.granted),
        onCheckLink = onCheckLink,
        onLinkShieldToggle = viewModel::setLinkShieldEnabled,
        onOpenHistory = onOpenHistory,
        onOpenService = onOpenService,
        onOpenScanner = onOpenScanner,
        onOpenLinks = onOpenLinks,
        onOpenCalls = onOpenCallShield,
        onOpenMessages = onOpenMessageShield,
        onOpenDiagnostics = onOpenDiagnostics,
        onOpenAdblock = onOpenAdblock,
        onQuickEnableAdblock = { runCatching { context.startActivity(io.github.jack4b.shield.feature.adblock.VpnResumeActivity.intent(context)) } },
        onScanQr = onScanQr,
        onOpenRules = onOpenRules,
        onPauseAdblock = viewModel::pauseAdblock,
        onResumeAdblock = viewModel::resumeAdblock,
        onBankingMode = {
            when {
                state.isBankingMode -> io.github.jack4b.shield.feature.adblock.ShieldVpnService.resumeBankingMode(context)
                state.adblockOn && !state.adblockLocked -> {
                    io.github.jack4b.shield.feature.adblock.ShieldVpnService.startBankingMode(context, 5)
                    android.widget.Toast.makeText(context, context.getString(R.string.bank_mode_started_toast), android.widget.Toast.LENGTH_SHORT).show()
                }
                else -> onOpenAdblock()
            }
        },
        onDisableLockdown = { viewModel.setLockdownMode(false) },
        onCheckNumber = onCheckNumber,
        onCheckMessage = onCheckMessage,
        onOpenCallManager = onOpenCallManager,
        onOpenNetwork = onOpenNetwork,
        onOpenTools = onOpenTools,
        onOpenTroubleshoot = onOpenTroubleshoot,
        onOpenWireGuard = onOpenWireGuard,
        onWireGuard = { on -> if (on) WireGuardControl.connect(context) else WireGuardControl.disconnect(context) },
        onConnectServer = { id -> WireGuardControl.connect(context, id) },
        onOpenPanic = onOpenPanic,
        onOpenHardening = onOpenHardening,
        onOpenHelp = onOpenHelp,
        onSelectProfile = { profile ->
            viewModel.selectProfile(profile)
            val label = context.getString(io.github.jack4b.shield.feature.adblock.ProfileTileService.profileLabelRes(profile))
            android.widget.Toast.makeText(context, context.getString(R.string.prof_applied, label), android.widget.Toast.LENGTH_SHORT).show()
        },
        onOpenLog = onOpenLog,
        onOpenGuard = onOpenGuard,
        onHideGuardTip = viewModel::hideGuardTip,
        onOpenTransfer = onOpenTransfer,
        onHideTransfer = { viewModel.hideTransfer() },
        stats = stats,
        live = { liveBlocks.value },
        snackbarHostState = snackbar,
        onUnblock = { number ->
            scope.launch {
                val result = viewModel.unblock(number)
                val r = snackbar.showSnackbar(context.getString(R.string.calm_unblocked, number), undoLabel, withDismissAction = true)
                if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) viewModel.undoUnblock(result)
            }
        },
        onNotScam = { sender ->
            scope.launch {
                val rule = viewModel.trustSender(sender)
                val r = snackbar.showSnackbar(context.getString(R.string.calm_trusted, sender), undoLabel, withDismissAction = true)
                if (r == androidx.compose.material3.SnackbarResult.ActionPerformed && rule != null) viewModel.undoTrust(rule)
            }
        },
    )
}

/** Start: „Żywa tarcza” ([CalmHero]), pasek na żywo, pole „Sprawdź”, „Wymaga uwagi”, skróty i 7 dni. */
@Composable
fun HomeContent(
    state: HomeUiState,
    onCheckLink: (String) -> Unit,
    onLinkShieldToggle: (Boolean) -> Unit,
    onOpenHistory: () -> Unit = {},
    onOpenService: (ExternalService) -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onOpenLinks: () -> Unit = {},
    onOpenCalls: () -> Unit = {},
    onOpenMessages: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenAdblock: () -> Unit = {},
    onQuickEnableAdblock: (() -> Unit)? = null,
    onScanQr: () -> Unit = {},
    onOpenRules: () -> Unit = {},
    onPauseAdblock: () -> Unit = {},
    onResumeAdblock: () -> Unit = {},
    onBankingMode: () -> Unit = {},
    onDisableLockdown: () -> Unit = {},
    onCheckNumber: (String) -> Unit = {},
    onCheckMessage: (String) -> Unit = {},
    onOpenCallManager: () -> Unit = {},
    onOpenNetwork: () -> Unit = {},
    onOpenTools: () -> Unit = {},
    onOpenTroubleshoot: () -> Unit = {},
    onOpenWireGuard: () -> Unit = {},
    onWireGuard: (Boolean) -> Unit = {},
    onConnectServer: (String) -> Unit = {},
    onOpenPanic: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onSelectProfile: (io.github.jack4b.shield.engine.backup.ProtectionProfile) -> Unit = {},
    onOpenLog: () -> Unit = {},
    onOpenGuard: () -> Unit = {},
    onHideGuardTip: () -> Unit = {},
    onOpenTransfer: () -> Unit = {},
    onHideTransfer: () -> Unit = {},
    stats: HomeStats = HomeStats(),
    live: () -> List<LiveBlock> = { emptyList() },
    animate: Boolean = true,
    onUnblock: (String) -> Unit = {},
    onNotScam: (String) -> Unit = {},
    snackbarHostState: androidx.compose.material3.SnackbarHostState = remember { androidx.compose.material3.SnackbarHostState() },
) {
    val easy = state.isEasy
    val scheme = MaterialTheme.colorScheme
    val heroColors = resolveHeroColors(
        heroTitleColor = state.heroTitleColor,
        heroBarColor = state.heroBarColor,
        heroRingColor = state.heroRingColor,
        heroAccentColor = state.heroAccentColor,
        heroTintTitle = state.heroTintTitle,
        scheme = scheme,
    )
    val paused = state.adblockOn && state.adblockPaused
    val blockerClick = when {
        paused -> onResumeAdblock
        state.adblockOn && !state.adblockLocked -> onPauseAdblock
        !state.adblockOn && !state.adblockStandby && onQuickEnableAdblock != null -> onQuickEnableAdblock
        else -> onOpenAdblock
    }
    val check: (String) -> Unit = { text ->
        when (QuickInput.classify(text)) {
            QuickInput.Kind.NUMBER -> onCheckNumber(text.trim())
            QuickInput.Kind.LINK -> onCheckLink(text.trim())
            QuickInput.Kind.TEXT -> onCheckMessage(text.trim())
            null -> Unit
        }
    }
    var editProfiles by remember { mutableStateOf(false) }
    val attention = remember(state.recent) {
        val since = System.currentTimeMillis() - 24L * 3600 * 1000
        state.recent.filter { it.timestamp >= since }
    }
    val motion = rememberMotionAllowed(animate)
    val clock = rememberLiveClock(motion)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val barSpace = LocalBarSpace.current
    val (auroraA, auroraB) = liveColors(state, heroColors)
    val hasLive by remember { derivedStateOf { live().isNotEmpty() } }
    Surface(color = scheme.surface, contentColor = scheme.onSurface, modifier = Modifier.fillMaxSize()) { Box {
        LiveAurora(
            a = auroraA,
            b = auroraB,
            clock = clock,
            scroll = {
                // Poświata odjeżdża wolniej niż treść; gdy góra zniknie z ekranu, nie ma już czego rysować.
                if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 4_000f
            },
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.xl + barSpace),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                StartHeader(
                    subtitle = if (easy) stringResource(R.string.mode_easy_badge) else null,
                    easy = easy,
                    onSelfTest = onOpenDiagnostics,
                    onOpenHelp = onOpenHelp,
                    onSos = if (easy) null else onOpenPanic,
                )
                CalmHero(
                    state = state,
                    stats = stats,
                    heroColors = heroColors,
                    clock = clock,
                    moving = motion,
                    live = live,
                    onPrimary = { p ->
                        when (p) {
                            CalmPrimary.ENABLE -> onLinkShieldToggle(true)
                            CalmPrimary.FIX -> when {
                                !state.linkShieldEnabled -> onLinkShieldToggle(true)
                                state.callShield != ModuleStatus.ACTIVE -> onOpenCalls()
                                state.messageShield != ModuleStatus.ACTIVE -> onOpenMessages()
                                state.scanner != ModuleStatus.ACTIVE -> onOpenScanner()
                                else -> onOpenDiagnostics()
                            }
                            CalmPrimary.SERVER -> onOpenWireGuard()
                            else -> blockerClick()
                        }
                    },
                    onOpenLinks = onOpenLinks,
                    onOpenCalls = onOpenCalls,
                    onOpenMessages = onOpenMessages,
                    onOpenScanner = onOpenScanner,
                    onOpenAdblock = onOpenAdblock,
                    onSelectProfile = onSelectProfile,
                    onEditProfiles = { editProfiles = true },
                )
            }
            state.transfer?.let { t ->
                item { TransferTip(t, onOpen = onOpenTransfer, onHide = onHideTransfer) }
            }
            state.wireGuard?.let { wg ->
                item { WireGuardRow(wg, onToggle = onWireGuard, onConnect = onConnectServer, onOpen = onOpenWireGuard) }
            }
            if (state.lockdownMode) {
                item {
                    val s = ShieldTheme.status
                    io.github.jack4b.shield.ui.components.StatusCard(
                        icon = androidx.compose.material.icons.Icons.Rounded.Lock,
                        color = s.danger,
                        title = stringResource(R.string.vpn_title_lockdown),
                        subtitle = stringResource(R.string.vpn_text_lockdown),
                    ) {
                        androidx.compose.material3.FilledTonalButton(onClick = onDisableLockdown) {
                            Text(stringResource(R.string.panic_lockdown_off_btn))
                        }
                    }
                }
            } else if (state.isBankingMode) {
                item {
                    val s = ShieldTheme.status
                    val untilStr = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(state.bankingModeUntil))
                    io.github.jack4b.shield.ui.components.StatusCard(
                        icon = androidx.compose.material.icons.Icons.Rounded.AccountBalance,
                        color = s.suspicious,
                        title = stringResource(R.string.vpn_title_banking, untilStr),
                        subtitle = stringResource(R.string.vpn_text_banking),
                    ) {
                        androidx.compose.material3.FilledTonalButton(onClick = onBankingMode) {
                            Text(stringResource(R.string.vpn_resume_now))
                        }
                    }
                }
            }
            if (!easy && state.adblockOn && !paused && hasLive) {
                item { LiveTicker(live = live, moving = motion, clock = clock, onOpen = onOpenLog) }
            }
            item { UniversalCheck(onCheck = check, onScanQr = onScanQr) }
            if (state.feedEntries == 0 && !easy && state.transfer == null) {
                item { BoostTip(onClick = { onOpenService(ExternalService.CERT_POLSKA) }) }
            }
            if (state.showGuardTip) {
                item { GuardTip(onOpen = onOpenGuard, onHide = onHideGuardTip) }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    AttentionSection(
                        items = attention,
                        onOpenHistory = onOpenHistory,
                        onUnblock = onUnblock,
                        onNotScam = onNotScam,
                        onCheckLink = onCheckLink,
                    )
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    CalmQuickRow(
                        state = state,
                        onBankingMode = onBankingMode,
                        onBlockNumber = onOpenCallManager,
                        onScanApps = onOpenScanner,
                        onTroubleshoot = onOpenTroubleshoot,
                    )
                }
            }
            if (stats.days.sum() > 0) {
                item {
                    val savedBytes = if (state.savedBytesToday > 0L) {
                        state.savedBytesToday
                    } else {
                        io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForCount(stats.today.ads.toLong())
                    }
                    WeekCard(stats = stats, savedBytes = savedBytes, heroColors = heroColors, onOpen = onOpenNetwork)
                }
            }
            if (state.recent.isEmpty()) {
                item { HowToTip() }
            }
        }
        // Treść przewija się pod paskiem stanu — przyciemnienie zostawia zegar i ikony czytelne.
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(Brush.verticalGradient(listOf(scheme.surface.copy(alpha = 0.85f), scheme.surface.copy(alpha = 0.35f)))),
        )
        androidx.compose.material3.SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = barSpace))
    } }
    if (editProfiles) {
        ProfileEditorSheet(initialProfile = state.activeProfile, onDismiss = { editProfiles = false })
    }
}

/** Nagłówek (przewija się z treścią): nazwa, podpis trybu Łatwego, Test działania albo Pomoc i SOS — szklane przyciski. */
@Composable
private fun StartHeader(
    subtitle: String?,
    easy: Boolean,
    onSelfTest: () -> Unit,
    onOpenHelp: () -> Unit,
    onSos: (() -> Unit)? = null,
) {
    val round = androidx.compose.foundation.shape.CircleShape
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = 14.dp, start = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
            )
            subtitle?.let { TechLabel(it) }
        }
        Surface(
            onClick = if (easy) onOpenHelp else onSelfTest,
            shape = round,
            color = Color.Transparent,
            modifier = Modifier.size(44.dp).glass(round),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (easy) {
                    Icon(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.help_title), Modifier.size(21.dp))
                } else {
                    Icon(Icons.Rounded.MonitorHeart, stringResource(R.string.home_selftest), Modifier.size(21.dp))
                }
            }
        }
        if (onSos != null) {
            val sosDesc = stringResource(R.string.calm_sos_desc)
            val pill = RoundedCornerShape(22.dp)
            Surface(
                onClick = onSos,
                shape = pill,
                color = Color.Transparent,
                contentColor = ShieldTheme.status.danger.content,
                modifier = Modifier.height(44.dp).glass(pill).semantics { contentDescription = sosDesc },
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.calm_sos), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp))
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ProfileEditorSheet(
    initialProfile: io.github.jack4b.shield.engine.backup.ProtectionProfile,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val mgr = remember(context) {
        (context.applicationContext as? io.github.jack4b.shield.ShieldApp)?.container?.profileManager
    } ?: run { onDismiss(); return }
    val scope = rememberCoroutineScope()
    var selected by remember(initialProfile) { mutableStateOf(initialProfile) }
    var preset by remember(selected) { mutableStateOf(mgr.presetFor(selected)) }
    val profileTitle = stringResource(
        when (selected) {
            io.github.jack4b.shield.engine.backup.ProtectionProfile.DAILY -> R.string.prof_daily
            io.github.jack4b.shield.engine.backup.ProtectionProfile.MAX_PRIVACY -> R.string.prof_max_privacy_short
            io.github.jack4b.shield.engine.backup.ProtectionProfile.TRAVEL -> R.string.prof_travel
        },
    )

    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen, vertical = Spacing.s)
                .padding(bottom = Spacing.xl),
        ) {
            Text(stringResource(R.string.prof_edit_title), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.fillMaxWidth()) {
                io.github.jack4b.shield.engine.backup.ProtectionProfile.entries.forEach { p ->
                    val label = stringResource(
                        when (p) {
                            io.github.jack4b.shield.engine.backup.ProtectionProfile.DAILY -> R.string.prof_daily
                            io.github.jack4b.shield.engine.backup.ProtectionProfile.MAX_PRIVACY -> R.string.prof_max_privacy_short
                            io.github.jack4b.shield.engine.backup.ProtectionProfile.TRAVEL -> R.string.prof_travel
                        },
                    )
                    androidx.compose.material3.FilterChip(
                        selected = selected == p,
                        onClick = { selected = p },
                        label = { Text(label) },
                    )
                }
            }

            io.github.jack4b.shield.ui.components.GroupCard {
                io.github.jack4b.shield.ui.components.SwitchRow(
                    title = stringResource(R.string.prof_opt_full_fw),
                    checked = preset.fullFirewall,
                    onCheckedChange = { preset = preset.copy(fullFirewall = it, httpsFiltering = if (!it) false else preset.httpsFiltering) },
                )
                io.github.jack4b.shield.ui.components.SwitchRow(
                    title = stringResource(R.string.prof_opt_https),
                    checked = preset.httpsFiltering,
                    onCheckedChange = { preset = preset.copy(httpsFiltering = it, fullFirewall = if (it) true else preset.fullFirewall) },
                )
                io.github.jack4b.shield.ui.components.SwitchRow(
                    title = stringResource(R.string.prof_opt_block_new),
                    checked = preset.blockNewApps,
                    onCheckedChange = { preset = preset.copy(blockNewApps = it) },
                )
                io.github.jack4b.shield.ui.components.SwitchRow(
                    title = stringResource(R.string.prof_opt_no_js),
                    checked = preset.cleanViewNoJs,
                    onCheckedChange = { preset = preset.copy(cleanViewNoJs = it) },
                )
                io.github.jack4b.shield.ui.components.SwitchRow(
                    title = stringResource(R.string.prof_opt_foreign),
                    checked = preset.silenceForeignCalls,
                    onCheckedChange = { preset = preset.copy(silenceForeignCalls = it) },
                )
                io.github.jack4b.shield.ui.components.SwitchRow(
                    title = stringResource(R.string.prof_opt_privacy_lists),
                    checked = preset.strongPrivacyLists,
                    onCheckedChange = { preset = preset.copy(strongPrivacyLists = it) },
                )
                io.github.jack4b.shield.ui.components.SwitchRow(
                    title = stringResource(R.string.prof_opt_nrd),
                    checked = preset.nrdPhishingList,
                    onCheckedChange = { preset = preset.copy(nrdPhishingList = it) },
                )
            }

            Text(stringResource(R.string.prof_opt_dns), style = MaterialTheme.typography.titleSmall)
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                listOf(
                    io.github.jack4b.shield.data.adblock.DnsUpstream.QUAD9,
                    io.github.jack4b.shield.data.adblock.DnsUpstream.CLOUDFLARE,
                    io.github.jack4b.shield.data.adblock.DnsUpstream.ADGUARD,
                    io.github.jack4b.shield.data.adblock.DnsUpstream.SYSTEM,
                ).forEach { up ->
                    androidx.compose.material3.FilterChip(
                        selected = preset.dnsUpstream == up.name,
                        onClick = { preset = preset.copy(dnsUpstream = up.name) },
                        label = { Text(stringResource(up.label)) },
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
            ) {
                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        scope.launch { preset = mgr.resetPreset(selected, applyNow = false) }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.prof_edit_reset))
                }
                androidx.compose.material3.Button(
                    onClick = {
                        scope.launch {
                            mgr.savePreset(selected, preset, applyNow = true)
                            android.widget.Toast.makeText(
                                context,
                                context.getString(R.string.prof_edit_saved_toast, profileTitle),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1.4f),
                ) {
                    Text(stringResource(R.string.prof_edit_save))
                }
            }
        }
    }
}

/**
 * Jedno pole do wszystkiego: numer → Połączenia (ocena numeru), link → Link Shield, tekst → tester wiadomości.
 * Ikony: schowek (gdy coś w nim jest) i kod QR; po wpisaniu — strzałka „Sprawdź”.
 */
@Composable
private fun UniversalCheck(onCheck: (String) -> Unit, onScanQr: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val clipboard = rememberClipboard()
    val submit = { if (text.isNotBlank()) onCheck(text).also { text = "" } }
    val scheme = MaterialTheme.colorScheme
    BasicTextField(
        value = text,
        onValueChange = { text = it },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { field ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .glass(RoundedCornerShape(28.dp))
                    .padding(start = 16.dp, end = 6.dp),
            ) {
                Icon(Icons.Rounded.Search, null, tint = ShieldTheme.muted, modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f).padding(vertical = Spacing.s)) {
                    if (text.isEmpty()) {
                        Text(
                            stringResource(R.string.home_link_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    field()
                }
                if (text.isNotEmpty()) {
                    FieldButton(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.action_check), accent = true, onClick = submit)
                } else {
                    if (clipboard.hasText) {
                        FieldButton(Icons.Rounded.ContentPaste, stringResource(R.string.home_check_clipboard), accent = true) {
                            clipboard.read()?.let(onCheck)
                        }
                    }
                    FieldButton(Icons.Rounded.QrCodeScanner, stringResource(R.string.qa_qr), accent = false, onClick = onScanQr)
                }
            }
        },
    )
}

@Composable
private fun FieldButton(icon: ImageVector, description: String, accent: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.CircleShape,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f),
        contentColor = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, description, Modifier.size(20.dp)) }
    }
}

/** Płynna krzywa Béziera z pionowym gradientem i poświatą końcowego punktu (7 dni). */
@Composable
internal fun Sparkline(values: List<Int>, primary: Color, tertiary: Color, modifier: Modifier) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val description = stringResource(R.string.start_spark_desc, values.joinToString(", "))
    Canvas(modifier.semantics { contentDescription = description }) {
        val stroke = 2.4.dp.toPx()
        // Delikatna linia bazowa
        drawLine(
            track.copy(alpha = 0.55f),
            Offset(0f, size.height - stroke),
            Offset(size.width, size.height - stroke),
            1.dp.toPx(),
        )
        if (values.size < 2) return@Canvas
        val max = values.max().coerceAtLeast(1)
        val pad = stroke * 2.5f
        val step = (size.width - pad * 2) / (values.size - 1)
        val usable = size.height - pad * 2
        val points = values.mapIndexed { i, v ->
            Offset(pad + i * step, pad + usable * (1f - v / max.toFloat()))
        }
        val line = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 0 until points.lastIndex) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val cx = (p0.x + p1.x) / 2f
                cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
            }
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(points.last().x, size.height)
            lineTo(points.first().x, size.height)
            close()
        }
        drawPath(
            fill,
            Brush.verticalGradient(
                0f to primary.copy(alpha = 0.28f),
                0.8f to tertiary.copy(alpha = 0.06f),
                1f to Color.Transparent,
            ),
        )
        drawPath(
            line,
            Brush.horizontalGradient(listOf(primary, tertiary)),
            style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val end = points.last()
        drawCircle(tertiary.copy(alpha = 0.25f), radius = stroke * 3.4f, center = end)
        drawCircle(tertiary, radius = stroke * 1.5f, center = end)
    }
}

/** Kopia wczytana, ale telefon nie jest jeszcze gotowy: postęp pobierania i droga do brakujących zgód. */
@Composable
private fun TransferTip(progress: io.github.jack4b.shield.data.refresh.DownloadProgress, onOpen: () -> Unit, onHide: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    GlassCard(RoundedCornerShape(24.dp), onClick = onOpen) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Icon(Icons.Rounded.Download, null, tint = scheme.primary, modifier = Modifier.size(24.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.mv_tip_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (progress.running) stringResource(R.string.dl_running, progress.done, progress.total) else stringResource(R.string.mv_tip_text),
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                    )
                }
            }
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = onHide) { Text(stringResource(R.string.mv_tip_hide), color = scheme.onSurfaceVariant) }
                TextButton(onClick = onOpen) { Text(stringResource(R.string.mv_tip_open)) }
            }
        }
    }
}

/** Zachęta do włączenia strażnika rozmowy; „Nie teraz” chowa ją na zawsze (ustawienie zostaje w Ochronie). */
@Composable
private fun GuardTip(onOpen: () -> Unit, onHide: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    GlassCard(RoundedCornerShape(24.dp), onClick = onOpen) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Icon(Icons.Rounded.PhoneInTalk, null, tint = scheme.primary, modifier = Modifier.size(24.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.cg_tip_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.cg_tip_text), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = onHide) { Text(stringResource(R.string.cg_tip_later), color = scheme.onSurfaceVariant) }
                TextButton(onClick = onOpen) { Text(stringResource(R.string.cg_tip_on)) }
            }
        }
    }
}

/** Zachęta do pobrania polskiej listy ostrzeżeń — największy zysk ochrony jednym dotknięciem. */
@Composable
private fun BoostTip(onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = accent.primaryContainer,
        contentColor = accent.onPrimaryContainer,
        border = BorderStroke(1.dp, accent.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Download, null, Modifier.size(24.dp), tint = accent.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.home_boost_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.home_boost_text), style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
    }
}

@Composable
private fun HowToTip() {
    GlassCard(RoundedCornerShape(24.dp)) {
        Row(Modifier.padding(Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Icon(Icons.Rounded.TipsAndUpdates, null, tint = MaterialTheme.colorScheme.tertiary)
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(stringResource(R.string.home_howto_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.home_howto_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun fmt(n: Int) = "%,d".format(n).replace(',', ' ')
