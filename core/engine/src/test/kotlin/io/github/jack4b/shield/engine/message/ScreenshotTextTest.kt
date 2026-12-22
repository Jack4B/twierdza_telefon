package io.github.jack4b.shield.engine.message

import io.github.jack4b.shield.engine.link.LinkExtractor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScreenshotTextTest {
    /** Dokładny wynik Tesseracta 5 dla ciemnego zrzutu z linkiem złamanym na dwa wiersze. */
    @Test
    fun `naprawia schemat i skleja zlamany link`() {
        val text = ScreenshotText.clean(
            """
            12:47 5G 82%
            PGE

            PGE: Na dzień 22.12 zaplanowano
            odłączenie energii elektrycznej!
            Prosimy o uregulowanie należności:
            http:/pge-platnosc-online.com/faktur
            a/2291

            12:45 * SMS
            """.trimIndent(),
        )
        assertEquals(listOf("http://pge-platnosc-online.com/faktura/2291"), LinkExtractor.extract(text))
        assertFalse("82%" in text)
        assertTrue(MessageAnalyzer().analyze(null, text).isFlagged)
    }

    @Test
    fun `nie dokleja zwyklego slowa do linku`() {
        val text = ScreenshotText.clean("Szczegóły przesyłki: https://inpost.pl/sledzenie\nDziękujemy za zakupy\ni zapraszamy ponownie")
        assertEquals(listOf("https://inpost.pl/sledzenie"), LinkExtractor.extract(text))
        assertEquals(listOf("https://a.pl/x"), LinkExtractor.extract(ScreenshotText.clean("Zobacz: https://a.pl/x\n12:45 dostarczono")))
    }

    @Test
    fun `pusty i sam pasek stanu`() {
        assertEquals("", ScreenshotText.clean(""))
        assertEquals("", ScreenshotText.clean("12:47 LTE 82%\n\n"))
    }
}
