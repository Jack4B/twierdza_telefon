package io.github.jack4b.shield.feature.network

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShieldMoon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.data.adblock.NetworkInsights
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.engine.dns.DataSaved
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

data class RecentBlockCandidate(
    val domain: String,
    val appLabel: String,
    val packageName: String?,
    val timestampMs: Long,
    val withinWindow: Boolean,
)

/**
 * Zwraca unikalne ostatnio zablokowane domeny do asystenta „Coś nie działa? (ostatnie 30 s)”.
 * Najpierw domeny z ostatnich [windowMs] (domyślnie 30 s); jeśli takich brak, ostatnie [limit] z sesji.
 */
internal fun recentBlockedDomains(
    log: List<QueryLogEntry>,
    nowMs: Long,
    windowMs: Long = 30_000L,
    limit: Int = 5,
    alreadyAllowed: Set<String> = emptySet(),
): List<RecentBlockCandidate> {
    val blocked = log.asSequence()
        .filter { it.blocked && it.name.isNotBlank() && it.name !in alreadyAllowed }
        .sortedByDescending { it.time }
        .toList()
    if (blocked.isEmpty()) return emptyList()
    val cutoff = nowMs - windowMs
    val seen = LinkedHashSet<String>()
    val inWindow = mutableListOf<RecentBlockCandidate>()
    val fallback = mutableListOf<RecentBlockCandidate>()
    for (entry in blocked) {
        if (!seen.add(entry.name)) continue
        val cand = RecentBlockCandidate(
            domain = entry.name,
            appLabel = entry.app?.takeIf { it.isNotBlank() } ?: entry.packageName.orEmpty(),
            packageName = entry.packageName,
            timestampMs = entry.time,
            withinWindow = entry.time >= cutoff,
        )
        if (cand.withinWindow) {
            inWindow += cand
            if (inWindow.size >= limit) break
        } else if (fallback.size < limit) {
            fallback += cand
        }
    }
    return if (inWindow.isNotEmpty()) inWindow else fallback
}

/** Zwięzła karta „Coś nie działa?” uruchamiająca asystenta ostatnich 30 sekund. */
@Composable
internal fun QuickFixTriggerButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m),
        ) {
            IconBubble(
                Icons.Rounded.Build,
                container = scheme.primaryContainer,
                content = scheme.primary,
                size = 38,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.fix_btn), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.fix_title),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Wysuwany arkusz „Szybka naprawa (ostatnie 30 s)” z 1-tap Zezwól + Tryb Bankowy + Pauza 5 min. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickTroubleshooterSheet(
    log: List<QueryLogEntry>,
    userAllowed: Set<String>,
    onAllowDomain: (String) -> Unit,
    onStartBankingMode: () -> Unit,
    onPause5m: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        QuickTroubleshooterContent(
            log = log,
            userAllowed = userAllowed,
            onAllowDomain = onAllowDomain,
            onStartBankingMode = {
                onStartBankingMode()
                onDismiss()
            },
            onPause5m = {
                onPause5m()
                onDismiss()
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickTroubleshooterContent(
    log: List<QueryLogEntry>,
    userAllowed: Set<String>,
    onAllowDomain: (String) -> Unit,
    onStartBankingMode: () -> Unit,
    onPause5m: () -> Unit,
    nowMs: Long = System.currentTimeMillis(),
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val candidates = remember(log, userAllowed, nowMs) {
        recentBlockedDomains(log, nowMs = nowMs, alreadyAllowed = userAllowed)
    }
    val hasInWindow = candidates.any { it.withinWindow }

    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.fix_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.fix_sub),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }

        if (candidates.isEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.fix_empty_all),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(Spacing.m),
                )
            }
        } else {
            if (!hasInWindow) {
                Text(
                    stringResource(R.string.fix_empty_30s),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                candidates.forEach { item ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = scheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, scheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                            modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    breakableHost(item.domain),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                if (item.appLabel.isNotBlank()) {
                                    Text(
                                        item.appLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = {
                                    onAllowDomain(item.domain)
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(R.string.fix_allowed_toast, item.domain),
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp).padding(end = 4.dp))
                                Text(stringResource(R.string.fix_allow_btn), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxWidth(),
        ) {
            FilledTonalButton(
                onClick = onStartBankingMode,
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Icon(Icons.Rounded.ShieldMoon, null, modifier = Modifier.size(18.dp).padding(end = 6.dp))
                Text(stringResource(R.string.fix_bank_5m), maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = onPause5m,
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Icon(Icons.Rounded.Pause, null, modifier = Modifier.size(18.dp).padding(end = 6.dp))
                Text(stringResource(R.string.fix_pause_5m), maxLines = 1, softWrap = false)
            }
        }
    }
}

/**
 * Karta „Podsumowanie prywatności” (7 / 30 dni): zatrzymane zapytania, szacowany zaoszczędzony transfer,
 * top 3 najbardziej gadatliwe zainstalowane aplikacje oraz udostępnianie bez wrażliwych danych.
 */
@Composable
internal fun PrivacySummaryCard(
    week: List<DayReport>,
    month: List<DayReport>,
    installedPkgs: Set<String>?,
    onOpenApp: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    var thirtyDays by rememberSaveable { mutableStateOf(false) }
    val period = if (thirtyDays && month.isNotEmpty()) month else week
    val daysCount = if (thirtyDays) 30 else 7
    val totalBlocked = remember(period) { period.sumOf { it.blocked.toLong() } }
    val savedText = remember(totalBlocked) { DataSaved.formatBytes(DataSaved.estimateBytesForCount(totalBlocked)) }
    val blockedFmt = remember(totalBlocked) { "%,d".format(totalBlocked).replace(',', '\u00A0') }
    val chattiest = remember(period, installedPkgs) {
        NetworkInsights.apps(period)
            .filter { it.total > 0 && isRealPackage(it.packageName) && (installedPkgs == null || it.packageName in installedPkgs) }
            .take(3)
    }
    val scheme = MaterialTheme.colorScheme
    val shareBody = stringResource(R.string.priv_sum_share_text, blockedFmt, savedText, daysCount)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.padding(Spacing.l),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconBubble(Icons.Rounded.Shield, container = scheme.primaryContainer, content = scheme.primary, size = 36)
                Text(
                    stringResource(R.string.priv_sum_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
            }

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val options = listOf(false to stringResource(R.string.priv_sum_7d), true to stringResource(R.string.priv_sum_30d))
                options.forEachIndexed { i, (is30, label) ->
                    SegmentedButton(
                        selected = thirtyDays == is30,
                        onClick = { thirtyDays = is30 },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    ) {
                        Text(label, maxLines = 1, softWrap = false)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.priv_sum_blocked), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                        Text(blockedFmt, style = MaterialTheme.typography.titleLarge, color = scheme.primary, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.priv_sum_saved), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                        Text(savedText, style = MaterialTheme.typography.titleLarge, color = ShieldTheme.status.safe.content, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (chattiest.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        stringResource(R.string.priv_sum_chattiest),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    chattiest.forEachIndexed { idx, app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenApp(app.packageName) }
                                .padding(vertical = 4.dp),
                        ) {
                            Text("${idx + 1}.", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                            io.github.jack4b.shield.data.apps.AppIcon(app.packageName, 24.dp)
                            Text(
                                app.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                NetworkInsights.fmt(app.total),
                                style = MaterialTheme.typography.labelLarge,
                                color = ShieldTheme.status.danger.content,
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { onShare(shareBody) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            ) {
                Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp).padding(end = 6.dp))
                Text(stringResource(R.string.priv_sum_share), maxLines = 1, softWrap = false)
            }
        }
    }
}
