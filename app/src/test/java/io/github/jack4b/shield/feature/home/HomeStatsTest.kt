package io.github.jack4b.shield.feature.home

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class HomeStatsTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 11, 29)
    private fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).toInstant(zone).toEpochMilli()

    @Test fun perDayBucketsOldestFirst() {
        val ts = listOf(at(today, 9), at(today, 23), at(today.minusDays(1), 0), at(today.minusDays(6), 12), at(today.minusDays(7), 12))
        assertEquals(listOf(1, 0, 0, 0, 0, 1, 2), perDay(ts, today, zone = zone))
    }

    @Test fun trendAgainstPreviousDays() {
        val stats = HomeStats(today = StatSet(ads = 120), days = listOf(100, 100, 100, 100, 100, 100, 120))
        assertEquals(20, stats.trendPercent()!!)
        assertEquals(-50, HomeStats(today = StatSet(calls = 1), days = listOf(2, 2, 1)).trendPercent()!!)
        assertNull(HomeStats(today = StatSet(calls = 3), days = listOf(0, 0, 3)).trendPercent())
        assertNull(HomeStats().trendPercent())
    }
}
