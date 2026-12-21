package io.github.jack4b.shield.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.ui.theme.ShieldTheme

/**
 * Wybór jednej z kilku opcji (poziom ochrony, szyfrowanie, zakładka listy). [minWidth] = szerokość potrzebna na
 * wszystkie etykiety obok siebie przy zwykłej czcionce; gdy jej brakuje, opcje układają się jedna pod drugą
 * zamiast ucinać tekst. [selected] = null → nic nie jest wybrane („własny” zestaw).
 */
@Composable
fun SegmentChoice(
    labels: List<String>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    minWidth: Dp = 300.dp,
    enabled: (Int) -> Boolean = { true },
    segmentRole: Role = Role.RadioButton,
) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val inRow = fits(maxWidth, minWidth)
        val segment: @Composable (Int, Modifier) -> Unit = { i, m ->
            val on = selected == i
            Surface(
                selected = on,
                enabled = enabled(i),
                onClick = { onSelect(i) },
                shape = MaterialTheme.shapes.medium,
                color = if (on) scheme.primaryContainer else Color.Transparent,
                modifier = m.heightIn(min = 44.dp).semantics { role = segmentRole },
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)) {
                    Text(
                        labels[i],
                        style = MaterialTheme.typography.labelLarge,
                        color = when {
                            !enabled(i) -> ShieldTheme.muted.copy(alpha = 0.5f)
                            on -> scheme.onPrimaryContainer
                            else -> scheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Surface(
            shape = MaterialTheme.shapes.large,
            color = scheme.surfaceContainer,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (inRow) {
                Row(Modifier.padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    labels.indices.forEach { segment(it, Modifier.weight(1f)) }
                }
            } else {
                Column(Modifier.padding(4.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    labels.indices.forEach { segment(it, Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}
