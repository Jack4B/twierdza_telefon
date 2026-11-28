package io.github.jack4b.shield.data.links

import io.github.jack4b.shield.data.db.CheckedLinkDao
import io.github.jack4b.shield.data.db.CheckedLinkEntity
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.LinkReport
import io.github.jack4b.shield.engine.link.Verdict
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class LinkOrigin { SHARE, APP }

data class CheckedLink(
    val id: Long,
    val url: String,
    val host: String,
    val verdict: Verdict,
    val primaryCode: FindingCode?,
    val primaryDetail: String?,
    val origin: LinkOrigin,
    val timestamp: Long,
)

/** Historia linków — tylko podejrzane i niebezpieczne (bezpieczne sprawdzenia nie zostawiają śladu). */
class LinkHistoryRepository(
    private val dao: CheckedLinkDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val history: Flow<List<CheckedLink>> = dao.observeRecent().map { list -> list.mapNotNull { it.toModel() } }

    fun flaggedSince(since: Long): Flow<Int> = dao.observeCountSince(since)

    suspend fun recordIfFlagged(report: LinkReport, origin: LinkOrigin) {
        if (report.verdict != Verdict.SUSPICIOUS && report.verdict != Verdict.DANGEROUS) return
        val primary = report.primaryFinding
        dao.insert(
            CheckedLinkEntity(
                url = report.cleanedUrl,
                host = report.url.unicodeHost,
                verdict = report.verdict.name,
                primaryCode = primary?.code?.name,
                primaryDetail = primary?.detail,
                origin = origin.name,
                timestamp = clock(),
            ),
        )
    }

    suspend fun delete(link: CheckedLink) = dao.delete(link.id)

    suspend fun restore(link: CheckedLink) = dao.restore(
        CheckedLinkEntity(
            link.id, link.url, link.host, link.verdict.name, link.primaryCode?.name, link.primaryDetail, link.origin.name, link.timestamp,
        ),
    )

    suspend fun clear() = dao.clear()
}

private fun CheckedLinkEntity.toModel(): CheckedLink? {
    val v = runCatching { Verdict.valueOf(verdict) }.getOrNull() ?: return null
    return CheckedLink(
        id = id,
        url = url,
        host = host,
        verdict = v,
        primaryCode = primaryCode?.let { runCatching { FindingCode.valueOf(it) }.getOrNull() },
        primaryDetail = primaryDetail,
        origin = runCatching { LinkOrigin.valueOf(origin) }.getOrDefault(LinkOrigin.APP),
        timestamp = timestamp,
    )
}
