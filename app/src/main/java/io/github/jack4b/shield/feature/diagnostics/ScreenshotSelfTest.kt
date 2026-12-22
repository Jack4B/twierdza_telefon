package io.github.jack4b.shield.feature.diagnostics

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.message.MessageSignal
import io.github.jack4b.shield.engine.message.ScreenshotText
import io.github.jack4b.shield.feature.qr.TextRecognizer

/** Test odczytu zrzutów: obrazek z wiadomością → odczyt → ta sama ocena co w aplikacji. */
internal object ScreenshotSelfTest {
    /** Stała treść oszustwa po polsku (silnik ją zna), nie tekst interfejsu. */
    private val LINES = listOf("Mamo, to mój nowy numer.", "Prześlij mi szybko", "kod BLIK na 500 zł")

    fun run(recognizer: TextRecognizer): Boolean = runCatching {
        val text = ScreenshotText.clean(recognizer.read(draw()))
        val signals = MessageAnalyzer().analyze(null, text).findings.map { it.signal }
        MessageSignal.FAMILY_NEW_NUMBER in signals && MessageSignal.CREDENTIALS_REQUEST in signals
    }.getOrDefault(false)

    private fun draw(): Bitmap {
        val bitmap = Bitmap.createBitmap(900, 340, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 48f }
        LINES.forEachIndexed { i, line -> canvas.drawText(line, 50f, 100f + i * 80f, paint) }
        return bitmap
    }
}
