package io.github.jack4b.shield.feature.qr

import android.graphics.Bitmap

/** Odczyt tekstu ze zdjęcia, w całości na telefonie. */
fun interface TextRecognizer {
    /** Surowy tekst; pusty, gdy nic nie odczytano. Wołać poza wątkiem głównym. */
    fun read(bitmap: Bitmap): String
}
