package io.github.jack4b.shield.engine.input

import io.github.jack4b.shield.engine.input.QuickInput.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuickInputTest {
    @Test fun numbers() {
        assertEquals(Kind.NUMBER, QuickInput.classify("+48 222 333 444"))
        assertEquals(Kind.NUMBER, QuickInput.classify("600-100-200"))
        assertEquals(Kind.NUMBER, QuickInput.classify("(22) 123 45 67"))
        assertEquals(Kind.NUMBER, QuickInput.classify("8080"))
        assertEquals(Kind.NUMBER, QuickInput.classify(" +2250712345678 "))
    }

    @Test fun links() {
        assertEquals(Kind.LINK, QuickInput.classify("https://inpost-pl.top/a1b2"))
        assertEquals(Kind.LINK, QuickInput.classify("allegro.pl"))
        assertEquals(Kind.LINK, QuickInput.classify("www.example.com"))
        assertEquals(Kind.LINK, QuickInput.classify("192.168.1.1"))
    }

    @Test fun messages() {
        assertEquals(Kind.TEXT, QuickInput.classify("Twoja paczka czeka. Dopłać 1,99 zł: https://inpost-pl.top/a1b2"))
        assertEquals(Kind.TEXT, QuickInput.classify("Mamo, to mój nowy numer"))
        assertEquals(Kind.TEXT, QuickInput.classify("12"))
    }

    @Test fun empty() {
        assertNull(QuickInput.classify("   "))
    }
}
