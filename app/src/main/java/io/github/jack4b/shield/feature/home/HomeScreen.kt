package io.github.jack4b.shield.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
) {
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
        onScanQr = onScanQr,
        onOpenRules = onOpenRules,
        onPauseAdblock = viewModel::pauseAdblock,
        onResumeAdblock = viewModel::resumeAdblock,
        onCheckNumber = onCheckNumber,
        onCheckMessage = onCheckMessage,
        onOpenCallManager = onOpenCallManager,
        onOpenNetwork = onOpenNetwork,
        stats = stats,
    )
}

/**
 * Start (0.32, wygląd techniczny): nagłówek z marką i stanem baz, kafelek stanu z paskiem modułów,
 * jedno pole „Sprawdź link, numer lub SMS”, aktywność dnia z wykresem 7 dni, 4 liczniki i szybkie akcje.
 * Przełączniki modułów są w zakładce Ochrona — tu tylko to, co potrzebne na co dzień.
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
    onScanQr: () -> Unit = {},
    onOpenRules: () -> Unit = {},
    onPauseAdblock: () -> Unit = {},
    onResumeAdblock: () -> Unit = {},
    onCheckNumber: (String) -> Unit = {},
    onCheckMessage: (String) -> Unit = {},
    onOpenCallManager: () -> Unit = {},
    onOpenNetwork: () -> Unit = {},
    stats: HomeStats = HomeStats(),
    @Suppress("UNUSED_PARAMETER") animate: Boolean = true,
) {
    val home = HomeActions(
        onScanQr = onScanQr,
        onPauseAdblock = onPauseAdblock,
        onResumeAdblock = onResumeAdblock,
        onOpenAdblock = onOpenAdblock,
        onOpenScanner = onOpenScanner,
        onOpenRules = onOpenRules,
        onOpenHistory = onOpenHistory,
    )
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
                subtitle = if (state.feedEntries > 0) {
                    stringResource(R.string.start_sub_db, compact(state.feedEntries))
                } else {
                    stringResource(R.string.start_sub_heur)
                },
                onSelfTest = onOpenDiagnostics,
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.xs, bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.tileGap),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                StatusTile(state, onClick = if (state.activeCount > 0) onOpenDiagnostics else ({ onLinkShieldToggle(true) }))
            }
            item { UniversalCheck(onCheck = check, onScanQr = onScanQr) }
            if (state.feedEntries == 0) {
                item { BoostTip(onClick = { onOpenService(ExternalService.CERT_POLSKA) }) }
            }
            item { ActivityTile(stats, onClick = onOpenHistory) }
            item { Counters(state, stats.today, onOpenCallManager, onOpenHistory, onOpenNetwork) }
            item { SectionHeader(stringResource(R.string.qa_title)) }
            item { QuickActions(state, home, onSelfTest = onOpenDiagnostics) }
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

/** Nagłówek: znak Tarczy, nazwa, techniczny podpis (stan baz) i skrót do Testu działania. */
@Composable
private fun StartHeader(subtitle: String, onSelfTest: () -> Unit) {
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
            onClick = onSelfTest,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MonitorHeart, stringResource(R.string.home_selftest), Modifier.size(22.dp))
            }
        }
    }
}

/**
 * Kafelek stanu: etykieta (● aktywna / ▲ niepełna / ○ wyłączona), krótki werdykt, liczba aktywnych modułów
 * i pasek segmentów. Tapnięcie → Test działania (naprawa jednym dotknięciem) albo włączenie ochrony linków.
 */
@Composable
private fun StatusTile(state: HomeUiState, onClick: () -> Unit) {
    val s = ShieldTheme.status
    val total = state.availableCount
    val active = state.activeCount
    val full = active == total && total > 0
    val color = when {
        full -> s.safe
        active > 0 -> s.suspicious
        else -> s.danger
    }
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .background(Brush.linearGradient(0f to color.container.copy(alpha = 0.6f), 0.6f to surface))
                .padding(horizontal = Spacing.l, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TechLabel(
                    stringResource(
                        when {
                            full -> R.string.start_state_on
                            active > 0 -> R.string.start_state_partial
                            else -> R.string.start_state_off
                        },
                    ),
                    color = color.content,
                    modifier = Modifier.weight(1f),
                )
                TechLabel(stringResource(R.string.start_modules))
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!full) {
                        Text(
                            stringResource(if (active > 0) R.string.cc_fix else R.string.cc_enable_links),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                val muted = ShieldTheme.muted
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = color.content)) { append(active.toString()) }
                        withStyle(SpanStyle(color = muted)) { append("/$total") }
                    },
                    style = TechType.number.copy(fontSize = 30.sp, lineHeight = 34.sp),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            SegmentBar(total = total, active = active, color = color.content)
        }
    }
}

/** Pasek z segmentem na każdy moduł (aktywne w kolorze stanu). */
@Composable
private fun SegmentBar(total: Int, active: Int, color: androidx.compose.ui.graphics.Color) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        repeat(total) { i ->
            Box(
                Modifier
                    .weight(1f)
                    .height(6.dp)
                    .background(if (i < active) color else track, RoundedCornerShape(3.dp)),
            )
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
                    .background(scheme.surfaceContainer, MaterialTheme.shapes.medium)
                    .border(1.dp, scheme.outlineVariant, MaterialTheme.shapes.medium)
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

/** „Zatrzymane · dziś”: suma, porównanie ze średnią z poprzednich dni i wykres 7 dni. */
@Composable
private fun ActivityTile(stats: HomeStats, onClick: () -> Unit) {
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
                Column(m) {
                    TechLabel(stringResource(R.string.start_stopped_today))
                    Text(fmt(total), style = TechType.number.copy(fontSize = 32.sp, lineHeight = 38.sp), maxLines = 1, softWrap = false)
                    Text(trendText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (fits(maxWidth, 300.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    numbers(Modifier.weight(1f))
                    Sparkline(stats.days, Modifier.width(140.dp).height(52.dp))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    numbers(Modifier)
                    Sparkline(stats.days, Modifier.fillMaxWidth().height(52.dp))
                }
            }
        }
    }
}

/** Linia z wypełnieniem: wartości dzienne (najstarszy → dziś). */
@Composable
private fun Sparkline(values: List<Int>, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    val description = stringResource(R.string.start_spark_desc, values.joinToString(", "))
    Canvas(modifier.semantics { contentDescription = description }) {
        val stroke = 2.dp.toPx()
        if (values.size < 2) {
            drawLine(track, androidx.compose.ui.geometry.Offset(0f, size.height - stroke), androidx.compose.ui.geometry.Offset(size.width, size.height - stroke), stroke)
            return@Canvas
        }
        val max = values.max().coerceAtLeast(1)
        val step = size.width / (values.size - 1)
        val top = stroke
        val usable = size.height - stroke * 2
        val points = values.mapIndexed { i, v -> androidx.compose.ui.geometry.Offset(i * step, top + usable * (1f - v / max.toFloat())) }
        val line = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, color.copy(alpha = 0.12f))
        drawPath(line, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color, radius = stroke * 1.6f, center = points.last())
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
                stringResource(
                    when {
                        state.adblockOn && state.adblockPaused -> R.string.start_cap_ads_paused
                        state.adblockOn -> R.string.start_cap_ads
                        else -> R.string.start_cap_ads_off
                    },
                ),
                if (state.adblockOn && !state.adblockPaused) MaterialTheme.colorScheme.primary else muted, onOpenNetwork, m,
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
