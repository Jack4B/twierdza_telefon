package io.github.jack4b.shield.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.StatusColor

/**
 * Karta stanu modułu (Pulpit, Połączenia, Wiadomości). Neutralne tło, kolor statusu tylko w ikonie —
 * spójnie z kolorami marki i z kolorami z tapety.
 */
@Composable
fun StatusCard(
    icon: ImageVector,
    color: StatusColor,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .background(Brush.linearGradient(0f to color.container.copy(alpha = 0.55f), 0.6f to surface))
                .padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = RoundedCornerShape(14.dp), color = color.container, contentColor = color.content, modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(26.dp)) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            actions?.invoke(this)
        }
    }
}

/**
 * Kafelek „hero” ekranu modułu (0.35): etykieta stanu (● aktywny / ▲ potrzebne uprawnienie / ○ wyłączony), tytuł,
 * przełącznik modułu (gdy da się go użyć) i liczby w wierszu (na wąskim ekranie / przy dużej czcionce — w kolumnie).
 * [actions] — np. przycisk nadania uprawnienia, gdy przełącznika jeszcze nie ma.
 */
@Composable
fun ModuleHero(
    stateLabel: String,
    color: StatusColor,
    title: String,
    checked: Boolean?,
    onCheckedChange: (Boolean) -> Unit,
    stats: List<Pair<String, String>>,
    switchLabel: String,
    modifier: Modifier = Modifier,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Surface(
        shape = MaterialTheme.shapes.large,
        color = surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .background(Brush.linearGradient(0f to color.container.copy(alpha = 0.6f), 0.6f to surface))
                .padding(horizontal = Spacing.l, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TechLabel(stateLabel, color = color.content)
                    Text(title, style = MaterialTheme.typography.titleLarge)
                }
                if (checked != null) {
                    androidx.compose.material3.Switch(
                        checked = checked,
                        onCheckedChange = onCheckedChange,
                        modifier = Modifier.semantics { contentDescription = switchLabel },
                    )
                }
            }
            if (stats.isNotEmpty()) {
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val inRow = fits(maxWidth, 110.dp * stats.size)
                    val cell: @Composable (Pair<String, String>, Modifier) -> Unit = { (label, value), m ->
                        Column(m) {
                            TechLabel(label)
                            Text(value, style = io.github.jack4b.shield.ui.theme.TechType.number.copy(fontSize = 20.sp), maxLines = 1, softWrap = false)
                        }
                    }
                    if (inRow) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) { stats.forEach { cell(it, Modifier.weight(1f)) } }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) { stats.forEach { cell(it, Modifier) } }
                    }
                }
            }
            actions?.invoke(this)
        }
    }
}
