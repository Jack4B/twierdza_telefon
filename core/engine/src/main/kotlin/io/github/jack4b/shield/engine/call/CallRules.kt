package io.github.jack4b.shield.engine.call

/** Lista, na którą trafia reguła. */
enum class RuleList { BLOCK, ALLOW }

/** Rodzaj dopasowania. */
enum class RuleKind { NUMBER, PREFIX }

/**
 * Reguła użytkownika. [value] jest już znormalizowane ([PhoneNumbers.normalize] / [PhoneNumbers.normalizePrefix]).
 */
data class CallRule(
    val id: Long = 0,
    val list: RuleList,
    val kind: RuleKind,
    val value: String,
    val createdAt: Long = 0,
) {
    fun matches(number: String): Boolean = when (kind) {
        RuleKind.NUMBER -> number == value
        RuleKind.PREFIX -> number.startsWith(value)
    }
}

/** Co zrobić z niechcianym połączeniem. */
enum class BlockAction {
    /** Rozłącz (dzwoniący słyszy zajęte / poczta). */
    REJECT,

    /** Nie dzwoń, ale pozwól na połączenie — można odebrać z listy. */
    SILENCE,
}

/** Wynik weryfikacji STIR/SHAKEN (Android 11+). */
enum class Verification { PASSED, FAILED, NOT_VERIFIED }

/** Wynik bazy reputacji numerów (np. PhoneBlock, OdebraćTelefon.pl, Nieznany-Numer.pl, Tellows). */
data class ReputationVerdict(
    val source: String,
    val spam: Boolean,
    val votes: Int = 0,
    val category: String? = null,
)

fun interface NumberReputation {
    /** [number] znormalizowany. Implementacje offline (lokalna kopia bazy) lub na żądanie. */
    fun lookup(number: String): ReputationVerdict?

    companion object {
        val NONE = NumberReputation { null }
    }
}
