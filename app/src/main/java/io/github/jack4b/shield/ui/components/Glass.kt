package io.github.jack4b.shield.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Szkło (5.0). Dwa poziomy:
 * - [glass] — półprzezroczysta tafla z jaśniejszą krawędzią, dla kafelków leżących na gładkiej poświacie Startu
 *   (rozmywanie gładkiego gradientu nic by nie zmieniło, a kosztowałoby GPU),
 * - [Backdrop] — prawdziwe rozmycie tego, co przesuwa się pod spodem (dolny pasek). Android 12+; starsze
 *   telefony dostają mocniejsze krycie zamiast rozmycia.
 */

/** Miejsce zajęte przez pływający dolny pasek — ekrany zakładek dodają je na końcu swoich list. */
val LocalBarSpace = compositionLocalOf { 0.dp }

@Composable
fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

@Composable
private fun glassFill(): Brush = Brush.linearGradient(
    if (isDarkSurface()) {
        listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.075f))
    } else {
        listOf(Color.White.copy(alpha = 0.86f), Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.72f))
    },
)

@Composable
private fun glassEdge(): Brush = Brush.linearGradient(
    if (isDarkSurface()) {
        listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.18f))
    } else {
        val line = MaterialTheme.colorScheme.outlineVariant
        listOf(Color.White, line, line.copy(alpha = 0.7f))
    },
)

@Composable
fun Modifier.glass(shape: Shape): Modifier = clip(shape).background(glassFill(), shape).border(1.dp, glassEdge(), shape)

/** Szklany kafelek; z [onClick] — cały klikalny. */
@Composable
fun GlassCard(
    shape: Shape,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val color = MaterialTheme.colorScheme.onSurface
    val m = modifier.fillMaxWidth().glass(shape)
    if (onClick != null) {
        Surface(onClick = onClick, shape = shape, color = Color.Transparent, contentColor = color, modifier = m) { Box(content = content) }
    } else {
        Surface(shape = shape, color = Color.Transparent, contentColor = color, modifier = m) { Box(content = content) }
    }
}

/** Nagranie tego, co jest pod szkłem, i jego położenie w oknie. */
@Stable
class Backdrop internal constructor(internal val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

/** Zapamiętuje rysunek zawartości, żeby [BackdropGlass] mogło go rozmyć (rysowanie zostaje jedno). */
fun Modifier.backdropSource(backdrop: Backdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }

/** Tafla szkła rozmywająca [backdrop]. */
@Composable
fun BackdropGlass(
    backdrop: Backdrop?,
    shape: Shape,
    modifier: Modifier = Modifier,
    radius: Dp = 22.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val blur = backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val tint = (if (dark) scheme.surfaceContainerHigh else Color.White).copy(alpha = if (!blur) 0.96f else if (dark) 0.58f else 0.66f)
    var position by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.clip(shape).onGloballyPositioned { position = it.positionInRoot() }) {
        if (blur) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        renderEffect = BlurEffect(radius.toPx(), radius.toPx(), TileMode.Clamp)
                        clip = true
                    }
                    .drawBehind {
                        val source = backdrop ?: return@drawBehind
                        drawRect(scheme.surface)
                        translate(source.origin.x - position.x, source.origin.y - position.y) { drawLayer(source.layer) }
                    },
            )
        }
        val shine = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.10f else 0.35f), Color.Transparent))
        Box(Modifier.matchParentSize().background(tint).background(shine).border(1.dp, glassEdge(), shape))
        content()
    }
}
