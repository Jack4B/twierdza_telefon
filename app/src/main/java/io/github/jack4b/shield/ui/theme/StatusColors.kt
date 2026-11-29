package io.github.jack4b.shield.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Kolory statusu (jak "custom colors" w Material Theme Builder):
 * [content] — ikona/tekst na zwykłym tle, [container] — tło wyróżnienia, [onContainer] — tekst na tym tle.
 */
@Immutable
data class StatusColor(val content: Color, val container: Color, val onContainer: Color)

/**
 * Semantyczne kolory statusów. Celowo NIE podlegają dynamic color —
 * "czerwone = niebezpieczne" musi wyglądać tak samo niezależnie od tapety.
 */
@Immutable
data class StatusColors(
    val safe: StatusColor,
    val suspicious: StatusColor,
    val danger: StatusColor,
    val unknown: StatusColor,
)

// Paleta techniczna (0.32) — dobrana ręcznie do grafitu; czerwień, bursztyn i zieleń bez harmonizacji z akcentem.
internal val DarkStatusColors = StatusColors(
    safe = StatusColor(content = Color(0xFF57D68D), container = Color(0xFF143326), onContainer = Color(0xFFBFF2D3)),
    suspicious = StatusColor(content = Color(0xFFF2B84B), container = Color(0xFF3A2D14), onContainer = Color(0xFFFFDDA0)),
    danger = StatusColor(content = Color(0xFFFF8A8A), container = Color(0xFF3A1A1E), onContainer = Color(0xFFFFD2D2)),
    unknown = StatusColor(content = Color(0xFFA9B4C2), container = Color(0xFF1F2832), onContainer = Color(0xFFDCE3EB)),
)

internal val LightStatusColors = StatusColors(
    safe = StatusColor(content = Color(0xFF0F7A45), container = Color(0xFFD3F2E0), onContainer = Color(0xFF00210F)),
    suspicious = StatusColor(content = Color(0xFF8A5600), container = Color(0xFFFFE3B5), onContainer = Color(0xFF2A1800)),
    danger = StatusColor(content = Color(0xFFB3261E), container = Color(0xFFFFDAD6), onContainer = Color(0xFF410002)),
    unknown = StatusColor(content = Color(0xFF4F5B69), container = Color(0xFFE1E6EC), onContainer = Color(0xFF12161C)),
)

/** Przygaszony tekst etykiet technicznych (mono, wersaliki) — ciemniejszy niż onSurfaceVariant, nadal ≥ 4,5:1. */
internal val DarkMuted = Color(0xFF8B97A6)
internal val LightMuted = Color(0xFF5E6A78)
internal val LocalMuted = staticCompositionLocalOf { DarkMuted }

internal val LocalStatusColors = staticCompositionLocalOf { DarkStatusColors }
