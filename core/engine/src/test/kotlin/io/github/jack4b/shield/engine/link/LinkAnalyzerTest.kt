package io.github.jack4b.shield.engine.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkAnalyzerTest {

    private val analyzer = LinkAnalyzer()

    private fun report(url: String) = assertNotNull(analyzer.analyze(url), "Nie sparsowano: $url")
    private fun LinkReport.codes() = findings.map { it.code }.toSet()

    @Test
    fun `zwykly link https jest bezpieczny`() {
        val r = report("https://allegro.pl/oferta/rower-123")
        assertEquals(Verdict.SAFE, r.verdict)
        assertEquals("allegro.pl", r.registrableDomain)
    }

    @Test
    fun `tekst bez linku zwraca null`() {
        assertNull(analyzer.analyze("cześć, jak leci"))
        assertNull(analyzer.analyze("hasło"))
    }

    @Test
    fun `link bez schematu traktowany jako https`() {
        val r = report("mbank.pl")
        assertEquals("https", r.url.scheme)
        assertEquals(Verdict.SAFE, r.verdict)
    }

    @Test
    fun `typowy phishing paczkowy jest niebezpieczny`() {
        val r = report("http://inpost-doplata.top/pl/p4cz")
        assertEquals(Verdict.DANGEROUS, r.verdict)
        assertTrue(FindingCode.BRAND_IMPERSONATION in r.codes())
        assertTrue(FindingCode.SUSPICIOUS_TLD in r.codes())
        assertTrue(FindingCode.NOT_HTTPS in r.codes())
    }

    @Test
    fun `oficjalna subdomena marki nie jest podszywaniem`() {
        val r = report("https://login.inpost.pl/sign-in")
        assertTrue(FindingCode.BRAND_IMPERSONATION !in r.codes())
        assertEquals(Verdict.SAFE, r.verdict)
    }

    @Test
    fun `marka rozbita myslnikiem jest wykrywana`() {
        val r = report("https://in-post.paczka-dostawa.com/")
        assertTrue(FindingCode.BRAND_IMPERSONATION in r.codes())
    }

    @Test
    fun `slowo zawierajace marke w srodku nie jest podszywaniem`() {
        val r = report("https://pineapple.example.com/")
        assertTrue(FindingCode.BRAND_IMPERSONATION !in r.codes())
    }

    @Test
    fun `dane logowania w URL to sztuczka`() {
        val r = report("https://allegro.pl@evil.example/login")
        assertEquals("evil.example", r.url.hostKey)
        assertTrue(FindingCode.USERINFO in r.codes())
        assertTrue("@" !in r.cleanedUrl, "Oczyszczony URL nie może zawierać userinfo")
    }

    @Test
    fun `mieszane alfabety w domenie sa krytyczne`() {
        // "раypal" — pierwsze dwie litery z cyrylicy
        val r = report("https://раypal.com/")
        assertTrue(FindingCode.MIXED_SCRIPT in r.codes())
        assertEquals(Verdict.DANGEROUS, r.verdict)
    }

    @Test
    fun `punycode jest dekodowany do unicode`() {
        val r = report("https://xn--80ak6aa92e.com/") // "аррӏе.com" w cyrylicy
        assertEquals("аррӏе.com", r.url.unicodeHost)
        assertTrue(FindingCode.NON_LATIN_HOST in r.codes())
        // Szkielet "apple" → podszywanie pod Apple.
        assertTrue(FindingCode.BRAND_IMPERSONATION in r.codes())
        assertEquals(Verdict.DANGEROUS, r.verdict)
    }

    @Test
    fun `cyfry udajace litery w nazwie marki`() {
        assertTrue(FindingCode.BRAND_IMPERSONATION in report("https://paypa1-login.com/").codes())
        assertTrue(FindingCode.BRAND_IMPERSONATION in report("https://a11egro.pl-oferta.net/").codes())
    }

    @Test
    fun `polskie znaki w domenie to tylko informacja`() {
        val r = report("https://żabka.pl/")
        assertTrue(FindingCode.INTERNATIONAL_HOST in r.codes())
        assertEquals(Verdict.SAFE, r.verdict)
    }

    @Test
    fun `adres IP i niestandardowy port`() {
        val r = report("http://192.168.13.37:8080/bank")
        assertTrue(FindingCode.IP_ADDRESS in r.codes())
        assertTrue(FindingCode.NON_STANDARD_PORT in r.codes())
        assertEquals(Verdict.DANGEROUS, r.verdict)
    }

    @Test
    fun `liczbowy host jest traktowany jak IP`() {
        assertTrue(FindingCode.IP_ADDRESS in report("http://3232235777/").codes())
    }

    @Test
    fun `apk z linku jest podejrzane`() {
        val r = report("https://example.com/download/Poczta.apk")
        assertTrue(FindingCode.EXECUTABLE_DOWNLOAD in r.codes())
        assertEquals(Verdict.SUSPICIOUS, r.verdict)
    }

    @Test
    fun `skracacz jest oznaczony ale nie blokowany`() {
        val r = report("https://bit.ly/3abcDEF")
        assertTrue(FindingCode.URL_SHORTENER in r.codes())
        assertEquals(Verdict.SAFE, r.verdict)
    }

    @Test
    fun `glebokie subdomeny`() {
        val r = report("https://allegro.pl.logowanie.konto.weryfikacja.example.com/")
        assertTrue(FindingCode.DEEP_SUBDOMAINS in r.codes())
        assertTrue(FindingCode.BRAND_IMPERSONATION in r.codes())
        assertEquals(Verdict.DANGEROUS, r.verdict)
    }

    @Test
    fun `javascript to niebezpieczny schemat`() {
        val r = report("javascript:alert(1)")
        assertEquals(Verdict.DANGEROUS, r.verdict)
        assertTrue(FindingCode.DANGEROUS_SCHEME in r.codes())
    }

    @Test
    fun `trackery sa usuwane z zachowaniem innych parametrow`() {
        val r = report("https://sklep.pl/p?id=42&utm_source=sms&fbclid=abc&color=red#opis")
        assertEquals("https://sklep.pl/p?id=42&color=red#opis", r.cleanedUrl)
        assertEquals(listOf("utm_source", "fbclid"), r.removedParams)
        assertTrue(FindingCode.TRACKERS_REMOVED in r.codes())
        assertEquals(Verdict.SAFE, r.verdict)
    }

    @Test
    fun `parametr si usuwany tylko na youtube`() {
        assertEquals("https://youtu.be/xyz", report("https://youtu.be/xyz?si=TRACK").cleanedUrl)
        assertEquals("https://example.com/?si=keep", report("https://example.com/?si=keep").cleanedUrl)
    }

    @Test
    fun `domena z listy blokad jest niebezpieczna`() {
        val analyzer = LinkAnalyzer(InMemoryDomainReputation(blocked = mapOf("evil.example" to "OpenPhish")))
        val r = assertNotNull(analyzer.analyze("https://login.evil.example/x"))
        assertEquals(Verdict.DANGEROUS, r.verdict)
        assertEquals("OpenPhish", r.findings.first { it.code == FindingCode.BLOCKLISTED }.detail)
    }

    @Test
    fun `zaufana domena uzytkownika wygrywa z heurystykami`() {
        val analyzer = LinkAnalyzer(InMemoryDomainReputation(trusted = mapOf("moj-inpost-sklep.xyz" to "Twoja reguła")))
        val r = assertNotNull(analyzer.analyze("http://moj-inpost-sklep.xyz/"))
        assertEquals(Verdict.SAFE, r.verdict)
    }

    @Test
    fun `analiza tekstu SMS znajduje linki i sortuje od najgrozniejszego`() {
        val sms = "Twoja paczka czeka. Dopłać 1,99 zł: http://inpost-doplata.top/x lub sprawdź https://inpost.pl."
        val reports = analyzer.analyzeText(sms)
        assertEquals(2, reports.size)
        assertEquals(Verdict.DANGEROUS, reports.first().verdict)
        assertEquals("https://inpost.pl/", reports.last().cleanedUrl)
    }

    @Test
    fun `gole domeny w zdaniu`() {
        assertEquals(listOf("inp0st-pay.pl"), LinkExtractor.extract("Doplac 3,67 zl : inp0st-pay.pl"))
        assertEquals(listOf("revolut-id-verify.com"), LinkExtractor.extract("przejdz do revolut-id-verify.com, aby anulowac"))
        assertEquals(listOf("https://a.pl/x", "b-sklep.pl"), LinkExtractor.extract("https://a.pl/x oraz b-sklep.pl."))
        // Adres e-mail, skróty, kropka bez spacji i liczby to nie strony
        listOf("pisz na jan@firma.pl", "np.com i m.in. tak", "Jestem w domu.Do jutra", "o godz.18 w sali 2.10", "Dzieki.To pa").forEach {
            assertEquals(emptyList(), LinkExtractor.extract(it), it)
        }
    }

    @Test
    fun `krajowe strony znanych firm i urzedy innych panstw nie sa podrobkami`() {
        listOf("google.de", "google.co.uk", "amazon.co.jp", "olx.com.br", "www.turkiye.gov.tr", "cooking.com", "tracktrace.dpd.com.pl")
            .forEach { assertEquals(Verdict.SAFE, report("https://$it/").verdict, it) }
        listOf("google.tk", "gov-pls.icu", "pocztal-polska.help", "ing.software", "dhl24.com.pl.paczka.net", "mbank.gov.tr.pl")
            .forEach { assertTrue(FindingCode.BRAND_IMPERSONATION in report("https://$it/").codes(), it) }
    }
}
