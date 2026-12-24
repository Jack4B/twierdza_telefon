package io.github.jack4b.shield.desktop

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.sun.jna.platform.win32.Kernel32
import org.bytedeco.javacpp.BytePointer
import org.bytedeco.javacpp.Loader
import org.bytedeco.tesseract.TessBaseAPI
import org.bytedeco.tesseract.global.tesseract
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.awt.image.DataBufferByte
import java.io.File
import java.nio.charset.Charset

/**
 * Tekst i kody ze zrzutu ekranu, w całości na komputerze: ten sam Tesseract 5 i te same modele (polski, angielski)
 * co w telefonie. Obraz nie jest zapisywany ani wysyłany.
 */
object Ocr {
    private val LANGUAGES = listOf("pol", "eng")

    /** Więcej punktów (np. zrzut z trzech monitorów 4K) tylko wydłuża odczyt. */
    private const val MAX_PIXELS = 16_000_000.0

    /** Zmierzone na literach 12–24 px: bez powiększenia „olx-odbior” bywało czytane jako „obt-odbior”, ×3 nic nie poprawia. */
    private const val SCALE = 2.0

    /** Modele i biblioteki muszą leżeć na dysku; podmieniane w testach. */
    internal var dir: File = File(Store.defaultFile().parentFile, "ocr")

    @Synchronized
    fun read(image: BufferedImage): String {
        val root = nativeDir(dir)
        libraryDir(File(root, "lib"))
        val tessdata = File(root, "tessdata").apply { mkdirs() }
        LANGUAGES.forEach { prepare(it, tessdata) }
        val api = TessBaseAPI()
        val path = BytePointer(tessdata.path, NATIVE.name())
        val langs = BytePointer(LANGUAGES.joinToString("+"))
        try {
            check(api.Init(path, langs, tesseract.OEM_LSTM_ONLY) == 0) { "Nie udało się uruchomić odczytu tekstu" }
            // Okna na komputerze mają kolumny (lista rozmów, treść), więc układ strony ustala Tesseract.
            api.SetPageSegMode(tesseract.PSM_AUTO)
            val g = gray(image)
            val bytes = flatten((g.raster.dataBuffer as DataBufferByte).data, g.width, g.height)
            api.SetImage(bytes, g.width, g.height, 1, g.width)
            val out = api.GetUTF8Text() ?: return ""
            return try { out.getString(Charsets.UTF_8) } finally { out.deallocate() }
        } finally {
            api.End()
            api.deallocate()
            path.deallocate()
            langs.deallocate()
        }
    }

    /** Odcienie szarości, powiększone: litery na monitorze mają kilkanaście punktów, a model zna około 30. */
    private fun gray(src: BufferedImage): BufferedImage {
        val k = minOf(SCALE, Math.sqrt(MAX_PIXELS / (src.width.toDouble() * src.height)))
        val w = (src.width * k).toInt().coerceAtLeast(1)
        val h = (src.height * k).toInt().coerceAtLeast(1)
        val out = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.color = java.awt.Color.WHITE
        g.fillRect(0, 0, w, h)
        g.drawImage(src, 0, 0, w, h, null)
        g.dispose()
        return out
    }

    /**
     * Ciemny tekst na białym tle niezależnie od kolorów okna: każdy punkt = odległość od najczęstszej jasności w okolicy.
     * Tesseract dobiera jeden próg dla całego obrazu, więc w ciemnym komunikatorze z dymkami w dwóch kolorach
     * potrafił nie odczytać ani jednej litery.
     */
    private fun flatten(src: ByteArray, w: Int, h: Int): ByteArray {
        val cols = (w + TILE - 1) / TILE
        val background = IntArray(cols * ((h + TILE - 1) / TILE)) { i ->
            val left = i % cols * TILE
            val top = i / cols * TILE
            val histogram = IntArray(256)
            for (y in maxOf(0, top - TILE / 2) until minOf(h, top + TILE * 3 / 2) step 2) {
                for (x in maxOf(0, left - TILE / 2) until minOf(w, left + TILE * 3 / 2) step 2) histogram[src[y * w + x].toInt() and 255]++
            }
            histogram.indices.maxBy { histogram[it] }
        }
        return ByteArray(src.size) { i ->
            val distance = Math.abs((src[i].toInt() and 255) - background[i / w / TILE * cols + i % w / TILE])
            (255 - minOf(255, distance * 3 / 2)).toByte()
        }
    }

    private const val TILE = 32

    private fun prepare(lang: String, dir: File) {
        val target = File(dir, "$lang.traineddata")
        val data = checkNotNull(javaClass.getResource("/tessdata/$lang.traineddata")) { "brak modelu $lang" }
        // Inny rozmiar = przerwany zapis albo nowsza wersja modelu.
        if (target.length() == data.openConnection().contentLengthLong) return
        val part = File(dir, "$lang.part")
        data.openStream().use { i -> part.outputStream().use { i.copyTo(it) } }
        java.nio.file.Files.move(part.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    private val NATIVE: Charset = runCatching { Charset.forName(System.getProperty("sun.jnu.encoding")) }.getOrDefault(Charsets.UTF_8)

    /**
     * Folder bibliotek dla JavaCPP. Samo ustawienie `cachedir` nie wystarcza: JavaCPP rozwija krótką nazwę z powrotem
     * do pełnej, a Java 17 nie ładuje bibliotek ze ścieżki spoza strony kodowej — stąd wpis wprost do pola `cacheDir`.
     */
    private fun libraryDir(lib: File) {
        lib.mkdirs()
        System.setProperty("org.bytedeco.javacpp.cachedir", lib.path)
        if (WinDns.isWindows) runCatching {
            Loader::class.java.getDeclaredField("cacheDir").apply { isAccessible = true }.set(null, lib.absoluteFile)
        }
    }

    /**
     * Tesseract otwiera modele starym interfejsem Windows, który nie zna wszystkich liter. Gdy nazwa konta zawiera
     * znak spoza strony kodowej systemu, używamy krótkiej nazwy folderu (np. `C:\Users\AUKASZ~1`).
     */
    private fun nativeDir(dir: File): File {
        dir.mkdirs()
        if (!WinDns.isWindows || NATIVE.newEncoder().canEncode(dir.path)) return dir
        val buf = CharArray(1024)
        val n = Kernel32.INSTANCE.GetShortPathName(dir.path, buf, buf.size)
        return if (n in 1 until buf.size) File(String(buf, 0, n)) else dir
    }

    private val hints = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC),
    )

    fun qr(image: BufferedImage): String? {
        val source = RGBLuminanceSource(image.width, image.height, image.getRGB(0, 0, image.width, image.height, null, 0, image.width))
        val reader = MultiFormatReader().apply { setHints(hints) }
        return runCatching { reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text }.getOrNull()
            ?: runCatching { reader.decodeWithState(BinaryBitmap(HybridBinarizer(source.invert()))).text }.getOrNull()
    }
}
