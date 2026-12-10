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
import androidx.compose.material.icons.rounded.Palette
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
        onOpenPanic = onOpenPanic,
        onOpenHardening = onOpenHardening,
        onOpenHelp = onOpenHelp,
        onSelectProfile = { profile ->
            viewModel.selectProfile(profile)
            val label = context.getString(io.github.jack4b.shield.feature.adblock.ProfileTileService.profileLabelRes(profile))
            android.widget.Toast.makeText(context, context.getString(R.string.prof_applied, label), android.widget.Toast.LENGTH_SHORT).show()
        },
        onSetHeroAccentColor = viewModel::setHeroAccentColor,
        onSetHeroTintTitle = viewModel::setHeroTintTitle,
        stats = stats,
    )
}

/**
 * Start (3.6.0): przeprojektowany kokpit ochrony Twierdzy (Taste Design) —
 * konfigurowalna karta Hero „Pełna ochrona 4/4” z 4-kwadrantowym radarem tarczy i interaktywnymi
 * kapsułami modułów (Linki / Połączenia / Wiadomości / Skaner), wbudowanym studiem kolorów 1-tap,
 * uniwersalnym polem sprawdzania, siatką dowodzenia i telemetrią 7 dni.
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
    onOpenPanic: () -> Unit = {},
    onOpenHardening: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onSelectProfile: (io.github.jack4b.shield.engine.backup.ProtectionProfile) -> Unit = {},
    onSetHeroAccentColor: (Int) -> Unit = {},
    onSetHeroTintTitle: (Boolean) -> Unit = {},
    stats: HomeStats = HomeStats(),
    animate: Boolean = true,
) {
    val easy = state.isEasy
    val scheme = MaterialTheme.colorScheme
    val heroColors = resolveHeroColors(state.heroAccentColor, scheme, state.heroTintTitle)
    var styleSheetOpen by rememberSaveable { mutableStateOf(false) }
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
    if (styleSheetOpen) {
        HeroAppearanceSheet(
            heroAccentColor = state.heroAccentColor,
            heroTintTitle = state.heroTintTitle,
            onSelectColor = onSetHeroAccentColor,
            onTintTitle = onSetHeroTintTitle,
            onDismiss = { styleSheetOpen = false },
        )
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
                heroAccent = heroColors.primary,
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
                    heroColors = heroColors,
                    animate = animate,
                    onClick = if (easy) onOpenHelp else if (state.activeCount > 0) onOpenDiagnostics else ({ onLinkShieldToggle(true) }),
                    onCustomizeStyle = { styleSheetOpen = true },
                    onBlockerAction = blockerClick,
                    onSelectProfile = onSelectProfile,
                    onOpenLinks = onOpenLinks,
                    onOpenCalls = onOpenCalls,
                    onOpenMessages = onOpenMessages,
                    onOpenScanner = onOpenScanner,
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
                ActivityTile(stats, savedBytes, heroColors = heroColors, onClick = onOpenHistory)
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

/** Nagłówek: znak Tarczy z akcentem Hero, nazwa, podpis oraz skrót do Pomocy (Łatwy) lub Testu działania (Ekspert). */
@Composable
private fun StartHeader(
    subtitle: String,
    easy: Boolean,
    heroAccent: Color,
    onSelfTest: () -> Unit,
    onOpenHelp: () -> Unit,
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
            TechLabel(subtitle)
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
    }
}

/**
 * Karta Główna „Fortress Hero Cockpit” (3.6.0, Taste Design):
 * - Ciemny korpus z punktową poświatą za 4-kwadrantowym radarem tarczy (88 dp) i krawędzią spekularną.
 * - Przycisk palety 1-tap do zmiany kolorów pasków, pierścienia, poświaty i napisu „Pełna ochrona”.
 * - 4 interaktywne kapsuły modułów (Linki / Połączenia / Wiadomości / Skaner) ze świecącymi paskami.
 * - Zintegrowany dok przełącznika 3 profili ochrony zharmonizowany z wybranym akcentem Hero.
 */
@Composable
private fun StatusTile(
    state: HomeUiState,
    heroColors: ResolvedHeroColors,
    animate: Boolean,
    onClick: () -> Unit,
    onCustomizeStyle: () -> Unit,
    onBlockerAction: () -> Unit,
    onSelectProfile: (io.github.jack4b.shield.engine.backup.ProtectionProfile) -> Unit,
    onOpenLinks: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenScanner: () -> Unit,
) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val total = state.availableCount
    val active = state.activeCount
    val full = active == total && total > 0
    val paused = state.adblockOn && state.adblockPaused
    val accent = when {
        full -> heroColors.primary
        active > 0 -> s.suspicious.content
        else -> s.danger.content
    }
    val secondaryAccent = when {
        full -> heroColors.secondary
        active > 0 -> s.suspicious.content
        else -> s.danger.content
    }
    val titleColor = if (full) heroColors.titleColor else scheme.onSurface
    val moduleStatuses = listOf(state.linkShield, state.callShield, state.messageShield, state.scanner)
    val surface = scheme.surfaceContainer
    val outerShape = RoundedCornerShape(24.dp)

    Surface(
        shape = outerShape,
        color = surface,
        border = BorderStroke(
            width = if (full) 1.25.dp else 1.dp,
            brush = Brush.linearGradient(
                0f to accent.copy(alpha = if (full) 0.62f else 0.36f),
                0.5f to scheme.outlineVariant.copy(alpha = 0.75f),
                1f to secondaryAccent.copy(alpha = if (full) 0.40f else 0.18f),
            ),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // Kierunkowa poświata punktowa za radarem tarczy (prawa górna ćwiartka) + delikatny blask u góry.
                    drawRect(
                        brush = Brush.radialGradient(
                            0f to accent.copy(alpha = if (full) 0.22f else 0.14f),
                            0.55f to secondaryAccent.copy(alpha = if (full) 0.08f else 0.04f),
                            1f to Color.Transparent,
                            center = Offset(size.width * 0.84f, size.height * 0.30f),
                            radius = size.width * 0.72f,
                        ),
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to accent.copy(alpha = if (full) 0.09f else 0.05f),
                            0.45f to Color.Transparent,
                        ),
                    )
                },
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(horizontal = Spacing.l, vertical = 16.dp),
            ) {
                // Górny pasek telemetrii: etykieta stanu + przycisk palety 1-tap + szybki przycisk blokera
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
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
                    Surface(
                        onClick = onCustomizeStyle,
                        shape = RoundedCornerShape(10.dp),
                        color = accent.copy(alpha = 0.12f),
                        contentColor = accent,
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.34f)),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Palette,
                                contentDescription = stringResource(R.string.hero_style_cd),
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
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
                        color = if (paused || state.adblockStandby) s.suspicious.container else scheme.surfaceContainerHighest.copy(alpha = 0.85f),
                        contentColor = if (paused || state.adblockStandby) s.suspicious.onContainer else scheme.onSurface,
                        border = BorderStroke(1.dp, scheme.outlineVariant),
                    ) {
                        Text(
                            blockerLabel,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }

                // Centrum Hero: wyrazisty nagłówek + 88 dp radar 4-kwadrantowy
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onClick),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(
                                when {
                                    full -> R.string.start_title_full
                                    active == total - 1 -> R.string.start_title_almost
                                    active > 0 -> R.string.start_title_partial
                                    else -> R.string.start_title_off
                                },
                            ),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp,
                            ),
                            color = titleColor,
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
                                color = accent,
                            )
                        }
                    }
                    FortressEmblem(
                        statuses = moduleStatuses,
                        active = active,
                        total = total,
                        accent = accent,
                        secondaryAccent = secondaryAccent,
                        animate = animate && full,
                    )
                }

                // 4 interaktywne kapsuły modułów ze świecącymi paskami (zastępują dawne anonimowe 4 kreski)
                ModuleTelemetryBars(
                    state = state,
                    startColor = accent,
                    endColor = secondaryAccent,
                    onOpenLinks = onOpenLinks,
                    onOpenCalls = onOpenCalls,
                    onOpenMessages = onOpenMessages,
                    onOpenScanner = onOpenScanner,
                )
            }
            if (!state.isEasy) {
                androidx.compose.material3.HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))
                ProfileSegmentedDock(
                    active = state.activeProfile,
                    heroAccent = heroColors.primary,
                    heroSecondary = heroColors.secondary,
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
    heroAccent: Color,
    heroSecondary: Color,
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
                shape = RoundedCornerShape(14.dp),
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
                            color = if (selected) heroAccent.copy(alpha = 0.16f) else Color.Transparent,
                            contentColor = if (selected) heroAccent else scheme.onSurfaceVariant,
                            border = if (selected) BorderStroke(1.dp, heroAccent.copy(alpha = 0.55f)) else null,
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
                                                        heroAccent.copy(alpha = 0.22f),
                                                        heroSecondary.copy(alpha = 0.16f),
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
                                    color = if (selected) heroAccent else scheme.onSurfaceVariant,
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
                    Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.prof_edit_cd),
                    tint = heroAccent,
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

/**
 * 88 dp radarowy emblemat Twierdzy (Taste Design):
 * - subtelna oddychająca poświata (przy pełnej ochronie),
 * - zewnętrzna skala 24 precyzyjnych kresek kompasu,
 * - 4 osobne świecące łuki kwadrantowe (po 1 na moduł: Linki, Połączenia, Wiadomości, Skaner),
 * - ciemny rdzeń z dużym licznikiem w stylu split-color (`4` w kolorze Hero + przygaszone `/4`).
 */
@Composable
private fun FortressEmblem(
    statuses: List<ModuleStatus>,
    active: Int,
    total: Int,
    accent: Color,
    secondaryAccent: Color,
    animate: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val track = scheme.surfaceContainerHighest
    val coreFill = scheme.surfaceContainerLowest
    val coreRim = scheme.outlineVariant
    val warnColor = ShieldTheme.status.suspicious.content
    val muted = ShieldTheme.muted
    val pulse = if (animate) {
        val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "ring")
        val p by transition.animateFloat(
            initialValue = 0.14f,
            targetValue = 0.34f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(2_400, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "glow",
        )
        p
    } else {
        0.22f
    }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(88.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f
            if (active > 0) {
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to accent.copy(alpha = pulse),
                        0.68f to secondaryAccent.copy(alpha = pulse * 0.35f),
                        1f to Color.Transparent,
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
            // Zewnętrzna podziałka radarowa (24 precyzyjne kreski)
            val tickOuter = radius - 1.5.dp.toPx()
            val tickInner = tickOuter - 3.dp.toPx()
            for (i in 0 until 24) {
                val angleRad = Math.toRadians(i * 15.0 - 90.0)
                val cosA = kotlin.math.cos(angleRad).toFloat()
                val sinA = kotlin.math.sin(angleRad).toFloat()
                val major = i % 6 == 0
                val inner = if (major) tickInner - 1.5.dp.toPx() else tickInner
                drawLine(
                    color = if (major && active == total) accent.copy(alpha = 0.55f) else coreRim.copy(alpha = 0.55f),
                    start = Offset(center.x + cosA * inner, center.y + sinA * inner),
                    end = Offset(center.x + cosA * tickOuter, center.y + sinA * tickOuter),
                    strokeWidth = if (major) 1.5.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            // 4 kwadrantowe łuki modułów z przerwą 14°
            val stroke = 6.dp.toPx()
            val arcInset = 9.5.dp.toPx()
            val arcSize = androidx.compose.ui.geometry.Size(size.width - arcInset * 2, size.height - arcInset * 2)
            val topLeft = Offset(arcInset, arcInset)
            val count = statuses.size.coerceAtLeast(1)
            val gap = 14f
            val sweep = (360f / count) - gap
            statuses.forEachIndexed { idx, st ->
                val start = -90f + idx * (360f / count) + gap / 2f
                // Tło toru kwadrantu
                drawArc(
                    color = track,
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                when (st) {
                    ModuleStatus.ACTIVE -> {
                        // Delikatny bloom pod aktywnym łukiem
                        drawArc(
                            color = accent.copy(alpha = 0.28f),
                            startAngle = start,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke + 4.dp.toPx(), cap = StrokeCap.Round),
                        )
                        drawArc(
                            brush = Brush.sweepGradient(listOf(accent, secondaryAccent, accent), center = center),
                            startAngle = start,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                    ModuleStatus.NEEDS_SETUP -> {
                        drawArc(
                            color = warnColor.copy(alpha = 0.55f),
                            startAngle = start,
                            sweepAngle = sweep * 0.45f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                    else -> Unit
                }
            }
            // Ciemny rdzeń wewnętrzny z delikatnym obramowaniem
            val coreRadius = radius - 17.dp.toPx()
            drawCircle(color = coreFill.copy(alpha = 0.92f), radius = coreRadius, center = center)
            drawCircle(
                color = if (active == total) accent.copy(alpha = 0.28f) else coreRim.copy(alpha = 0.45f),
                radius = coreRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)) {
                    append(active.toString())
                }
                withStyle(SpanStyle(color = muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)) {
                    append("/$total")
                }
            },
            style = TechType.number.copy(lineHeight = 24.sp),
            maxLines = 1,
            softWrap = false,
        )
    }
}

private data class ModuleBarSpec(
    val labelRes: Int,
    val status: ModuleStatus,
    val onClick: () -> Unit,
)

/**
 * 4 interaktywne kapsuły modułów ze świecącymi paskami (Linki / Połączenia / Wiadomości / Skaner).
 * Na szerokim ekranie 4 w wierszu; na wąskim (360 dp) lub przy dużej czcionce 130% → czysty układ 2×2.
 */
@Composable
private fun ModuleTelemetryBars(
    state: HomeUiState,
    startColor: Color,
    endColor: Color,
    onOpenLinks: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenScanner: () -> Unit,
) {
    val items = listOf(
        ModuleBarSpec(R.string.module_links, state.linkShield, onOpenLinks),
        ModuleBarSpec(R.string.stats_cell_calls, state.callShield, onOpenCalls),
        ModuleBarSpec(R.string.module_messages, state.messageShield, onOpenMessages),
        ModuleBarSpec(R.string.module_scanner, state.scanner, onOpenScanner),
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (fits(maxWidth, 360.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                items.forEach { spec ->
                    ModuleTelemetryCapsule(spec, startColor, endColor, Modifier.weight(1f))
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                items.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { spec ->
                            ModuleTelemetryCapsule(spec, startColor, endColor, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleTelemetryCapsule(
    spec: ModuleBarSpec,
    startColor: Color,
    endColor: Color,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val warn = ShieldTheme.status.suspicious.content
    val isActive = spec.status == ModuleStatus.ACTIVE
    val isSetup = spec.status == ModuleStatus.NEEDS_SETUP
    val track = scheme.surfaceContainerHighest
    Surface(
        onClick = spec.onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isActive) startColor.copy(alpha = 0.08f) else scheme.surfaceContainerLow.copy(alpha = 0.65f),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isActive -> startColor.copy(alpha = 0.28f)
                isSetup -> warn.copy(alpha = 0.30f)
                else -> scheme.outlineVariant.copy(alpha = 0.6f)
            },
        ),
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(track),
            ) {
                when {
                    isActive -> Box(
                        Modifier
                            .fillMaxSize()
                            .background(Brush.horizontalGradient(listOf(startColor, endColor))),
                    )
                    isSetup -> Box(
                        Modifier
                            .fillMaxWidth(0.32f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(warn.copy(alpha = 0.78f)),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isActive -> startColor
                                isSetup -> warn
                                else -> ShieldTheme.muted
                            },
                        ),
                )
                Text(
                    stringResource(spec.labelRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isActive) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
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
private fun ActivityTile(
    stats: HomeStats,
    savedBytesToday: Long,
    heroColors: ResolvedHeroColors,
    onClick: () -> Unit,
) {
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
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 16.dp, vertical = Spacing.m)) {
            val numbers: @Composable (Modifier) -> Unit = { m ->
                Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TechLabel(stringResource(R.string.start_stopped_today))
                    Text(fmt(total), style = TechType.number.copy(fontSize = 34.sp, lineHeight = 40.sp), maxLines = 1, softWrap = false)
                    Text(trendText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (savedBytesToday > 0L) {
                        val formatted = io.github.jack4b.shield.engine.dns.DataSaved.formatBytes(savedBytesToday)
                        Text(
                            stringResource(R.string.start_saved_today, formatted),
                            style = TechType.value,
                            color = heroColors.primary,
                        )
                    }
                }
            }
            if (fits(maxWidth, 300.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    numbers(Modifier.weight(1f))
                    Sparkline(stats.days, heroColors.primary, heroColors.secondary, Modifier.width(142.dp).height(62.dp))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    numbers(Modifier)
                    Sparkline(stats.days, heroColors.primary, heroColors.secondary, Modifier.fillMaxWidth().height(56.dp))
                }
            }
        }
    }
}

/** Płynna krzywa Béziera z pionowym gradientem i poświatą końcowego punktu (7 dni). */
@Composable
private fun Sparkline(values: List<Int>, primary: Color, tertiary: Color, modifier: Modifier) {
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
