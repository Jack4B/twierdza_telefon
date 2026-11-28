package io.github.jack4b.shield.engine.link

/**
 * Mapowanie znaków łudząco podobnych do liter łacińskich (podzbiór Unicode confusables, TR39).
 * Służy tylko do porównań z nazwami marek — nigdy do wyświetlania.
 */
internal object Confusables {

    private val MAP: Map<Char, Char> = mapOf(
        // Cyrylica
        'а' to 'a', 'в' to 'b', 'е' to 'e', 'ё' to 'e', 'к' to 'k', 'м' to 'm', 'н' to 'h', 'о' to 'o',
        'р' to 'p', 'с' to 'c', 'т' to 't', 'у' to 'y', 'х' to 'x', 'і' to 'i', 'ї' to 'i', 'ј' to 'j',
        'ӏ' to 'l', 'ԁ' to 'd', 'ѕ' to 's', 'ԛ' to 'q', 'ԝ' to 'w', 'ɡ' to 'g', 'һ' to 'h', 'ո' to 'n',
        // Grecki
        'α' to 'a', 'β' to 'b', 'ε' to 'e', 'ι' to 'i', 'κ' to 'k', 'ν' to 'v', 'ο' to 'o', 'ρ' to 'p',
        'τ' to 't', 'υ' to 'u', 'χ' to 'x', 'γ' to 'y',
        // Ormiański
        'ս' to 'u', 'օ' to 'o', 'հ' to 'h',
        // Cyfry udające litery
        '0' to 'o', '1' to 'l',
    )

    fun skeleton(text: String): String = buildString(text.length) {
        for (c in text) append(MAP[c] ?: c)
    }
}
