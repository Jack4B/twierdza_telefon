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

// WYGENEROWANE (harmonizacja z kolorem marki) — patrz docs/design-system.md.
internal val DarkStatusColors = StatusColors(
    safe = StatusColor(content = Color(0xFF61DCB0), container = Color(0xFF1B4F3D), onContainer = Color(0xFFB8EED6)),
    suspicious = StatusColor(content = Color(0xFFFFB86A), container = Color(0xFF623F14), onContainer = Color(0xFFFFDCBC)),
    danger = StatusColor(content = Color(0xFFFFB3B0), container = Color(0xFF842326), onContainer = Color(0xFFFFDAD8)),
    unknown = StatusColor(content = Color(0xFFBCC6E1), container = Color(0xFF3D475D), onContainer = Color(0xFFD8E2FE)),
)

internal val LightStatusColors = StatusColors(
    safe = StatusColor(content = Color(0xFF006C50), container = Color(0xFFCDF0DF), onContainer = Color(0xFF002116)),
    suspicious = StatusColor(content = Color(0xFF895200), container = Color(0xFFFFE3CA), onContainer = Color(0xFF2B1701)),
    danger = StatusColor(content = Color(0xFFB5242F), container = Color(0xFFFFE1E0), onContainer = Color(0xFF3B080B)),
    unknown = StatusColor(content = Color(0xFF545E75), container = Color(0xFFE0E8FF), onContainer = Color(0xFF111B2F)),
)

internal val LocalStatusColors = staticCompositionLocalOf { DarkStatusColors }
