package io.github.jack4b.shield.feature.calls

import android.content.res.Resources
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.calls.ScreenedCall
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.DecisionReason
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.PrefixPack
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList

/** Teksty Call Shield (zasoby PL/EN) — wspólne dla ekranów i powiadomień. */
object CallTexts {

    fun number(r: Resources, normalized: String?): String = normalized?.let(PhoneNumbers::format) ?: r.getString(R.string.ct_hidden)

    fun decision(r: Resources, decision: Decision): String = r.getString(
        when (decision) {
            Decision.REJECT -> R.string.ct_rejected
            Decision.SILENCE -> R.string.ct_silenced
            Decision.ALLOW -> R.string.ct_allowed
        },
    )

    fun reason(r: Resources, reason: DecisionReason, ruleKind: RuleKind?, ruleValue: String?, reputationSource: String?): String = when (reason) {
        DecisionReason.BLOCK_RULE ->
            if (ruleKind == RuleKind.PREFIX && ruleValue != null) r.getString(R.string.cr_block_rule_prefix, prefix(ruleValue)) else r.getString(R.string.cr_block_rule)
        DecisionReason.HIDDEN_NUMBER -> r.getString(R.string.cr_hidden_number)
        DecisionReason.CONTACTS_ONLY -> r.getString(R.string.cr_contacts_only)
        DecisionReason.REPUTATION -> r.getString(R.string.cr_reputation) + (reputationSource?.let { " " + r.getString(R.string.paren, it) } ?: "")
        DecisionReason.PREFIX_PACK -> when (ruleValue?.let(PrefixPack::forPrefix)) {
            PrefixPack.PL_VOIP -> r.getString(R.string.cr_pl_voip)
            else -> r.getString(R.string.cr_wangiri) + (ruleValue?.let { " ($it…)" } ?: "") + r.getString(R.string.cr_dont_call_back)
        }
        DecisionReason.FOREIGN_NUMBER -> r.getString(R.string.cr_foreign_number)
        DecisionReason.VERIFICATION_FAILED -> r.getString(R.string.cr_verification_failed)
        DecisionReason.ALLOW_RULE -> r.getString(R.string.cr_allow_rule)
        DecisionReason.CONTACT -> r.getString(R.string.cr_contact)
        DecisionReason.REPEATED_CALL -> r.getString(R.string.cr_repeated_call)
        DecisionReason.SHIELD_OFF -> r.getString(R.string.cr_shield_off)
        DecisionReason.NO_MATCH -> r.getString(R.string.cr_no_match)
    }

    fun reason(r: Resources, call: ScreenedCall): String = reason(r, call.reason, call.ruleKind, call.ruleValue, call.reputationSource)

    fun prefix(value: String): String = (if (value.startsWith("+")) PhoneNumbers.format(value) else value) + "…"

    fun listLabel(r: Resources, list: RuleList, kind: RuleKind): String = r.getString(
        when (list to kind) {
            RuleList.BLOCK to RuleKind.NUMBER -> R.string.ct_blocked_number
            RuleList.BLOCK to RuleKind.PREFIX -> R.string.ct_blocked_prefix
            RuleList.ALLOW to RuleKind.NUMBER -> R.string.cr_allow_rule
            else -> R.string.ct_trusted_prefix
        },
    )
}
