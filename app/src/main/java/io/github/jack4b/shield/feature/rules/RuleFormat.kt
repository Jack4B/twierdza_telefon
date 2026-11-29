package io.github.jack4b.shield.feature.rules

import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.feature.calls.CallTexts

internal object RuleFormat {
    fun display(rule: CallRule): String =
        if (rule.kind == RuleKind.PREFIX) CallTexts.prefix(rule.value) else PhoneNumbers.format(rule.value)

    fun describe(r: android.content.res.Resources, rule: CallRule): String =
        r.getString(io.github.jack4b.shield.R.string.rule_described, CallTexts.listLabel(r, rule.list, rule.kind).lowercase(), display(rule))
}
