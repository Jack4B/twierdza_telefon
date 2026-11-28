package io.github.jack4b.shield.feature.adblock

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppEntry(val packageName: String, val label: String, val system: Boolean, val icon: ImageBitmap?)

/** Aplikacje, które omijają bloker (ruch DNS poza VPN). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdblockAppsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = context.appContainer.adblockRepository
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = AdblockSettings())
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    val apps by produceState<List<AppEntry>?>(null) { value = withContext(Dispatchers.IO) { loadApps(context) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pomijane aplikacje") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                Text(
                    "Włączona aplikacja omija blokowanie na stałe — np. bank, Android Auto. „Odblokuj na 15 min”, gdy coś chwilowo nie działa; potem blokowanie wraca samo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs),
                )
            }
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    label = { Text("Szukaj aplikacji") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item { FilterChip(selected = showSystem, onClick = { showSystem = !showSystem }, label = { Text("Także systemowe") }) }
            val list = apps
            if (list == null) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            } else {
                val visible = list
                    .filter { showSystem || !it.system || it.packageName in settings.excludedApps }
                    .filter { query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true) }
                    .sortedWith(compareBy<AppEntry> { it.packageName !in settings.effectiveExcluded() }.thenBy { it.label.lowercase() })
                items(visible, key = { it.packageName }) { app ->
                    GroupCard {
                        GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                                app.icon?.let { Image(it, null, Modifier.size(36.dp)) }
                                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyLarge)
                                    val until = settings.tempExcluded[app.packageName]?.takeIf { it > System.currentTimeMillis() }
                                    if (until != null) {
                                        Text(
                                            "Odblokowana do ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(until))}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = io.github.jack4b.shield.ui.theme.ShieldTheme.status.suspicious.content,
                                        )
                                        androidx.compose.material3.TextButton(onClick = { scope.launch { repo.unblockAppFor(app.packageName, 0) } }) { Text("Blokuj znowu") }
                                    } else if (app.packageName !in settings.excludedApps) {
                                        androidx.compose.material3.TextButton(onClick = { scope.launch { repo.unblockAppFor(app.packageName, 15) } }) { Text("Odblokuj na 15 min") }
                                    }
                                }
                                Switch(
                                    checked = app.packageName in settings.excludedApps,
                                    onCheckedChange = { on -> scope.launch { repo.setExcluded(app.packageName, on) } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun loadApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.activityInfo.packageName }.toSet()
    @Suppress("DEPRECATION")
    return pm.getInstalledApplications(0)
        .filter { it.packageName != context.packageName }
        .map { info ->
            val system = info.flags and ApplicationInfo.FLAG_SYSTEM != 0 && info.packageName !in launchable
            AppEntry(
                info.packageName,
                pm.getApplicationLabel(info).toString(),
                system,
                runCatching { info.loadIcon(pm).toBitmap(72, 72).asImageBitmap() }.getOrNull(),
            )
        }
}
