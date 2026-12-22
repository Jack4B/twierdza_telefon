package io.github.jack4b.shield.feature.home

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.engine.input.QuickInput
import io.github.jack4b.shield.feature.calls.rememberCallShieldAccess
import io.github.jack4b.shield.feature.messages.rememberMessageAccess
import io.github.jack4b.shield.ui.components.CounterTile
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.components.TileGrid
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.components.rememberClipboard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.TechType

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
    onOpenPanic: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val statsVm: HomeStatsViewModel = viewModel(factory = HomeStatsViewModel.Factory)
    val stats by statsVm.stats.collectAsStateWithLifecycle()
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
        onOpenPanic = onOpenPanic,
        onOpenHardening = onOpenHardening,
        onOpenHelp = onOpenHelp,
        onSelectProfile = { profile ->
            viewModel.selectProfile(profile)
            val label = context.getString(io.github.jack4b.shield.feature.adblock.ProfileTileService.profileLabelRes(profile))
            android.widget.Toast.makeText(context, context.getString(R.string.prof_applied, label), android.widget.Toast.LENGTH_SHORT).show()
        },
        stats = stats,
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

/**
 * Start (3.6.2): zwięzły, nowoczesny i informacyjny kokpit ochrony (Taste Design) —
 * karta Hero „Pełna ochrona 4/4” z subtelną animacją impulsu sonarowego i orbitującego punktu,
 * smukłymi paskami modułów oraz żywą telemetrią VPN (kolory elementów konfigurowane w Ochrona → Wygląd).
 */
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
    onOpenPanic: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onSelectProfile: (io.github.jack4b.shield.engine.backup.ProtectionProfile) -> Unit = {},
    stats: HomeStats = HomeStats(),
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
    val (statusLine, statusColor) = calmStatusLine(state)
    val attention = remember(state.recent) {
        val since = System.currentTimeMillis() - 24L * 3600 * 1000
        state.recent.filter { it.timestamp >= since }
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbarHostState) },
        topBar = {
            StartHeader(
                subtitle = if (easy) stringResource(R.string.mode_easy_badge) else statusLine,
                subtitleColor = if (easy) null else statusColor,
                easy = easy,
                heroAccent = heroColors.primary,
                onSelfTest = onOpenDiagnostics,
                onOpenHelp = onOpenHelp,
                onSos = if (easy) null else onOpenPanic,
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.xs, bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.tileGap),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                CalmStatusCard(
                    state = state,
                    heroColors = heroColors,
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
                            else -> blockerClick()
                        }
                    },
                    onOpenDetails = if (easy) onOpenHelp else onOpenDiagnostics,
                    onSelectProfile = onSelectProfile,
                    onEditProfiles = { editProfiles = true },
                )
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
            item { UniversalCheck(onCheck = check, onScanQr = onScanQr) }
            if (state.feedEntries == 0 && !easy) {
                item { BoostTip(onClick = { onOpenService(ExternalService.CERT_POLSKA) }) }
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
                val savedBytes = if (state.savedBytesToday > 0L) {
                    state.savedBytesToday
                } else {
                    io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForCount(stats.today.ads.toLong())
                }
                TodayCard(
                    stats = stats,
                    savedBytes = savedBytes,
                    heroColors = heroColors,
                    onOpen = onOpenHistory,
                    onOpenCalls = onOpenCallManager,
                    onOpenHistory = onOpenHistory,
                    onOpenNetwork = onOpenNetwork,
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    CalmQuickRow(
                        state = state,
                        onBankingMode = onBankingMode,
                        onBlockNumber = onOpenCallManager,
                        onScanApps = onOpenScanner,
                        onOpenTools = onOpenTools,
                        onTroubleshoot = onOpenTroubleshoot,
                    )
                }
            }
            if (state.recent.isEmpty()) {
                item { HowToTip() }
            }
        }
    }
    if (editProfiles) {
        ProfileEditorSheet(initialProfile = state.activeProfile, onDismiss = { editProfiles = false })
    }
}

/** Nagłówek: znak Tarczy z akcentem Hero, nazwa, podpis oraz skrót do Pomocy (Łatwy) lub Testu działania (Ekspert). */
@Composable
private fun StartHeader(
    subtitle: String,
    easy: Boolean,
    heroAccent: Color,
    onSelfTest: () -> Unit,
    onOpenHelp: () -> Unit,
    subtitleColor: Color? = null,
    onSos: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surface)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = Spacing.screen, end = Spacing.m, top = 14.dp, bottom = Spacing.s),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = heroAccent.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, heroAccent.copy(alpha = 0.38f)),
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.VerifiedUser, null, tint = heroAccent, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
            )
            if (subtitleColor != null) TechLabel(subtitle, color = subtitleColor) else TechLabel(subtitle)
        }
        Surface(
            onClick = if (easy) onOpenHelp else onSelfTest,
            shape = RoundedCornerShape(14.dp),
            color = scheme.surfaceContainer,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.size(44.dp),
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
            val danger = ShieldTheme.status.danger.content
            val sosDesc = stringResource(R.string.calm_sos_desc)
            Surface(
                onClick = onSos,
                shape = RoundedCornerShape(14.dp),
                color = scheme.surfaceContainer,
                contentColor = danger,
                border = BorderStroke(1.dp, danger.copy(alpha = 0.5f)),
                modifier = Modifier.height(44.dp).semantics { contentDescription = sosDesc },
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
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
 * 76 dp nowoczesny pierścień tarczy z subtelnym pulsem sonarowym i wolno orbitującym punktem świetlnym.
 * Przy `animate = false` (zrzuty ekranu) utrzymuje stabilny, ostry kadr z punktem na godz. 12.
 */
@Composable
internal fun LivePulseRing(
    active: Int,
    total: Int,
    accent: Color,
    secondaryAccent: Color,
    animate: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val track = scheme.surfaceContainerHighest
    val muted = ShieldTheme.muted
    val progress = if (total > 0) (active.toFloat() / total).coerceIn(0f, 1f) else 0f

    val sonar: Float
    val orbitDeg: Float
    val glowAlpha: Float
    if (animate) {
        val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "heroRing")
        val s by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = 2_600,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
                repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
            ),
            label = "ringSonar",
        )
        val o by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = 4_800,
                    easing = androidx.compose.animation.core.LinearEasing,
                ),
                repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
            ),
            label = "ringOrbit",
        )
        val g by transition.animateFloat(
            initialValue = 0.14f,
            targetValue = 0.28f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = 2_400,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "ringGlow",
        )
        sonar = s
        orbitDeg = o
        glowAlpha = g
    } else {
        sonar = -1f
        orbitDeg = 0f
        glowAlpha = 0.20f
    }

    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(76.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val half = size.minDimension / 2f
            val stroke = 5.5.dp.toPx()
            val ringInset = 8.dp.toPx()
            val ringRadius = half - ringInset
            val arcSize = androidx.compose.ui.geometry.Size(ringRadius * 2f, ringRadius * 2f)
            val topLeft = Offset(center.x - ringRadius, center.y - ringRadius)

            if (active > 0) {
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to accent.copy(alpha = glowAlpha),
                        0.68f to secondaryAccent.copy(alpha = glowAlpha * 0.35f),
                        1f to Color.Transparent,
                        center = center,
                        radius = half,
                    ),
                    radius = half,
                    center = center,
                )
            }

            // Rozchodząca się delikatna fala sonarowa poza pierścieniem
            if (active == total && total > 0) {
                if (sonar >= 0f) {
                    val waveR = ringRadius + stroke * 0.4f + sonar * (half - ringRadius - stroke * 0.4f)
                    drawCircle(
                        color = accent.copy(alpha = (1f - sonar) * 0.36f),
                        radius = waveR,
                        center = center,
                        style = Stroke(width = 1.4.dp.toPx()),
                    )
                } else {
                    drawCircle(
                        color = accent.copy(alpha = 0.16f),
                        radius = half - 1.8.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }

            // Tor tła pierścienia
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )

            // Świecący łuk aktywnej ochrony
            if (progress > 0f) {
                val sweep = 360f * progress
                drawArc(
                    color = accent.copy(alpha = 0.24f),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke + 4.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    brush = Brush.sweepGradient(listOf(accent, secondaryAccent, accent), center = center),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }

            // Orbitujący punkt świetlny (przy pełnej ochronie)
            if (active == total && total > 0) {
                val rad = Math.toRadians((orbitDeg - 90f).toDouble())
                val dotCenter = Offset(
                    x = center.x + kotlin.math.cos(rad).toFloat() * ringRadius,
                    y = center.y + kotlin.math.sin(rad).toFloat() * ringRadius,
                )
                drawCircle(
                    color = accent.copy(alpha = 0.42f),
                    radius = 5.5.dp.toPx(),
                    center = dotCenter,
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.92f),
                    radius = 2.4.dp.toPx(),
                    center = dotCenter,
                )
            }
        }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)) {
                    append(active.toString())
                }
                withStyle(SpanStyle(color = muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)) {
                    append("/$total")
                }
            },
            style = TechType.number.copy(lineHeight = 22.sp),
            maxLines = 1,
            softWrap = false,
        )
    }
}

private data class HeroSegmentSpec(
    val labelRes: Int,
    val status: ModuleStatus,
    val onClick: () -> Unit,
)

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
                    .background(scheme.surfaceContainer, MaterialTheme.shapes.large)
                    .border(1.dp, scheme.outlineVariant, MaterialTheme.shapes.large)
                    .padding(start = 14.dp, end = 6.dp),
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
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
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
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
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
