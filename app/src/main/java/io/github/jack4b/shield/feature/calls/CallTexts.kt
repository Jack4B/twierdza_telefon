package io.github.jack4b.shield.feature.calls

import io.github.jack4b.shield.data.calls.ScreenedCall
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.DecisionReason
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.PrefixPack
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList

object CallTexts {

    fun number(normalized: String?): String = normalized?.let(PhoneNumbers::format) ?: "Numer ukryty"

    fun decision(decision: Decision): String = when (decision) {
        Decision.REJECT -> "Odrzucone"
        Decision.SILENCE -> "Wyciszone"
        Decision.ALLOW -> "Przepuszczone"
    }

    fun reason(reason: DecisionReason, ruleKind: RuleKind?, ruleValue: String?, reputationSource: String?): String = when (reason) {
        DecisionReason.BLOCK_RULE ->
            if (ruleKind == RuleKind.PREFIX && ruleValue != null) "Prefiks ${prefix(ruleValue)}" else "Twoja lista blokad"
        DecisionReason.HIDDEN_NUMBER -> "Blokada numerów ukrytych"
        DecisionReason.CONTACTS_ONLY -> "Spoza kontaktów (tryb „tylko kontakty”)"
        DecisionReason.REPUTATION -> "Zgłoszony jako spam" + (reputationSource?.let { " ($it)" } ?: "")
        DecisionReason.PREFIX_PACK -> when (ruleValue?.let(PrefixPack::forPrefix)) {
            PrefixPack.PL_VOIP -> "Numer VoIP (+48\u00A039…) — zwykle telemarketing"
            else -> "Kierunek wangiri" + (ruleValue?.let { " ($it…)" } ?: "") + " — nie oddzwaniaj"
        }
        DecisionReason.FOREIGN_NUMBER -> "Nieznany numer zagraniczny"
        DecisionReason.VERIFICATION_FAILED -> "Nieudana weryfikacja numeru — możliwe podszywanie"
        DecisionReason.ALLOW_RULE -> "Zaufany numer"
        DecisionReason.CONTACT -> "Kontakt"
        DecisionReason.REPEATED_CALL -> "Powtórne połączenie"
        DecisionReason.SHIELD_OFF -> "Ochrona wyłączona"
        DecisionReason.NO_MATCH -> "Brak dopasowania"
    }

    fun reason(call: ScreenedCall): String = reason(call.reason, call.ruleKind, call.ruleValue, call.reputationSource)

    fun prefix(value: String): String = (if (value.startsWith("+")) PhoneNumbers.format(value) else value) + "…"

    fun listLabel(list: RuleList, kind: RuleKind): String = when (list to kind) {
        RuleList.BLOCK to RuleKind.NUMBER -> "Zablokowany numer"
        RuleList.BLOCK to RuleKind.PREFIX -> "Zablokowany prefiks"
        RuleList.ALLOW to RuleKind.NUMBER -> "Zaufany numer"
        else -> "Zaufany prefiks"
    }
}
