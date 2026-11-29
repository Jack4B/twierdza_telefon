package io.github.jack4b.shield.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.jack4b.shield.R

// Wygląd techniczny (0.32): nagłówki Space Grotesk, liczby / adresy / etykiety JetBrains Mono (oba OFL 1.1,
// pliki zmiennej grubości w res/font, razem ~320 KB), treść systemowym Roboto.

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) =
    Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val SpaceGrotesk = FontFamily(
    variable(R.font.space_grotesk, 400),
    variable(R.font.space_grotesk, 500),
    variable(R.font.space_grotesk, 600),
    variable(R.font.space_grotesk, 700),
)

val JetBrainsMono = FontFamily(
    variable(R.font.jetbrains_mono, 400),
    variable(R.font.jetbrains_mono, 500),
    variable(R.font.jetbrains_mono, 600),
    variable(R.font.jetbrains_mono, 700),
)

private val base = Typography()

private fun TextStyle.grotesk(weight: FontWeight = FontWeight.SemiBold) =
    copy(fontFamily = SpaceGrotesk, fontWeight = weight, letterSpacing = (-0.2).sp)

internal val ShieldTypography = Typography(
    displayLarge = base.displayLarge.grotesk(FontWeight.Bold),
    displayMedium = base.displayMedium.grotesk(FontWeight.Bold),
    displaySmall = base.displaySmall.grotesk(FontWeight.Bold),
    headlineLarge = base.headlineLarge.grotesk(FontWeight.Bold),
    headlineMedium = base.headlineMedium.grotesk(FontWeight.Bold),
    headlineSmall = base.headlineSmall.grotesk(FontWeight.Bold),
    titleLarge = base.titleLarge.grotesk(),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.2.sp),
    bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.15.sp),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.SemiBold),
)

/** URL-e i numery telefonów — łatwiej wyłapać podmienione znaki. */
val MonoStyle = TextStyle(fontFamily = JetBrainsMono, fontSize = 14.sp, lineHeight = 20.sp, fontFeatureSettings = "tnum")

/** Style techniczne poza skalą M3. */
object TechType {
    /** Etykieta sekcji / pola: mono, wersaliki (wielkość liter zmienia [io.github.jack4b.shield.ui.components.TechLabel]). */
    val label = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.8.sp,
    )

    /** Duża liczba w kafelku (cyfry tabelaryczne — kolumny się nie „skaczą”). */
    val number = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontFeatureSettings = "tnum",
    )

    /** Mała liczba / wartość techniczna w wierszu (np. „2 dziś · 4 reguły”). */
    val value = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    )
}
