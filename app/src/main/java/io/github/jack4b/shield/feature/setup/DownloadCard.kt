package io.github.jack4b.shield.feature.setup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.refresh.DownloadPlan
import io.github.jack4b.shield.data.refresh.DownloadProgress
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

@Composable
fun DownloadCardConnected(showWhenDone: Boolean = false) {
    val c = LocalContext.current.appContainer
    val plan by remember { c.setupDownloader.plan }.collectAsStateWithLifecycle(initialValue = null)
    val progress by c.setupDownloader.progress.collectAsStateWithLifecycle()
    plan?.let { DownloadCard(it, progress, onStart = { c.setupDownloader.start() }, showWhenDone = showWhenDone) }
}

/**
 * Wszystkie brakujące bazy i listy jednym przyciskiem: co zostanie pobrane, postęp, a po błędzie — co się nie udało
 * i dlaczego. Gdy niczego nie brakuje, karty nie ma (chyba że [showWhenDone]).
 */
@Composable
fun DownloadCard(plan: DownloadPlan, progress: DownloadProgress, onStart: () -> Unit, showWhenDone: Boolean = false) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // Pozycja, którą ktoś w międzyczasie pobrał osobno albo wyłączył, nie jest już problemem.
    val failed = progress.failed.filter { f -> plan.items.any { it.name == f.name } }
    val count = plan.items.size
    if (!progress.running && count == 0 && !showWhenDone) return
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            if (progress.running) {
                Text(stringResource(R.string.dl_running, progress.done, progress.total), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                LinearProgressIndicator(progress = { if (progress.total == 0) 0f else progress.done / progress.total.toFloat() }, modifier = Modifier.fillMaxWidth())
                if (progress.current.isNotEmpty()) Text(progress.current.sorted().joinToString(), style = MaterialTheme.typography.bodySmall, color = muted)
                Text(stringResource(R.string.dl_background), style = MaterialTheme.typography.bodySmall, color = muted)
            } else if (count == 0) {
                Text(stringResource(R.string.dl_done), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.dl_done_text), style = MaterialTheme.typography.bodyMedium, color = muted)
            } else {
                if (failed.isNotEmpty()) {
                    Text(pluralStringResource(R.plurals.dl_failed, failed.size, failed.size), style = MaterialTheme.typography.titleMedium, color = ShieldTheme.status.suspicious.content)
                    failed.forEach { Text(stringResource(R.string.dl_failed_line, it.name, it.reason), style = MaterialTheme.typography.bodySmall, color = muted) }
                } else {
                    Text(pluralStringResource(R.plurals.dl_missing, count, count), style = MaterialTheme.typography.titleMedium)
                    Text(plan.items.joinToString { it.name }, style = MaterialTheme.typography.bodySmall, color = muted)
                }
                if (plan.recommended.isNotEmpty()) Text(stringResource(R.string.dl_consent), style = MaterialTheme.typography.bodySmall, color = muted)
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(if (failed.isNotEmpty()) R.string.dl_retry else R.string.dl_all))
                }
            }
        }
    }
}
