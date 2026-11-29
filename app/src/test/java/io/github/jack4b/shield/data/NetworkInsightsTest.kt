package io.github.jack4b.shield.data

import io.github.jack4b.shield.data.adblock.AppStat
import io.github.jack4b.shield.data.adblock.AppStatsCollector
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.data.adblock.DayStats
import io.github.jack4b.shield.data.adblock.Insight
import io.github.jack4b.shield.data.adblock.NetworkInsights
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, qualifiers = "pl-rPL")
class NetworkInsightsTest {
    private val today = LocalDate.now()

    private fun week(): List<DayReport> = (6 downTo 0).map { back ->
        val d = today.minusDays(back.toLong())
        DayReport(
            d, 1_000, 100 + back,
            mapOf(
                "pl.onet" to AppStat("Onet", 60, mapOf("gemius.pl" to 40, "adocean.pl" to 20)),
                "com.puzzle" to AppStat("Gra", 30 + back, mapOf("applovin.com" to 30 + back, AppStatsCollector.OTHER to 1)),
            ),
            if (back == 0) mapOf("gemius.pl" to 50, "nowy-tracker.com" to 7, AppStatsCollector.OTHER to 3) else mapOf("gemius.pl" to 40, "adocean.pl" to 9),
        )
    }

    @Test
    fun `tydzien aplikacji sumuje dni i domeny`() {
        val a = NetworkInsights.appWeek(week(), "com.puzzle")!!
        assertEquals(listOf(36, 35, 34, 33, 32, 31, 30), a.perDay)
        assertEquals(231, a.total)
        assertEquals(30, a.today)
        assertEquals(1, a.servers) // „(inne)” się nie liczy
        assertNull(NetworkInsights.appWeek(week(), "brak"))
        assertEquals("pl.onet", NetworkInsights.apps(week()).first().packageName)
    }

    @Test
    fun `top domen pomija inne i korzysta z raportu aplikacji gdy brak licznika`() {
        val top = NetworkInsights.topDomains(week())
        assertEquals("gemius.pl" to 290, top.first())
        assertTrue(top.none { it.first == AppStatsCollector.OTHER })
        val noCounter = week().map { it.copy(domains = emptyMap()) }
        assertEquals("gemius.pl", NetworkInsights.topDomains(noCounter).first().first)
    }

    @Test
    fun `nowe domeny dzis tylko gdy jest historia`() {
        assertEquals(listOf("nowy-tracker.com"), NetworkInsights.newToday(week()))
        assertEquals(emptyList<String>(), NetworkInsights.newToday(listOf(week().last())))
    }

    @Test
    fun `wnioski z danych i bez danych`() {
        val empty = NetworkInsights.build((6 downTo 0).map { DayReport(today.minusDays(it.toLong()), 0, 0, emptyMap()) }, DayStats())
        assertEquals(1, empty.size)
        assertEquals(Insight.Kind.INFO, empty.single().kind)

        val hours = DayStats(1, IntArray(24) { if (it == 21) 500 else 10 }, IntArray(24) { if (it == 21) 200 else 1 })
        assertEquals(21, NetworkInsights.peakHour(hours))
        val texts = NetworkInsights.build(week(), hours).map { it.text }
        assertTrue(texts.any { it.startsWith("30% dzisiejszych") })
        assertTrue(texts.any { it.contains("między 21:00 a 22:00") })
        assertTrue(texts.any { it.startsWith("Najwięcej trackerów: Onet") })
        assertTrue(texts.any { it.startsWith("Nowe dziś (nie było ich w poprzednich dniach): 1 serwer reklamowy lub śledzący") })
        assertTrue(texts.any { it.startsWith("Średnio 103 blokady dziennie (z 6 dni)") })
    }

    @Test
    fun `polskie liczebniki`() {
        assertEquals("2 serwery reklamowe i śledzące", NetworkInsights.servers(2))
        assertEquals("12 serwerów reklamowych i śledzących", NetworkInsights.servers(12))
        assertEquals("22 serwery reklamowe i śledzące", NetworkInsights.servers(22))
    }
}
