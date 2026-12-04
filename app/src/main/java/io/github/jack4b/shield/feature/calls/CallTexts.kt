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
        DecisionReason.NEIGHBOR_POOL -> r.getString(R.string.cr_neighbor_pool, ruleValue?.let(::prefix).orEmpty())
        DecisionReason.PREFIX_PACK -> when (ruleValue?.let(PrefixPack::forPrefix)) {
            PrefixPack.PL_VOIP -> r.getString(R.string.cr_pl_voip)
            PrefixPack.PL_PREMIUM -> r.getString(R.string.cr_pl_premium)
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

    /** „Komórkowy”, „Stacjonarny · Warszawa”, „Komórkowy · pula 3S / VoIP”, „Zagraniczny · …” — identyfikacja offline. */
    fun info(r: Resources, info: io.github.jack4b.shield.engine.call.NumberInfo): String {
        val base = when (info.kind) {
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.MOBILE -> r.getString(R.string.nt_mobile)
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.LANDLINE -> info.region?.let { r.getString(R.string.nt_landline_region, it) } ?: r.getString(R.string.nt_landline)
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.VOIP -> r.getString(R.string.nt_voip)
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.TOLL_FREE -> r.getString(R.string.nt_toll_free)
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.SHARED_COST -> r.getString(R.string.nt_shared_cost)
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.PREMIUM -> r.getString(R.string.nt_premium)
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.SHORT -> r.getString(R.string.nt_short)
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.DOMESTIC -> r.getString(R.string.nt_domestic)
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.FOREIGN -> r.getString(
                R.string.nt_foreign,
                info.countryIso?.let { java.util.Locale.Builder().setRegion(it.uppercase()).build().getDisplayCountry(r.configuration.locales[0]) }?.takeIf { it.isNotBlank() }
                    ?: r.getString(R.string.nt_unknown_country),
                info.countryCode.orEmpty(),
            )
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.SATELLITE -> r.getString(R.string.nt_satellite, info.countryCode.orEmpty())
            io.github.jack4b.shield.engine.call.NumberInfo.Kind.UNKNOWN -> r.getString(R.string.nt_unknown)
        }
        // Dla znanych hurtowych pul VoIP/call-center pokazujemy od razu etykietę puli UKE.
        return if (info.voipPool && !info.carrierHint.isNullOrBlank() && info.kind != io.github.jack4b.shield.engine.call.NumberInfo.Kind.VOIP) {
            r.getString(R.string.nt_uke_pool, base, info.carrierHint)
        } else {
            base
        }
    }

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
