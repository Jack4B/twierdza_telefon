package io.github.jack4b.shield.engine.call

/**
 * Lekka normalizacja numerów do postaci E.164 (`+48600123456`), bez libphonenumber
 * (~1 MB metadanych). Wystarcza do dopasowań reguł; nie waliduje planów numeracji.
 */
object PhoneNumbers {

    /** Numery tej długości lub krótsze to numery skrócone/usługowe (np. `8080`) — zostają bez kodu kraju. */
    private const val SHORT_CODE_MAX_DIGITS = 6

    /** Kraje bez krajowego prefiksu "0" — tam wiodące zero nie jest usuwane. */
    private val NO_TRUNK_PREFIX = setOf("48", "1", "45", "47", "352", "354", "372", "371", "370")

    private val COUNTRY_CODES = mapOf(
        "pl" to "48", "de" to "49", "gb" to "44", "uk" to "44", "us" to "1", "ca" to "1", "ua" to "380",
        "cz" to "420", "sk" to "421", "lt" to "370", "lv" to "371", "ee" to "372", "by" to "375",
        "fr" to "33", "es" to "34", "it" to "39", "nl" to "31", "be" to "32", "at" to "43", "ch" to "41",
        "se" to "46", "no" to "47", "dk" to "45", "fi" to "358", "ie" to "353", "pt" to "351", "hu" to "36",
        "ro" to "40", "bg" to "359", "hr" to "385", "si" to "386", "gr" to "30", "tr" to "90", "il" to "972",
        "lu" to "352", "is" to "354",
    )

    const val DEFAULT_COUNTRY_CODE = "48"

    /** Kod kraju dla ISO 3166 (np. z `TelephonyManager.networkCountryIso`). */
    fun countryCodeForIso(iso: String?): String = COUNTRY_CODES[iso?.lowercase()] ?: DEFAULT_COUNTRY_CODE

    /**
     * Normalizuje numer. Zwraca `null` dla pustego/ukrytego numeru.
     * `600 123 456` → `+48600123456`, `0048…` → `+48…`, `030 1234567` (DE) → `+49301234567`, `8080` → `8080`.
     */
    fun normalize(raw: String?, countryCode: String = DEFAULT_COUNTRY_CODE): String? {
        val digits = digitsOf(raw) ?: return null
        val (international, body) = digits
        return when {
            international -> "+$body"
            body.startsWith("00") -> "+" + body.drop(2)
            body.length <= SHORT_CODE_MAX_DIGITS -> body
            body.startsWith("0") && countryCode !in NO_TRUNK_PREFIX -> "+" + countryCode + body.drop(1)
            else -> "+$countryCode$body"
        }.takeIf { it.trimStart('+').isNotEmpty() }
    }

    /**
     * Normalizuje prefiks reguły. Jak [normalize], ale bez wyjątku dla numerów skróconych:
     * `801` → `+48801`, `+44 70` → `+4470`. Prefiks zaczynający się od `#` zostaje dosłowny
     * (np. `#8080` = prefiks numerów skróconych `8080…`).
     */
    fun normalizePrefix(raw: String?, countryCode: String = DEFAULT_COUNTRY_CODE): String? {
        val text = raw?.trim().orEmpty()
        if (text.startsWith("#")) return digitsOf(text.drop(1))?.second?.takeIf { it.isNotEmpty() }
        val (international, body) = digitsOf(text) ?: return null
        return when {
            international -> "+$body"
            body.startsWith("00") -> "+" + body.drop(2)
            body.startsWith("0") && countryCode !in NO_TRUNK_PREFIX -> "+" + countryCode + body.drop(1)
            else -> "+$countryCode$body"
        }.takeIf { it.trimStart('+').isNotEmpty() }
    }

    /** Czytelny zapis: `+48 600 123 456`, `+44 7700 900123` (grupowanie przybliżone). */
    fun format(normalized: String): String {
        if (!normalized.startsWith("+")) return normalized
        val digits = normalized.drop(1)
        val cc = COUNTRY_CODES.values.toSet().filter { digits.startsWith(it) }.maxByOrNull { it.length }
            ?: return normalized
        val national = digits.drop(cc.length)
        val groups = when {
            cc == "48" && national.length == 9 -> national.chunked(3)
            national.length <= 4 -> listOf(national)
            else -> listOf(national.take(national.length - 6)) + national.takeLast(6).chunked(3)
        }.filter { it.isNotEmpty() }
        return "+$cc " + groups.joinToString(" ")
    }

    /** Zwraca (czy zapis międzynarodowy z "+", same cyfry) albo `null`, jeśli brak cyfr. */
    private fun digitsOf(raw: String?): Pair<Boolean, String>? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val international = text.startsWith("+")
        val digits = text.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        return international to digits
    }
}
