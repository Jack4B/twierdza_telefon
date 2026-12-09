package io.github.jack4b.shield.data.adblock

import io.github.jack4b.shield.R
import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import java.time.LocalDateTime

/** Kategorie treści dla trybu rodzinnego i harmonogramu. */
enum class ContentCategory(@androidx.annotation.StringRes val label: Int, @androidx.annotation.StringRes val description: Int, val listId: String?) {
    GAMBLING(R.string.cat_gambling, R.string.cat_gambling_text, "hagezi_gambling"),
    ADULT(R.string.cat_adult, R.string.cat_adult_text, "hagezi_nsfw"),
    SOCIAL(R.string.cat_social, R.string.cat_social_text, "hagezi_social"),
    SHOPPING(R.string.cat_shopping, R.string.cat_shopping_text, null),
    ;

    /** Wbudowana lista (gdy kategoria nie ma pobieranej). */
    val builtin: List<String>
        get() = when (this) {
            SHOPPING -> listOf(
                "allegro.pl", "allegrolokalnie.pl", "temu.com", "aliexpress.com", "aliexpress.us", "shein.com", "amazon.pl", "amazon.com", "amazon.de",
                "olx.pl", "vinted.pl", "zalando.pl", "ceneo.pl", "empik.com", "mediaexpert.pl", "x-kom.pl", "euro.com.pl", "morele.net",
                "allegrostatic.com", "ebay.com", "ebay.pl", "wish.com", "joom.com", "zara.com", "hm.com", "answear.com", "modivo.pl",
                "eobuwie.com.pl", "notino.pl", "rossmann.pl", "hebe.pl", "decathlon.pl", "ikea.com", "castorama.pl", "leroymerlin.pl",
            )
            else -> emptyList()
        }
}

/** Reguła harmonogramu: kategorie i/lub domeny blokowane w wybranych dniach i godzinach. */
data class ScheduleRule(
    val id: String,
    val name: String,
    val categories: Set<ContentCategory>,
    val domains: Set<String>,
    /** Bit 0 = poniedziałek … bit 6 = niedziela. */
    val days: Int,
    val startMinute: Int,
    val endMinute: Int,
    val enabled: Boolean = true,
    /** Ciche godziny: aplikacje bez internetu w tym czasie. */
    val apps: Set<String> = emptySet(),
    /** Ciche godziny dla wszystkich zainstalowanych aplikacji (systemowe i „Bez filtra” działają dalej). */
    val allApps: Boolean = false,
) {
    val cutsInternet: Boolean get() = allApps || apps.isNotEmpty()

    /** Czy ta reguła odcina internet aplikacji [pkg] ([system] = aplikacja systemowa). */
    fun cuts(pkg: String, system: Boolean): Boolean = pkg in apps || (allApps && !system)

    fun isActive(now: LocalDateTime = LocalDateTime.now()): Boolean {
        if (!enabled) return false
        val minute = now.hour * 60 + now.minute
        val dayBit = 1 shl (now.dayOfWeek.value - 1)
        return if (startMinute <= endMinute) {
            days and dayBit != 0 && minute in startMinute until endMinute
        } else {
            // Przez północ (np. 22:00–6:00): dzień liczy się od godziny rozpoczęcia.
            val prevBit = 1 shl ((now.dayOfWeek.value + 5) % 7)
            (days and dayBit != 0 && minute >= startMinute) || (days and prevBit != 0 && minute < endMinute)
        }
    }

    fun encode(): String = listOf(
        id, name.replace('|', ' '), categories.joinToString(",") { it.name }, domains.joinToString(","),
        days.toString(), startMinute.toString(), endMinute.toString(), enabled.toString(),
        apps.joinToString(","), allApps.toString(),
    ).joinToString("|")

    companion object {
        const val WEEKDAYS = 0b0011111
        const val ALL_DAYS = 0b1111111

        fun decode(s: String): ScheduleRule? = runCatching {
            val p = s.split('|')
            ScheduleRule(
                p[0], p[1],
                p[2].split(',').filter { it.isNotBlank() }.mapNotNull { runCatching { ContentCategory.valueOf(it) }.getOrNull() }.toSet(),
                p[3].split(',').filter { it.isNotBlank() }.toSet(),
                p[4].toInt(), p[5].toInt(), p[6].toInt(), p[7].toBoolean(),
                p.getOrNull(8).orEmpty().split(',').filter { it.isNotBlank() }.toSet(),
                p.getOrNull(9)?.toBoolean() ?: false,
            )
        }.getOrNull()
    }
}

data class FamilySettings(
    val enabled: Boolean = false,
    val categories: Set<ContentCategory> = setOf(ContentCategory.GAMBLING, ContentCategory.ADULT),
    /** „sól:skrót” SHA-256 — PIN nigdy nie jest zapisywany wprost. */
    val pin: String? = null,
    /** Wymuś bezpieczne wyszukiwanie (Google, Bing) i tryb ograniczony YouTube. */
    val safeSearch: Boolean = true,
) {
    /** Zmiany chronione PIN-em: wyłączenie, wstrzymanie, wyjątki, tryb rodzinny. */
    val locked: Boolean get() = enabled && pin != null
}

object Pin {
    fun hash(pin: String, salt: String = newSalt()): String = "$salt:" + sha(salt + pin)

    fun verify(pin: String, stored: String?): Boolean {
        if (stored == null) return true
        val salt = stored.substringBefore(':')
        return MessageDigest.isEqual(stored.toByteArray(), hash(pin, salt).toByteArray())
    }

    private fun newSalt(): String = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** Blokady jednej aplikacji w danym dniu (domena → liczba). */
data class AppStat(val label: String, val blocked: Int, val domains: Map<String, Int>)

data class DayReport(
    val date: LocalDate,
    val total: Int,
    val blocked: Int,
    val apps: Map<String, AppStat>,
    /** Zablokowane domeny dnia niezależnie od aplikacji (licznik działa zawsze, gdy bloker działa). */
    val domains: Map<String, Int> = emptyMap(),
)

/** Licznik zablokowanych domen dnia (bez aplikacji). Maks. 3000 domen, reszta jako „(inne)”. */
class DomainCounter {
    private var date = LocalDate.now()
    private val map = HashMap<String, Int>()

    @Synchronized
    fun record(domain: String) {
        rollover()
        if (map.size < 3_000 || domain in map) map[domain] = (map[domain] ?: 0) + 1
        else map[AppStatsCollector.OTHER] = (map[AppStatsCollector.OTHER] ?: 0) + 1
    }

    @Synchronized
    fun snapshot(): Map<String, Int> { rollover(); return HashMap(map) }

    @Synchronized
    fun restore(day: DayReport?) {
        if (day == null || day.date != LocalDate.now()) return
        date = day.date; map.clear(); map.putAll(day.domains)
    }

    @Synchronized
    fun clear() = map.clear()

    private fun rollover() {
        val now = LocalDate.now()
        if (now != date) { date = now; map.clear() }
    }
}

/** Suma domen z wielu dni. */
fun mergeDomains(maps: List<Map<String, Int>>): Map<String, Int> {
    val out = HashMap<String, Int>()
    maps.forEach { m -> m.forEach { (d, n) -> out[d] = (out[d] ?: 0) + n } }
    return out
}

/**
 * Statystyki aplikacji — tylko na telefonie, plik na dzień (`filesDir/adblock_stats/RRRR-MM-DD.json`), 7 dni.
 * Zapisywane są wyłącznie ZABLOKOWANE domeny (reklamy, trackery), nie odwiedzane strony.
 */
class AdblockStatsStore(context: Context) {
    private val dir = File(context.filesDir, "adblock_stats").apply { mkdirs() }

    @Synchronized
    fun save(report: DayReport) {
        val json = JSONObject().put("total", report.total).put("blocked", report.blocked)
        val apps = JSONObject()
        report.apps.forEach { (pkg, st) ->
            apps.put(pkg, JSONObject().put("label", st.label).put("blocked", st.blocked).put("domains", JSONObject(st.domains)))
        }
        json.put("apps", apps)
        json.put("domains", JSONObject(report.domains))
        File(dir, "${report.date}.json").writeText(json.toString())
        cleanup()
    }

    @Synchronized
    fun load(date: LocalDate): DayReport? = runCatching {
        val f = File(dir, "$date.json")
        if (!f.exists()) return null
        val j = JSONObject(f.readText())
        val apps = j.optJSONObject("apps") ?: JSONObject()
        val doms = j.optJSONObject("domains") ?: JSONObject()
        DayReport(
            date, j.optInt("total"), j.optInt("blocked"),
            apps.keys().asSequence().associateWith { pkg ->
                val a = apps.getJSONObject(pkg)
                val d = a.optJSONObject("domains") ?: JSONObject()
                AppStat(a.optString("label", pkg), a.optInt("blocked"), d.keys().asSequence().associateWith { d.getInt(it) })
            },
            doms.keys().asSequence().associateWith { doms.getInt(it) },
        )
    }.getOrNull()

    fun days(count: Int, today: LocalDate = LocalDate.now()): List<DayReport> =
        ((count - 1) downTo 0).map { back -> today.minusDays(back.toLong()).let { load(it) ?: DayReport(it, 0, 0, emptyMap()) } }

    fun week(today: LocalDate = LocalDate.now()): List<DayReport> = days(7, today)

    fun month(today: LocalDate = LocalDate.now()): List<DayReport> = days(30, today)

    @Synchronized
    fun clear() { dir.listFiles()?.forEach { it.delete() } }

    private fun cleanup() {
        val keepFrom = LocalDate.now().minusDays(30).toString()
        dir.listFiles()?.filter { it.name.removeSuffix(".json") < keepFrom }?.forEach { it.delete() }
    }
}

/** Liczenie blokad per aplikacja w bieżącym dniu (wątek DNS → pamięć; zapis co minutę). */
class AppStatsCollector {
    private var date = LocalDate.now()
    private val apps = HashMap<String, Pair<String, HashMap<String, Int>>>()

    @Synchronized
    fun record(pkg: String, label: String, domain: String) {
        rollover()
        val entry = apps.getOrPut(pkg) { label to HashMap() }
        val domains = entry.second
        if (domains.size < MAX_DOMAINS || domain in domains) domains[domain] = (domains[domain] ?: 0) + 1
        else domains[OTHER] = (domains[OTHER] ?: 0) + 1
    }

    @Synchronized
    fun snapshot(): Map<String, AppStat> {
        rollover()
        return apps.mapValues { (_, v) -> AppStat(v.first, v.second.values.sum(), HashMap(v.second)) }
    }

    @Synchronized
    fun restore(day: DayReport?) {
        if (day == null || day.date != LocalDate.now()) return
        date = day.date
        apps.clear()
        day.apps.forEach { (pkg, st) -> apps[pkg] = st.label to HashMap(st.domains) }
    }

    @Synchronized
    fun clear() = apps.clear()

    val day: LocalDate @Synchronized get() = date

    private fun rollover() {
        val now = LocalDate.now()
        if (now != date) { date = now; apps.clear() }
    }

    companion object {
        private const val MAX_DOMAINS = 200
        const val OTHER = "(inne)"
    }
}
