package io.github.jack4b.shield.engine.input

import io.github.jack4b.shield.engine.link.LinkExtractor

/**
 * Jedno pole „Sprawdź link, numer lub SMS” na ekranie Start (0.32): rozpoznaje, co wklejono,
 * żeby od razu otworzyć właściwe narzędzie — numer → Połączenia, link → Link Shield, tekst → tester wiadomości.
 */
object QuickInput {

    enum class Kind { NUMBER, LINK, TEXT }

    private val NUMBER = Regex("""^\+?[\d\s\-()/.]+$""")

    fun classify(input: String): Kind? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (NUMBER.matches(text)) {
            val digits = text.count { it.isDigit() }
            // Adres IP (4 grupy z kropkami) to nie numer telefonu.
            val ip = text.split('.').let { parts -> parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.all(Char::isDigit) } }
            if (digits in 3..15 && !ip) return Kind.NUMBER
        }
        if (text.none { it.isWhitespace() } && LinkExtractor.extract(text).isNotEmpty()) return Kind.LINK
        return Kind.TEXT
    }
}
