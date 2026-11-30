package io.github.jack4b.shield.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.TechType
import androidx.compose.foundation.BorderStroke
import io.github.jack4b.shield.ui.theme.StatusColor

/** Kolory akcentu kafelków poza statusami: role M3 w tym samym kształcie co [StatusColor]. */
object TileAccents {
    val primary: StatusColor
        @Composable get() = MaterialTheme.colorScheme.let { StatusColor(it.primary, it.primaryContainer, it.onPrimaryContainer) }
    val secondary: StatusColor
        @Composable get() = MaterialTheme.colorScheme.let { StatusColor(it.secondary, it.secondaryContainer, it.onSecondaryContainer) }
    val tertiary: StatusColor
        @Composable get() = MaterialTheme.colorScheme.let { StatusColor(it.tertiary, it.tertiaryContainer, it.onTertiaryContainer) }
    val safe: StatusColor @Composable get() = ShieldTheme.status.safe
    val warn: StatusColor @Composable get() = ShieldTheme.status.suspicious
    val danger: StatusColor @Composable get() = ShieldTheme.status.danger
    val neutral: StatusColor @Composable get() = ShieldTheme.status.unknown
}

/**
 * Kafelek szybkiej akcji: ikona w kolorze akcentu, tytuł i krótki stan na żywo („Dziś: 7 863”).
 * Delikatny gradient w kolorze akcentu. Szeroki kafelek — ikona obok tekstu (niski),
 * wąski / duża czcionka — ikona nad tekstem (bez łamania słów).
 */
@Composable
fun ActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    accent: StatusColor,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.then(if (enabled) Modifier else Modifier.alpha(0.5f)),
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier
                .background(Brush.linearGradient(0f to accent.container.copy(alpha = 0.45f), 0.7f to surface))
                .heightIn(min = 72.dp),
        ) {
            val texts: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    subtitle?.let { Text(it, style = TechType.value, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            val width = LocalTileWidth.current
            if (width == Dp.Unspecified || fits(width, 190.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    IconBubble(icon, container = accent.container, content = accent.content, size = 36)
                    texts()
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                    IconBubble(icon, container = accent.container, content = accent.content, size = 36)
                    texts()
                }
            }
        }
    }
}

/** Kafelek z liczbą — działa jak filtr (zaznaczony = wypełniony kolorem akcentu). */
@Composable
fun CountTile(
    icon: ImageVector,
    count: String,
    label: String,
    accent: StatusColor,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = if (selected) accent.container else MaterialTheme.colorScheme.surfaceContainer
    val content = if (selected) accent.onContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = color,
        contentColor = content,
        border = BorderStroke(1.dp, if (selected) accent.content.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.semantics {
            this.selected = selected
            role = Role.Tab
        },
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, Modifier.size(20.dp), tint = if (selected) content else accent.content)
                Text(count, style = TechType.number, maxLines = 1, softWrap = false)
            }
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) content else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Szerokość kafelka z [TileGrid] — kafelek wybiera układ bez własnego pomiaru (równe wysokości przez IntrinsicSize). */
internal val LocalTileWidth = compositionLocalOf { Dp.Unspecified }

/** Siatka kafelków o równej wysokości w wierszu. [columns] = null → 2, a od [wideColumnsFrom] — [wideColumns]. */
@Composable
fun TileGrid(
    tiles: List<@Composable (Modifier) -> Unit>,
    columns: Int = 2,
    modifier: Modifier = Modifier,
    wideColumns: Int = columns,
    wideColumnsFrom: Dp = Dp.Infinity,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cols = if (maxWidth >= wideColumnsFrom) wideColumns else columns
        val gap = Spacing.tileGap
        val tileWidth = (maxWidth - gap * (cols - 1)) / cols
        CompositionLocalProvider(LocalTileWidth provides tileWidth) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
                tiles.chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.height(IntrinsicSize.Max)) {
                        row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/**
 * Licznik dnia (Start): techniczna etykieta z kropką stanu, duża liczba i podpis. Cały kafelek prowadzi do szczegółów.
 */
@Composable
fun CounterTile(
    label: String,
    value: String,
    caption: String,
    dot: androidx.compose.ui.graphics.Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Liczba (mono) albo krótki tekst, np. „22:00–7:00” / „Wyłączony” (wtedy styl tytułu, z zawijaniem). */
    textValue: Boolean = false,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TechLabel(label, Modifier.weight(1f))
                dot?.let { androidx.compose.foundation.layout.Box(Modifier.size(8.dp).background(it, androidx.compose.foundation.shape.CircleShape)) }
            }
            if (textValue) {
                Text(value, style = MaterialTheme.typography.titleMedium, color = valueColor)
            } else {
                Text(value, style = TechType.number, color = valueColor, maxLines = 1, softWrap = false)
            }
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Kwadratowa szybka akcja: ikona w kolorze akcentu nad krótką etykietą. */
@Composable
fun QuickTile(
    icon: ImageVector,
    label: String,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            modifier = Modifier.heightIn(min = 76.dp).padding(horizontal = 6.dp, vertical = 12.dp),
        ) {
            Icon(icon, null, Modifier.size(24.dp), tint = accent)
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
