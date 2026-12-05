package io.github.jack4b.shield.feature.scan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.privacy.CachedTrackerResult
import io.github.jack4b.shield.data.privacy.TrackerScanProgress
import io.github.jack4b.shield.engine.privacy.PrivacyGrade
import io.github.jack4b.shield.engine.privacy.TrackerCategory
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.StatusColor
import kotlinx.coroutines.launch

@Composable
fun TrackerRadarScreen(
    onBack: () -> Unit,
    onOpenApp: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val repo = context.appContainer.trackerRadar
    val results by repo.results.collectAsStateWithLifecycle()
    val progress by repo.progress.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (results.isEmpty() && !progress.running) {
            repo.scanAll(includeSystem = false, force = false)
        }
    }

    TrackerRadarContent(
        results = results.values.sortedWith(compareByDescending<CachedTrackerResult> { it.trackerIds.size }.thenBy { it.label.lowercase() }),
        progress = progress,
        onRescan = { scope.launch { repo.scanAll(includeSystem = false, force = true) } },
        onOpenApp = onOpenApp,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrackerRadarContent(
    results: List<CachedTrackerResult>,
    progress: TrackerScanProgress,
    onRescan: () -> Unit,
    onOpenApp: (String) -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var onlyWithTrackers by rememberSaveable { mutableStateOf(false) }
    var expandedPkg by rememberSaveable { mutableStateOf<String?>(null) }
    val s = ShieldTheme.status

    val totalTrackers = results.sumOf { it.trackerIds.size }
    val cleanCount = results.count { it.grade == PrivacyGrade.A }
    val badCount = results.count { it.grade == PrivacyGrade.E || it.grade == PrivacyGrade.F }

    val visible = results
        .filter { !onlyWithTrackers || it.trackerIds.isNotEmpty() }
        .filter { query.isBlank() || it.label.contains(query.trim(), true) || it.packageName.contains(query.trim(), true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tr_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                StatusCard(
                    icon = Icons.Rounded.Radar,
                    color = if (badCount > 0) s.suspicious else s.safe,
                    title = if (results.isEmpty()) stringResource(R.string.tr_empty_title)
                    else stringResource(R.string.tr_summary_title, results.size, totalTrackers),
                    subtitle = stringResource(R.string.tr_summary_sub, cleanCount, badCount),
                ) {
                    Button(
                        onClick = onRescan,
                        enabled = !progress.running,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(if (progress.running) R.string.tr_scanning else R.string.tr_scan_btn))
                    }
                }
            }
            if (progress.running) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        LinearProgressIndicator(
                            progress = { if (progress.total > 0) progress.scanned.toFloat() / progress.total else 0f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            stringResource(R.string.tr_progress, progress.scanned, progress.total, progress.currentLabel),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    label = { Text(stringResource(R.string.tr_search)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                FilterChip(
                    selected = onlyWithTrackers,
                    onClick = { onlyWithTrackers = !onlyWithTrackers },
                    label = { Text(stringResource(R.string.tr_only_trackers)) },
                )
            }
            if (results.isNotEmpty() && visible.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.netl_10),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(Spacing.s),
                    )
                }
            }
            items(visible, key = { it.packageName }) { item ->
                val expanded = expandedPkg == item.packageName
                GroupCard {
                    GroupItem(
                        Modifier
                            .clickable { expandedPkg = if (expanded) null else item.packageName }
                            .padding(Spacing.l),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            io.github.jack4b.shield.data.apps.AppIcon(item.packageName, 36.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(item.label, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (item.trackerIds.isEmpty()) stringResource(R.string.tr_no_trackers)
                                    else pluralStringResource(R.plurals.tr_count, item.trackerIds.size, item.trackerIds.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            PrivacyGradeBadge(item.grade)
                            Icon(
                                if (expanded) androidx.compose.material.icons.Icons.Rounded.ExpandLess else androidx.compose.material.icons.Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (expanded) {
                            if (item.trackers.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                ) {
                                    item.trackers.forEach { sig ->
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        ) {
                                            Text(
                                                "${sig.name} · ${stringResource(trackerCategoryLabel(sig.category))}",
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            androidx.compose.material3.TextButton(onClick = { onOpenApp(item.packageName) }) {
                                Text(stringResource(R.string.tr_open_network_app))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Kompaktowa odznaka oceny prywatności A–F (używana w Tracker Radar, Sieć → Aplikacje i Szczegółach aplikacji). */
@Composable
fun PrivacyGradeBadge(grade: PrivacyGrade, modifier: Modifier = Modifier) {
    val color = gradeColor(grade)
    Surface(
        shape = CircleShape,
        color = color.container,
        contentColor = color.onContainer,
        border = BorderStroke(1.dp, color.content.copy(alpha = 0.4f)),
        modifier = modifier.size(32.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(grade.letter, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun gradeColor(grade: PrivacyGrade): StatusColor {
    val s = ShieldTheme.status
    return when (grade) {
        PrivacyGrade.A, PrivacyGrade.B -> s.safe
        PrivacyGrade.C, PrivacyGrade.D -> s.suspicious
        PrivacyGrade.E, PrivacyGrade.F -> s.danger
    }
}

fun trackerCategoryLabel(c: TrackerCategory): Int = when (c) {
    TrackerCategory.ANALYTICS -> R.string.tr_cat_analytics
    TrackerCategory.ADVERTISING -> R.string.tr_cat_ads
    TrackerCategory.PROFILING -> R.string.tr_cat_profiling
    TrackerCategory.IDENTIFICATION -> R.string.tr_cat_id
    TrackerCategory.CRASH_REPORTING -> R.string.tr_cat_crash
    TrackerCategory.LOCATION -> R.string.tr_cat_location
}
