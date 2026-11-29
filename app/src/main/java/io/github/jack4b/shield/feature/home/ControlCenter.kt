package io.github.jack4b.shield.feature.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.StatusColor

data class ControlCenterActions(
    val onEnable: () -> Unit = {},
    val onFix: () -> Unit = {},
    val onOpenHistory: () -> Unit = {},
    val onOpenLinks: () -> Unit = {},
    val onOpenScanner: () -> Unit = {},
)

/**
 * Pasek stanu na Pulpicie (0.22.1): jeden zwarty wiersz — mały pierścień, tytuł i to, czego brakuje.
 * Tapnięcie: przy niepełnej ochronie → Test działania (naprawa), przy wyłączonej → włącz ochronę linków.
 * Liczby baz są w wierszach modułów, liczby blokad w „Dziś” — tu tylko stan.
 */
@Composable
fun ControlCenter(state: HomeUiState, actions: ControlCenterActions, animate: Boolean = true) {
    val s = ShieldTheme.status
    val full = state.activeCount == state.availableCount && state.availableCount > 0
    val active = state.activeCount > 0
    val color = when {
        full -> s.safe
        active -> s.suspicious
        else -> s.danger
    }
    val missing = state.missingModules.map { stringResource(it) }
    val subtitle = when {
        full -> stringResource(R.string.cc_all_on)
        else -> stringResource(R.string.cc_missing, missing.joinToString(", "))
    }
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    Surface(
        onClick = if (active) actions.onFix else actions.onEnable,
        shape = MaterialTheme.shapes.extraLarge,
        color = surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier
                .background(Brush.horizontalGradient(listOf(color.container.copy(alpha = 0.55f), surface)))
                .padding(horizontal = Spacing.l, vertical = Spacing.m),
        ) {
            ShieldRing(
                color = color,
                progress = if (state.availableCount == 0) 0f else state.activeCount / state.availableCount.toFloat(),
                icon = when {
                    full -> Icons.Rounded.VerifiedUser
                    active -> Icons.Rounded.GppMaybe
                    else -> Icons.Rounded.GppBad
                },
                pulse = animate && full,
                size = 52.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(
                        when {
                            full -> R.string.cc_protected
                            active -> R.string.cc_partial
                            else -> R.string.cc_off
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!full) {
                    Text(
                        stringResource(if (active) R.string.cc_fix else R.string.cc_enable_links),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Tarcza w pierścieniu: łuk = odsetek aktywnych modułów; przy pełnej ochronie delikatny „oddech” poświaty. */
@Composable
internal fun ShieldRing(color: StatusColor, progress: Float, icon: ImageVector, pulse: Boolean, size: Dp = 148.dp) {
    val sweep by animateFloatAsState(progress, tween(900, easing = FastOutSlowInEasing), label = "ring")
    val glow = if (pulse) {
        val t = rememberInfiniteTransition(label = "glow")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "glowT").value
    } else {
        0.35f
    }
    val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val ringDesc = stringResource(R.string.cc_ring_desc, (progress * 100).toInt())
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).semantics { contentDescription = ringDesc },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = (size.toPx() / 18f)
            val radius = this.size.minDimension / 2 - stroke
            drawCircle(color.content.copy(alpha = 0.18f * (1f - glow)), radius = radius * (0.62f + 0.38f * glow))
            drawCircle(track, radius = radius, style = Stroke(stroke))
            drawArc(
                color = color.content,
                startAngle = -90f,
                sweepAngle = 360f * sweep,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Surface(shape = CircleShape, color = color.container, contentColor = color.onContainer, modifier = Modifier.size(size * 0.62f)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.34f)) }
        }
    }
}

/** 324 512 → „325 tys.”, 1 250 000 → „1,3 mln”. */
@Composable
internal fun compact(n: Int): String = when {
    n >= 1_000_000 -> stringResource(R.string.num_millions, "%.1f".format(n / 1_000_000.0))
    n >= 10_000 -> stringResource(R.string.num_thousands, (n + 500) / 1000)
    else -> "%,d".format(n).replace(',', ' ')
}
