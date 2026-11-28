package io.github.jack4b.shield.data.calls

import io.github.jack4b.shield.data.db.CallRuleDao
import io.github.jack4b.shield.data.db.CallRuleEntity
import io.github.jack4b.shield.data.db.ScreenedCallDao
import io.github.jack4b.shield.data.db.ScreenedCallEntity
import io.github.jack4b.shield.engine.call.CallDecision
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.DecisionReason
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Zatrzymane połączenie w modelu UI. */
data class ScreenedCall(
    val id: Long,
    val number: String?,
    val timestamp: Long,
    val decision: Decision,
    val reason: DecisionReason,
    val ruleKind: RuleKind?,
    val ruleValue: String?,
    val reputationSource: String?,
)

/** Co zmieniło "Odblokuj" — do "Cofnij". */
data class UnblockResult(val addedAllow: CallRule?, val removedBlock: CallRule?)

class CallShieldRepository(
    private val rulesDao: CallRuleDao,
    private val callsDao: ScreenedCallDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val rules: Flow<List<CallRule>> = rulesDao.observeAll().map { list -> list.mapNotNull { it.toModel() } }

    val history: Flow<List<ScreenedCall>> = callsDao.observeRecent().map { list -> list.mapNotNull { it.toModel() } }

    suspend fun currentRules(): List<CallRule> = rulesDao.getAll().mapNotNull { it.toModel() }

    /** @return dodana reguła albo `null`, jeśli identyczna już istnieje. */
    suspend fun addRule(list: RuleList, kind: RuleKind, value: String): CallRule? {
        val entity = CallRuleEntity(list = list.name, kind = kind.name, value = value, createdAt = clock())
        val id = rulesDao.insert(entity)
        return if (id < 0) null else entity.copy(id = id).toModel()
    }

    suspend fun deleteRule(rule: CallRule) = rulesDao.delete(rule.id)

    /** Przywraca regułę po "Cofnij" (z oryginalną datą). */
    suspend fun restoreRule(rule: CallRule) {
        rulesDao.insert(CallRuleEntity(list = rule.list.name, kind = rule.kind.name, value = rule.value, createdAt = rule.createdAt))
    }

    /** Odblokuj = usuń jawną blokadę tego numeru i dodaj go do zaufanych (wygrywa też z prefiksami i heurystykami). */
    suspend fun unblock(number: String): UnblockResult {
        val removed = rulesDao.find(RuleList.BLOCK.name, RuleKind.NUMBER.name, number)?.toModel()
        if (removed != null) rulesDao.delete(removed.id)
        val added = addRule(RuleList.ALLOW, RuleKind.NUMBER, number)
        return UnblockResult(added, removed)
    }

    suspend fun undoUnblock(result: UnblockResult) {
        result.addedAllow?.let { rulesDao.delete(it.id) }
        result.removedBlock?.let { restoreRule(it) }
    }

    /** Blokuj numer na stałe — usuwa ewentualne zaufanie dla niego. */
    suspend fun blockNumber(number: String): CallRule? {
        rulesDao.find(RuleList.ALLOW.name, RuleKind.NUMBER.name, number)?.let { rulesDao.delete(it.id) }
        return addRule(RuleList.BLOCK, RuleKind.NUMBER, number)
    }

    suspend fun record(number: String?, decision: CallDecision): Long = callsDao.insert(
        ScreenedCallEntity(
            number = number,
            timestamp = clock(),
            decision = decision.decision.name,
            reason = decision.reason.name,
            ruleKind = decision.rule?.kind?.name,
            ruleValue = decision.rule?.value,
            reputationSource = decision.reputation?.source,
        ),
    )

    suspend fun recentAttempts(number: String, windowMinutes: Int): Int =
        callsDao.countFromNumberSince(number, clock() - windowMinutes * 60_000L)

    fun blockedSince(since: Long): Flow<Int> = callsDao.observeCountSince(since)

    suspend fun deleteHistory(call: ScreenedCall) = callsDao.delete(call.id)

    suspend fun restoreHistory(call: ScreenedCall) = callsDao.restore(
        ScreenedCallEntity(
            id = call.id,
            number = call.number,
            timestamp = call.timestamp,
            decision = call.decision.name,
            reason = call.reason.name,
            ruleKind = call.ruleKind?.name,
            ruleValue = call.ruleValue,
            reputationSource = call.reputationSource,
        ),
    )

    suspend fun clearHistory() = callsDao.clear()
}

private fun CallRuleEntity.toModel(): CallRule? {
    val list = runCatching { RuleList.valueOf(list) }.getOrNull() ?: return null
    val kind = runCatching { RuleKind.valueOf(kind) }.getOrNull() ?: return null
    return CallRule(id, list, kind, value, createdAt)
}

private fun ScreenedCallEntity.toModel(): ScreenedCall? {
    val decision = runCatching { Decision.valueOf(decision) }.getOrNull() ?: return null
    val reason = runCatching { DecisionReason.valueOf(reason) }.getOrNull() ?: return null
    return ScreenedCall(
        id = id,
        number = number,
        timestamp = timestamp,
        decision = decision,
        reason = reason,
        ruleKind = ruleKind?.let { runCatching { RuleKind.valueOf(it) }.getOrNull() },
        ruleValue = ruleValue,
        reputationSource = reputationSource,
    )
}
