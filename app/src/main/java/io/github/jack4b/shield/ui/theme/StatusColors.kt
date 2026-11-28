package io.github.jack4b.shield.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Para kolorów dla statusu: tekst/ikona + tło kontenera. */
@Immutable
data class StatusColor(val content: Color, val container: Color)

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

internal val DarkStatusColors = StatusColors(
    safe = StatusColor(Color(0xFF6FDCA4), Color(0xFF123A2A)),
    suspicious = StatusColor(Color(0xFFF5C451), Color(0xFF3D2F0C)),
    danger = StatusColor(Color(0xFFFF8A80), Color(0xFF4A1512)),
    unknown = StatusColor(Color(0xFF9EB3BF), Color(0xFF22303A)),
)

internal val LightStatusColors = StatusColors(
    safe = StatusColor(Color(0xFF146C43), Color(0xFFC2F0D6)),
    suspicious = StatusColor(Color(0xFF7A5900), Color(0xFFFFE08F)),
    danger = StatusColor(Color(0xFFB3261E), Color(0xFFFFDAD5)),
    unknown = StatusColor(Color(0xFF4D616C), Color(0xFFD6E4EC)),
)

internal val LocalStatusColors = staticCompositionLocalOf { DarkStatusColors }
