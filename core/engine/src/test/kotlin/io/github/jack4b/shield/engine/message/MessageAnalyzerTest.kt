package io.github.jack4b.shield.engine.message

import io.github.jack4b.shield.engine.link.Verdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MessageAnalyzerTest {

    private val analyzer = MessageAnalyzer()

    private fun signals(sender: String?, text: String) = analyzer.analyze(sender, text).findings.map { it.signal }.toSet()

    @Test
    fun `klasyczny SMS o doplacie do paczki jest niebezpieczny`() {
        val r = analyzer.analyze("+48 512 345 678", "Twoja paczka InPost czeka. Dopłać 1,99 zł w ciągu 24h: http://inpost-doplata.top/p")
        assertEquals(Verdict.DANGEROUS, r.verdict)
        val s = r.findings.map { it.signal }
        assertTrue(MessageSignal.DANGEROUS_LINK in s)
        assertTrue(MessageSignal.PAYMENT_REQUEST in s)
        assertTrue(MessageSignal.URGENCY in s)
        assertTrue(MessageSignal.BRAND_FROM_PHONE_NUMBER in s)
        assertEquals(MessageSignal.DANGEROUS_LINK, r.primaryFinding?.signal)
    }

    @Test
    fun `prawdziwy SMS kuriera nie jest oznaczany`() {
        val r = analyzer.analyze("InPost", "Twoja paczka jest w Paczkomacie WAW123. Kod odbioru: 123456. Szczegóły: https://inpost.pl/sledzenie")
        assertEquals(Verdict.SAFE, r.verdict)
    }

    @Test
    fun `kod z banku z ostrzezeniem nie jest prosba o kod`() {
        val r = analyzer.analyze("mBank", "Kod BLIK: 123456. Nie przekazuj nikomu tego kodu. mBank nigdy nie prosi o kod.")
        assertFalse(MessageSignal.CREDENTIALS_REQUEST in r.findings.map { it.signal })
        assertEquals(Verdict.SAFE, r.verdict)
    }

    @Test
    fun `oszustwo na nowy numer z prosba o BLIK`() {
        val r = analyzer.analyze("+48 600 111 222", "Mamo, to mój nowy numer, zepsuł mi się telefon. Prześlij mi szybko kod BLIK na 500 zł")
        assertEquals(Verdict.DANGEROUS, r.verdict)
        assertTrue(MessageSignal.FAMILY_NEW_NUMBER in r.findings.map { it.signal })
        assertTrue(MessageSignal.CREDENTIALS_REQUEST in r.findings.map { it.signal })
    }

    @Test
    fun `same slowa bez linku to najwyzej podejrzane`() {
        val r = analyzer.analyze("+48 700 000 000", "PILNE: Twoje konto zostanie zablokowane. Ostatnie ostrzeżenie, zaktualizuj dane w aplikacji.")
        assertEquals(Verdict.SUSPICIOUS, r.verdict)
    }

    @Test
    fun `groźba odlaczenia pradu ze skroconym linkiem`() {
        val r = analyzer.analyze("+48 512 000 111", "PGE: zaległa płatność 12,40 zł. Odłączenie prądu dzisiaj do 21:00. Opłać: https://bit.ly/3xYz")
        // Od 5.1: podaje się za PGE, a link ukrywa cel i nie należy do PGE
        assertEquals(Verdict.DANGEROUS, r.verdict)
        assertTrue(MessageSignal.FOREIGN_LINK in r.findings.map { it.signal })
    }

    @Test
    fun `instalacja APK`() {
        assertTrue(MessageSignal.APP_INSTALL in signals(null, "Zainstaluj aplikację Poczta Polska, aby odebrać przesyłkę"))
    }

    @Test
    fun `zwykla rozmowa jest bezpieczna`() {
        val r = analyzer.analyze("Ania", "Hej! Widzimy się jutro o 18? Wyślij mi adres restauracji, mamo też przyjdzie 🙂")
        assertEquals(Verdict.SAFE, r.verdict)
        assertTrue(r.findings.isEmpty())
    }

    @Test
    fun `slowo kluczowe uzytkownika oznacza wiadomosc`() {
        val r = analyzer.analyze("+48 22 100 20 30", "Super oferta fotowoltaiki tylko dziś", userKeywords = listOf("fotowoltaik"))
        assertEquals(MessageSignal.USER_KEYWORD, r.primaryFinding?.signal)
        assertEquals(Verdict.DANGEROUS, r.verdict)
    }

    @Test
    fun `zaufany nadawca jest zawsze bezpieczny`() {
        val r = analyzer.analyze(
            "+48 600 111 222",
            "Mamo, to mój nowy numer, prześlij kod BLIK",
            trustedSenders = setOf("600111222"),
        )
        assertEquals(Verdict.SAFE, r.verdict)
    }

    @Test
    fun `normalizacja tekstu`() {
        assertEquals("doplac 1,99 zl", MessageAnalyzer.normalizeText("Dopłać  1,99 ZŁ"))
        assertEquals("600111222", MessageAnalyzer.normalizeSender("+48 600-111-222"))
        assertTrue(MessageAnalyzer.looksLikeMobileNumber("+48 600 111 222"))
        assertFalse(MessageAnalyzer.looksLikeMobileNumber("InPost"))
        assertFalse(MessageAnalyzer.looksLikeMobileNumber("8080"))
    }

    @Test
    fun `link spoza strony firmy, za ktora podaje sie wiadomosc`() {
        assertTrue(MessageSignal.FOREIGN_LINK in signals(null, "ING: zaloguj sie na https://ing.software/log"))
        assertTrue(MessageSignal.FOREIGN_LINK in signals("Orange", "Punkty wygasaja https://bit.ly/3abc"))
        assertFalse(MessageSignal.FOREIGN_LINK in signals("ING", "Nowy regulamin: https://www.ing.pl/regulaminy"))
        // Znajomy pisze o firmie, a nie w jej imieniu
        assertFalse(MessageSignal.FOREIGN_LINK in signals("Asia", "Na Allegro jest taniej: https://www.ceneo.pl/1"))
        assertFalse(MessageSignal.FOREIGN_LINK in signals("Ola", "Zobacz ten sklep, maja tam wszystko, nawet czesci do roweru z allegro https://rowery-jan.pl/a"))
    }

    @Test
    fun `prosba firmy z linkiem do jej wlasnej strony jest zwyczajna`() {
        assertEquals(Verdict.SAFE, analyzer.analyze("PKO BP", "Zaktualizuj dane osobowe w iPKO: https://www.ipko.pl").verdict)
        // wa.me należy do WhatsAppa, ale czat pod nim zakłada każdy
        assertTrue(analyzer.analyze("Whatsapp", "Twoje konto zostanie zablokowane, potwierdz dane https://wa.me/48000000000").isFlagged)
    }

    @Test
    fun `kod do domofonu i kurier z komorki to nie oszustwo`() {
        assertEquals(Verdict.SAFE, analyzer.analyze("+48600100202", "Tu kurier DPD, prosze o kod do domofonu").verdict)
        assertEquals(Verdict.SAFE, analyzer.analyze("Apteka", "Podaj w aptece kod zamowienia 5512").verdict)
        assertTrue(analyzer.analyze("+48600100202", "Tu kurier DPD, doplac 1,99 zl do paczki").isFlagged)
    }
}
