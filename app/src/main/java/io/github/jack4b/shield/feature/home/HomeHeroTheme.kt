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
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.rgbToHsv

/** Gotowa para barw (główny + uzupełniający gradient) dla karty głównej Start „Pełna ochrona 4/4”. */
data class HeroColorPreset(
    val argb: Int,
    @StringRes val labelRes: Int,
    val secondaryArgb: Int,
)

val HERO_COLOR_PRESETS: List<HeroColorPreset> = listOf(
    HeroColorPreset(0, R.string.hero_preset_theme, 0),
    HeroColorPreset(0xFF38BDF8.toInt(), R.string.hero_preset_cyan, 0xFF6366F1.toInt()),
    HeroColorPreset(0xFF10B981.toInt(), R.string.hero_preset_emerald, 0xFF2DD4BF.toInt()),
    HeroColorPreset(0xFFF59E0B.toInt(), R.string.hero_preset_gold, 0xFFFB923C.toInt()),
    HeroColorPreset(0xFFF43F5E.toInt(), R.string.hero_preset_ruby, 0xFFFB7185.toInt()),
    HeroColorPreset(0xFFA855F7.toInt(), R.string.hero_preset_amethyst, 0xFFEC4899.toInt()),
    HeroColorPreset(0xFF84CC16.toInt(), R.string.hero_preset_lime, 0xFF22D3EE.toInt()),
    HeroColorPreset(0xFFE2E8F0.toInt(), R.string.hero_preset_platinum, 0xFF94A3B8.toInt()),
    HeroColorPreset(0xFF818CF8.toInt(), R.string.hero_preset_indigo, 0xFF38BDF8.toInt()),
)

/** Wyliczone, gwarantujące kontrast tokeny barwne karty Hero dla trybu ciemnego lub jasnego. */
data class ResolvedHeroColors(
    val primary: Color,
    val secondary: Color,
    val titleColor: Color,
    val glow: Color,
)

/**
 * Wylicza spójną parę kolorów dla pasków, pierścienia, poświaty i napisu „Pełna ochrona”.
 * Automatycznie dopasowuje jasność na jasnym motywie, żeby napis i paski zachowały kontrast ≥ 4,5:1.
 */
fun resolveHeroColors(
    heroAccentColor: Int,
    scheme: ColorScheme,
    tintTitle: Boolean,
): ResolvedHeroColors {
    val isDark = scheme.surface.luminance() < 0.5f
    if (heroAccentColor == 0) {
        val p = scheme.primary
        val s = scheme.tertiary
        return ResolvedHeroColors(
            primary = p,
            secondary = s,
            titleColor = if (tintTitle) p else scheme.onSurface,
            glow = p,
        )
    }
    val preset = HERO_COLOR_PRESETS.firstOrNull { it.argb == heroAccentColor }
    val rawPrimary = Color(heroAccentColor)
    val rawSecondary = if (preset != null && preset.secondaryArgb != 0) {
        Color(preset.secondaryArgb)
    } else {
        val (h, sat, _) = rgbToHsv(heroAccentColor)
        Color.hsv((h + 44f) % 360f, sat.coerceIn(0.45f, 0.90f), if (isDark) 0.96f else 0.70f)
    }
    val adjustedPrimary = tuneForSurface(rawPrimary, isDark)
    val adjustedSecondary = tuneForSurface(rawSecondary, isDark)
    return ResolvedHeroColors(
        primary = adjustedPrimary,
        secondary = adjustedSecondary,
        titleColor = if (tintTitle) adjustedPrimary else scheme.onSurface,
        glow = adjustedPrimary,
    )
}

private fun tuneForSurface(color: Color, isDark: Boolean): Color {
    val (h, s, v) = rgbToHsv(color.toArgb())
    return if (isDark) {
        // W trybie ciemnym podbijamy jasność bardzo ciemnych barw, zachowując neutralność platyny.
        if (s < 0.14f) Color.hsv(h, s, v.coerceAtLeast(0.84f))
        else Color.hsv(h, s.coerceIn(0.48f, 0.94f), v.coerceIn(0.76f, 0.98f))
    } else {
        // W trybie jasnym przyciemniamy jasne neony i platynę, by utrzymać wysoki kontrast na białym tle.
        if (s < 0.14f) Color.hsv(h, s.coerceAtLeast(0.08f), 0.30f)
        else Color.hsv(h, s.coerceIn(0.58f, 0.96f), v.coerceAtMost(0.62f))
    }
}

/**
 * Arkusz personalizacji karty głównej Start („Pełna ochrona 4/4”):
 * gotowe palety dual-tone, suwak własnego odcienia oraz przełącznik kolorowania napisu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HeroAppearanceSheet(
    heroAccentColor: Int,
    heroTintTitle: Boolean,
    onSelectColor: (Int) -> Unit,
    onTintTitle: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        HeroAppearanceContent(
            heroAccentColor = heroAccentColor,
            heroTintTitle = heroTintTitle,
            onSelectColor = onSelectColor,
            onTintTitle = onTintTitle,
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
    heroAccentColor: Int,
    heroTintTitle: Boolean,
    onSelectColor: (Int) -> Unit,
    onTintTitle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val resolved = resolveHeroColors(heroAccentColor, scheme, heroTintTitle)
    val initialHue = remember(heroAccentColor) {
        if (heroAccentColor == 0) rgbToHsv(scheme.primary.toArgb()).first else rgbToHsv(heroAccentColor).first
    }
    var sliderHue by remember(initialHue) { mutableFloatStateOf(initialHue) }

    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Icon(Icons.Rounded.Palette, null, tint = resolved.primary, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.hero_style_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.hero_style_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        // Podgląd na żywo napisu i 4 świecących pasków
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surfaceContainerHigh,
            border = BorderStroke(
                1.dp,
                Brush.linearGradient(listOf(resolved.primary.copy(alpha = 0.65f), resolved.secondary.copy(alpha = 0.35f))),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(resolved.glow.copy(alpha = 0.16f), Color.Transparent, resolved.secondary.copy(alpha = 0.12f)),
                        ),
                    )
                    .padding(Spacing.m),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TechLabel(stringResource(R.string.start_state_on), color = resolved.primary)
                        Text(
                            stringResource(R.string.start_title_full),
                            style = MaterialTheme.typography.titleLarge,
                            color = resolved.titleColor,
                        )
                    }
                    Text(
                        "4/4",
                        style = io.github.jack4b.shield.ui.theme.TechType.number,
                        color = resolved.primary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    repeat(4) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Brush.horizontalGradient(listOf(resolved.primary, resolved.secondary))),
                        )
                    }
                }
            }
        }

        // Gotowe palety dual-tone
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HERO_COLOR_PRESETS.forEach { preset ->
                val selected = heroAccentColor == preset.argb
                val swatchColors = if (preset.argb == 0) {
                    listOf(scheme.primary, scheme.tertiary)
                } else {
                    listOf(Color(preset.argb), Color(preset.secondaryArgb))
                }
                FilterChip(
                    selected = selected,
                    onClick = { onSelectColor(preset.argb) },
                    leadingIcon = {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(swatchColors))
                                .border(1.dp, scheme.outlineVariant, CircleShape),
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = if (swatchColors.first().luminance() > 0.55f) Color.Black else Color.White,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    },
                    label = { Text(stringResource(preset.labelRes), maxLines = 1, softWrap = false) },
                )
            }
        }

        // Suwak własnego odcienia (0..360°)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TechLabel(stringResource(R.string.hero_style_hue))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.hsv(0f, 0.85f, 0.95f),
                                Color.hsv(60f, 0.85f, 0.95f),
                                Color.hsv(120f, 0.85f, 0.95f),
                                Color.hsv(180f, 0.85f, 0.95f),
                                Color.hsv(240f, 0.85f, 0.95f),
                                Color.hsv(300f, 0.85f, 0.95f),
                                Color.hsv(360f, 0.85f, 0.95f),
                            ),
                        ),
                    ),
            )
            Slider(
                value = sliderHue,
                onValueChange = { h ->
                    sliderHue = h
                    onSelectColor(Color.hsv(h % 360f, 0.84f, 0.96f).toArgb())
                },
                valueRange = 0f..360f,
                colors = SliderDefaults.colors(
                    thumbColor = resolved.primary,
                    activeTrackColor = resolved.primary,
                ),
            )
        }

        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))

        // Przełącznik kolorowania napisu „Pełna ochrona”
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onTintTitle(!heroTintTitle) }
                .padding(vertical = 4.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.hero_style_tint_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.hero_style_tint_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Switch(checked = heroTintTitle, onCheckedChange = onTintTitle)
        }

        if (heroAccentColor != 0) {
            OutlinedButton(
                onClick = { onSelectColor(0) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.hero_style_reset), maxLines = 1, softWrap = false)
            }
        }
    }
}
