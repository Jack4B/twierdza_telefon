package io.github.jack4b.shield.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.feature.calls.startOfToday
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

data class StatSet(val ads: Int = 0, val calls: Int = 0, val messages: Int = 0, val links: Int = 0) {
    val total: Int get() = ads + calls + messages + links
}

/**
 * Statystyki Startu: dziś, 7 dni i [days] — suma zatrzymanych w kolejnych dniach (najstarszy → dziś),
 * z której rysowany jest wykres i liczone porównanie ze średnią.
 */
data class HomeStats(val today: StatSet = StatSet(), val week: StatSet = StatSet(), val days: List<Int> = emptyList()) {
    /** Dziś względem średniej z poprzednich dni, w procentach; null gdy wcześniej nic nie było. */
    fun trendPercent(): Int? {
        val previous = days.dropLast(1)
        if (previous.isEmpty()) return null
        val avg = previous.average()
        if (avg <= 0.0) return null
        return ((today.total - avg) / avg * 100).roundToInt()
    }
}

/** Liczba zdarzeń w każdym z [count] ostatnich dni (najstarszy → dziś). */
internal fun perDay(timestamps: List<Long>, today: LocalDate, count: Int = 7, zone: ZoneId = ZoneId.systemDefault()): List<Int> {
    val result = IntArray(count)
    timestamps.forEach { ts ->
        val back = ChronoUnit.DAYS.between(Instant.ofEpochMilli(ts).atZone(zone).toLocalDate(), today)
        if (back in 0 until count) result[count - 1 - back.toInt()]++
    }
    return result.toList()
}

class HomeStatsViewModel(c: io.github.jack4b.shield.AppContainer) : ViewModel() {
    private val today = startOfToday()
    private val weekStart = today - 6L * 24 * 3600 * 1000

    // Bloker: dni poprzednie z plików statystyk + dziś na żywo.
    private val adsPastDays = flow {
        emit(c.adblockStats.week().dropLast(1).map { it.blocked })
    }.flowOn(Dispatchers.IO)

    private val counts = combine(
        c.callShieldRepository.blockedSince(today), c.callShieldRepository.blockedSince(weekStart),
        c.messageShieldRepository.flaggedSince(today), c.messageShieldRepository.flaggedSince(weekStart),
        c.linkHistoryRepository.flaggedSince(today),
    ) { cT, cW, mT, mW, lT -> listOf(cT, cW, mT, mW, lT) }

    private val events = combine(
        c.callShieldRepository.history,
        c.messageShieldRepository.history,
        c.linkHistoryRepository.history,
    ) { calls, messages, links ->
        perDay(calls.map { it.timestamp } + messages.map { it.timestamp } + links.map { it.timestamp }, LocalDate.now())
    }

    val stats: StateFlow<HomeStats> = combine(
        counts,
        c.linkHistoryRepository.flaggedSince(weekStart),
        c.adblockRuntime.today,
        adsPastDays,
        events,
    ) { n, lW, adsToday, adsPast, perDay ->
        val ads = adsPast + adsToday.blockedSum
        HomeStats(
            today = StatSet(adsToday.blockedSum, n[0], n[2], n[4]),
            week = StatSet(ads.sum(), n[1], n[3], lW),
            days = perDay.mapIndexed { i, v -> v + (ads.getOrNull(i) ?: 0) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeStats())

    companion object {
        val Factory = viewModelFactory {
            initializer { HomeStatsViewModel((this[APPLICATION_KEY] as ShieldApp).container) }
        }
    }
}
