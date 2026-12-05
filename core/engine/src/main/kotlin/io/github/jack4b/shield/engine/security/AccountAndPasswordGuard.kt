package io.github.jack4b.shield.engine.security

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** Wynik walidacji numeru rachunku bankowego (polski NRB / międzynarodowy IBAN). */
data class IbanValidation(
    val normalized: String,
    val formatted: String,
    val countryCode: String,
    val valid: Boolean,
    val bankName: String? = null,
    val reason: Reason = Reason.OK,
) {
    enum class Reason { OK, TOO_SHORT, BAD_FORMAT, WRONG_LENGTH, BAD_CHECKSUM }
}

/**
 * Walidator polskiego numeru rachunku NRB (26 cyfr) oraz międzynarodowego IBAN (ISO 13616, mod 97).
 * Identyfikuje również polskie banki po numerze rozliczeniowym NBP (cyfry 3–6 NRB).
 */
object IbanValidator {

    private val COUNTRY_LENGTHS = mapOf(
        "PL" to 28, "DE" to 22, "GB" to 22, "FR" to 27, "ES" to 24, "IT" to 27,
        "NL" to 18, "BE" to 16, "AT" to 20, "CH" to 21, "CZ" to 24, "SK" to 24,
        "DK" to 18, "SE" to 24, "NO" to 15, "FI" to 18, "IE" to 22, "PT" to 25,
        "LT" to 20, "LV" to 21, "EE" to 20, "HU" to 28, "RO" to 24, "BG" to 22,
        "HR" to 21, "SI" to 19, "GR" to 27, "LU" to 20, "UA" to 29, "CY" to 28,
        "MT" to 31, "IS" to 26, "LI" to 21,
    )

    /** 4-cyfrowe wyróżniki banków w Polsce (wg ewidencji NBP). */
    private val POLISH_BANKS = mapOf(
        "1010" to "Narodowy Bank Polski",
        "1020" to "PKO Bank Polski",
        "1030" to "Citi Handlowy",
        "1050" to "ING Bank Śląski",
        "1090" to "Santander Bank Polska",
        "1130" to "BGK",
        "1140" to "mBank",
        "1160" to "Bank Millennium",
        "1240" to "Bank Pekao SA",
        "1320" to "Bank Pocztowy",
        "1540" to "BOŚ Bank",
        "1560" to "VeloBank",
        "1580" to "Mercedes-Benz Bank Polska",
        "1600" to "BNP Paribas Bank Polska",
        "1610" to "SGB-Bank (Spółdzielcza Grupa Bankowa)",
        "1680" to "Plus Bank",
        "1750" to "BNP Paribas (d. Raiffeisen)",
        "1870" to "Nest Bank",
        "1930" to "Bank Polskiej Spółdzielczości (BPS)",
        "1940" to "Credit Agricole Bank Polska",
        "2030" to "BNP Paribas Bank Polska",
        "2120" to "Santander Consumer Bank",
        "2160" to "Toyota Bank Polska",
        "2480" to "VeloBank (d. Getin Noble)",
        "2490" to "Alior Bank",
        "2710" to "BNP Paribas (Oddział)",
        "2800" to "HSBC Continental Europe",
        "2910" to "UniCredit / Aion Bank",
    )

    fun validate(raw: String): IbanValidation {
        val compact = raw.uppercase().replace(Regex("[\\s\\-_]"), "")
        if (compact.length < 12) {
            return IbanValidation(compact, raw.trim(), "", false, reason = IbanValidation.Reason.TOO_SHORT)
        }
        // 26 samych cyfr → polski NRB (dodajemy prefiks PL).
        val iban = if (compact.length == 26 && compact.all(Char::isDigit)) "PL$compact" else compact
        if (!Regex("^[A-Z]{2}[0-9]{2}[A-Z0-9]{10,30}$").matches(iban)) {
            return IbanValidation(iban, formatIban(iban), iban.take(2), false, reason = IbanValidation.Reason.BAD_FORMAT)
        }
        val country = iban.substring(0, 2)
        val expectedLen = COUNTRY_LENGTHS[country]
        if (expectedLen != null && iban.length != expectedLen) {
            return IbanValidation(iban, formatIban(iban), country, false, reason = IbanValidation.Reason.WRONG_LENGTH)
        }
        val valid = mod97(iban) == 1
        val bank = if (country == "PL" && iban.length == 28) POLISH_BANKS[iban.substring(4, 8)] else null
        return IbanValidation(
            normalized = iban,
            formatted = formatIban(iban),
            countryCode = country,
            valid = valid,
            bankName = bank,
            reason = if (valid) IbanValidation.Reason.OK else IbanValidation.Reason.BAD_CHECKSUM,
        )
    }

    /** Wykrywa, czy ciąg wygląda na polski NRB (26 cyfr) lub IBAN (np. w schowku). */
    fun looksLikeIban(raw: String): Boolean {
        val compact = raw.uppercase().replace(Regex("[\\s\\-_]"), "")
        return (compact.length == 26 && compact.all(Char::isDigit)) ||
            Regex("^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$").matches(compact)
    }

    fun formatIban(iban: String): String {
        val c = iban.uppercase().replace(Regex("\\s+"), "")
        return if (c.startsWith("PL") && c.length == 28) {
            "PL " + c.substring(2, 4) + " " + c.substring(4).chunked(4).joinToString(" ")
        } else {
            c.chunked(4).joinToString(" ")
        }
    }

    private fun mod97(iban: String): Int {
        val rearranged = iban.substring(4) + iban.substring(0, 4)
        var remainder = 0
        for (ch in rearranged) {
            if (ch in '0'..'9') {
                remainder = (remainder * 10 + (ch - '0')) % 97
            } else {
                val v = ch - 'A' + 10
                remainder = (remainder * 10 + v / 10) % 97
                remainder = (remainder * 10 + v % 10) % 97
            }
        }
        return remainder
    }
}

/** Typ adresu kryptowalutowego wykrywanego w strażniku schowka (Crypto Clipper Check). */
enum class CryptoKind { BTC, ETH_EVM, TRON, LTC }

data class CryptoAddress(val kind: CryptoKind, val normalized: String)

object CryptoAddressDetector {
    private val BTC_BECH32 = Regex("^(bc1)[a-z0-9]{25,62}$", RegexOption.IGNORE_CASE)
    private val BTC_BASE58 = Regex("^[13][a-km-zA-HJ-NP-Z1-9]{25,34}$")
    private val ETH = Regex("^0x[a-fA-F0-9]{40}$")
    private val TRON = Regex("^T[a-km-zA-HJ-NP-Z1-9]{33}$")
    private val LTC = Regex("^(ltc1[a-z0-9]{25,62}|[LM3][a-km-zA-HJ-NP-Z1-9]{26,33})$", RegexOption.IGNORE_CASE)

    fun detect(raw: String): CryptoAddress? {
        val s = raw.trim()
        if (s.isEmpty() || ' ' in s || '\n' in s) return null
        return when {
            ETH.matches(s) -> CryptoAddress(CryptoKind.ETH_EVM, s)
            BTC_BECH32.matches(s) || BTC_BASE58.matches(s) -> CryptoAddress(CryptoKind.BTC, s)
            TRON.matches(s) -> CryptoAddress(CryptoKind.TRON, s)
            LTC.matches(s) -> CryptoAddress(CryptoKind.LTC, s)
            else -> null
        }
    }
}

/** Wynik porównania numeru konta / adresu krypto w schowku przeciwko atakowi typu Clipper. */
enum class ClipperStatus {
    /** Adres w schowku jest identyczny z oczekiwanym — bezpieczny. */
    MATCH,

    /**
     * ALARM CLIPPER: oba ciągi są numerami konta lub adresami tej samej sieci krypto, ale RÓŻNIĄ SIĘ!
     * Typowy objaw złośliwego oprogramowania podmieniającego schowek (Crypto/IBAN Clipper).
     */
    CLIPPER_SUSPECTED,

    /** Różne wartości (nie wyglądają na podmianę tego samego typu adresu). */
    DIFFERENT,

    /** Nieprawidłowa suma kontrolna numeru IBAN/NRB. */
    INVALID_IBAN,
}

data class ClipperResult(
    val status: ClipperStatus,
    val expectedIban: IbanValidation? = null,
    val actualIban: IbanValidation? = null,
    val expectedCrypto: CryptoAddress? = null,
    val actualCrypto: CryptoAddress? = null,
)

object ClipperGuard {
    fun compare(expectedRaw: String, actualRaw: String): ClipperResult {
        val expTrim = expectedRaw.trim()
        val actTrim = actualRaw.trim()

        val expIban = if (IbanValidator.looksLikeIban(expTrim)) IbanValidator.validate(expTrim) else null
        val actIban = if (IbanValidator.looksLikeIban(actTrim)) IbanValidator.validate(actTrim) else null
        val expCrypto = if (expIban == null) CryptoAddressDetector.detect(expTrim) else null
        val actCrypto = if (actIban == null) CryptoAddressDetector.detect(actTrim) else null

        if (expIban != null && actIban != null) {
            if (!actIban.valid) return ClipperResult(ClipperStatus.INVALID_IBAN, expIban, actIban)
            val status = if (expIban.normalized == actIban.normalized) ClipperStatus.MATCH else ClipperStatus.CLIPPER_SUSPECTED
            return ClipperResult(status, expIban, actIban)
        }
        if (expCrypto != null && actCrypto != null) {
            val same = expCrypto.normalized.equals(actCrypto.normalized, ignoreCase = expCrypto.kind == CryptoKind.ETH_EVM)
            val status = when {
                same -> ClipperStatus.MATCH
                expCrypto.kind == actCrypto.kind -> ClipperStatus.CLIPPER_SUSPECTED
                else -> ClipperStatus.DIFFERENT
            }
            return ClipperResult(status, expectedCrypto = expCrypto, actualCrypto = actCrypto)
        }
        val normExp = expTrim.replace(Regex("\\s+"), "")
        val normAct = actTrim.replace(Regex("\\s+"), "")
        return ClipperResult(
            status = if (normExp.isNotEmpty() && normExp.equals(normAct, ignoreCase = true)) ClipperStatus.MATCH else ClipperStatus.DIFFERENT,
            expectedIban = expIban,
            actualIban = actIban,
            expectedCrypto = expCrypto,
            actualCrypto = actCrypto,
        )
    }
}

/**
 * Pomocnik do sprawdzania wycieków haseł metodą k-anonymity (Have I Been Pwned Pwned Passwords API).
 * Hasło NIGDY nie opuszcza telefonu: lokalnie liczymy SHA-1 i wysyłamy wyłącznie 5 pierwszych znaków skrótu.
 */
object HibpKAnonymity {
    const val RANGE_API = "https://api.pwnedpasswords.com/range/"

    enum class PasswordStrength { WEAK, FAIR, STRONG }

    /** Liczy 40-znakowy wielkoliterowy skrót SHA-1 z tablicy znaków i natychmiast zeruje bufor bajtów. */
    fun sha1Hex(password: CharArray): String {
        val bb = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password))
        val bytes = ByteArray(bb.remaining())
        bb.get(bytes)
        val digest = try {
            MessageDigest.getInstance("SHA-1").digest(bytes)
        } finally {
            bytes.fill(0)
            if (bb.hasArray()) bb.array().fill(0)
        }
        return buildString(40) {
            for (b in digest) {
                val v = b.toInt() and 0xFF
                append(HEX[v ushr 4])
                append(HEX[v and 0x0F])
            }
        }
    }

    fun prefix(sha1: String): String = sha1.take(5).uppercase()

    fun suffix(sha1: String): String = sha1.drop(5).uppercase()

    /**
     * Parsuje odpowiedź tekstową z `GET /range/<5-znaków>` (`SUFFIX:COUNT\r\n`).
     * Obsługuje losowy padding (`Add-Padding: true`, wpisy z `:0`).
     */
    fun parseRangeResponse(body: String, targetSuffix: String): Int {
        val needle = targetSuffix.uppercase()
        for (line in body.lineSequence()) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            if (line.substring(0, idx).trim().equals(needle, ignoreCase = true)) {
                return line.substring(idx + 1).trim().toIntOrNull() ?: 0
            }
        }
        return 0
    }

    /** Lokalna ocena siły hasła (offline, bez sieci). */
    fun evaluateStrength(password: CharArray): PasswordStrength {
        if (password.size < 8) return PasswordStrength.WEAK
        var classes = 0
        if (password.any { it in 'a'..'z' }) classes++
        if (password.any { it in 'A'..'Z' }) classes++
        if (password.any { it in '0'..'9' }) classes++
        if (password.any { !it.isLetterOrDigit() }) classes++
        val unique = password.toSet().size
        return when {
            password.size >= 14 && classes >= 3 && unique >= 8 -> PasswordStrength.STRONG
            password.size >= 12 && classes >= 4 && unique >= 7 -> PasswordStrength.STRONG
            password.size >= 10 && classes >= 2 && unique >= 5 -> PasswordStrength.FAIR
            else -> PasswordStrength.WEAK
        }
    }

    private val HEX = "0123456789ABCDEF".toCharArray()
}
