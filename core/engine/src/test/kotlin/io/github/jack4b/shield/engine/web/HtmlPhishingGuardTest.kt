package io.github.jack4b.shield.engine.web

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HtmlPhishingGuardTest {

    @Test
    fun `wykrywa falszywy formularz BLIK podszywajacy sie pod InPost na podejrzanej domenie`() {
        val html = """
            <!doctype html><html><head><title>InPost Paczkomat — Odbierz przesyłkę</title></head>
            <body>
              <h1>Dopłata 1,99 zł do paczki InPost</h1>
              <form method="post" action="/steal">
                <label>Wpisz 6-cyfrowy kod BLIK aby potwierdzić:</label>
                <input type="tel" name="blik_code" maxlength="6" placeholder="Kod BLIK">
                <button type="submit">Zapłać</button>
              </form>
            </body></html>
        """.trimIndent().toByteArray()

        val finding = HtmlPhishingGuard.inspect("inpost-paczka-odbior24.xyz", html)
        assertNotNull(finding)
        assertEquals(HtmlPhishingGuard.Kind.FAKE_BLIK, finding.kind)
        assertEquals("InPost", finding.brand)
    }

    @Test
    fun `wykrywa falszywy panel logowania mBank na obcej domenie`() {
        val html = """
            <!doctype html><html><head><title>mBank — Weryfikacja konta</title></head>
            <body>
              <form method="post">
                <p>Zaloguj się, aby odblokować zablokowane konto. Podaj identyfikator i hasło:</p>
                <input type="text" name="login" placeholder="Identyfikator">
                <input type="password" name="haslo" placeholder="Hasło">
                <button>Zaloguj</button>
              </form>
            </body></html>
        """.trimIndent().toByteArray()

        val finding = HtmlPhishingGuard.inspect("weryfikacja-mbank-pl.top", html)
        assertNotNull(finding)
        assertEquals(HtmlPhishingGuard.Kind.FAKE_BANK_LOGIN, finding.kind)
        assertEquals("mBank", finding.brand)
    }

    @Test
    fun `zero falszywych alarmow na artykule prasowym o oszustwach BLIK`() {
        val html = """
            <!doctype html><html><head><title>Uwaga na oszustwa na kod BLIK i InPost — Money.pl</title></head>
            <body>
              <article>
                <h1>Policja ostrzega przed fałszywym kodem BLIK</h1>
                <p>Oszuści proszą o 6-cyfrowy kod BLIK podszywając się pod mBank i InPost.</p>
                <form action="/search"><input type="search" name="q" placeholder="Szukaj artykułów"></form>
              </article>
            </body></html>
        """.trimIndent().toByteArray()

        assertNull(HtmlPhishingGuard.inspect("www.money.pl", html))
        assertNull(HtmlPhishingGuard.inspect("blog-bezpieczenstwa.example.org", html))
    }

    @Test
    fun `prawdziwe domeny bankowe i eID sa zawsze zaufane`() {
        val html = """
            <html><head><title>mBank</title></head>
            <body><form><p>Zaloguj, hasło, identyfikator</p><input type="password" name="p"></form></body></html>
        """.trimIndent().toByteArray()

        assertNull(HtmlPhishingGuard.inspect("online.mbank.pl", html))
        assertNull(HtmlPhishingGuard.inspect("login.gov.pl", html))
    }
}
