package io.github.jack4b.shield.data

import io.github.jack4b.shield.data.calls.LogType
import io.github.jack4b.shield.data.calls.LoggedCall
import io.github.jack4b.shield.engine.call.CallPolicy
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.CallScreeningEngine
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.NumberReputation
import io.github.jack4b.shield.engine.call.ReputationVerdict
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import io.github.jack4b.shield.feature.calls.CallManagerLogic
import io.github.jack4b.shield.feature.calls.CallerFilter
import io.github.jack4b.shield.feature.calls.CallerTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallManagerLogicTest {
    private val rep = NumberReputation { n ->
        when (n) {
            "+48222333444" -> ReputationVerdict("PhoneBlock", spam = true, votes = 9)
            "+48500600700" -> ReputationVerdict("PhoneBlock", spam = false, votes = 1)
            else -> null
        }
    }
    private val engine = CallScreeningEngine(rep)
    private val rules = listOf(
        CallRule(1, RuleList.BLOCK, RuleKind.NUMBER, "+48801234567"),
        CallRule(2, RuleList.ALLOW, RuleKind.NUMBER, "+48600100200"),
        CallRule(3, RuleList.BLOCK, RuleKind.PREFIX, "+4839"),
    )
    private fun call(raw: String?, t: Long, type: LogType = LogType.INCOMING, name: String? = null) = LoggedCall(raw, name, t, type)

    private fun build(calls: List<LoggedCall>, policy: CallPolicy = CallPolicy(enabled = false)) =
        CallManagerLogic.build(calls, "48", rules, policy, engine, rep)

    @Test
    fun `grupuje po numerze znormalizowanym, najnowsze na gorze`() {
        val list = build(
            listOf(
                call("222 333 444", 100, LogType.MISSED),
                call("+48222333444", 300, LogType.INCOMING),
                call("0048222333444", 200, LogType.MISSED),
                call("601222333", 250, LogType.OUTGOING, "Mama"),
                call(null, 50, LogType.MISSED),
                call(null, 40, LogType.MISSED),
            ),
        )
        assertEquals(listOf("+48222333444", "+48601222333", null), list.map { it.number })
        val spam = list.first()
        assertEquals(3, spam.count)
        assertEquals(2, spam.missed)
        assertEquals(300L, spam.last)
        assertEquals(LogType.INCOMING, spam.lastType)
        assertEquals(2, list.last().count)
    }

    @Test
    fun `ocena jak przy wlaczonej ochronie i etykiety`() {
        val list = build(
            listOf(
                call("222333444", 9), call("801234567", 8), call("600100200", 7), call("391234567", 6),
                call("500600700", 5), call("+2250700000000", 4), call("601222333", 3, name = "Mama"), call("512000111", 2), call(null, 1),
            ),
        ).associateBy { it.number }
        assertEquals(CallerTag.SPAM, list["+48222333444"]!!.tag)
        assertTrue(list["+48222333444"]!!.decision.isBlocked) // ocena mimo wyłączonego modułu
        assertEquals(CallerTag.BLOCKED, list["+48801234567"]!!.tag)
        assertTrue(CallManagerLogic.isBlockedByNumber(list["+48801234567"]!!))
        assertEquals(CallerTag.TRUSTED, list["+48600100200"]!!.tag)
        assertTrue(CallManagerLogic.isTrusted(list["+48600100200"]!!))
        assertEquals(CallerTag.BLOCKED_PREFIX, list["+48391234567"]!!.tag)
        assertFalse(CallManagerLogic.isBlockedByNumber(list["+48391234567"]!!))
        assertEquals(CallerTag.REPORTED, list["+48500600700"]!!.tag) // 1 zgłoszenie, poniżej progu spamu
        assertEquals(1, list["+48500600700"]!!.reputation!!.votes)
        assertEquals(CallerTag.WANGIRI, list["+2250700000000"]!!.tag)
        assertEquals(Decision.SILENCE, list["+2250700000000"]!!.decision.decision)
        assertNull(list["+48601222333"]!!.tag) // kontakt
        assertEquals(CallerTag.UNKNOWN, list["+48512000111"]!!.tag)
        assertEquals(CallerTag.HIDDEN, list[null]!!.tag)
    }

    @Test
    fun `identyfikacja numeru offline i etykieta 70x`() {
        val list = build(listOf(call("708123456", 3), call("221234567", 2), call("+4930123456", 1))).associateBy { it.number }
        assertEquals(io.github.jack4b.shield.engine.call.NumberInfo.Kind.PREMIUM, list["+48708123456"]!!.info!!.kind)
        assertEquals(CallerTag.PREMIUM, list["+48708123456"]!!.tag)
        assertEquals("Warszawa", list["+48221234567"]!!.info!!.region)
        assertEquals("de", list["+4930123456"]!!.info!!.countryIso)
    }

    @Test
    fun `filtry`() {
        val list = build(
            listOf(
                call("222333444", 9, LogType.MISSED), call("601222333", 3, LogType.INCOMING, "Mama"),
                call("512000111", 2, LogType.REJECTED), call("512999888", 1),
            ),
        )
        assertEquals(4, CallManagerLogic.filter(list, CallerFilter.ALL).size)
        assertEquals(3, CallManagerLogic.filter(list, CallerFilter.UNKNOWN).size)
        assertEquals(listOf("+48222333444"), CallManagerLogic.filter(list, CallerFilter.MISSED).map { it.number })
        assertEquals(setOf("+48222333444", "+48512000111"), CallManagerLogic.filter(list, CallerFilter.BLOCKED).map { it.number }.toSet())
    }
}
