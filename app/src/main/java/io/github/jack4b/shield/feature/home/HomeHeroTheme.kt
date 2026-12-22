package io.github.jack4b.shield.feature.home

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.ui.theme.CUSTOM_ACCENT_PRESETS
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.formatHexColor
import io.github.jack4b.shield.ui.theme.hsvToArgb
import io.github.jack4b.shield.ui.theme.parseHexColor
import io.github.jack4b.shield.ui.theme.rgbToHsv

/** Edytowalny element góry Startu (ICONS zapisywany w `heroRingColor` — ten sam klucz co dawny pierścień). */
enum class HeroElement(@StringRes val labelRes: Int) {
    TITLE(R.string.hero_el_title),
    ICONS(R.string.hero_el_ring),
}

/** 13 próbek dla własnego koloru elementu Hero (12 żywych + czysta platyna/biel). */
val HERO_ELEMENT_SWATCHES: List<Int> = CUSTOM_ACCENT_PRESETS + listOf(0xFFF1F5F9.toInt())

/** Wyliczone tokeny barwne poszczególnych elementów karty Hero (napis, paski, pierścień + impuls). */
data class ResolvedHeroColors(
    val titleColor: Color,
    val barStart: Color,
    val barEnd: Color,
    val ringStart: Color,
    val ringEnd: Color,
    val primary: Color = ringStart,
    val secondary: Color = ringEnd,
)

/**
 * Wylicza niezależne kolory dla:
 * - napisu „Pełna ochrona” ([heroTitleColor]),
 * - pasków 4/4 ([heroBarColor]),
 * - pierścienia tarczy i impulsu ([heroRingColor]).
 *
 * Zachowuje pełną kompatybilność z [heroAccentColor] z 3.6.0 oraz automatycznie dba o czytelność
 * na jasnym i ciemnym motywie.
 */
fun resolveHeroColors(
    heroTitleColor: Int = 0,
    heroBarColor: Int = 0,
    heroRingColor: Int = 0,
    heroAccentColor: Int = 0,
    heroTintTitle: Boolean = true,
    scheme: ColorScheme,
): ResolvedHeroColors {
    val isDark = scheme.surface.luminance() < 0.5f

    val effectiveRing = if (heroRingColor != 0) heroRingColor else heroAccentColor
    val effectiveBar = if (heroBarColor != 0) heroBarColor else heroAccentColor

    val (ringStart, ringEnd) = resolvePair(effectiveRing, scheme, isDark)
    val (barStart, barEnd) = resolvePair(effectiveBar, scheme, isDark)

    val titleColor = when {
        heroTitleColor != 0 -> tuneForSurface(Color(heroTitleColor), isDark)
        heroAccentColor != 0 && heroTintTitle -> tuneForSurface(Color(heroAccentColor), isDark)
        else -> scheme.onSurface
    }

    return ResolvedHeroColors(
        titleColor = titleColor,
        barStart = barStart,
        barEnd = barEnd,
        ringStart = ringStart,
        ringEnd = ringEnd,
        primary = ringStart,
        secondary = ringEnd,
    )
}

/** Krótki wariant kompatybilny z istniejącymi wywołaniami. */
fun resolveHeroColors(
    heroAccentColor: Int,
    scheme: ColorScheme,
    tintTitle: Boolean,
): ResolvedHeroColors = resolveHeroColors(
    heroAccentColor = heroAccentColor,
    heroTintTitle = tintTitle,
    scheme = scheme,
)

private fun resolvePair(argb: Int, scheme: ColorScheme, isDark: Boolean): Pair<Color, Color> {
    if (argb == 0) return scheme.primary to scheme.tertiary
    val base = tuneForSurface(Color(argb), isDark)
    val (h, s, v) = rgbToHsv(base.toArgb())
    val shifted = if (s < 0.14f) {
        Color.hsv(h, s, if (isDark) (v - 0.18f).coerceAtLeast(0.58f) else (v + 0.16f).coerceAtMost(0.55f))
    } else {
        Color.hsv((h + 24f) % 360f, s.coerceIn(0.48f, 0.92f), v)
    }
    return base to shifted
}

private fun tuneForSurface(color: Color, isDark: Boolean): Color {
    val (h, s, v) = rgbToHsv(color.toArgb())
    return if (isDark) {
        if (s < 0.14f) Color.hsv(h, s, v.coerceAtLeast(0.86f))
        else Color.hsv(h, s.coerceIn(0.35f, 0.96f), v.coerceIn(0.74f, 0.98f))
    } else {
        if (s < 0.14f) Color.hsv(h, s.coerceAtLeast(0.06f), 0.28f)
        else Color.hsv(h, s.coerceIn(0.55f, 0.96f), v.coerceAtMost(0.62f))
    }
}

/**
 * Kolory góry Startu: osobno napis i ikony modułów (próbki, Barwa, Nasycenie, kod #HEX) z podglądem na żywo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HeroAppearanceSheet(
    heroTitleColor: Int,
    heroRingColor: Int,
    heroAccentColor: Int,
    heroTintTitle: Boolean,
    onTitleColor: (Int) -> Unit,
    onRingColor: (Int) -> Unit,
    onResetAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        HeroAppearanceContent(
            heroTitleColor = heroTitleColor,
            heroRingColor = heroRingColor,
            heroAccentColor = heroAccentColor,
            heroTintTitle = heroTintTitle,
            onTitleColor = onTitleColor,
            onRingColor = onRingColor,
            onResetAll = onResetAll,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.xl),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HeroAppearanceContent(
    heroTitleColor: Int,
    heroRingColor: Int,
    heroAccentColor: Int = 0,
    heroTintTitle: Boolean = true,
    onTitleColor: (Int) -> Unit,
    onRingColor: (Int) -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val resolved = resolveHeroColors(
        heroTitleColor = heroTitleColor,
        heroRingColor = heroRingColor,
        heroAccentColor = heroAccentColor,
        heroTintTitle = heroTintTitle,
        scheme = scheme,
    )

    var activeElement by rememberSaveable { mutableStateOf(HeroElement.ICONS) }

    val activeRawArgb = when (activeElement) {
        HeroElement.TITLE -> heroTitleColor
        HeroElement.ICONS -> heroRingColor
    }
    val activePreviewColor = when (activeElement) {
        HeroElement.TITLE -> resolved.titleColor
        HeroElement.ICONS -> resolved.ringStart
    }
    val onApplyActive: (Int) -> Unit = { argb ->
        when (activeElement) {
            HeroElement.TITLE -> onTitleColor(argb)
            HeroElement.ICONS -> onRingColor(argb)
        }
    }

    val initArgb = if (activeRawArgb != 0) activeRawArgb else activePreviewColor.toArgb()
    val initHsv = remember(activeElement, initArgb) { rgbToHsv(initArgb) }
    var hue by remember(activeElement, initArgb) { mutableFloatStateOf(initHsv.first) }
    var sat by remember(activeElement, initArgb) { mutableFloatStateOf(initHsv.second) }
    var hexInput by remember(activeElement, initArgb) { mutableStateOf(formatHexColor(initArgb)) }
    var hexError by remember(activeElement, initArgb) { mutableStateOf(false) }

    val hueSpectrum = remember {
        listOf(
            Color.hsv(0f, 0.92f, 0.95f),
            Color.hsv(60f, 0.92f, 0.95f),
            Color.hsv(120f, 0.92f, 0.95f),
            Color.hsv(180f, 0.92f, 0.95f),
            Color.hsv(240f, 0.92f, 0.95f),
            Color.hsv(300f, 0.92f, 0.95f),
            Color.hsv(359f, 0.92f, 0.95f),
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Icon(Icons.Rounded.Palette, null, tint = resolved.ringStart, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.hero_style_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.hero_style_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        // Podgląd na żywo: tarcza, napis i ikony modułów, jak na Starcie.
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(Spacing.m),
            ) {
                val dark = io.github.jack4b.shield.ui.components.isDarkSurface()
                androidx.compose.foundation.Canvas(Modifier.size(72.dp, 78.dp)) {
                    glassShield(size.width / 120f, resolved.primary, resolved.secondary, dark, ShieldMark.CHECK, 0L)
                }
                Text(
                    stringResource(R.string.calm_title_full),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = resolved.titleColor,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(Icons.Rounded.Link, Icons.Rounded.Call, Icons.Rounded.Sms, Icons.Rounded.BugReport, Icons.Rounded.Block).forEach { icon ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(40.dp).background(resolved.ringStart.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
                        ) {
                            Icon(icon, null, tint = resolved.ringStart, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }
        }

        // Wybór elementu do pokolorowania: Napis | Ikony
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HeroElement.entries.forEach { el ->
                val dot = when (el) {
                    HeroElement.TITLE -> resolved.titleColor
                    HeroElement.ICONS -> resolved.ringStart
                }
                FilterChip(
                    selected = activeElement == el,
                    onClick = { activeElement = el },
                    leadingIcon = {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(dot)
                                .border(1.dp, scheme.outlineVariant, CircleShape),
                        )
                    },
                    label = { Text(stringResource(el.labelRes), maxLines = 1, softWrap = false) },
                )
            }
        }

        // 13 gotowych kółek kolorów dla wybranego elementu
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HERO_ELEMENT_SWATCHES.forEach { swatch ->
                val hex = formatHexColor(swatch)
                val selected = activeRawArgb != 0 && (swatch and 0x00FFFFFF) == (activeRawArgb and 0x00FFFFFF)
                val dotColor = Color(swatch)
                val cd = stringResource(R.string.set_custom_preset_cd, hex)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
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
                            onApplyActive(swatch)
                        },
                ) {
                    if (selected) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = if (dotColor.luminance() > 0.45f) Color(0xFF101318) else Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // Suwak Barwa (Hue 0–359°)
        val hueLabel = stringResource(R.string.set_custom_hue)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(hueLabel, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text("${hue.toInt()}°", style = MaterialTheme.typography.labelMedium, color = activePreviewColor)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Brush.horizontalGradient(hueSpectrum)),
            )
            Slider(
                value = hue,
                onValueChange = { next ->
                    hue = next
                    onApplyActive(hsvToArgb(next, sat.coerceAtLeast(0.05f), 0.96f))
                },
                valueRange = 0f..359f,
                colors = SliderDefaults.colors(thumbColor = activePreviewColor, activeTrackColor = activePreviewColor),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = hueLabel },
            )
        }

        // Suwak Nasycenie (0–100%, pozwala też na czystą biel/platynę)
        val satLabel = stringResource(R.string.set_custom_sat)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(satLabel, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text("${(sat * 100f).toInt()}%", style = MaterialTheme.typography.labelMedium, color = activePreviewColor)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.hsv(hue, 0f, 0.94f), Color.hsv(hue, 1f, 0.96f)),
                        ),
                    ),
            )
            Slider(
                value = sat,
                onValueChange = { next ->
                    sat = next
                    onApplyActive(hsvToArgb(hue, next, 0.96f))
                },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(thumbColor = activePreviewColor, activeTrackColor = activePreviewColor),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = satLabel },
            )
        }

        // Własny kod HEX (#RRGGBB)
        OutlinedTextField(
            value = hexInput,
            onValueChange = { raw ->
                val trimmed = raw.take(7)
                hexInput = trimmed
                val parsed = parseHexColor(trimmed)
                hexError = parsed == null && trimmed.length >= 6
                if (parsed != null) onApplyActive(parsed)
            },
            singleLine = true,
            isError = hexError,
            label = { Text(stringResource(R.string.set_custom_hex_label)) },
            supportingText = if (hexError) ({ Text(stringResource(R.string.set_custom_hex_err)) }) else null,
            modifier = Modifier.fillMaxWidth(),
        )

        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (activeRawArgb != 0) {
                TextButton(onClick = { onApplyActive(0) }) {
                    Text(stringResource(R.string.hero_el_reset_one), maxLines = 1, softWrap = false)
                }
            }
            if (heroTitleColor != 0 || heroRingColor != 0 || heroAccentColor != 0) {
                OutlinedButton(onClick = onResetAll) {
                    Text(stringResource(R.string.hero_el_reset_all), maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
