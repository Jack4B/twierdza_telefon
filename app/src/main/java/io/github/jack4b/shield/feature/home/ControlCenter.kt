package io.github.jack4b.shield.feature.home

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.StatusColor

data class ControlCenterActions(
    val onEnable: () -> Unit = {},
    val onOpenHistory: () -> Unit = {},
    val onOpenLinks: () -> Unit = {},
    val onOpenCalls: () -> Unit = {},
    val onOpenMessages: () -> Unit = {},
    val onOpenScanner: () -> Unit = {},
    val onOpenAdblock: () -> Unit = {},
)

/**
 * Centrum kontroli na Pulpicie: tarcza z pierścieniem postępu (ile modułów działa), liczby, które
 * pokazują skalę ochrony, i kafelki modułów prowadzące prosto do ich ekranów.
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
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    Surface(shape = MaterialTheme.shapes.extraLarge, color = surface, modifier = Modifier.fillMaxWidth()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
            modifier = Modifier
                .background(Brush.verticalGradient(0f to color.container.copy(alpha = 0.55f), 0.55f to surface))
                .padding(Spacing.xl),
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
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    when {
                        full -> stringResource(R.string.cc_protected)
                        active -> stringResource(R.string.cc_partial)
                        else -> stringResource(R.string.cc_off)
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.cc_modules_active, state.activeCount, state.availableCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            // Układ zależy od faktycznej szerokości (rozmiar wyświetlania!) i czcionki — nigdy nie łamiemy słów.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
            val statsInRow = fits(maxWidth, 320.dp)
            val modulesInRow = fits(maxWidth, 310.dp)
            // Pośrednio: siatka 2×2 z ikoną nad nazwą (węższe kafelki, a „Połączenia” wciąż w całości).
            val modulesStacked = !modulesInRow && fits(maxWidth, 250.dp)
            val today = state.blockedToday + state.flaggedToday
            val stats: List<@Composable (Modifier) -> Unit> = listOf(
                { m -> StatTile(compact(state.feedEntries), stringResource(R.string.cc_stat_sites), m, !statsInRow, onClick = actions.onOpenLinks) },
                { m -> StatTile(compact(state.signatures), stringResource(R.string.cc_stat_signatures), m, !statsInRow, onClick = actions.onOpenScanner) },
                { m ->
                    StatTile(
                        today.toString(), stringResource(R.string.cc_stat_today), m, !statsInRow,
                        highlight = if (today > 0) s.danger else null, onClick = actions.onOpenHistory,
                    )
                },
            )
            val modules: List<@Composable (Modifier) -> Unit> = listOf(
                { m -> ModuleTile(stringResource(R.string.module_links), Icons.Rounded.Link, state.linkShield, m, modulesStacked, actions.onOpenLinks) },
                { m -> ModuleTile(stringResource(R.string.module_calls), Icons.Rounded.Call, state.callShield, m, modulesStacked, actions.onOpenCalls) },
                { m -> ModuleTile(stringResource(R.string.module_sms), Icons.Rounded.Sms, state.messageShield, m, modulesStacked, actions.onOpenMessages) },
                { m -> ModuleTile(stringResource(R.string.module_scanner), Icons.Rounded.BugReport, state.scanner, m, modulesStacked, actions.onOpenScanner) },
                { m ->
                    ModuleTile(
                        stringResource(R.string.module_adblock), Icons.Rounded.Block,
                        if (state.adblockOn) ModuleStatus.ACTIVE else ModuleStatus.OFF, m, modulesStacked, actions.onOpenAdblock,
                    )
                },
            )
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.l), modifier = Modifier.fillMaxWidth()) {
                if (statsInRow) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.fillMaxWidth()) {
                        stats.forEach { it(Modifier.weight(1f)) }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.fillMaxWidth()) {
                        stats.forEach { it(Modifier.fillMaxWidth()) }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.fillMaxWidth()) {
                    if (modulesInRow || modulesStacked) {
                        modules.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) { pair.forEach { it(Modifier.weight(1f)) } }
                        }
                    } else {
                        modules.forEach { it(Modifier.fillMaxWidth()) }
                    }
                }
            }
            }

            if (!active) {
                Button(onClick = actions.onEnable, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.cc_enable_links)) }
            }
        }
    }
}

/** Tarcza w pierścieniu: łuk = odsetek aktywnych modułów; przy pełnej ochronie delikatny „oddech” poświaty. */
@Composable
private fun ShieldRing(color: StatusColor, progress: Float, icon: ImageVector, pulse: Boolean) {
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
        modifier = Modifier.size(148.dp).semantics { contentDescription = ringDesc },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 8.dp.toPx()
            val radius = size.minDimension / 2 - stroke
            // Poświata rozchodząca się od tarczy.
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
        Surface(shape = CircleShape, color = color.container, contentColor = color.onContainer, modifier = Modifier.size(92.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(50.dp)) }
        }
    }
}

@Composable
private fun StatTile(
    value: String,
    label: String,
    modifier: Modifier,
    inline: Boolean = false,
    highlight: StatusColor? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
        modifier = modifier,
    ) {
        if (inline) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m),
            ) {
                Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = highlight?.content ?: MaterialTheme.colorScheme.onSurface)
                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Surface
        }
        Column(Modifier.padding(horizontal = Spacing.m, vertical = Spacing.m), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = highlight?.content ?: MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ModuleTile(label: String, icon: ImageVector, status: ModuleStatus, modifier: Modifier, stacked: Boolean, onClick: () -> Unit) {
    val s = ShieldTheme.status
    val (color, text) = when (status) {
        ModuleStatus.ACTIVE -> s.safe to stringResource(R.string.status_active)
        ModuleStatus.OFF -> s.suspicious to stringResource(R.string.status_off)
        ModuleStatus.NEEDS_SETUP -> s.suspicious to stringResource(R.string.action_enable)
        ModuleStatus.COMING_SOON -> s.unknown to stringResource(R.string.status_coming)
    }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
        modifier = modifier,
    ) {
        val bubble = @Composable {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).clip(CircleShape).background(color.container),
            ) { Icon(icon, null, Modifier.size(22.dp), tint = color.onContainer) }
        }
        val statusLine = @Composable {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color.content))
                Text(text, style = MaterialTheme.typography.labelMedium, color = color.content, maxLines = 1)
            }
        }
        if (stacked) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.padding(vertical = Spacing.m, horizontal = Spacing.s),
            ) {
                bubble()
                Text(label, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                statusLine()
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.padding(Spacing.m),
            ) {
                bubble()
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.titleSmall)
                    statusLine()
                }
            }
        }
    }
}

/** 324 512 → „325 tys.”, 1 250 000 → „1,3 mln”. */
@Composable
internal fun compact(n: Int): String = when {
    n >= 1_000_000 -> stringResource(R.string.num_millions, "%.1f".format(n / 1_000_000.0))
    n >= 10_000 -> stringResource(R.string.num_thousands, (n + 500) / 1000)
    else -> "%,d".format(n).replace(',', '\u00A0')
}
