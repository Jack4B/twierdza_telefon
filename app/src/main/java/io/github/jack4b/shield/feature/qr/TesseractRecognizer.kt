package io.github.jack4b.shield.feature.qr

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/**
 * Tesseract 5 (Apache-2.0) z polskim i angielskim modelem `tessdata_fast` z APK. Bez sieci.
 * Biblioteka czyta modele tylko z plików, więc przy pierwszym użyciu kopiuje je poza kopię zapasową systemu.
 */
class TesseractRecognizer(private val context: Context) : TextRecognizer {

    @Synchronized
    override fun read(bitmap: Bitmap): String {
        val root = prepare()
        val api = TessBaseAPI()
        try {
            check(api.init(root.path, LANGUAGES.joinToString("+"), TessBaseAPI.OEM_LSTM_ONLY)) { "tesseract init" }
            // Jeden blok tekstu: dymki rozmowy czytane wierszami z góry na dół.
            api.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
            api.setImage(if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false))
            return api.utF8Text.orEmpty()
        } finally {
            api.recycle()
        }
    }

    private fun prepare(): File {
        val root = File(context.noBackupFilesDir, "ocr")
        val dir = File(root, "tessdata").apply { mkdirs() }
        for (lang in LANGUAGES) {
            val target = File(dir, "$lang.traineddata")
            val asset = "tessdata/$lang.traineddata"
            // `available()` na zasobie = jego pełny rozmiar; inny rozmiar = przerwany zapis albo nowsza wersja modelu.
            val size = context.assets.open(asset).use { it.available().toLong() }
            if (target.length() == size) continue
            val part = File(dir, "$lang.part")
            context.assets.open(asset).use { input -> part.outputStream().use { input.copyTo(it) } }
            check(part.renameTo(target)) { "tessdata $lang" }
        }
        return root
    }

    private companion object {
        val LANGUAGES = listOf("pol", "eng")
    }
}
