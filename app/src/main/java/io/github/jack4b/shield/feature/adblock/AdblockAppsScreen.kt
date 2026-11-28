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

enum class AppMode(val label: String) { FILTERED("Filtrowana"), BYPASS("Bez filtra"), BLOCKED("Bez internetu") }

enum class AppsFilter(val label: String) { ALL("Wszystkie"), BLOCKED("Bez internetu"), BYPASS("Bez filtra") }

data class AppsActions(
    val onMode: (String, AppMode) -> Unit = { _, _ -> },
    val onUnblockFor: (String, Int) -> Unit = { _, _ -> },
)

/** Aplikacje: filtrowana (domyślnie), bez filtra (omija VPN) albo bez internetu (każde zapytanie DNS odrzucane). */
@Composable
fun AdblockAppsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = context.appContainer.adblockRepository
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = AdblockSettings())
    val scope = rememberCoroutineScope()
    val apps by produceState<List<AppEntry>?>(null) { value = withContext(Dispatchers.IO) { loadApps(context) } }
    val (gate, pinDialog) = rememberPinGate(settings.family)
    pinDialog()
    AdblockAppsContent(
        apps = apps,
        settings = settings,
        onBack = onBack,
        actions = AppsActions(
            onMode = { pkg, mode ->
                val apply: () -> Unit = {
                    scope.launch {
                        when (mode) {
                            AppMode.FILTERED -> { repo.setExcluded(pkg, false); repo.setAppBlocked(pkg, false); repo.unblockAppFor(pkg, 0) }
                            AppMode.BYPASS -> repo.setExcluded(pkg, true)
                            AppMode.BLOCKED -> { repo.setAppBlocked(pkg, true); repo.unblockAppFor(pkg, 0) }
                        }
                    }
                }
                // Złagodzenie ochrony (bez filtra, zdjęcie blokady) w trybie rodzinnym wymaga PIN-u.
                val current = when (pkg) { in settings.blockedApps -> AppMode.BLOCKED; in settings.excludedApps -> AppMode.BYPASS; else -> AppMode.FILTERED }
                val loosening = mode == AppMode.BYPASS || (current == AppMode.BLOCKED && mode != AppMode.BLOCKED)
                if (loosening) gate.guard(apply) else apply()
            },
            onUnblockFor = { pkg, minutes -> if (minutes == 0) scope.launch { repo.unblockAppFor(pkg, 0) } else gate.guard { scope.launch { repo.unblockAppFor(pkg, minutes) } } },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AdblockAppsContent(apps: List<AppEntry>?, settings: AdblockSettings, actions: AppsActions, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(AppsFilter.ALL) }
    val s = io.github.jack4b.shield.ui.theme.ShieldTheme.status
    fun modeOf(pkg: String) = when (pkg) { in settings.blockedApps -> AppMode.BLOCKED; in settings.excludedApps -> AppMode.BYPASS; else -> AppMode.FILTERED }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Aplikacje") },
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
                    "Filtrowana — reklamy blokowane (domyślnie). Bez filtra — aplikacja omija Tarczę (bank, Android Auto). " +
                        "Bez internetu — każde zapytanie aplikacji jest odrzucane, więc nie połączy się z serwerami.",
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
            item {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    AppsFilter.entries.forEach { f ->
                        val count = when (f) { AppsFilter.ALL -> null; AppsFilter.BLOCKED -> settings.blockedApps.size; AppsFilter.BYPASS -> settings.excludedApps.size }
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label + (count?.let { " ($it)" } ?: "")) })
                    }
                    FilterChip(selected = showSystem, onClick = { showSystem = !showSystem }, label = { Text("Także systemowe") })
                }
            }
            if (apps == null) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            } else {
                val visible = apps
                    .filter { showSystem || !it.system || modeOf(it.packageName) != AppMode.FILTERED }
                    .filter { when (filter) { AppsFilter.ALL -> true; AppsFilter.BLOCKED -> modeOf(it.packageName) == AppMode.BLOCKED; AppsFilter.BYPASS -> modeOf(it.packageName) == AppMode.BYPASS } }
                    .filter { query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true) }
                    .sortedWith(compareBy<AppEntry> { modeOf(it.packageName).ordinal * -1 }.thenBy { it.label.lowercase() })
                items(visible, key = { it.packageName }) { app ->
                    val mode = modeOf(app.packageName)
                    val until = settings.tempExcluded[app.packageName]?.takeIf { it > System.currentTimeMillis() }
                    GroupCard {
                        GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                                app.icon?.let { Image(it, null, Modifier.size(36.dp)) }
                                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyLarge)
                                    if (until != null) {
                                        Text(
                                            "Odblokowana do ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(until))}",
                                            style = MaterialTheme.typography.labelMedium, color = s.suspicious.content,
                                        )
                                    }
                                }
                            }
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                AppMode.entries.forEach { m ->
                                    FilterChip(selected = mode == m, onClick = { actions.onMode(app.packageName, m) }, label = { Text(m.label) })
                                }
                            }
                            when {
                                until != null -> androidx.compose.material3.TextButton(onClick = { actions.onUnblockFor(app.packageName, 0) }) { Text("Przywróć teraz") }
                                mode != AppMode.BYPASS -> androidx.compose.material3.TextButton(onClick = { actions.onUnblockFor(app.packageName, 15) }) {
                                    Text(if (mode == AppMode.BLOCKED) "Wpuść do internetu na 15 min" else "Wyłącz filtr na 15 min")
                                }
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
