package io.github.jack4b.shield.data.adblock

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.jack4b.shield.data.db.FeedDao
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.engine.dns.DnsFilter
import io.github.jack4b.shield.engine.dns.DomainSet
import io.github.jack4b.shield.engine.dns.FilterListParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection

private val Context.adblockStore: DataStore<Preferences> by preferencesDataStore(name = "adblock")

/** Ustawienia, listy i aktualny filtr blokera reklam. */
class AdblockRepository(context: Context, private val feeds: FeedDao, private val securityConsent: suspend () -> Set<FeedSource>) {
    private val app = context.applicationContext
    private val store = app.adblockStore
    private val dir = File(app.filesDir, "adblock").apply { mkdirs() }
    private val meta = app.getSharedPreferences("adblock_lists", Context.MODE_PRIVATE)

    val settings: Flow<AdblockSettings> = store.data.map { p ->
        AdblockSettings(
            enabled = p[ENABLED] ?: false,
            pausedUntil = p[PAUSED] ?: 0,
            excludedApps = p[EXCLUDED] ?: emptySet(),
            userBlocked = p[USER_BLOCKED] ?: emptySet(),
            userAllowed = p[USER_ALLOWED] ?: emptySet(),
            lists = p[LISTS]?.mapNotNull(AdblockList::fromId)?.toSet() ?: AdblockList.defaults,
            securityFeeds = p[SECURITY] ?: true,
            upstream = p[UPSTREAM]?.let { runCatching { DnsUpstream.valueOf(it) }.getOrNull() } ?: DnsUpstream.SYSTEM,
            nxdomain = p[NXDOMAIN] ?: false,
            logEnabled = p[LOG] ?: false,
        )
    }

    suspend fun current(): AdblockSettings = settings.first()

    suspend fun setEnabled(v: Boolean) = store.edit { it[ENABLED] = v; if (!v) it[PAUSED] = 0 }
    suspend fun pauseFor(minutes: Int) = store.edit { it[PAUSED] = System.currentTimeMillis() + minutes * 60_000L }
    suspend fun resume() = store.edit { it[PAUSED] = 0 }
    suspend fun setExcluded(pkg: String, excluded: Boolean) = store.edit {
        val cur = it[EXCLUDED] ?: emptySet()
        it[EXCLUDED] = if (excluded) cur + pkg else cur - pkg
    }
    suspend fun setList(list: AdblockList, on: Boolean) = store.edit {
        val cur = it[LISTS]?.toSet() ?: AdblockList.defaults.map(AdblockList::id).toSet()
        it[LISTS] = if (on) cur + list.id else cur - list.id
    }
    suspend fun setSecurityFeeds(v: Boolean) = store.edit { it[SECURITY] = v }
    suspend fun setUpstream(v: DnsUpstream) = store.edit { it[UPSTREAM] = v.name }
    suspend fun setNxdomain(v: Boolean) = store.edit { it[NXDOMAIN] = v }
    suspend fun setLogEnabled(v: Boolean) = store.edit { it[LOG] = v }

    /** Własna reguła domeny; dodanie do jednej listy usuwa z drugiej. */
    suspend fun addUserDomain(domain: String, block: Boolean): Boolean {
        val d = normalizeDomain(domain) ?: return false
        store.edit {
            val blocked = it[USER_BLOCKED] ?: emptySet()
            val allowed = it[USER_ALLOWED] ?: emptySet()
            it[USER_BLOCKED] = if (block) blocked + d else blocked - d
            it[USER_ALLOWED] = if (block) allowed - d else allowed + d
        }
        return true
    }

    suspend fun removeUserDomain(domain: String) = store.edit {
        it[USER_BLOCKED] = (it[USER_BLOCKED] ?: emptySet()) - domain
        it[USER_ALLOWED] = (it[USER_ALLOWED] ?: emptySet()) - domain
    }

    // ---------- Listy ----------

    private val _status = MutableStateFlow(readStatus())
    val listStatus: StateFlow<Map<AdblockList, ListStatus>> = _status.asStateFlow()

    private fun readStatus(): Map<AdblockList, ListStatus> = AdblockList.entries.mapNotNull { l ->
        val count = meta.getInt("${l.id}.count", -1)
        if (count < 0 || !file(l).exists()) null else l to ListStatus(count, meta.getLong("${l.id}.updated", 0))
    }.toMap()

    private fun file(l: AdblockList) = File(dir, "${l.id}.txt")

    /** Pobiera listę (tylko po akcji użytkownika albo przy pierwszym włączeniu modułu). */
    suspend fun download(list: AdblockList): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = File(dir, "${list.id}.part")
            val c = URL(list.url).openConnection() as HttpsURLConnection
            try {
                c.connectTimeout = 20_000; c.readTimeout = 90_000
                c.setRequestProperty("User-Agent", "Tarcza (FOSS)")
                if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
                c.inputStream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_BYTES) throw IOException("Lista jest za duża")
                            out.write(buf, 0, n)
                        }
                    }
                }
            } finally {
                c.disconnect()
            }
            val count = FilterListParser.parse(tmp.readText()).blocked.size
            if (count == 0) throw IOException("Pobrany plik nie zawiera domen")
            tmp.renameTo(file(list))
            meta.edit().putInt("${list.id}.count", count).putLong("${list.id}.updated", System.currentTimeMillis()).apply()
            _status.value = readStatus()
            count
        }
    }

    suspend fun deleteList(list: AdblockList) = withContext(Dispatchers.IO) {
        file(list).delete()
        meta.edit().remove("${list.id}.count").remove("${list.id}.updated").apply()
        _status.value = readStatus()
    }

    // ---------- Filtr ----------

    private val filterRef = AtomicReference(DnsFilter())
    val filter: DnsFilter get() = filterRef.get()

    /** Buduje filtr z włączonych list, baz bezpieczeństwa i własnych reguł (~1 s dla 400 tys. domen). */
    suspend fun rebuild(): DnsFilter = rebuild(current())

    suspend fun rebuild(s: AdblockSettings): DnsFilter = withContext(Dispatchers.Default) {
        val blocked = DomainSet.Builder()
        val allowed = DomainSet.Builder()
        for (l in s.lists) {
            val f = file(l)
            if (!f.exists()) continue
            val r = FilterListParser.parse(f.readText())
            blocked.addAll(r.blocked); allowed.addAll(r.allowed)
        }
        if (s.securityFeeds) {
            val sources = securityConsent().filter { it in FeedSource.LINK_SOURCES }.map { it.name }
            if (sources.isNotEmpty()) blocked.addAll(feeds.domainHosts(sources))
        }
        DnsFilter(
            blocked = blocked.build(),
            allowed = allowed.build(),
            userBlocked = DomainSet.Builder().addAll(s.userBlocked).build(),
            userAllowed = DomainSet.Builder().addAll(s.userAllowed).build(),
        ).also(filterRef::set)
    }

    companion object {
        private const val MAX_BYTES = 32L * 1024 * 1024
        private val ENABLED = booleanPreferencesKey("enabled")
        private val PAUSED = longPreferencesKey("paused_until")
        private val EXCLUDED = stringSetPreferencesKey("excluded_apps")
        private val USER_BLOCKED = stringSetPreferencesKey("user_blocked")
        private val USER_ALLOWED = stringSetPreferencesKey("user_allowed")
        private val LISTS = stringSetPreferencesKey("lists")
        private val SECURITY = booleanPreferencesKey("security_feeds")
        private val UPSTREAM = stringPreferencesKey("upstream")
        private val NXDOMAIN = booleanPreferencesKey("nxdomain")
        private val LOG = booleanPreferencesKey("log")

        private val DOMAIN = Regex("^[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?(\\.[a-z0-9_]([a-z0-9_-]*[a-z0-9_])?)+$")

        /** „https://Www.Reklamy.pl/x” → „www.reklamy.pl”; śmieci → null. */
        fun normalizeDomain(input: String): String? {
            val d = input.trim().lowercase().substringAfter("://").substringBefore('/').substringBefore(':').trimEnd('.').removePrefix("*.")
            return d.takeIf { it.length <= 253 && DOMAIN.matches(it) }
        }
    }
}
