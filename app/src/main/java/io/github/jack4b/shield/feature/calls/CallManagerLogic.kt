package io.github.jack4b.shield.feature.calls

import androidx.annotation.StringRes
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.calls.LogType
import io.github.jack4b.shield.data.calls.LoggedCall
import io.github.jack4b.shield.engine.call.CallDecision
import io.github.jack4b.shield.engine.call.CallPolicy
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.CallScreeningEngine
import io.github.jack4b.shield.engine.call.DecisionReason
import io.github.jack4b.shield.engine.call.IncomingCall
import io.github.jack4b.shield.engine.call.NumberInfo
import io.github.jack4b.shield.engine.call.NumberReputation
import io.github.jack4b.shield.engine.call.PhoneNumberInfo
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.PrefixPack
import io.github.jack4b.shield.engine.call.ReputationVerdict
import io.github.jack4b.shield.engine.call.RuleKind

/**
 * Jeden numer w Menedżerze połączeń: połączenia z rejestru zgrupowane po numerze
 * i ocena „co Tarcza zrobiłaby teraz” (te same reguły co przy prawdziwym połączeniu).
 */
data class Caller(
    /** Znormalizowany numer albo `null` (ukryty). */
    val number: String?,
    val name: String?,
    val last: Long,
    val lastType: LogType,
    val count: Int,
    val missed: Int,
    val decision: CallDecision,
    /** Zgłoszenia w lokalnej kopii PhoneBlock (także poniżej progu spamu). */
    val reputation: ReputationVerdict? = null,
    /** Rodzaj numeru i region/kraj — offline, z planu numeracji. */
    val info: NumberInfo? = null,
) {
    val key: String get() = number ?: HIDDEN_KEY
    val tag: CallerTag? get() = CallManagerLogic.tag(this)

    companion object {
        const val HIDDEN_KEY = "hidden"
    }
}

enum class Tone { SAFE, WARN, DANGER, NEUTRAL }

/** Krótka etykieta stanu numeru (pigułka na liście). */
enum class CallerTag(@StringRes val label: Int, val tone: Tone) {
    TRUSTED(R.string.cm_tag_trusted, Tone.SAFE),
    BLOCKED(R.string.cm_tag_blocked, Tone.DANGER),
    BLOCKED_PREFIX(R.string.cm_tag_blocked_prefix, Tone.DANGER),
    SPAM(R.string.cm_tag_spam, Tone.DANGER),
    POOL(R.string.cm_tag_pool, Tone.WARN),
    REPORTED(R.string.cm_tag_reported, Tone.WARN),
    PREMIUM(R.string.cm_tag_premium, Tone.WARN),
    WANGIRI(R.string.cm_tag_wangiri, Tone.WARN),
    VOIP(R.string.cm_tag_voip, Tone.WARN),
    FOREIGN(R.string.cm_tag_foreign, Tone.WARN),
    HIDDEN(R.string.cm_tag_hidden, Tone.WARN),
    NOT_CONTACT(R.string.cm_tag_not_contact, Tone.WARN),
    UNKNOWN(R.string.cm_tag_unknown, Tone.NEUTRAL),
}

enum class CallerFilter(@StringRes val label: Int) {
    ALL(R.string.cm_filter_all),
    UNKNOWN(R.string.cm_filter_unknown),
    MISSED(R.string.cm_filter_missed),
    BLOCKED(R.string.cm_filter_blocked),
}

object CallManagerLogic {

    /** Grupuje rejestr po numerze (najnowsze na górze) i ocenia każdy numer silnikiem Call Shield. */
    fun build(
        calls: List<LoggedCall>,
        homeCountryCode: String,
        rules: List<CallRule>,
        policy: CallPolicy,
        engine: CallScreeningEngine,
        reputation: NumberReputation,
        neighborCount: (String) -> Int = { 0 },
    ): List<Caller> {
        val groups = LinkedHashMap<String, MutableList<Pair<String?, LoggedCall>>>()
        calls.sortedByDescending { it.timestamp }.forEach { call ->
            val number = PhoneNumbers.normalize(call.raw, homeCountryCode)
            groups.getOrPut(number ?: Caller.HIDDEN_KEY) { mutableListOf() } += number to call
        }
        return groups.values.map { list ->
            val (number, latest) = list.first()
            val name = list.firstNotNullOfOrNull { it.second.name }
            evaluate(number, name, homeCountryCode, rules, policy, engine, reputation, neighborCount).copy(
                last = latest.timestamp,
                lastType = latest.type,
                count = list.size,
                missed = list.count { it.second.type == LogType.MISSED },
            )
        }
    }

    /** Ocena pojedynczego numeru (także wpisanego ręcznie). Ochrona liczona jako włączona — pokazujemy, co by się stało. */
    fun evaluate(
        number: String?,
        name: String?,
        homeCountryCode: String,
        rules: List<CallRule>,
        policy: CallPolicy,
        engine: CallScreeningEngine,
        reputation: NumberReputation,
        neighborCount: (String) -> Int = { 0 },
    ): Caller {
        val decision = engine.evaluate(
            IncomingCall(
                number = number,
                isContact = name != null,
                homeCountryCode = homeCountryCode,
                neighborSpamCount = number?.let { runCatching { neighborCount(it) }.getOrDefault(0) } ?: 0,
            ),
            rules,
            policy.copy(enabled = true),
        )
        val rep = decision.reputation ?: number?.let { runCatching { reputation.lookup(it) }.getOrNull() }
        return Caller(number, name, 0, LogType.OTHER, 0, 0, decision, rep, number?.let { PhoneNumberInfo.describe(it, homeCountryCode) })
    }

    fun tag(c: Caller): CallerTag? {
        val d = c.decision
        return when (d.reason) {
            DecisionReason.ALLOW_RULE -> CallerTag.TRUSTED
            DecisionReason.BLOCK_RULE -> if (d.rule?.kind == RuleKind.PREFIX) CallerTag.BLOCKED_PREFIX else CallerTag.BLOCKED
            DecisionReason.REPUTATION -> CallerTag.SPAM
            DecisionReason.NEIGHBOR_POOL -> CallerTag.POOL
            DecisionReason.PREFIX_PACK -> when (d.rule?.value?.let(PrefixPack::forPrefix)) {
                PrefixPack.PL_VOIP -> CallerTag.VOIP
                PrefixPack.PL_PREMIUM -> CallerTag.PREMIUM
                else -> CallerTag.WANGIRI
            }
            DecisionReason.FOREIGN_NUMBER -> CallerTag.FOREIGN
            DecisionReason.HIDDEN_NUMBER -> CallerTag.HIDDEN
            DecisionReason.CONTACTS_ONLY -> CallerTag.NOT_CONTACT
            DecisionReason.CONTACT -> null
            else -> when {
                c.number == null -> CallerTag.HIDDEN
                (c.reputation?.votes ?: 0) > 0 -> CallerTag.REPORTED
                c.info?.kind == NumberInfo.Kind.PREMIUM -> CallerTag.PREMIUM
                c.name == null -> CallerTag.UNKNOWN
                else -> null
            }
        }
    }

    fun filter(callers: List<Caller>, filter: CallerFilter): List<Caller> = when (filter) {
        CallerFilter.ALL -> callers
        CallerFilter.UNKNOWN -> callers.filter { it.name == null }
        CallerFilter.MISSED -> callers.filter { it.missed > 0 }
        CallerFilter.BLOCKED -> callers.filter { it.decision.isBlocked || it.lastType == LogType.REJECTED || it.lastType == LogType.BLOCKED }
    }

    /** Jawna blokada tego numeru (nie prefiks) — wtedy akcja to „Odblokuj”. */
    fun isBlockedByNumber(c: Caller): Boolean = c.decision.reason == DecisionReason.BLOCK_RULE && c.decision.rule?.kind == RuleKind.NUMBER

    fun isTrusted(c: Caller): Boolean = c.decision.reason == DecisionReason.ALLOW_RULE && c.decision.rule?.kind == RuleKind.NUMBER
}
