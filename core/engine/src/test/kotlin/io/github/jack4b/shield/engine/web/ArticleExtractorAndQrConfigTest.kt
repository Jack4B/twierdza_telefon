package io.github.jack4b.shield.engine.web

import io.github.jack4b.shield.engine.backup.ProtectionProfile
import io.github.jack4b.shield.engine.backup.QrConfigCodec
import io.github.jack4b.shield.engine.backup.QrConfigPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleExtractorAndQrConfigTest {

    @Test
    fun `wyodrebnia artykul w trybie czytania i wycina skrypty oraz ramki`() {
        val html = """
            <html><head><title>Tytul strony</title><script>alert('xss')</script></head>
            <body>
              <nav><a href="/">Menu</a></nav>
              <article>
                <h1>Jak chronic telefon przed phishingiem</h1>
                <p>To jest pierwszy pelny akapit artykulu z waznymi poradami bezpieczenstwa dla uzytkownikow w Polsce.</p>
                <h2>Krok pierwszy</h2>
                <p>Nigdy nie instaluj aplikacji zdalnego pulpitu na prosbe rzekomego konsultanta bankowego przez telefon.</p>
                <script>evilTracker();</script>
                <iframe src="https://ads.example.com"></iframe>
              </article>
              <footer>Stopka serwisu</footer>
            </body></html>
        """.trimIndent()
        val article = ArticleExtractor.extract(html)
        assertEquals("Jak chronic telefon przed phishingiem", article.title)
        assertEquals(3, article.paragraphs.size)
        assertFalse(article.paragraphs.any { "evilTracker" in it || "Menu" in it })

        val readerHtml = ArticleExtractor.toReaderHtml(article, "example.pl", darkTheme = true)
        assertTrue("default-src 'none'" in readerHtml)
        assertTrue("Jak chronic telefon przed phishingiem" in readerHtml)
        assertFalse("<script" in readerHtml)
    }

    @Test
    fun `koduje i dekoduje kompaktowa konfiguracje Tarczy do kodu QR`() {
        val original = QrConfigPayload(
            profile = ProtectionProfile.MAX_PRIVACY,
            upstream = "QUAD9",
            encryptedDns = true,
            dnsRebindingGuard = true,
            blockNewApps = true,
            publicWifiGuard = true,
            cleanViewNoJs = true,
            antiVishingAlert = true,
            lists = listOf("majkiit_ads", "hagezi_nrd", "hagezi_pro"),
            blockedDomains = listOf("tracker.example.com"),
            allowedDomains = listOf("safe.example.pl"),
            callBlockedNumbers = listOf("+48221234567"),
            callTrustedNumbers = listOf("+48600100200"),
            messageKeywords = listOf("krypto-zysk"),
        )
        val encoded = QrConfigCodec.encode(original)
        assertTrue(QrConfigCodec.isQrConfig(encoded))
        assertTrue("QR payload powinien byc zwarty (${encoded.length})", encoded.length < 700)

        val decoded = QrConfigCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(original, decoded)
        assertNull(QrConfigCodec.decode("https://example.com"))
        assertNull(QrConfigCodec.decode("tarcza-qr:v1:!!!not-base64!!!"))
    }
}
