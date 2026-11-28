package io.github.jack4b.shield.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.jack4b.shield.ui.theme.SegmentShapes

/** Wewnątrz [GroupCard] wiersze rysują własne tło (segmenty), poza nim — są przezroczyste. */
internal val LocalInGroup = compositionLocalOf { false }

/**
 * Lista segmentowa (styl ustawień Androida 16): każdy element to osobny kafelek,
 * 2 dp przerwy, duży promień na zewnątrz grupy, mały między kafelkami.
 */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(SegmentShapes.gap),
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(SegmentShapes.outer)),
    ) {
        CompositionLocalProvider(LocalInGroup provides true) { content() }
    }
}

/** Dowolna treść jako kafelek grupy (np. przełącznik segmentowy, formularz). */
@Composable
fun GroupItem(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(io.github.jack4b.shield.ui.theme.Spacing.m),
        modifier = Modifier.fillMaxWidth().segmentBackground().then(modifier),
        content = content,
    )
}

/** Separator nie jest już potrzebny — przerwę między kafelkami robi [GroupCard]. Zostaje dla zgodności. */
@Composable
fun GroupDivider() = Unit

@Composable
internal fun Modifier.segmentBackground(): Modifier =
    if (LocalInGroup.current) {
        this.clip(RoundedCornerShape(SegmentShapes.inner)).background(MaterialTheme.colorScheme.surfaceContainer)
    } else {
        this
    }

/** Wiersz z przełącznikiem — cały wiersz jest klikalny (duży cel dotyku). */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        leading = icon?.let { { IconBubble(it, size = 40) } },
        trailing = { Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled) },
        modifier = Modifier.clickable(enabled = enabled) { onCheckedChange(!checked) },
    )
}
