package io.github.jack4b.shield.feature.adblock

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.AppStat
import io.github.jack4b.shield.data.adblock.AppStatsCollector
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Top 10 zablokowanych domen ze wszystkich aplikacji (z paskami proporcji i aplikacjami, które ich używały). */
@Composable
fun TopDomainsCard(apps: Map<String, AppStat>, limit: Int = 10) {
    val s = ShieldTheme.status
    val byDomain = HashMap<String, Int>()
    val appsByDomain = HashMap<String, MutableSet<String>>()
    apps.values.forEach { st ->
        st.domains.forEach { (d, n) ->
            if (d == AppStatsCollector.OTHER) return@forEach
            byDomain[d] = (byDomain[d] ?: 0) + n
            appsByDomain.getOrPut(d) { mutableSetOf() } += st.label
        }
    }
    val top = byDomain.entries.sortedByDescending { it.value }.take(limit)
    if (top.isEmpty()) return
    val max = top.first().value
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            top.forEachIndexed { i, (domain, count) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        Text("${i + 1}.", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(breakableHost(domain), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(fmt(count), style = MaterialTheme.typography.labelLarge, color = s.danger.content)
                    }
                    Text(
                        appsByDomain[domain].orEmpty().sorted().take(3).joinToString(),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        Box(Modifier.fillMaxWidth(count / max.toFloat()).height(6.dp).clip(CircleShape).background(s.danger.content))
                    }
                }
            }
        }
    }
}

internal fun mergeApps(week: List<DayReport>): Map<String, AppStat> {
    val out = HashMap<String, AppStat>()
    week.forEach { day ->
        day.apps.forEach { (pkg, st) ->
            val cur = out[pkg]
            out[pkg] = if (cur == null) st else AppStat(st.label, cur.blocked + st.blocked, (cur.domains.keys + st.domains.keys).associateWith { (cur.domains[it] ?: 0) + (st.domains[it] ?: 0) })
        }
    }
    return out
}

@Composable
internal fun WeekCard(week: List<DayReport>) {
    val s = ShieldTheme.status
    val blocked = week.sumOf { it.blocked }
    val total = week.sumOf { it.total }
    val trackers = mergeApps(week).values.flatMap { it.domains.keys }.filter { it != AppStatsCollector.OTHER }.toSet().size
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
            io.github.jack4b.shield.ui.components.TechLabel(stringResource(R.string.neta_9))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val inRow = fits(maxWidth, 280.dp)
                val numbers: List<@Composable (Modifier) -> Unit> = listOf(
                    { m -> Num(fmt(blocked), stringResource(R.string.tc_blocked), s.danger.content, m) },
                    { m -> Num(fmt(trackers), stringResource(R.string.tc_servers), s.suspicious.content, m) },
                    { m -> Num(fmt(total), stringResource(R.string.tc_queries), MaterialTheme.colorScheme.onSurface, m) },
                )
                if (inRow) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) { numbers.forEach { it(Modifier.weight(1f)) } }
                else Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) { numbers.forEach { it(Modifier.fillMaxWidth()) } }
            }
            val totalColor = MaterialTheme.colorScheme.outlineVariant
            val blockedTop = MaterialTheme.colorScheme.primary
            val blockedBottom = MaterialTheme.colorScheme.tertiary
            val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            val max = (week.maxOfOrNull { it.total } ?: 0).coerceAtLeast(1)
            val weekDesc = stringResource(R.string.chart_week_desc, blocked, total)
            Canvas(Modifier.fillMaxWidth().height(112.dp).semantics { contentDescription = weekDesc }) {
                val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                drawLine(gridColor, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                drawLine(gridColor, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), strokeWidth = 1.dp.toPx())
                val slot = size.width / 7f
                val bar = slot * 0.55f
                val r = CornerRadius(bar / 4, bar / 4)
                val blockedBrush = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(blockedTop, blockedBottom))
                week.forEachIndexed { i, d ->
                    val x = i * slot + (slot - bar) / 2
                    val th = size.height * d.total / max
                    val bh = size.height * d.blocked / max
                    if (th > 0) drawRoundRect(totalColor, Offset(x, size.height - th), Size(bar, th), r)
                    if (bh > 0) drawRoundRect(blockedBrush, Offset(x, size.height - bh), Size(bar, bh), r)
                }
            }
            Row(Modifier.fillMaxWidth()) {
                week.forEach { d ->
                    Text(
                        io.github.jack4b.shield.ui.components.dayShort(d.date.dayOfWeek, androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun Num(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        io.github.jack4b.shield.ui.components.TechLabel(label)
        Text(value, style = io.github.jack4b.shield.ui.theme.TechType.number, color = color, maxLines = 1, softWrap = false)
    }
}

private fun fmt(n: Int) = "%,d".format(n).replace(',', ' ')
