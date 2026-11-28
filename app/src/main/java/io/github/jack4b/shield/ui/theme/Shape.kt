package io.github.jack4b.shield.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// Skala kształtów M3 (2025): mocniej zaokrąglone kontenery, wyraźna hierarchia.
internal val ShieldShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Listy segmentowe (jak ustawienia Androida 16): duży promień na zewnątrz, mały między kafelkami. */
object SegmentShapes {
    val outer = 24.dp
    val inner = 6.dp
    val gap = 2.dp
}

/** Siatka 4 dp — tokeny odstępów. */
object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp

    /** Margines ekranu. */
    val screen = 16.dp

    /** Odstęp między sekcjami / kartami. */
    val cardGap = 16.dp

    /** Wysokość głównego przycisku. */
    val primaryButtonHeight = 56.dp
}
