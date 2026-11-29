package io.github.jack4b.shield.feature.home

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.feature.calls.startOfToday
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.StatusColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class StatSet(val ads: Int = 0, val calls: Int = 0, val messages: Int = 0, val links: Int = 0) {
    val total: Int get() = ads + calls + messages + links
}

data class HomeStats(val today: StatSet = StatSet(), val week: StatSet = StatSet())

class HomeStatsViewModel(c: io.github.jack4b.shield.AppContainer) : ViewModel() {
    private val today = startOfToday()
    private val weekStart = today - 6L * 24 * 3600 * 1000

    // Bloker: dni poprzednie z plików statystyk + dziś na żywo.
    private val adsPastDays = flow {
        emit(c.adblockStats.week().dropLast(1).sumOf { it.blocked })
    }.flowOn(Dispatchers.IO)

    private val counts = combine(
        c.callShieldRepository.blockedSince(today), c.callShieldRepository.blockedSince(weekStart),
        c.messageShieldRepository.flaggedSince(today), c.messageShieldRepository.flaggedSince(weekStart),
        c.linkHistoryRepository.flaggedSince(today),
    ) { cT, cW, mT, mW, lT -> listOf(cT, cW, mT, mW, lT) }

    val stats: StateFlow<HomeStats> = combine(
        counts,
        c.linkHistoryRepository.flaggedSince(weekStart),
        c.adblockRuntime.today,
        adsPastDays,
    ) { n, lW, adsToday, adsPast ->
        HomeStats(
            today = StatSet(adsToday.blockedSum, n[0], n[2], n[4]),
            week = StatSet(adsPast + adsToday.blockedSum, n[1], n[3], lW),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeStats())

    companion object {
        val Factory = viewModelFactory {
            initializer { HomeStatsViewModel((this[APPLICATION_KEY] as ShieldApp).container) }
        }
    }
}

@Composable
fun HomeStatsConnected(onOpenAds: () -> Unit, onOpenHistory: () -> Unit) {
    val vm: HomeStatsViewModel = viewModel(factory = HomeStatsViewModel.Factory)
    val stats by vm.stats.collectAsStateWithLifecycle()
    HomeStatsCard(stats, onOpenAds, onOpenHistory)
}

/**
 * „Zatrzymane” na Pulpicie (0.22.1): jedna liczba łącznie + przełącznik Dziś / 7 dni w nagłówku,
 * pod spodem 4 zwarte komórki 2×2 (na szerokim ekranie w jednym wierszu). Komórka prowadzi do szczegółów.
 */
@Composable
fun HomeStatsCard(stats: HomeStats, onOpenAds: () -> Unit = {}, onOpenHistory: () -> Unit = {}) {
    var week by rememberSaveable { mutableStateOf(false) }
    val set = if (week) stats.week else stats.today
    val s = ShieldTheme.status
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val header: @Composable (Modifier) -> Unit = { m ->
                    Column(m) {
                        Text(
                            stringResource(if (week) R.string.stats_week_title else R.string.stats_today_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(fmt(set.total), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
                val toggle: @Composable () -> Unit = {
                    SingleChoiceSegmentedButtonRow {
                        listOf(false to stringResource(R.string.period_today), true to stringResource(R.string.period_7days)).forEachIndexed { i, (w, label) ->
                            SegmentedButton(
                                selected = week == w,
                                onClick = { week = w },
                                shape = SegmentedButtonDefaults.itemShape(i, 2),
                                icon = {},
                            ) { Text(label, maxLines = 1, softWrap = false) }
                        }
                    }
                }
                if (fits(maxWidth, 280.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        header(Modifier.weight(1f))
                        toggle()
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        header(Modifier)
                        toggle()
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val perRow = if (fits(maxWidth, 560.dp)) 4 else 2
                val cells: List<@Composable (Modifier) -> Unit> = listOf(
                    { m -> StatCell(Icons.Rounded.Block, s.danger, fmt(set.ads), stringResource(R.string.stats_cell_ads), m, onOpenAds) },
                    { m -> StatCell(Icons.Rounded.Call, s.suspicious, fmt(set.calls), stringResource(R.string.stats_cell_calls), m, onOpenHistory) },
                    { m -> StatCell(Icons.Rounded.Sms, s.suspicious, fmt(set.messages), stringResource(R.string.module_messages), m, onOpenHistory) },
                    { m -> StatCell(Icons.Rounded.Link, s.danger, fmt(set.links), stringResource(R.string.module_links), m, onOpenHistory) },
                )
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    cells.chunked(perRow).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.height(IntrinsicSize.Max)) {
                            row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCell(icon: ImageVector, color: StatusColor, value: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f), modifier = modifier) {
        Row(
            Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = color.content)
            Column {
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun fmt(n: Int) = "%,d".format(n).replace(',', ' ')

