package io.github.jack4b.shield.data.adblock

import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.AppText

import java.time.LocalDate

/** Jeden wniosek z analityki sieci (karta „Wnioski” w sekcji Sieć). */
data class Insight(val kind: Kind, val text: String) {
    enum class Kind { INFO, GOOD, WARN }
}

/** Dane jednej aplikacji z 7 dni: blokady na dzień (od najstarszego), domeny z całego tygodnia. */
data class AppWeek(
    val packageName: String,
    val label: String,
    val perDay: List<Int>,
    val domains: Map<String, Int>,
) {
    val total: Int get() = perDay.sum()
    val today: Int get() = perDay.lastOrNull() ?: 0
    val servers: Int get() = domains.keys.count { it != AppStatsCollector.OTHER }
}

/**
 * Analityka sieci liczona wyłącznie z danych na telefonie (raport dnia + licznik domen + godziny dnia).
 * Czysta logika — testy w `NetworkInsightsTest`.
 */
object NetworkInsights {

    /** Tydzień (7 dni, ostatni = dziś) dla jednej aplikacji. */
    fun appWeek(week: List<DayReport>, pkg: String): AppWeek? {
        var label: String? = null
        val domains = HashMap<String, Int>()
        val perDay = week.map { day ->
            val st = day.apps[pkg] ?: return@map 0
            label = st.label
            st.domains.forEach { (d, n) -> domains[d] = (domains[d] ?: 0) + n }
            st.blocked
        }
        return label?.let { AppWeek(pkg, it, perDay, domains) }
    }

    /** Wszystkie aplikacje z tygodnia, od największej liczby blokad. */
    fun apps(week: List<DayReport>): List<AppWeek> =
        week.flatMap { it.apps.keys }.toSet().mapNotNull { appWeek(week, it) }.sortedByDescending { it.total }

    /** Zablokowane domeny z dni (bez „(inne)”), od najczęstszej. Gdy licznik domen jest pusty — z raportu aplikacji. */
    fun topDomains(days: List<DayReport>, limit: Int = 25): List<Pair<String, Int>> {
        val counted = mergeDomains(days.map { it.domains })
        val source = counted.ifEmpty { mergeDomains(days.flatMap { d -> d.apps.values.map { it.domains } }) }
        return source.entries.filter { it.key != AppStatsCollector.OTHER }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit).map { it.key to it.value }
    }

    /** Domeny zablokowane dziś, których nie było w poprzednich dniach (nowe trackery). Puste, gdy brak historii. */
    fun newToday(week: List<DayReport>): List<String> {
        val today = week.lastOrNull() ?: return emptyList()
        val before = week.dropLast(1)
        val known = before.flatMap { it.domains.keys }.toSet()
        if (known.isEmpty()) return emptyList()
        return today.domains.entries.filter { it.key != AppStatsCollector.OTHER && it.key !in known }
            .sortedByDescending { it.value }.map { it.key }
    }

    /** Godzina z największą liczbą zapytań (null, gdy brak ruchu). */
    fun peakHour(today: DayStats): Int? {
        val max = today.total.maxOrNull() ?: return null
        if (max == 0) return null
        return today.total.indexOfFirst { it == max }
    }

    fun build(week: List<DayReport>, today: DayStats): List<Insight> {
        val out = mutableListOf<Insight>()
        val weekBlocked = week.sumOf { it.blocked }
        if (weekBlocked == 0 && today.totalSum == 0) {
            return listOf(Insight(Insight.Kind.INFO, AppText.get(R.string.ni_no_data)))
        }
        if (today.totalSum > 0) {
            val pct = today.blockedSum * 100 / today.totalSum
            out += Insight(
                if (pct >= 30) Insight.Kind.WARN else Insight.Kind.INFO,
                AppText.get(R.string.ni_share, pct, fmt(today.blockedSum), fmt(today.totalSum)),
            )
        }
        val previous = week.dropLast(1).filter { it.total > 0 }
        if (previous.isNotEmpty()) {
            val avg = previous.sumOf { it.blocked } / previous.size
            out += Insight(Insight.Kind.INFO, AppText.get(R.string.ni_avg, blocks(avg), days(previous.size)))
        }
        peakHour(today)?.let { h ->
            out += Insight(Insight.Kind.INFO, AppText.get(R.string.ni_peak, h, (h + 1) % 24))
        }
        week.filter { it.blocked > 0 }.maxByOrNull { it.blocked }?.takeIf { week.count { d -> d.blocked > 0 } > 1 }?.let { d ->
            out += Insight(Insight.Kind.INFO, AppText.get(R.string.ni_top_day, dayName(d.date), fmt(d.blocked)))
        }
        val apps = apps(week)
        val appsTotal = apps.sumOf { it.total }
        apps.firstOrNull()?.takeIf { it.total > 0 }?.let { a ->
            val share = if (appsTotal == 0) 0 else a.total * 100 / appsTotal
            out += Insight(
                Insight.Kind.WARN,
                AppText.get(R.string.ni_top_app, a.label, blocks(a.total), share, servers(a.servers)),
            )
        }
        val fresh = newToday(week)
        if (fresh.isNotEmpty()) {
            out += Insight(
                Insight.Kind.INFO,
                AppText.get(R.string.ni_new, servers(fresh.size), fresh.take(2).joinToString()),
            )
        }
        val distinct = topDomains(week, Int.MAX_VALUE).size
        if (distinct > 0) out += Insight(Insight.Kind.GOOD, AppText.get(R.string.ni_total, servers(distinct)))
        return out
    }

    private fun dayName(d: LocalDate): String =
        if (d == LocalDate.now()) AppText.get(R.string.day_today)
        else d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())

    fun plural(n: Int, one: String, few: String, many: String): String = when {
        n == 1 -> one
        n % 10 in 2..4 && n % 100 !in 12..14 -> few
        else -> many
    }

    private fun blocks(n: Int) = AppText.plural(R.plurals.ni_blocks, n, fmt(n))
    private fun days(n: Int) = AppText.plural(R.plurals.ni_days, n, fmt(n))
    fun servers(n: Int) = AppText.plural(R.plurals.ni_servers, n, fmt(n))

    fun fmt(n: Int) = "%,d".format(n).replace(',', ' ')
}
