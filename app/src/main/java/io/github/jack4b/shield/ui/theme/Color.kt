package io.github.jack4b.shield.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.jack4b.shield.data.settings.DEFAULT_CUSTOM_ACCENT
import io.github.jack4b.shield.data.settings.ThemePalette

// System palet 1.4.0+: nowoczesny ciemny obsydian + elektryczny szafir jako domyślna paleta (bez zieleni),
// oraz opcjonalne palety Ametyst, Bursztyn, Morski i Własny kolor (3.4.0). Kontrasty WCAG ≥ 4,5:1.

internal val ShieldDarkColors = darkSchemeFor(ThemePalette.SAPPHIRE)
internal val ShieldLightColors = lightSchemeFor(ThemePalette.SAPPHIRE)

/** 12 dobranych, żywych presetów dla palety „Własny kolor” (pełny kanał alfa ARGB). */
val CUSTOM_ACCENT_PRESETS: List<Int> = listOf(
    0xFFEF4444.toInt(), // Karmazyn
    0xFFF97316.toInt(), // Koral / Pomarańcz
    0xFFF59E0B.toInt(), // Złoto
    0xFF84CC16.toInt(), // Limonka
    0xFF10B981.toInt(), // Szmaragd
    0xFF06B6D4.toInt(), // Cyjan
    0xFF38BDF8.toInt(), // Błękit
    0xFF3B82F6.toInt(), // Kobalt
    0xFF6366F1.toInt(), // Indygo
    0xFFA855F7.toInt(), // Fiolet
    0xFFEC4899.toInt(), // Fuksja / Malina
    0xFFF43F5E.toInt(), // Róż / Rubin
)

/** Podglądowe kolory palety (główny + uzupełniający) do kafelków wyboru w Ustawieniach → Wygląd. */
fun paletteSwatches(palette: ThemePalette, customAccent: Int = DEFAULT_CUSTOM_ACCENT): Pair<Color, Color> = when (palette) {
    ThemePalette.SAPPHIRE -> Color(0xFF63A0FF) to Color(0xFFA78BFA)
    ThemePalette.AMETHYST -> Color(0xFFA78BFA) to Color(0xFF5CC8FF)
    ThemePalette.EMBER -> Color(0xFFF5B041) to Color(0xFF63A0FF)
    ThemePalette.TEAL -> Color(0xFF5ED6C3) to Color(0xFF9FB8CC)
    ThemePalette.CUSTOM -> {
        val (h, s, _) = rgbToHsv(customAccent)
        Color.hsv(h, s.coerceIn(0.45f, 0.92f), 0.96f) to Color.hsv((h + 52f) % 360f, 0.62f, 0.94f)
    }
}

internal fun darkSchemeFor(palette: ThemePalette, customAccent: Int = DEFAULT_CUSTOM_ACCENT): ColorScheme = when (palette) {
    ThemePalette.SAPPHIRE -> darkColorScheme(
        primary = Color(0xFF63A0FF),
        onPrimary = Color(0xFF031A3F),
        primaryContainer = Color(0xFF13274A),
        onPrimaryContainer = Color(0xFFD6E6FF),
        inversePrimary = Color(0xFF2456D3),
        secondary = Color(0xFF9FB4D6),
        onSecondary = Color(0xFF0C1F3B),
        secondaryContainer = Color(0xFF1A253A),
        onSecondaryContainer = Color(0xFFD8E4F8),
        tertiary = Color(0xFFA78BFA),
        onTertiary = Color(0xFF210B4F),
        tertiaryContainer = Color(0xFF281D4A),
        onTertiaryContainer = Color(0xFFE5DBFF),
        background = Color(0xFF080B12),
        onBackground = Color(0xFFEDF1FA),
        surface = Color(0xFF080B12),
        onSurface = Color(0xFFEDF1FA),
        surfaceVariant = Color(0xFF1D2638),
        onSurfaceVariant = Color(0xFFA6B4CE),
        surfaceTint = Color(0xFF63A0FF),
        inverseSurface = Color(0xFFEDF1FA),
        inverseOnSurface = Color(0xFF161D2B),
        error = Color(0xFFFF7A85),
        onError = Color(0xFF4A0A12),
        errorContainer = Color(0xFF3A1820),
        onErrorContainer = Color(0xFFFFD4D8),
        outline = Color(0xFF697A98),
        outlineVariant = Color(0xFF222E44),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF273452),
        surfaceContainer = Color(0xFF111724),
        surfaceContainerHigh = Color(0xFF171F30),
        surfaceContainerHighest = Color(0xFF1F2940),
        surfaceContainerLow = Color(0xFF0D111B),
        surfaceContainerLowest = Color(0xFF05070C),
        surfaceDim = Color(0xFF080B12),
    )

    ThemePalette.AMETHYST -> darkColorScheme(
        primary = Color(0xFFA78BFA),
        onPrimary = Color(0xFF210B4F),
        primaryContainer = Color(0xFF271C47),
        onPrimaryContainer = Color(0xFFE9DFFF),
        inversePrimary = Color(0xFF6B40D8),
        secondary = Color(0xFF9FB8D8),
        onSecondary = Color(0xFF0E213A),
        secondaryContainer = Color(0xFF1C2538),
        onSecondaryContainer = Color(0xFFD9E6F7),
        tertiary = Color(0xFF5CC8FF),
        onTertiary = Color(0xFF002D45),
        tertiaryContainer = Color(0xFF113147),
        onTertiaryContainer = Color(0xFFCDEEFF),
        background = Color(0xFF090A12),
        onBackground = Color(0xFFEEEFFA),
        surface = Color(0xFF090A12),
        onSurface = Color(0xFFEEEFFA),
        surfaceVariant = Color(0xFF212236),
        onSurfaceVariant = Color(0xFFACAEC9),
        surfaceTint = Color(0xFFA78BFA),
        inverseSurface = Color(0xFFEEEFFA),
        inverseOnSurface = Color(0xFF1A1B29),
        error = Color(0xFFFF7A85),
        onError = Color(0xFF4A0A12),
        errorContainer = Color(0xFF3A1820),
        onErrorContainer = Color(0xFFFFD4D8),
        outline = Color(0xFF6E7191),
        outlineVariant = Color(0xFF272940),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF2C2D47),
        surfaceContainer = Color(0xFF121320),
        surfaceContainerHigh = Color(0xFF191A2B),
        surfaceContainerHighest = Color(0xFF22243A),
        surfaceContainerLow = Color(0xFF0E0F1A),
        surfaceContainerLowest = Color(0xFF06060C),
        surfaceDim = Color(0xFF090A12),
    )

    ThemePalette.EMBER -> darkColorScheme(
        primary = Color(0xFFF5B041),
        onPrimary = Color(0xFF3A2200),
        primaryContainer = Color(0xFF382710),
        onPrimaryContainer = Color(0xFFFFE4B5),
        inversePrimary = Color(0xFF9A5D00),
        secondary = Color(0xFFB3BCCB),
        onSecondary = Color(0xFF1C222D),
        secondaryContainer = Color(0xFF232833),
        onSecondaryContainer = Color(0xFFDFE5EE),
        tertiary = Color(0xFF63A0FF),
        onTertiary = Color(0xFF031A3F),
        tertiaryContainer = Color(0xFF13274A),
        onTertiaryContainer = Color(0xFFD6E6FF),
        background = Color(0xFF0B0C10),
        onBackground = Color(0xFFF0EFEA),
        surface = Color(0xFF0B0C10),
        onSurface = Color(0xFFF0EFEA),
        surfaceVariant = Color(0xFF23262E),
        onSurfaceVariant = Color(0xFFB4B6BE),
        surfaceTint = Color(0xFFF5B041),
        inverseSurface = Color(0xFFF0EFEA),
        inverseOnSurface = Color(0xFF1D1F25),
        error = Color(0xFFFF7A7A),
        onError = Color(0xFF4A0A0F),
        errorContainer = Color(0xFF3A1A1E),
        onErrorContainer = Color(0xFFFFD2D2),
        outline = Color(0xFF747885),
        outlineVariant = Color(0xFF2A2D36),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF313540),
        surfaceContainer = Color(0xFF14161C),
        surfaceContainerHigh = Color(0xFF1B1E26),
        surfaceContainerHighest = Color(0xFF242832),
        surfaceContainerLow = Color(0xFF101217),
        surfaceContainerLowest = Color(0xFF07080B),
        surfaceDim = Color(0xFF0B0C10),
    )

    ThemePalette.TEAL -> darkColorScheme(
        primary = Color(0xFF5ED6C3),
        onPrimary = Color(0xFF00382F),
        primaryContainer = Color(0xFF17302B),
        onPrimaryContainer = Color(0xFFA9F0E3),
        inversePrimary = Color(0xFF00695B),
        secondary = Color(0xFF9FB8CC),
        onSecondary = Color(0xFF0D2433),
        secondaryContainer = Color(0xFF1F2A35),
        onSecondaryContainer = Color(0xFFD3E2EE),
        tertiary = Color(0xFFF2B84B),
        onTertiary = Color(0xFF3F2A00),
        tertiaryContainer = Color(0xFF3A2D14),
        onTertiaryContainer = Color(0xFFFFDDA0),
        background = Color(0xFF0B0E12),
        onBackground = Color(0xFFE8EDF2),
        surface = Color(0xFF0B0E12),
        onSurface = Color(0xFFE8EDF2),
        surfaceVariant = Color(0xFF1F2832),
        onSurfaceVariant = Color(0xFFA9B4C2),
        surfaceTint = Color(0xFF5ED6C3),
        inverseSurface = Color(0xFFE8EDF2),
        inverseOnSurface = Color(0xFF1A1F26),
        error = Color(0xFFFF7A7A),
        onError = Color(0xFF4A0A0F),
        errorContainer = Color(0xFF3A1A1E),
        onErrorContainer = Color(0xFFFFD2D2),
        outline = Color(0xFF687587),
        outlineVariant = Color(0xFF232A34),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF252C36),
        surfaceContainer = Color(0xFF12161C),
        surfaceContainerHigh = Color(0xFF171C24),
        surfaceContainerHighest = Color(0xFF1F2832),
        surfaceContainerLow = Color(0xFF0F1318),
        surfaceContainerLowest = Color(0xFF07090C),
        surfaceDim = Color(0xFF0B0E12),
    )

    ThemePalette.CUSTOM -> customSchemeFromSeed(customAccent, dark = true)
}

internal fun lightSchemeFor(palette: ThemePalette, customAccent: Int = DEFAULT_CUSTOM_ACCENT): ColorScheme = when (palette) {
    ThemePalette.SAPPHIRE -> lightColorScheme(
        primary = Color(0xFF2456D3),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDAE6FF),
        onPrimaryContainer = Color(0xFF061E54),
        inversePrimary = Color(0xFF63A0FF),
        secondary = Color(0xFF4A5D7A),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDEE6F3),
        onSecondaryContainer = Color(0xFF0E1D33),
        tertiary = Color(0xFF6D42E0),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFEAE2FF),
        onTertiaryContainer = Color(0xFF220A63),
        background = Color(0xFFF3F6FC),
        onBackground = Color(0xFF101624),
        surface = Color(0xFFF3F6FC),
        onSurface = Color(0xFF101624),
        surfaceVariant = Color(0xFFE2E7F2),
        onSurfaceVariant = Color(0xFF444F63),
        surfaceTint = Color(0xFF2456D3),
        inverseSurface = Color(0xFF252D3D),
        inverseOnSurface = Color(0xFFEEF2F9),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF6E7A91),
        outlineVariant = Color(0xFFD5DFEE),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFF9FBFF),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFEDF2FA),
        surfaceContainerHighest = Color(0xFFE3EAF5),
        surfaceContainerLow = Color(0xFFF8FAFF),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFDCE3F0),
    )

    ThemePalette.AMETHYST -> lightColorScheme(
        primary = Color(0xFF6B40D8),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFEAE1FF),
        onPrimaryContainer = Color(0xFF21095C),
        inversePrimary = Color(0xFFA78BFA),
        secondary = Color(0xFF4E5C78),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE0E6F2),
        onSecondaryContainer = Color(0xFF111C33),
        tertiary = Color(0xFF006694),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFCDEEFF),
        onTertiaryContainer = Color(0xFF001E2E),
        background = Color(0xFFF5F4FB),
        onBackground = Color(0xFF141321),
        surface = Color(0xFFF5F4FB),
        onSurface = Color(0xFF141321),
        surfaceVariant = Color(0xFFE5E3F2),
        onSurfaceVariant = Color(0xFF494861),
        surfaceTint = Color(0xFF6B40D8),
        inverseSurface = Color(0xFF2A293B),
        inverseOnSurface = Color(0xFFF0EFFA),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF74728F),
        outlineVariant = Color(0xFFD8D5EA),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFFAF9FF),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFEFEFF9),
        surfaceContainerHighest = Color(0xFFE6E4F4),
        surfaceContainerLow = Color(0xFFF9F8FE),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFDFDDEC),
    )

    ThemePalette.EMBER -> lightColorScheme(
        primary = Color(0xFF9A5D00),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDFB3),
        onPrimaryContainer = Color(0xFF2E1900),
        inversePrimary = Color(0xFFF5B041),
        secondary = Color(0xFF535B6B),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE1E5ED),
        onSecondaryContainer = Color(0xFF161B26),
        tertiary = Color(0xFF2456D3),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFDAE6FF),
        onTertiaryContainer = Color(0xFF061E54),
        background = Color(0xFFF7F6F3),
        onBackground = Color(0xFF181715),
        surface = Color(0xFFF7F6F3),
        onSurface = Color(0xFF181715),
        surfaceVariant = Color(0xFFEAE7E0),
        onSurfaceVariant = Color(0xFF524F49),
        surfaceTint = Color(0xFF9A5D00),
        inverseSurface = Color(0xFF2E2C28),
        inverseOnSurface = Color(0xFFF5F3EE),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF7D7970),
        outlineVariant = Color(0xFFDCD8CE),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFFDFCF9),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFF2F0EA),
        surfaceContainerHighest = Color(0xFFE9E6DE),
        surfaceContainerLow = Color(0xFFFAF9F5),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFE2DFD7),
    )

    ThemePalette.TEAL -> lightColorScheme(
        primary = Color(0xFF00695B),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCDEFE8),
        onPrimaryContainer = Color(0xFF00201B),
        inversePrimary = Color(0xFF5ED6C3),
        secondary = Color(0xFF4C6272),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDCE6EE),
        onSecondaryContainer = Color(0xFF0B1E2A),
        tertiary = Color(0xFF845400),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFE3B5),
        onTertiaryContainer = Color(0xFF2A1800),
        background = Color(0xFFF3F5F8),
        onBackground = Color(0xFF12161C),
        surface = Color(0xFFF3F5F8),
        onSurface = Color(0xFF12161C),
        surfaceVariant = Color(0xFFE1E6EC),
        onSurfaceVariant = Color(0xFF47515E),
        surfaceTint = Color(0xFF00695B),
        inverseSurface = Color(0xFF2A3038),
        inverseOnSurface = Color(0xFFEEF1F5),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF737E8C),
        outlineVariant = Color(0xFFD4DAE2),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFF8FAFC),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFEEF1F5),
        surfaceContainerHighest = Color(0xFFE4E8EE),
        surfaceContainerLow = Color(0xFFF8FAFC),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFDDE2E8),
    )

    ThemePalette.CUSTOM -> customSchemeFromSeed(customAccent, dark = false)
}

/** Nakłada czystą czerń OLED (#000000) na tła w ciemnym motywie przy zachowaniu kontrastu kart i akcentów. */
internal fun ColorScheme.withAmoledBlack(): ColorScheme = copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceDim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF060609),
    surfaceContainer = Color(0xFF0C0C11),
    surfaceContainerHigh = Color(0xFF14141C),
    surfaceContainerHighest = Color(0xFF1C1C26),
    surfaceBright = Color(0xFF22222E),
    outlineVariant = Color(0xFF20202C),
)

/**
 * Generuje harmonijną paletę Material 3 (ciemną albo jasną) z dowolnego koloru ARGB.
 * Czysta matematyka HSV + dobór kontrastowego tekstu wg luminancji (bez zewnętrznych bibliotek).
 */
internal fun customSchemeFromSeed(seedArgb: Int, dark: Boolean): ColorScheme {
    val (h, rawS, _) = rgbToHsv(seedArgb)
    val s = rawS.coerceIn(0.45f, 0.92f)
    val secH = (h + 24f) % 360f
    val terH = (h + 56f) % 360f
    return if (dark) {
        val primary = Color.hsv(h, s.coerceAtMost(0.84f), 0.96f)
        val onPrimary = if (primary.luminance() > 0.36f) Color.hsv(h, 0.85f, 0.14f) else Color(0xFFFFFFFF)
        val primaryContainer = Color.hsv(h, (s * 0.72f).coerceIn(0.32f, 0.70f), 0.27f)
        val onPrimaryContainer = Color.hsv(h, (s * 0.22f).coerceIn(0.08f, 0.24f), 0.97f)
        val secondary = Color.hsv(secH, 0.30f, 0.82f)
        val onSecondary = if (secondary.luminance() > 0.36f) Color.hsv(secH, 0.70f, 0.16f) else Color(0xFFFFFFFF)
        val tertiary = Color.hsv(terH, 0.56f, 0.94f)
        val onTertiary = if (tertiary.luminance() > 0.36f) Color.hsv(terH, 0.80f, 0.16f) else Color(0xFFFFFFFF)
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = Color.hsv(h, s, 0.54f),
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = Color.hsv(secH, 0.34f, 0.22f),
            onSecondaryContainer = Color.hsv(secH, 0.14f, 0.94f),
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = Color.hsv(terH, 0.48f, 0.26f),
            onTertiaryContainer = Color.hsv(terH, 0.18f, 0.96f),
            background = Color.hsv(h, 0.22f, 0.06f),
            onBackground = Color(0xFFEDF1FA),
            surface = Color.hsv(h, 0.22f, 0.06f),
            onSurface = Color(0xFFEDF1FA),
            surfaceVariant = Color.hsv(h, 0.24f, 0.19f),
            onSurfaceVariant = Color.hsv(h, 0.14f, 0.78f),
            surfaceTint = primary,
            inverseSurface = Color(0xFFEDF1FA),
            inverseOnSurface = Color(0xFF161A22),
            error = Color(0xFFFF7A85),
            onError = Color(0xFF4A0A12),
            errorContainer = Color(0xFF3A1820),
            onErrorContainer = Color(0xFFFFD4D8),
            outline = Color.hsv(h, 0.18f, 0.56f),
            outlineVariant = Color.hsv(h, 0.26f, 0.24f),
            scrim = Color(0xFF000000),
            surfaceBright = Color.hsv(h, 0.24f, 0.27f),
            surfaceContainer = Color.hsv(h, 0.24f, 0.12f),
            surfaceContainerHigh = Color.hsv(h, 0.24f, 0.16f),
            surfaceContainerHighest = Color.hsv(h, 0.24f, 0.21f),
            surfaceContainerLow = Color.hsv(h, 0.22f, 0.09f),
            surfaceContainerLowest = Color.hsv(h, 0.22f, 0.04f),
            surfaceDim = Color.hsv(h, 0.22f, 0.06f),
        )
    } else {
        val primary = Color.hsv(h, s.coerceIn(0.55f, 0.92f), 0.56f)
        val onPrimary = if (primary.luminance() > 0.48f) Color.hsv(h, 0.85f, 0.12f) else Color(0xFFFFFFFF)
        val primaryContainer = Color.hsv(h, (s * 0.26f).coerceIn(0.12f, 0.30f), 0.95f)
        val onPrimaryContainer = Color.hsv(h, 0.80f, 0.22f)
        val secondary = Color.hsv(secH, 0.34f, 0.44f)
        val tertiary = Color.hsv(terH, 0.62f, 0.50f)
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = Color.hsv(h, s.coerceAtMost(0.80f), 0.94f),
            secondary = secondary,
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color.hsv(secH, 0.14f, 0.93f),
            onSecondaryContainer = Color.hsv(secH, 0.55f, 0.20f),
            tertiary = tertiary,
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color.hsv(terH, 0.22f, 0.95f),
            onTertiaryContainer = Color.hsv(terH, 0.72f, 0.22f),
            background = Color.hsv(h, 0.04f, 0.97f),
            onBackground = Color(0xFF12161E),
            surface = Color.hsv(h, 0.04f, 0.97f),
            onSurface = Color(0xFF12161E),
            surfaceVariant = Color.hsv(h, 0.08f, 0.91f),
            onSurfaceVariant = Color(0xFF475060),
            surfaceTint = primary,
            inverseSurface = Color(0xFF262B36),
            inverseOnSurface = Color(0xFFF1F3F8),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            outline = Color(0xFF727C8E),
            outlineVariant = Color.hsv(h, 0.08f, 0.86f),
            scrim = Color(0xFF000000),
            surfaceBright = Color(0xFFFAFBFF),
            surfaceContainer = Color(0xFFFFFFFF),
            surfaceContainerHigh = Color.hsv(h, 0.05f, 0.94f),
            surfaceContainerHighest = Color.hsv(h, 0.07f, 0.90f),
            surfaceContainerLow = Color(0xFFFAFBFF),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceDim = Color.hsv(h, 0.06f, 0.89f),
        )
    }
}

/** Konwersja ARGB → HSV (hue 0..360, saturation 0..1, value 0..1) w czystym Kotlinie. */
fun rgbToHsv(argb: Int): Triple<Float, Float, Float> {
    val r = ((argb ushr 16) and 0xFF) / 255f
    val g = ((argb ushr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val h = when {
        delta == 0f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val s = if (max == 0f) 0f else delta / max
    return Triple(h, s, max)
}

/** Konwersja HSV (hue 0..360, sat 0..1, val 0..1) → pełny ARGB Int. */
fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
    val c = Color.hsv(hue.coerceIn(0f, 360f) % 360f, saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f))
    val r = (c.red * 255f + 0.5f).toInt().coerceIn(0, 255)
    val g = (c.green * 255f + 0.5f).toInt().coerceIn(0, 255)
    val b = (c.blue * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

/** Parsuje ciąg HEX typu `#EC4899` lub `EC4899` na pełny ARGB Int (null jeśli błędny). */
fun parseHexColor(input: String): Int? {
    val clean = input.trim().removePrefix("#").uppercase()
    if (clean.length != 6 || clean.any { it !in '0'..'9' && it !in 'A'..'F' }) return null
    val rgb = clean.toIntOrNull(16) ?: return null
    return (0xFF shl 24) or rgb
}

/** Formatuje ARGB Int jako `#RRGGBB`. */
fun formatHexColor(argb: Int): String = String.format("#%06X", argb and 0x00FFFFFF)

