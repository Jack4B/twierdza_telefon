package io.github.jack4b.shield.data.messages

import io.github.jack4b.shield.data.db.MessageRuleDao
import io.github.jack4b.shield.data.db.MessageRuleEntity
import io.github.jack4b.shield.data.db.ScreenedMessageDao
import io.github.jack4b.shield.data.db.ScreenedMessageEntity
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageReport
import io.github.jack4b.shield.engine.message.MessageSignal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class MessageRuleType { KEYWORD, TRUSTED_SENDER }

data class MessageRule(val id: Long, val type: MessageRuleType, val value: String, val createdAt: Long)

data class ScreenedMessage(
    val id: Long,
    val appPackage: String,
    val appLabel: String?,
    val sender: String?,
    val excerpt: String?,
    val timestamp: Long,
    val verdict: Verdict,
    val signals: List<MessageSignal>,
    val primaryDetail: String?,
    val links: List<String>,
)

/** Reguły dla analizatora — ładowane przy każdej wiadomości (tabela jest mała). */
data class MessageRuleSet(val keywords: List<String>, val trustedSenders: Set<String>)

class MessageShieldRepository(
    private val messagesDao: ScreenedMessageDao,
    private val rulesDao: MessageRuleDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val history: Flow<List<ScreenedMessage>> = messagesDao.observeRecent().map { list -> list.mapNotNull { it.toModel() } }

    val rules: Flow<List<MessageRule>> = rulesDao.observeAll().map { list -> list.mapNotNull { it.toModel() } }

    suspend fun ruleSet(): MessageRuleSet {
        val all = rulesDao.getAll().mapNotNull { it.toModel() }
        return MessageRuleSet(
            keywords = all.filter { it.type == MessageRuleType.KEYWORD }.map { it.value },
            trustedSenders = all.filter { it.type == MessageRuleType.TRUSTED_SENDER }.map { it.value }.toSet(),
        )
    }

    suspend fun addRule(type: MessageRuleType, value: String): MessageRule? {
        val clean = value.trim()
        if (clean.isEmpty()) return null
        val entity = MessageRuleEntity(type = type.name, value = clean, createdAt = clock())
        val id = rulesDao.insert(entity)
        return if (id < 0) null else entity.copy(id = id).toModel()
    }

    suspend fun deleteRule(rule: MessageRule) = rulesDao.delete(rule.id)

    suspend fun restoreRule(rule: MessageRule) {
        rulesDao.insert(MessageRuleEntity(type = rule.type.name, value = rule.value, createdAt = rule.createdAt))
    }

    /**
     * Zapisuje oznaczoną wiadomość. [storeText] = false → treść nie jest zapisywana (tylko nadawca, powody, linki).
     */
    suspend fun record(appPackage: String, appLabel: String?, report: MessageReport, storeText: Boolean): Long =
        messagesDao.insert(
            ScreenedMessageEntity(
                appPackage = appPackage,
                appLabel = appLabel,
                sender = report.sender,
                excerpt = if (storeText) report.text.take(EXCERPT_LENGTH) else null,
                timestamp = clock(),
                verdict = report.verdict.name,
                signals = report.findings.joinToString(",") { it.signal.name },
                primaryDetail = report.primaryFinding?.detail,
                links = report.links.joinToString("\n") { it.cleanedUrl },
            ),
        )

    fun flaggedSince(since: Long): Flow<Int> = messagesDao.observeCountSince(since)

    suspend fun delete(message: ScreenedMessage) = messagesDao.delete(message.id)

    suspend fun restore(message: ScreenedMessage) = messagesDao.restore(
        ScreenedMessageEntity(
            id = message.id,
            appPackage = message.appPackage,
            appLabel = message.appLabel,
            sender = message.sender,
            excerpt = message.excerpt,
            timestamp = message.timestamp,
            verdict = message.verdict.name,
            signals = message.signals.joinToString(",") { it.name },
            primaryDetail = message.primaryDetail,
            links = message.links.joinToString("\n"),
        ),
    )

    suspend fun clearHistory() = messagesDao.clear()

    companion object {
        const val EXCERPT_LENGTH = 400
    }
}

private fun MessageRuleEntity.toModel(): MessageRule? {
    val t = runCatching { MessageRuleType.valueOf(type) }.getOrNull() ?: return null
    return MessageRule(id, t, value, createdAt)
}

private fun ScreenedMessageEntity.toModel(): ScreenedMessage? {
    val v = runCatching { Verdict.valueOf(verdict) }.getOrNull() ?: return null
    return ScreenedMessage(
        id = id,
        appPackage = appPackage,
        appLabel = appLabel,
        sender = sender,
        excerpt = excerpt,
        timestamp = timestamp,
        verdict = v,
        signals = signals.split(',').mapNotNull { runCatching { MessageSignal.valueOf(it) }.getOrNull() },
        primaryDetail = primaryDetail,
        links = links.split('\n').filter { it.isNotBlank() },
    )
}
