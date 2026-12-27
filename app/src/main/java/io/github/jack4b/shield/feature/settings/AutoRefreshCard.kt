package io.github.jack4b.shield.feature.settings

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.refresh.RefreshResult
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AutoRefreshCardConnected(settings: AppSettings) {
    val c = LocalContext.current.appContainer
    val last by c.refresher.last.collectAsStateWithLifecycle()
    val running by c.refresher.running.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    AutoRefreshCard(
        settings = settings,
        last = last,
        running = running,
        onEnabled = { scope.launch { c.settingsRepository.setAutoRefresh(it) } },
        onDays = { scope.launch { c.settingsRepository.setAutoRefreshDays(it) } },
        onWifiOnly = { scope.launch { c.settingsRepository.setAutoRefreshWifiOnly(it) } },
        onRefreshNow = { c.applicationScope.launch { c.refresher.runAll() } },
    )
}

/** Automatyczne odświeżanie pobranych baz (bazy linków, PhoneBlock, sygnatury, listy blokera). */
@Composable
fun AutoRefreshCard(
    settings: AppSettings,
    last: RefreshResult?,
    running: Boolean,
    onEnabled: (Boolean) -> Unit,
    onDays: (Int) -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onRefreshNow: () -> Unit,
) {
    GroupCard {
        SwitchRow(
            title = stringResource(R.string.ar_1),
            subtitle = stringResource(R.string.ar_2),
            checked = settings.autoRefresh,
            onCheckedChange = onEnabled,
            icon = Icons.Rounded.Sync,
        )
        if (settings.autoRefresh) {
            GroupItem(Modifier.padding(Spacing.l)) {
                Text(stringResource(R.string.ar_3), style = MaterialTheme.typography.titleMedium)
                Column(Modifier.selectableGroup()) {
                    listOf(1 to stringResource(R.string.ar_4), 3 to stringResource(R.string.ar_3days), 7 to stringResource(R.string.ar_5)).forEach { (d, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .selectable(selected = settings.autoRefreshDays == d, role = Role.RadioButton) { onDays(d) }
                                .padding(vertical = Spacing.xs),
                        ) {
                            RadioButton(selected = settings.autoRefreshDays == d, onClick = null)
                            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = Spacing.m))
                        }
                    }
                }
            }
            SwitchRow(
                title = stringResource(R.string.ar_6),
                subtitle = stringResource(R.string.ar_7),
                checked = settings.autoRefreshWifiOnly,
                onCheckedChange = onWifiOnly,
                icon = Icons.Rounded.Wifi,
            )
        }
        GroupItem(Modifier.padding(Spacing.l)) {
            Text(
                when {
                    running -> stringResource(R.string.ar_8)
                    last == null -> stringResource(R.string.ar_9)
                    else -> stringResource(R.string.ar_last, SimpleDateFormat("d.MM, HH:mm", Locale.getDefault()).format(Date(last.time)), last.updated) +
                        (if (last.entries > 0) stringResource(R.string.entries_count, "%,d".format(last.entries).replace(',', ' ')) else "") +
                        (if (last.failed.isNotEmpty()) stringResource(R.string.ar_failed, last.failed.joinToString()) else "")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onRefreshNow, enabled = !running) { Text(stringResource(R.string.ar_10)) }
        }
    }
}
