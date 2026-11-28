package io.github.jack4b.shield.ui.navigation

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.unit.sp

/**
 * Etykieta dolnego paska: zawsze jedna linia. Przy 5 pozycjach, wąskim ekranie i dużej czcionce
 * „Ustawienia” nie mieści się — wtedy tekst lekko się zmniejsza zamiast łamać słowo.
 */
@Composable
fun NavLabel(text: String) {
    val style = LocalTextStyle.current
    val color = LocalContentColor.current
    BasicText(
        text = text,
        style = style,
        color = ColorProducer { color },
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}
