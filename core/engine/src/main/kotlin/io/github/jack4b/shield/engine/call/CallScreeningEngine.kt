package io.github.jack4b.shield.engine.call

/** Ustawienia użytkownika wpływające na decyzję. */
data class CallPolicy(
    val enabled: Boolean = true,
    val blockAction: BlockAction = BlockAction.REJECT,
    /** Kontakty zawsze przechodzą (wymaga uprawnienia do kontaktów). */
    val allowContacts: Boolean = true,
    /** Drugie połączenie z tego samego numeru w krótkim czasie przechodzi (ktoś naprawdę próbuje się dodzwonić). */
    val allowRepeated: Boolean = true,
    val repeatedWindowMinutes: Int = 5,
    val blockHidden: Boolean = false,
    /** Połączenia z nieudaną weryfikacją numeru (podszywanie się pod numer) są wyciszane. */
    val silenceFailedVerification: Boolean = true,
    /** Włączone gotowe zestawy prefiksów (domyślnie: wangiri). */
    val prefixPacks: Set<PrefixPack> = setOf(PrefixPack.WANGIRI),
    /** Akcja dla zestawów prefiksów i pul call-center — domyślnie tylko wyciszenie. */
    val packAction: BlockAction = BlockAction.SILENCE,
    /** Wyciszaj numery zagraniczne spoza kontaktów i zaufanych. */
    val silenceForeign: Boolean = false,
    /** Tryb „tylko kontakty”: przechodzą wyłącznie kontakty i zaufane numery (np. dla starszej osoby). */
    val contactsOnly: Boolean = false,
    /** Ochrona przed pulą call-center (/1000): wycisza kolejne numery z bloku, w którym ≥2 numery to już spam. */
    val blockNeighborPools: Boolean = true,
    /** Sprawdzanie nieznanych numerów spoza kontaktów na żywo w włączonych polskich bazach (opt-in). */
    val liveLookup: Boolean = false,
    /** Czy spam potwierdzony w bazach na żywo ma być od razu blokowany/wyciszany (false = tylko alert „Kto dzwoni”). */
    val liveLookupBlock: Boolean = true,
    /** Czy potwierdzony spam ma być automatycznie zgłaszany do publicznej bazy PhoneBlock (wymaga klucza). */
    val autoReportSpam: Boolean = false,
)

/** Fakty o połączeniu zebrane przez usługę systemową. */
data class IncomingCall(
    /** Znormalizowany numer albo `null`, gdy ukryty/nieznany. */
    val number: String?,
    val isContact: Boolean = false,
    val verification: Verification = Verification.NOT_VERIFIED,
    /** Ile razy ten numer dzwonił (i został zatrzymany) w oknie [CallPolicy.repeatedWindowMinutes]. */
    val recentAttempts: Int = 0,
    /** Kod kraju sieci/SIM bez „+” (np. „48”) — do rozpoznania numerów zagranicznych. */
    val homeCountryCode: String = PhoneNumbers.DEFAULT_COUNTRY_CODE,
    /** Liczba innych numerów spamowych w lokalnej bazie reputacji z tej samej puli /1000. */
    val neighborSpamCount: Int = 0,
)

enum class Decision { ALLOW, SILENCE, REJECT }

enum class DecisionReason {
    SHIELD_OFF,
    ALLOW_RULE,
    CONTACT,
    BLOCK_RULE,
    HIDDEN_NUMBER,
    CONTACTS_ONLY,
    REPEATED_CALL,
    REPUTATION,
    NEIGHBOR_POOL,
    PREFIX_PACK,
    FOREIGN_NUMBER,
    VERIFICATION_FAILED,
    NO_MATCH,
}

data class CallDecision(
    val decision: Decision,
    val reason: DecisionReason,
    /** Reguła, która zadecydowała (dla historii i „Odblokuj”). */
    val rule: CallRule? = null,
    val reputation: ReputationVerdict? = null,
) {
    val isBlocked: Boolean get() = decision != Decision.ALLOW
}

/**
 * Kolejność decyzji (pierwsza pasująca wygrywa):
 * 1. Zaufane reguły użytkownika → przepuść.
 * 2. Kontakt → przepuść.
 * 3. Blokady użytkownika (numer, potem prefiks) → akcja blokady.
 * 4. Numer ukryty (jeśli włączone) → akcja blokady.
 * 5. Powtórne połączenie → przepuść (ratuje przed fałszywym alarmem heurystyk i baz).
 * 6. Baza reputacji (spam z PhoneBlock / polskich baz w cache) → akcja blokady.
 * 7. Pula call-center (/1000 z ≥2 numerami spamowymi) → akcja zestawów (domyślnie wycisz).
 * 8. Gotowe zestawy prefiksów (wangiri, VoIP, 70x) → akcja zestawów (domyślnie wycisz).
 * 9. Numer zagraniczny (jeśli włączone) → wycisz.
 * 10. Nieudana weryfikacja STIR/SHAKEN → wycisz (nigdy nie odrzucaj — to tylko sygnał).
 * 11. Reszta → przepuść.
 *
 * Jawne reguły użytkownika są ważniejsze niż heurystyki, a heurystyki mogą najwyżej wyciszyć.
 */
class CallScreeningEngine(
    private val reputation: NumberReputation = NumberReputation.NONE,
) {

    fun evaluate(call: IncomingCall, rules: List<CallRule>, policy: CallPolicy): CallDecision {
        if (!policy.enabled) return CallDecision(Decision.ALLOW, DecisionReason.SHIELD_OFF)
        val blocked = if (policy.blockAction == BlockAction.REJECT) Decision.REJECT else Decision.SILENCE
        val packDecision = if (policy.packAction == BlockAction.REJECT) Decision.REJECT else Decision.SILENCE
        val number = call.number

        if (number != null) {
            bestMatch(rules, RuleList.ALLOW, number)?.let { return CallDecision(Decision.ALLOW, DecisionReason.ALLOW_RULE, it) }
        }
        if (call.isContact && policy.allowContacts) return CallDecision(Decision.ALLOW, DecisionReason.CONTACT)

        if (number != null) {
            bestMatch(rules, RuleList.BLOCK, number)?.let { return CallDecision(blocked, DecisionReason.BLOCK_RULE, it) }
        } else if (policy.blockHidden) {
            return CallDecision(blocked, DecisionReason.HIDDEN_NUMBER)
        }

        if (policy.allowRepeated && call.recentAttempts > 0) {
            return CallDecision(Decision.ALLOW, DecisionReason.REPEATED_CALL)
        }

        // Tylko kontakty: wszystko spoza kontaktów i zaufanych jest zatrzymywane (powtórne połączenie wyżej nadal przechodzi).
        if (policy.contactsOnly) return CallDecision(blocked, DecisionReason.CONTACTS_ONLY)

        if (number != null) {
            reputation.lookup(number)?.takeIf { it.spam }?.let {
                return CallDecision(blocked, DecisionReason.REPUTATION, reputation = it)
            }
        }

        if (policy.blockNeighborPools && number != null) {
            val pool = neighborPoolPrefix(number)
            if (pool != null) {
                val blockedNeighbors = rules.count {
                    it.list == RuleList.BLOCK && it.kind == RuleKind.NUMBER && it.value != number && it.value.startsWith(pool)
                }
                if (blockedNeighbors + call.neighborSpamCount >= NEIGHBOR_POOL_THRESHOLD) {
                    return CallDecision(
                        packDecision,
                        DecisionReason.NEIGHBOR_POOL,
                        CallRule(list = RuleList.BLOCK, kind = RuleKind.PREFIX, value = pool),
                    )
                }
            }
        }

        if (number != null) {
            for (pack in policy.prefixPacks) {
                val prefix = pack.match(number, call.homeCountryCode) ?: continue
                return CallDecision(packDecision, DecisionReason.PREFIX_PACK, CallRule(list = RuleList.BLOCK, kind = RuleKind.PREFIX, value = prefix))
            }
            if (policy.silenceForeign && number.startsWith("+") && !number.startsWith("+${call.homeCountryCode}")) {
                return CallDecision(Decision.SILENCE, DecisionReason.FOREIGN_NUMBER)
            }
        }

        if (call.verification == Verification.FAILED && policy.silenceFailedVerification) {
            return CallDecision(Decision.SILENCE, DecisionReason.VERIFICATION_FAILED)
        }
        return CallDecision(Decision.ALLOW, DecisionReason.NO_MATCH)
    }

    /** Dokładny numer ma pierwszeństwo przed prefiksem; dłuższy prefiks przed krótszym. */
    private fun bestMatch(rules: List<CallRule>, list: RuleList, number: String): CallRule? =
        rules.asSequence()
            .filter { it.list == list && it.matches(number) }
            .maxWithOrNull(compareBy<CallRule> { it.kind == RuleKind.NUMBER }.thenBy { it.value.length })

    companion object {
        const val NEIGHBOR_POOL_THRESHOLD = 2

        /**
         * Prefiks bloku `/1000` (bez ostatnich 3 cyfr) dla numerów E.164 o długości ≥ 10 cyfr
         * (np. `+48732202060` → `+48732202`). Zwraca `null` dla numerów krótkich.
         */
        fun neighborPoolPrefix(number: String): String? {
            if (!number.startsWith("+")) return null
            val digits = number.drop(1)
            if (digits.length < 10 || !digits.all(Char::isDigit)) return null
            return number.dropLast(3)
        }
    }
}
