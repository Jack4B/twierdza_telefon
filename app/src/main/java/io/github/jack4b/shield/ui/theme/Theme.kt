package io.github.jack4b.shield.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalContext
import io.github.jack4b.shield.data.settings.DEFAULT_CUSTOM_ACCENT
import io.github.jack4b.shield.data.settings.ThemeMode
import io.github.jack4b.shield.data.settings.ThemePalette

@Composable
fun ShieldTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    palette: ThemePalette = ThemePalette.SAPPHIRE,
    dynamicColor: Boolean = false,
    customAccentColor: Int = DEFAULT_CUSTOM_ACCENT,
    amoledBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val context = LocalContext.current
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkSchemeFor(palette, customAccentColor)
        else -> lightSchemeFor(palette, customAccentColor)
    }
    val colorScheme = if (dark && amoledBlack) baseScheme.withAmoledBlack() else baseScheme
    CompositionLocalProvider(
        LocalStatusColors provides if (dark) DarkStatusColors else LightStatusColors,
        LocalMuted provides if (dark) DarkMuted else LightMuted,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ShieldTypography,
            shapes = ShieldShapes,
            content = content,
        )
    }
}

/** Dostęp do rozszerzeń design systemu: `ShieldTheme.status.danger`. */
object ShieldTheme {
    val status: StatusColors
        @Composable @ReadOnlyComposable get() = LocalStatusColors.current

    /** Przygaszony kolor etykiet technicznych. */
    val muted: androidx.compose.ui.graphics.Color
        @Composable @ReadOnlyComposable get() = LocalMuted.current
}
