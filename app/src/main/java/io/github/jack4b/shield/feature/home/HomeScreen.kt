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
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Brush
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
    val messageAccess = rememberMessageAccess()
    HomeContent(
        state = state.copy(callRoleHeld = access.roleHeld, messageAccessGranted = messageAccess.granted),
        onCheckLink = onCheckLink,
        onLinkShieldToggle = viewModel::setLinkShieldEnabled,
        onOpenHistory = onOpenHistory,
        onOpenService = onOpenService,
        onOpenScanner = onOpenScanner,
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
        onOpenPanic = onOpenPanic,
        onOpenHardening = onOpenHardening,
        onOpenHelp = onOpenHelp,
        onSelectProfile = { profile ->
            viewModel.selectProfile(profile)
            val label = context.getString(io.github.jack4b.shield.feature.adblock.ProfileTileService.profileLabelRes(profile))
            android.widget.Toast.makeText(context, context.getString(R.string.prof_applied, label), android.widget.Toast.LENGTH_SHORT).show()
        },
        stats = stats,
    )
}

/**
 * Start (2.2.0): spójne centrum dowodzenia Twierdzą — Hero Cockpit z animowanym pierścieniem ochrony,
 * szybkim wstrzymaniem blokera i wbudowanym przełącznikiem profili, jednolita siatka 2×2,
 * uniwersalne pole sprawdzania, wykres 7 dni i 4 liczniki.
 */
@Composable
fun HomeContent(
    state: HomeUiState,
    onCheckLink: (String) -> Unit,
    onLinkShieldToggle: (Boolean) -> Unit,
    onOpenHistory: () -> Unit = {},
    onOpenService: (ExternalService) -> Unit = {},
    onOpenScanner: () -> Unit = {},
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
    onOpenPanic: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onSelectProfile: (io.github.jack4b.shield.engine.backup.ProtectionProfile) -> Unit = {},
    stats: HomeStats = HomeStats(),
    animate: Boolean = true,
) {
    val easy = state.isEasy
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
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            StartHeader(
                subtitle = if (easy) {
                    stringResource(R.string.mode_easy_badge)
                } else if (state.feedEntries > 0) {
                    stringResource(R.string.start_sub_db, compact(state.feedEntries))
                } else {
                    stringResource(R.string.start_sub_heur)
                },
                easy = easy,
                onSelfTest = onOpenDiagnostics,
                onOpenHelp = onOpenHelp,
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.xs, bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.tileGap),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                StatusTile(
                    state = state,
                    animate = animate,
                    onClick = if (easy) onOpenHelp else if (state.activeCount > 0) onOpenDiagnostics else ({ onLinkShieldToggle(true) }),
                    onBlockerAction = blockerClick,
                    onSelectProfile = onSelectProfile,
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
            item {
                CommandTiles(
                    state = state,
                    onBankingMode = onBankingMode,
                    onOpenPanic = onOpenPanic,
                    onOpenHardening = onOpenHardening,
                    onOpenTools = onOpenTools,
                )
            }
            if (state.feedEntries == 0 && !easy) {
                item { BoostTip(onClick = { onOpenService(ExternalService.CERT_POLSKA) }) }
            }
            item {
                val savedBytes = if (state.savedBytesToday > 0L) {
                    state.savedBytesToday
                } else {
                    io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForCount(stats.today.ads.toLong())
                }
                ActivityTile(stats, savedBytes, onClick = onOpenHistory)
            }
            item { Counters(state, stats.today, onOpenCallManager, onOpenHistory, onOpenNetwork) }
            if (state.recent.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionHeader(stringResource(R.string.recent_title), Modifier.weight(1f))
                        TextButton(onClick = onOpenHistory) { Text(stringResource(R.string.recent_all)) }
                    }
                }
                item { RecentCard(state.recent, onOpenHistory) }
            } else {
                item { HowToTip() }
            }
        }
    }
}

/** Efektowna siatka centrum dowodzenia: w trybie Łatwym Tryb Bankowy + Narzędzia; w Ekspercie dodatkowo Panika i Audyt. */
@Composable
private fun CommandTiles(
    state: HomeUiState,
    onBankingMode: () -> Unit,
    onOpenPanic: () -> Unit,
    onOpenHardening: () -> Unit,
    onOpenTools: () -> Unit,
) {
    val a = io.github.jack4b.shield.ui.components.TileAccents
    val bankingSubtitle = when {
        state.isBankingMode -> {
            val untilStr = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(state.bankingModeUntil))
            stringResource(R.string.cmd_bank_active, untilStr)
        }
        state.adblockOn -> stringResource(R.string.cmd_bank_5m)
        else -> stringResource(R.string.cmd_bank_off)
    }
    val tiles: List<@Composable (Modifier) -> Unit> = buildList {
        add { m ->
            io.github.jack4b.shield.ui.components.ActionTile(
                icon = androidx.compose.material.icons.Icons.Rounded.AccountBalance,
                title = stringResource(R.string.cmd_bank_title),
                subtitle = bankingSubtitle,
                accent = if (state.isBankingMode) a.warn else a.safe,
                onClick = onBankingMode,
                modifier = m,
            )
        }
        if (!state.isEasy) {
            add { m ->
                io.github.jack4b.shield.ui.components.ActionTile(
                    icon = androidx.compose.material.icons.Icons.Rounded.GppBad,
                    title = stringResource(R.string.panic_title),
                    subtitle = stringResource(if (state.lockdownMode) R.string.cmd_panic_on else R.string.cmd_panic_sub),
                    accent = a.danger,
                    onClick = onOpenPanic,
                    modifier = m,
                )
            }
            add { m ->
                io.github.jack4b.shield.ui.components.ActionTile(
                    icon = Icons.Rounded.VerifiedUser,
                    title = stringResource(R.string.hardening_tile_short),
                    subtitle = stringResource(R.string.hardening_tile_sub),
                    accent = a.primary,
                    onClick = onOpenHardening,
                    modifier = m,
                )
            }
        }
        add { m ->
            io.github.jack4b.shield.ui.components.ActionTile(
                icon = androidx.compose.material.icons.Icons.Rounded.Security,
                title = stringResource(R.string.tools_chip_label),
                subtitle = stringResource(R.string.cmd_tools_sub),
                accent = a.tertiary,
                onClick = onOpenTools,
                modifier = m,
            )
        }
    }
    TileGrid(tiles, columns = 2, wideColumns = if (state.isEasy) 2 else 4, wideColumnsFrom = 600.dp)
}

/** Nagłówek: znak Tarczy, nazwa, podpis oraz skrót do Pomocy (Łatwy) lub Testu działania (Ekspert). */
@Composable
private fun StartHeader(subtitle: String, easy: Boolean, onSelfTest: () -> Unit, onOpenHelp: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = Spacing.screen, end = Spacing.m, top = 14.dp, bottom = Spacing.s),
    ) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(36.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.VerifiedUser, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            TechLabel(subtitle)
        }
        Surface(
            onClick = if (easy) onOpenHelp else onSelfTest,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (easy) {
                    Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.help_title), Modifier.size(22.dp))
                } else {
                    Icon(Icons.Rounded.MonitorHeart, stringResource(R.string.home_selftest), Modifier.size(22.dp))
                }
            }
        }
    }
}

/**
 * Karta Główna „Hero Cockpit” (2.2.0): pierścień ochrony, szybki przycisk wstrzymania/wznowienia blokera,
 * pasek modułów oraz wbudowany przełącznik segmentowy 3 profili ochrony (Codzienny / Prywatność / Podróż).
 */
@Composable
private fun StatusTile(
    state: HomeUiState,
    animate: Boolean,
    onClick: () -> Unit,
    onBlockerAction: () -> Unit,
    onSelectProfile: (io.github.jack4b.shield.engine.backup.ProtectionProfile) -> Unit,
) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val total = state.availableCount
    val active = state.activeCount
    val full = active == total && total > 0
    val paused = state.adblockOn && state.adblockPaused
    val accent = when {
        full -> scheme.primary
        active > 0 -> s.suspicious.content
        else -> s.danger.content
    }
    val secondaryAccent = when {
        full -> scheme.tertiary
        active > 0 -> s.suspicious.content
        else -> s.danger.content
    }
    val glowContainer = when {
        full -> scheme.primaryContainer
        active > 0 -> s.suspicious.container
        else -> s.danger.container
    }
    val surface = scheme.surfaceContainer
    Surface(
        shape = MaterialTheme.shapes.large,
        color = surface,
        border = BorderStroke(1.dp, if (full) accent.copy(alpha = 0.45f) else scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.background(
                Brush.linearGradient(
                    0f to glowContainer.copy(alpha = 0.65f),
                    0.5f to surface,
                    1f to if (full) scheme.tertiaryContainer.copy(alpha = 0.22f) else surface,
                ),
            ),
        ) {
            // Górna część: status ochrony + przycisk blokera
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = Spacing.l, vertical = 16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    TechLabel(
                        stringResource(
                            when {
                                full -> R.string.start_state_on
                                active > 0 -> R.string.start_state_partial
                                else -> R.string.start_state_off
                            },
                        ),
                        color = accent,
                        modifier = Modifier.weight(1f),
                    )
                    val blockerLabel = stringResource(
                        when {
                            paused -> R.string.qa_short_resume
                            state.adblockOn -> R.string.qa_short_pause
                            state.adblockStandby -> R.string.vpn_standby_short
                            else -> R.string.qa_short_blocker
                        },
                    )
                    Surface(
                        onClick = onBlockerAction,
                        shape = RoundedCornerShape(10.dp),
                        color = if (paused || state.adblockStandby) s.suspicious.container else scheme.surfaceContainerHighest,
                        contentColor = if (paused || state.adblockStandby) s.suspicious.onContainer else scheme.onSurface,
                        border = BorderStroke(1.dp, scheme.outlineVariant),
                    ) {
                        Text(
                            blockerLabel,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onClick),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            stringResource(
                                when {
                                    full -> R.string.start_title_full
                                    active == total - 1 -> R.string.start_title_almost
                                    active > 0 -> R.string.start_title_partial
                                    else -> R.string.start_title_off
                                },
                            ),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            if (full) {
                                stringResource(R.string.cc_all_on)
                            } else {
                                stringResource(R.string.cc_missing, state.missingModules.map { stringResource(it) }.joinToString(", "))
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                        if (!full) {
                            Text(
                                stringResource(if (active > 0) R.string.cc_fix else R.string.cc_enable_links),
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.primary,
                            )
                        }
                    }
                    ProtectionRing(
                        active = active,
                        total = total,
                        accent = accent,
                        secondaryAccent = secondaryAccent,
                        animate = animate && full,
                    )
                }
                SegmentBar(total = total, active = active, startColor = accent, endColor = secondaryAccent)
            }
            if (!state.isEasy) {
                // Dolna część dokowana: wbudowany przełącznik 3 profili ochrony
                androidx.compose.material3.HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.65f))
                ProfileSegmentedDock(
                    active = state.activeProfile,
                    onSelect = onSelectProfile,
                )
            }
        }
    }
}

/** Wbudowany pasek segmentowy 3 profili ochrony (Codzienny / Prywatność / Podróż) wewnątrz karty Hero. */
@Composable
private fun ProfileSegmentedDock(
    active: io.github.jack4b.shield.engine.backup.ProtectionProfile,
    onSelect: (io.github.jack4b.shield.engine.backup.ProtectionProfile) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainerLow.copy(alpha = 0.72f))
            .padding(horizontal = Spacing.m, vertical = 12.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val equal = fits(maxWidth, 320.dp)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = scheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .padding(4.dp)
                        .then(
                            if (equal) Modifier.fillMaxWidth()
                            else Modifier.horizontalScroll(rememberScrollState()),
                        ),
                ) {
                    io.github.jack4b.shield.engine.backup.ProtectionProfile.entries.forEach { profile ->
                        val selected = active == profile
                        val label = stringResource(
                            when (profile) {
                                io.github.jack4b.shield.engine.backup.ProtectionProfile.DAILY -> R.string.prof_daily
                                io.github.jack4b.shield.engine.backup.ProtectionProfile.MAX_PRIVACY -> R.string.prof_max_privacy_short
                                io.github.jack4b.shield.engine.backup.ProtectionProfile.TRAVEL -> R.string.prof_travel
                            },
                        )
                        Surface(
                            selected = selected,
                            onClick = { onSelect(profile) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) scheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                            contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            border = if (selected) BorderStroke(1.dp, scheme.primary.copy(alpha = 0.55f)) else null,
                            modifier = (if (equal) Modifier.weight(1f) else Modifier).heightIn(min = 38.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .then(
                                        if (selected) {
                                            Modifier.background(
                                                Brush.horizontalGradient(
                                                    listOf(
                                                        scheme.primary.copy(alpha = 0.24f),
                                                        scheme.tertiary.copy(alpha = 0.20f),
                                                    ),
                                                ),
                                            )
                                        } else Modifier,
                                    )
                                    .padding(horizontal = if (equal) 6.dp else 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) scheme.primary else scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
        val descRes = when (active) {
            io.github.jack4b.shield.engine.backup.ProtectionProfile.DAILY -> R.string.prof_desc_daily
            io.github.jack4b.shield.engine.backup.ProtectionProfile.MAX_PRIVACY -> R.string.prof_desc_privacy
            io.github.jack4b.shield.engine.backup.ProtectionProfile.TRAVEL -> R.string.prof_desc_travel
        }
        var editingProfile by remember { mutableStateOf<io.github.jack4b.shield.engine.backup.ProtectionProfile?>(null) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
        ) {
            Text(
                stringResource(descRes),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.IconButton(
                onClick = { editingProfile = active },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    androidx.compose.material.icons.Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.prof_edit_cd),
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        editingProfile?.let { initial ->
            ProfileEditorSheet(
                initialProfile = initial,
                onDismiss = { editingProfile = null },
            )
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

/** Animowany pierścień ochrony z delikatnym impulsem „oddechu” przy pełnej ochronie. */
@Composable
private fun ProtectionRing(
    active: Int,
    total: Int,
    accent: androidx.compose.ui.graphics.Color,
    secondaryAccent: androidx.compose.ui.graphics.Color,
    animate: Boolean,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val muted = ShieldTheme.muted
    val pulse = if (animate) {
        val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "ring")
        val p by transition.animateFloat(
            initialValue = 0.16f,
            targetValue = 0.36f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(2_200, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "glow",
        )
        p
    } else {
        0.22f
    }
    val fraction = if (total <= 0) 0f else (active.toFloat() / total).coerceIn(0f, 1f)
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(66.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 5.5.dp.toPx()
            val inset = stroke / 2f + 3.dp.toPx()
            val arcSize = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            if (fraction > 0f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to accent.copy(alpha = pulse),
                        1f to androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    radius = size.minDimension / 2f,
                )
            }
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (fraction > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(accent, secondaryAccent, accent)),
                    startAngle = -90f,
                    sweepAngle = 360f * fraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = accent)) { append(active.toString()) }
                withStyle(SpanStyle(color = muted)) { append("/$total") }
            },
            style = TechType.number.copy(fontSize = 16.sp, lineHeight = 20.sp),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Pasek z segmentem na każdy moduł (aktywne z gradientem palety). */
@Composable
private fun SegmentBar(
    total: Int,
    active: Int,
    startColor: androidx.compose.ui.graphics.Color,
    endColor: androidx.compose.ui.graphics.Color,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
        repeat(total) { i ->
            val mod = if (i < active) {
                Modifier.background(Brush.horizontalGradient(listOf(startColor, endColor)), RoundedCornerShape(3.dp))
            } else {
                Modifier.background(track, RoundedCornerShape(3.dp))
            }
            Box(Modifier.weight(1f).height(6.dp).then(mod))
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

/** „Zatrzymane · dziś”: suma, trend, szacowany oszczędzony transfer i płynny wykres Béziera 7 dni. */
@Composable
private fun ActivityTile(stats: HomeStats, savedBytesToday: Long, onClick: () -> Unit) {
    val total = stats.today.total
    val trend = stats.trendPercent()
    val trendText = when {
        trend == null && total == 0 -> stringResource(R.string.start_trend_quiet)
        trend == null -> stringResource(R.string.start_trend_new)
        trend > 0 -> stringResource(R.string.start_trend_up, trend)
        trend < 0 -> stringResource(R.string.start_trend_down, -trend)
        else -> stringResource(R.string.start_trend_same)
    }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 14.dp, vertical = Spacing.m)) {
            val numbers: @Composable (Modifier) -> Unit = { m ->
                Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TechLabel(stringResource(R.string.start_stopped_today))
                    Text(fmt(total), style = TechType.number.copy(fontSize = 32.sp, lineHeight = 38.sp), maxLines = 1, softWrap = false)
                    Text(trendText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (savedBytesToday > 0L) {
                        val formatted = io.github.jack4b.shield.engine.dns.DataSaved.formatBytes(savedBytesToday)
                        Text(
                            stringResource(R.string.start_saved_today, formatted),
                            style = TechType.value,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (fits(maxWidth, 300.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    numbers(Modifier.weight(1f))
                    Sparkline(stats.days, Modifier.width(142.dp).height(60.dp))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    numbers(Modifier)
                    Sparkline(stats.days, Modifier.fillMaxWidth().height(56.dp))
                }
            }
        }
    }
}

/** Płynna krzywa Béziera z pionowym gradientem i poświatą końcowego punktu (7 dni). */
@Composable
private fun Sparkline(values: List<Int>, modifier: Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.outlineVariant
    val description = stringResource(R.string.start_spark_desc, values.joinToString(", "))
    Canvas(modifier.semantics { contentDescription = description }) {
        val stroke = 2.2.dp.toPx()
        // Delikatna linia bazowa
        drawLine(
            track.copy(alpha = 0.55f),
            androidx.compose.ui.geometry.Offset(0f, size.height - stroke),
            androidx.compose.ui.geometry.Offset(size.width, size.height - stroke),
            1.dp.toPx(),
        )
        if (values.size < 2) return@Canvas
        val max = values.max().coerceAtLeast(1)
        val pad = stroke * 2.5f
        val step = (size.width - pad * 2) / (values.size - 1)
        val usable = size.height - pad * 2
        val points = values.mapIndexed { i, v ->
            androidx.compose.ui.geometry.Offset(pad + i * step, pad + usable * (1f - v / max.toFloat()))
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
                1f to androidx.compose.ui.graphics.Color.Transparent,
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

/** 4 liczniki dnia: połączenia, wiadomości, linki, reklamy — każdy prowadzi do szczegółów. */
@Composable
private fun Counters(
    state: HomeUiState,
    today: StatSet,
    onOpenCalls: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenNetwork: () -> Unit,
) {
    val s = ShieldTheme.status
    val muted = ShieldTheme.muted
    val savedBytes = if (state.savedBytesToday > 0L) {
        state.savedBytesToday
    } else {
        io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForCount(today.ads.toLong())
    }
    val tiles: List<@Composable (Modifier) -> Unit> = listOf(
        { m ->
            CounterTile(
                stringResource(R.string.stats_cell_calls), fmt(today.calls), stringResource(R.string.start_cap_calls),
                if (today.calls > 0) s.danger.content else muted, onOpenCalls, m,
            )
        },
        { m ->
            CounterTile(
                stringResource(R.string.module_messages), fmt(today.messages), stringResource(R.string.start_cap_messages),
                if (today.messages > 0) s.suspicious.content else muted, onOpenHistory, m,
            )
        },
        { m ->
            CounterTile(
                stringResource(R.string.module_links), fmt(today.links), stringResource(R.string.start_cap_links),
                if (today.links > 0) s.danger.content else muted, onOpenHistory, m,
            )
        },
        { m ->
            CounterTile(
                stringResource(R.string.stats_cell_ads), compact(today.ads),
                when {
                    state.adblockStandby -> stringResource(R.string.vpn_standby_short)
                    state.adblockOn && state.adblockPaused -> stringResource(R.string.start_cap_ads_paused)
                    state.adblockOn && savedBytes > 0L -> stringResource(R.string.start_cap_ads_saved, io.github.jack4b.shield.engine.dns.DataSaved.formatBytes(savedBytes))
                    state.adblockOn -> stringResource(R.string.start_cap_ads)
                    else -> stringResource(R.string.start_cap_ads_off)
                },
                when {
                    state.adblockStandby -> s.suspicious.content
                    state.adblockOn && !state.adblockPaused -> MaterialTheme.colorScheme.primary
                    else -> muted
                },
                onOpenNetwork, m,
            )
        },
    )
    TileGrid(tiles, columns = 2, wideColumns = 4, wideColumnsFrom = 600.dp)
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
