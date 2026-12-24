package io.github.jack4b.shield.desktop

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import io.github.jack4b.shield.engine.link.LinkExtractor
import io.github.jack4b.shield.engine.link.Verdict
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Jeden folder na cały przebieg: JavaCPP ładuje biblioteki raz na proces. */
internal object OcrTestDir {
    private val dir: File by lazy { Files.createTempDirectory("tarcza-ocr").toFile() }
    fun use() { Ocr.dir = dir }
}

/** Osobny proces: odczyt z folderu podanego w zmiennej środowiska (biblioteki ładują się od zera). */
internal object OcrProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        Ocr.dir = File(String(java.util.Base64.getDecoder().decode(args[0]), Charsets.UTF_8))
        runCatching { Ocr.read(OcrTest.page(listOf("Przyniosę ciasto i materiały."), 18)) }
            .onSuccess { println(if ("Przyniosę ciasto" in it) "ODCZYT OK" else "ZLY TEKST") }
            .onFailure { it.printStackTrace(System.out) }
    }
}

/** Odczyt zrzutów z komputera prawdziwym Tesseractem (na Windows w jobie wydania, tu na Linuksie). */
class OcrTest {
    private val dir: File = Files.createTempDirectory("tarcza").toFile()
    private val store = Store(File(dir, "tarcza.json"))
    private val blocker = Blocker(store, File(dir, "lists"), port = 0)
    private val m = AppModel(store, blocker, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), WebShield(store, blocker, File(dir, "web")))

    init { OcrTestDir.use() }

    @Test
    fun `rozmowa w komunikatorze obok listy rozmow`() {
        val s = Shot.check(m, chat())
        assertNull(s.error)
        assertEquals("olx-odbior.top", host(s.text), s.text)
        assertContains(s.text, "Dzień dobry, kupiłem Twój przedmiot.")
        assertTrue(s.report!!.isFlagged, "${s.report}")
        assertNull(s.qr)
    }

    /** O ocenie decyduje domena; w ścieżce model potrafi zgubić cyfrę, zależnie od czcionki. */
    private fun host(text: String) = java.net.URI(LinkExtractor.extract(text).single()).host

    /** Kilka kolorów tła naraz: jeden próg jasności dla całego obrazu gubił tu cały tekst. */
    @Test
    fun `ciemne okno z dymkami w dwoch kolorach przy malych literach`() {
        for (size in listOf(12, 13, 18, 22)) {
            val s = Shot.check(m, chat(size))
            assertEquals("olx-odbior.top", host(s.text), "litery $size px: ${s.text}")
            assertContains(s.text, "Super, kiedy przyjdą pieniądze?")
        }
    }

    @Test
    fun `zwykla wiadomosc nie jest oszustwem`() {
        val s = Shot.check(m, page(listOf("Cześć, spotkanie przenosimy na piątek o 10:00.", "Przyniosę ciasto i wydrukowane materiały.", "Pozdrawiam, Zofia"), 18))
        assertEquals(Verdict.SAFE, s.report!!.verdict, "${s.report}")
        assertContains(s.text, "Przyniosę ciasto")
    }

    @Test
    fun `e-mail z kodem QR - oceniany kod i tekst`() {
        val s = Shot.check(m, quishing())
        assertEquals("http://mbank-weryfikacja.top/login", s.qr)
        assertTrue(s.qrLink!!.verdict != Verdict.SAFE, "${s.qrLink}")
        assertEquals(Verdict.DANGEROUS, s.report!!.verdict, "link z kodu liczy się do oceny: ${s.report}")
        assertFalse("weryfikacja.top" in s.text, "do poprawiania jest tylko odczytany tekst")
    }

    @Test
    fun `pusty obraz i szum - jasny komunikat zamiast werdyktu`() {
        val s = Shot.check(m, BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB))
        assertNull(s.report)
        assertNotNull(s.error)
        assertFalse(s.busy)
        assertNotNull(Shot.check(m, BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB)).error)
    }

    @Test
    fun `test dzialania rozpoznaje oszustwo na obrazku`() {
        val r = Diagnostics.screenshotCheck()
        println(r)
        assertEquals(CheckState.PASS, r.state, r.toString())
    }

    /** Nazwa konta z literami narodowymi (strona kodowa maszyny testowej jest zachodnia, stąd „Zoë”, nie „Łucja”). */
    @Test
    fun `folder uzytkownika z literami narodowymi`() {
        val odd = Files.createTempDirectory(if (WinDns.isWindows) "Zoë Ångström é" else "tarcza-ocr").toFile()
        val p = ProcessBuilder(
            File(System.getProperty("java.home"), "bin/java").path, "-Dorg.bytedeco.javacpp.logger.debug=true",
            OcrProbe::class.java.name, java.util.Base64.getEncoder().encodeToString(odd.path.toByteArray()),
        ).redirectErrorStream(true).apply { environment()["CLASSPATH"] = System.getProperty("java.class.path") }.start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        assertContains(out, "ODCZYT OK", message = out.lines().filterNot { "xtract" in it }.takeLast(80).joinToString("\n"))
    }

    @Test
    fun `plik graficzny i zly plik`() {
        val png = File(dir, "zrzut.PNG").also { javax.imageio.ImageIO.write(page(listOf("Test"), 20), "png", it) }
        assertTrue(Shot.isImage(png))
        assertNotNull(Shot.load(png))
        val bad = File(dir, "zly.png").apply { writeText("to nie obraz") }
        assertNull(Shot.load(bad))
        m.checkImageFile(bad)
        assertNull(m.shot)
        assertNotNull(m.message)
    }

    companion object {
        private fun canvas(w: Int, h: Int, bg: Color, draw: java.awt.Graphics2D.() -> Unit) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also {
            it.createGraphics().run {
                setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                color = bg
                fillRect(0, 0, w, h)
                draw()
                dispose()
            }
        }

        fun page(lines: List<String>, size: Int) = canvas(900, 60 + lines.size * size * 2, Color.WHITE) {
            color = Color(30, 30, 30)
            font = Font("SansSerif", Font.PLAIN, size)
            lines.forEachIndexed { i, l -> drawString(l, 30, 30 + size + i * size * 3 / 2) }
        }

        /** Ciemny komunikator na całym ekranie: lista rozmów po lewej, dymki po prawej. */
        fun chat(size: Int = 15) = canvas(1920, 1080, Color(17, 27, 33)) {
            val lh = size * 3 / 2
            color = Color(30, 42, 48)
            fillRect(0, 0, 500, 1080)
            font = Font("SansSerif", Font.PLAIN, size)
            color = Color(220, 220, 220)
            listOf("Mama", "Do zobaczenia jutro!", "Praca", "Marek: wyślę raport", "Rodzina", "Kto robi sernik?").forEachIndexed { i, t -> drawString(t, 80, 120 + i * lh * 2) }
            fun bubble(x: Int, y: Int, bg: Color, lines: List<String>) {
                color = bg
                fillRoundRect(x - 15, y - lh, 420, lines.size * lh + 20, 20, 20)
                color = Color(235, 235, 235)
                lines.forEachIndexed { i, t -> drawString(t, x, y + i * lh) }
            }
            bubble(560, 150, Color(32, 44, 51), listOf("Dzień dobry, kupiłem Twój przedmiot.", "Zapłaciłem przez OLX."))
            bubble(1150, 320, Color(0, 92, 75), listOf("Super, kiedy przyjdą pieniądze?"))
            bubble(560, 430, Color(32, 44, 51), listOf("Odbierz środki tutaj i podaj dane karty:", "https://olx-odbior.top/pl/8812"))
        }

        /** E-mail „z banku”, w którym link jest ukryty w kodzie QR. */
        fun quishing() = canvas(900, 560, Color.WHITE) {
            color = Color(30, 30, 30)
            font = Font("SansSerif", Font.PLAIN, 18)
            listOf("mBank: Twoje konto zostało zablokowane.", "Zeskanuj kod telefonem i potwierdź swoje dane w ciągu 24 godzin,", "inaczej dostęp do konta zostanie usunięty.").forEachIndexed { i, t -> drawString(t, 40, 60 + i * 30) }
            val qr = QRCodeWriter().encode("http://mbank-weryfikacja.top/login", BarcodeFormat.QR_CODE, 300, 300)
            for (x in 0 until qr.width) for (y in 0 until qr.height) if (qr[x, y]) fillRect(40 + x, 180 + y, 1, 1)
        }
    }
}
