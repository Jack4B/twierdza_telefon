package io.github.jack4b.shield.feature.home

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import io.github.jack4b.shield.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Sms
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
import io.github.jack4b.shield.ui.components.IconBubble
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

/** Ogólne statystyki ochrony na Pulpicie: dziś / 7 dni, wszystkie moduły naraz. */
@Composable
fun HomeStatsCard(stats: HomeStats, onOpenAds: () -> Unit = {}, onOpenHistory: () -> Unit = {}) {
    var week by rememberSaveable { mutableStateOf(false) }
    val set = if (week) stats.week else stats.today
    val s = ShieldTheme.status
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.stats_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(if (week) R.plurals.stats_week_total else R.plurals.stats_today_total, set.total, fmt(set.total)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to stringResource(R.string.period_today), true to stringResource(R.string.period_7days)).forEachIndexed { i, (w, label) ->
                    SegmentedButton(selected = week == w, onClick = { week = w }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val twoCols = fits(maxWidth, 300.dp)
                val tiles: List<@Composable (Modifier) -> Unit> = listOf(
                    { m -> StatTile(Icons.Rounded.Block, s.danger, fmt(set.ads), stringResource(R.string.stats_ads), m, onOpenAds) },
                    { m -> StatTile(Icons.Rounded.Call, s.suspicious, fmt(set.calls), stringResource(R.string.stats_calls), m, onOpenHistory) },
                    { m -> StatTile(Icons.Rounded.Sms, s.suspicious, fmt(set.messages), stringResource(R.string.stats_messages), m, onOpenHistory) },
                    { m -> StatTile(Icons.Rounded.Link, s.danger, fmt(set.links), stringResource(R.string.stats_links), m, onOpenHistory) },
                )
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    if (twoCols) {
                        tiles.chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) { row.forEach { it(Modifier.weight(1f)) } } }
                    } else {
                        tiles.forEach { it(Modifier.fillMaxWidth()) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(icon: ImageVector, color: StatusColor, value: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f), modifier = modifier) {
        Row(Modifier.padding(Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IconBubble(icon, container = color.container, content = color.onContainer, size = 40)
            Column {
                Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun fmt(n: Int) = "%,d".format(n).replace(',', ' ')

