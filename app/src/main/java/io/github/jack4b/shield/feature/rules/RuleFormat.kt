package io.github.jack4b.shield.feature.rules

import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.feature.calls.CallTexts

internal object RuleFormat {
    fun display(rule: CallRule): String =
        if (rule.kind == RuleKind.PREFIX) CallTexts.prefix(rule.value) else PhoneNumbers.format(rule.value)

    fun describe(rule: CallRule): String = "${CallTexts.listLabel(rule.list, rule.kind).lowercase()} ${display(rule)}"
}
