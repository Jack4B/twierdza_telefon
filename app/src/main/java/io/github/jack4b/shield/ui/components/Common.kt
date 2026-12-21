package io.github.jack4b.shield.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.TechType
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import java.util.Locale
import io.github.jack4b.shield.ui.theme.Spacing

/** Nagłówek sekcji: techniczna etykieta (mono, wersaliki), wyrównana do krawędzi kafelków. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    TechLabel(
        text = text,
        modifier = modifier.padding(start = Spacing.xs, top = Spacing.l, bottom = Spacing.xs).semantics { heading() },
    )
}

/** Etykieta techniczna: JetBrains Mono 11 sp, wersaliki, przygaszony kolor. */
@Composable
fun TechLabel(text: String, modifier: Modifier = Modifier, color: Color = ShieldTheme.muted) {
    Text(
        text = text.uppercase(Locale.getDefault()),
        style = TechType.label,
        color = color,
        modifier = modifier,
    )
}

/** Ikona w zaokrąglonym kwadracie — spójny "avatar" dla modułów, serwisów i wpisów historii. */
@Composable
fun IconBubble(
    icon: ImageVector,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    size: Int = 44,
) {
    Surface(shape = RoundedCornerShape((size * 0.3f).dp), color = container, contentColor = content, modifier = Modifier.size(size.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size((size * 0.5f).dp))
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = modifier.fillMaxWidth().padding(Spacing.xxxl),
    ) {
        IconBubble(icon, size = 72)
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** URL w monospace z pogrubionym hostem — łatwo wyłapać podmienione znaki. */
@Composable
fun UrlBlock(url: String, host: String, modifier: Modifier = Modifier, hostColor: Color = MaterialTheme.colorScheme.onSurface) {
    val text = buildAnnotatedString {
        val start = url.indexOf(host).takeIf { host.isNotEmpty() } ?: -1
        if (start < 0) {
            append(url)
        } else {
            append(url.substring(0, start))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = hostColor)) { append(host) }
            append(url.substring(start + host.length))
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.small,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MonoStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(Spacing.m),
        )
    }
}

/** Wiersz listy ustawień / nawigacji: ikona, tytuł, opis, element końcowy. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
    supporting: (@Composable () -> Unit)? = null,
) = ListRow(androidx.compose.ui.text.AnnotatedString(title), modifier, subtitle, leading, trailing, supporting)

/** Jak wyżej, z wyróżnionym fragmentem tytułu (wyniki wyszukiwania). */
@Composable
fun ListRow(
    title: androidx.compose.ui.text.AnnotatedString,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
    supporting: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .segmentBackground()
            .then(modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            supporting?.invoke()
        }
        trailing?.invoke()
    }
}
