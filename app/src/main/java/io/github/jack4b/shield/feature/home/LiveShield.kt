package io.github.jack4b.shield.feature.home

import android.animation.ValueAnimator
import android.content.Context
import android.os.PowerManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.jack4b.shield.ui.components.isDarkSurface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/*
 * „Żywa tarcza” (5.0, makieta zaakceptowana 22.12.2026). Ruch coś znaczy: jeden błysk na osłonie to jedna prawdziwa
 * blokada z ostatnich chwil — bez blokad tarcza tylko spokojnie pulsuje. Wszystko rysowane na Canvasie, bez bitmap;
 * zegar stoi, gdy Start nie jest widoczny, w oszczędzaniu baterii i przy wyłączonych animacjach systemu.
 */

/** Zablokowane przed chwilą zapytanie: [id] rośnie, więc nowe wpisy łatwo odróżnić. */
data class LiveBlock(val id: Long, val host: String, val app: String?)

enum class ShieldMark { CHECK, ALERT, PAUSE }

/** Czy wolno animować: ustawienie ekranu + animacje systemu + brak oszczędzania baterii (sprawdzane przy powrocie). */
@Composable
internal fun rememberMotionAllowed(requested: Boolean): Boolean {
    val context = LocalContext.current
    fun check() = requested && ValueAnimator.areAnimatorsEnabled() &&
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode != true
    var allowed by remember(requested) { mutableStateOf(check()) }
    if (requested) {
        LifecycleResumeEffect(Unit) {
            allowed = check()
            onPauseOrDispose { }
        }
    }
    return allowed
}

/** Wspólny zegar w ms, najwyżej ~60 razy na sekundę (na ekranach 120 Hz połowa pracy dla GPU). */
@Composable
internal fun rememberLiveClock(running: Boolean): State<Long> {
    val clock = remember { mutableLongStateOf(STILL_MS) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            withFrameMillis { now ->
                val step = now - last
                if (step >= 15) {
                    last = now
                    clock.longValue += step.coerceAtMost(100)
                }
            }
        }
    }
    return clock
}

/** Kadr nieruchomej tarczy (wyłączone animacje, zrzuty ekranu). */
private const val STILL_MS = 1_350L
private const val PULSE_MS = 4_500L
private const val FLIGHT_MS = 1_900L
private const val MAX_FLIGHTS = 8

private fun wave(ms: Long, period: Long, phase: Double = 0.0) = sin(2 * PI * ms / period + phase).toFloat()

/** Poświata za Startem: trzy powoli dryfujące plamy w kolorach stanu, gasnące ku dołowi. */
@Composable
internal fun LiveAurora(a: Color, b: Color, clock: State<Long>, scroll: () -> Float, modifier: Modifier = Modifier) {
    val dark = isDarkSurface()
    val ca by animateColorAsState(a, tween(700), label = "a")
    val cb by animateColorAsState(b, tween(700), label = "b")
    // Dryf jest wolny — wystarczy ~15 odświeżeń na sekundę.
    val slow by remember(clock) { derivedStateOf { clock.value / 66 * 66 } }
    Canvas(modifier.fillMaxWidth().height(620.dp)) {
        val t = slow
        val k = if (dark) 1f else 0.75f
        fun blob(color: Color, alpha: Float, x: Float, y: Float, r: Float) {
            val c = Offset(size.width * x, size.height * y - scroll() * 0.5f)
            val radius = size.width * r
            drawCircle(
                Brush.radialGradient(
                    0f to color.copy(alpha = alpha * k), 0.45f to color.copy(alpha = alpha * k * 0.45f), 1f to Color.Transparent,
                    center = c, radius = radius,
                ),
                radius, c,
            )
        }
        blob(ca, 0.50f, 0.16f + 0.09f * wave(t, 31_000), 0.12f + 0.05f * wave(t, 27_000, 1.0), 0.78f)
        blob(cb, 0.44f, 0.90f + 0.10f * wave(t, 37_000, 2.0), 0.30f + 0.06f * wave(t, 29_000), 0.72f)
        blob(ca, 0.22f, 0.45f + 0.14f * wave(t, 43_000, 4.0), 0.62f + 0.06f * wave(t, 33_000, 3.0), 0.66f)
    }
}

private class Flight(val angle: Float, val start: Long)

/**
 * Szklana tarcza: puls, osłona ([coverage] = działające moduły / wszystkie), błyski nowych blokad.
 * Dotknięcie robi to samo co główny przycisk pod nią.
 */
@Composable
internal fun LiveShield(
    mark: ShieldMark,
    coverage: Float,
    start: Color,
    end: Color,
    hit: Color,
    clock: State<Long>,
    moving: Boolean,
    live: () -> List<LiveBlock>,
    /** null = sama ozdoba, bez dotknięcia. */
    actionLabel: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 232.dp,
) {
    val a by animateColorAsState(start, tween(700), label = "tarcza a")
    val b by animateColorAsState(end, tween(700), label = "tarcza b")
    val dark = isDarkSurface()
    val haptic = LocalHapticFeedback.current
    val flights = remember { mutableStateListOf<Flight>() }

    LaunchedEffect(moving) {
        if (!moving) { flights.clear(); return@LaunchedEffect }
        var seen = live().maxOfOrNull { it.id } ?: 0L
        snapshotFlow { live() }.collect { blocks ->
            val fresh = blocks.filter { it.id > seen }.sortedBy { it.id }
            seen = maxOf(seen, fresh.lastOrNull()?.id ?: 0L)
            val now = clock.value
            flights.removeAll { now - it.start > FLIGHT_MS }
            fresh.takeLast(MAX_FLIGHTS - flights.size.coerceAtMost(MAX_FLIGHTS)).forEachIndexed { i, block ->
                // Kierunek zależy od domeny: ta sama reklama zawsze nadlatuje z tej samej strony.
                flights += Flight(Math.floorMod(block.host.hashCode(), 360).toFloat(), now + i * 160L)
            }
        }
    }

    Box(contentAlignment = Alignment.Center, modifier = modifier.fillMaxWidth().height(height)) {
        Canvas(Modifier.fillMaxSize()) {
            val t = clock.value
            val c = center
            val bubble = 98.dp.toPx()
            val phase = (t % PULSE_MS) / PULSE_MS.toFloat()

            drawCircle(
                Brush.radialGradient(listOf(a.copy(alpha = if (dark) 0.55f else 0.34f), Color.Transparent), center = c, radius = bubble * 1.25f),
                bubble * 1.25f, c,
            )
            // Puls: trzy fale rozchodzące się od tarczy.
            for (i in 0 until 3) {
                val p = (phase + i / 3f) % 1f
                val eased = 1f - (1f - p).pow(2)
                drawCircle(a.copy(alpha = 0.55f * (1f - p).pow(1.6f)), radius = bubble * (0.72f + 1.05f * eased), center = c, style = Stroke(1.4.dp.toPx()))
            }
            // Bańka osłony i łuk działających modułów.
            drawCircle(Color.White.copy(alpha = if (dark) 0.04f else 0.45f), bubble, c)
            drawCircle((if (dark) Color.White else a).copy(alpha = 0.22f), bubble, c, style = Stroke(1.dp.toPx()))
            val sweep = 360f * coverage.coerceIn(0f, 1f)
            if (sweep > 0f) {
                drawArc(
                    Brush.linearGradient(listOf(a, b), start = Offset(c.x - bubble, c.y - bubble), end = Offset(c.x + bubble, c.y + bubble)),
                    startAngle = -90f, sweepAngle = sweep, useCenter = false,
                    topLeft = Offset(c.x - bubble, c.y - bubble), size = Size(bubble * 2, bubble * 2),
                    style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            flights.forEach { flight(it, t, c, bubble, hit) }

            // Uderzenie serca: krótkie powiększenie na początku pulsu.
            val beat = 1f + 0.045f * sin((phase / 0.16f).coerceIn(0f, 1f) * PI.toFloat())
            val w = 134.dp.toPx()
            scale(beat, c) {
                translate(c.x - w / 2f, c.y - w * (130f / 120f) / 2f) { glassShield(w / 120f, a, b, dark, mark, t) }
            }
        }
        if (actionLabel != null) Box(
            Modifier
                .size(176.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = androidx.compose.material3.ripple(),
                    role = Role.Button,
                    onClickLabel = actionLabel,
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                }
                .semantics { contentDescription = actionLabel },
        )
    }
}

private fun DrawScope.flight(f: Flight, now: Long, c: Offset, bubble: Float, color: Color) {
    val p = (now - f.start) / FLIGHT_MS.toFloat()
    if (p < 0f || p > 1f) return
    val rad = f.angle * PI.toFloat() / 180f
    val dir = Offset(cos(rad), sin(rad))
    val far = bubble * 2.1f
    if (p < HIT_AT) {
        val q = p / HIT_AT
        val r = far + (bubble - far) * q * q
        val pos = c + dir * r
        val tail = c + dir * (r + 26.dp.toPx() * q)
        drawLine(Brush.linearGradient(listOf(color.copy(alpha = 0.8f * q), Color.Transparent), start = pos, end = tail), pos, tail, 2.5.dp.toPx(), StrokeCap.Round)
        drawCircle(color.copy(alpha = 0.25f * q), 7.dp.toPx(), pos)
        drawCircle(color.copy(alpha = (0.3f + q).coerceAtMost(1f)), 3.2.dp.toPx(), pos)
    } else {
        // Uderzenie w osłonę: rozbłysk i łuk rozchodzący się po krawędzi.
        val q = (p - HIT_AT) / (1f - HIT_AT)
        val fade = (1f - q).pow(2)
        val pos = c + dir * bubble
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.75f * fade), Color.Transparent), pos, 26.dp.toPx()), 26.dp.toPx(), pos)
        val half = 10f + 34f * q
        drawArc(
            color.copy(alpha = fade), f.angle - half, half * 2, false,
            Offset(c.x - bubble, c.y - bubble), Size(bubble * 2, bubble * 2), style = Stroke(3.5.dp.toPx() * (1f - q * 0.6f), cap = StrokeCap.Round),
        )
    }
}

private const val HIT_AT = 0.58f

private fun shieldPath(k: Float) = Path().apply {
    moveTo(60 * k, 5 * k)
    lineTo(107 * k, 22 * k)
    lineTo(107 * k, 58 * k)
    cubicTo(107 * k, 91 * k, 88 * k, 113 * k, 60 * k, 125 * k)
    cubicTo(32 * k, 113 * k, 13 * k, 91 * k, 13 * k, 58 * k)
    lineTo(13 * k, 22 * k)
    close()
}

/** Tarcza w siatce 120 × 130: szklane wypełnienie, falujący połysk u góry, przesuwany blik i świetlna krawędź. */
internal fun DrawScope.glassShield(k: Float, a: Color, b: Color, dark: Boolean, mark: ShieldMark, t: Long) {
    val path = shieldPath(k)
    val from = Offset(13 * k, 5 * k)
    val to = Offset(95 * k, 125 * k)
    if (dark) {
        drawPath(path, Brush.linearGradient(0f to lerp(a, Color.White, 0.55f).copy(alpha = 0.72f), 0.42f to a.copy(alpha = 0.62f), 1f to b.copy(alpha = 0.88f), start = from, end = to))
    } else {
        drawPath(path, Brush.linearGradient(listOf(a.copy(alpha = 0.72f), b.copy(alpha = 0.92f)), start = from, end = to))
    }
    clipPath(path) {
        val gloss = Path().apply {
            val sway = 5f * wave(t, 9_000)
            moveTo(0f, 0f)
            lineTo(120 * k, 0f)
            lineTo(120 * k, (44 + sway) * k)
            cubicTo(84 * k, (62 - sway) * k, 36 * k, (30 + sway) * k, 0f, (52 - sway) * k)
            close()
        }
        drawPath(gloss, Color.White.copy(alpha = 0.17f))
        // Blik raz na 6 s przechodzi przez taflę.
        val p = ((t % 6_000L) / 6_000f - 0.62f) / 0.30f
        if (p in 0f..1f) {
            translate(left = (-60 + 230 * p) * k) {
                rotate(18f, Offset(13 * k, 65 * k)) {
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.38f), Color.Transparent), startX = 0f, endX = 30 * k),
                        topLeft = Offset(0f, -40 * k), size = Size(30 * k, 210 * k),
                    )
                }
            }
        }
    }
    drawPath(
        path,
        Brush.linearGradient(0f to Color.White, 0.5f to Color.White.copy(alpha = 0.25f), 1f to Color.White.copy(alpha = 0.75f), start = from, end = to),
        style = Stroke(1.8f * k, join = StrokeJoin.Round),
    )
    val stroke = Stroke(8.6f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (mark) {
        ShieldMark.CHECK -> drawPath(
            Path().apply { moveTo(40 * k, 63 * k); lineTo(54 * k, 77 * k); lineTo(81 * k, 48 * k) }, Color.White, style = stroke,
        )
        ShieldMark.ALERT -> {
            drawLine(Color.White, Offset(60 * k, 41 * k), Offset(60 * k, 67 * k), stroke.width, StrokeCap.Round)
            drawCircle(Color.White, 5.2f * k, Offset(60 * k, 84 * k))
        }
        ShieldMark.PAUSE -> {
            drawLine(Color.White, Offset(49 * k, 46 * k), Offset(49 * k, 78 * k), stroke.width, StrokeCap.Round)
            drawLine(Color.White, Offset(71 * k, 46 * k), Offset(71 * k, 78 * k), stroke.width, StrokeCap.Round)
        }
    }
}
