package io.github.jack4b.shield.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// Wygląd techniczny (0.32): kafelki 16 dp, mniejsze promienie niż w M3 Expressive — „bento”, nie „pigułki”.
internal val ShieldShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

/** Grupa wierszy = jeden kafelek z obramowaniem, wiersze oddzielone linią 1 dp. */
object SegmentShapes {
    val outer = 16.dp
    val inner = 0.dp
    val gap = 1.dp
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
    val cardGap = 12.dp

    /** Wysokość głównego przycisku. */
    val primaryButtonHeight = 52.dp

    /** Odstęp między kafelkami siatki. */
    val tileGap = 10.dp
}
