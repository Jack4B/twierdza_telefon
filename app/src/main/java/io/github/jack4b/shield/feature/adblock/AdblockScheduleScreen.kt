package io.github.jack4b.shield.feature.adblock

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import io.github.jack4b.shield.R
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.ContentCategory
import io.github.jack4b.shield.data.adblock.ScheduleRule
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch
import java.util.UUID


@Composable
fun ScheduleRule.describe(): String {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    fun hm(m: Int) = "%d:%02d".format(m / 60, m % 60)
    val dayText = when (days) {
        ScheduleRule.ALL_DAYS -> stringResource(R.string.sched_every_day)
        ScheduleRule.WEEKDAYS -> stringResource(R.string.sched_weekdays)
        0b1100000 -> stringResource(R.string.sched_weekend)
        else -> (0 until 7).filter { days and (1 shl it) != 0 }.joinToString(", ") { io.github.jack4b.shield.ui.components.dayShort(java.time.DayOfWeek.of(it + 1), locale) }
    }
    val internet = when {
        allApps -> stringResource(R.string.sched_all_apps)
        apps.isNotEmpty() -> pluralStringResource(R.plurals.sched_no_internet_apps, apps.size, apps.size)
        else -> null
    }
    val what = (categories.map { stringResource(it.label) } + domains + listOfNotNull(internet)).joinToString()
    val nothing = stringResource(R.string.sched_nothing)
    return "$dayText · ${hm(startMinute)}–${hm(endMinute)} · ${what.ifBlank { nothing }}"
}

@Composable
fun AdblockScheduleScreen(onBack: () -> Unit) {
    val repo = LocalContext.current.appContainer.adblockRepository
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = AdblockSettings())
    val scope = rememberCoroutineScope()
    val (gate, pinDialog) = rememberPinGate(settings.family)
    AdblockScheduleContent(
        settings = settings,
        onBack = onBack,
        onSave = { rule -> scope.launch { repo.saveSchedule(rule) } },
        onDelete = { rule -> gate.guard { scope.launch { repo.deleteSchedule(rule.id) } } },
        onToggle = { rule, on -> if (on) scope.launch { repo.saveSchedule(rule.copy(enabled = true)) } else gate.guard { scope.launch { repo.saveSchedule(rule.copy(enabled = false)) } } },
    )
    pinDialog()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdblockScheduleContent(
    settings: AdblockSettings,
    onBack: () -> Unit,
    onSave: (ScheduleRule) -> Unit,
    onDelete: (ScheduleRule) -> Unit,
    onToggle: (ScheduleRule, Boolean) -> Unit,
) {
    var editing by remember { mutableStateOf<ScheduleRule?>(null) }
    val newRuleName = stringResource(R.string.rules_20)
    val quietName = stringResource(R.string.netl_11)
    val addRuleDesc = stringResource(R.string.sch_2)
    val s = ShieldTheme.status
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sch_1)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                modifier = Modifier.semantics { contentDescription = addRuleDesc },
                onClick = { editing = newRule(newRuleName, setOf(ContentCategory.SOCIAL), ScheduleRule.WEEKDAYS, 9 * 60, 17 * 60) },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text(stringResource(R.string.rules_16)) },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = 96.dp()),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                Text(
                    stringResource(R.string.sch_3),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs),
                )
            }
            if (settings.schedules.none { it.cutsInternet }) {
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text(quietName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.sch_4) +
                                    stringResource(R.string.sch_5),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(onClick = { editing = quietPreset(quietName) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sch_6)) }
                        }
                    }
                }
            }
            if (settings.schedules.isEmpty()) {
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text(stringResource(R.string.sch_7), style = MaterialTheme.typography.titleMedium)
                            listOf(
                                newRule(stringResource(R.string.sched_work), setOf(ContentCategory.SOCIAL), ScheduleRule.WEEKDAYS, 9 * 60, 17 * 60),
                                newRule(stringResource(R.string.sched_study), setOf(ContentCategory.SOCIAL, ContentCategory.SHOPPING), ScheduleRule.WEEKDAYS, 16 * 60, 19 * 60),
                                newRule(stringResource(R.string.sched_night), setOf(ContentCategory.SOCIAL, ContentCategory.SHOPPING), ScheduleRule.ALL_DAYS, 22 * 60, 6 * 60),
                            ).forEach { preset ->
                                OutlinedButton(onClick = { onSave(preset) }, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.sched_preset, preset.name, preset.describe()))
                                }
                            }
                        }
                    }
                }
            }
            items(settings.schedules, key = { it.id }) { rule ->
                GroupCard {
                    GroupItem(Modifier.padding(start = Spacing.l, top = Spacing.m, bottom = Spacing.m, end = Spacing.s)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(rule.name, style = MaterialTheme.typography.titleMedium)
                                Text(rule.describe(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = rule.enabled, onCheckedChange = { onToggle(rule, it) })
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), itemVerticalAlignment = Alignment.CenterVertically) {
                            if (rule.isActive()) StatusBadge(StatusVisual(stringResource(R.string.sch_8), Icons.Rounded.Schedule, s.suspicious))
                            TextButton(onClick = { editing = rule }) { Text(stringResource(R.string.sch_9)) }
                            IconButton(onClick = { onDelete(rule) }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.remove_item_desc, rule.name)) }
                        }
                    }
                }
            }
        }
    }
    editing?.let { rule -> RuleEditor(rule, onDismiss = { editing = null }, onSave = { onSave(it); editing = null }) }
}

private fun Int.dp() = androidx.compose.ui.unit.Dp(this.toFloat())

private fun newRule(name: String, cats: Set<ContentCategory>, days: Int, start: Int, end: Int) =
    ScheduleRule(UUID.randomUUID().toString().take(8), name, cats, emptySet(), days, start, end)

fun quietPreset(name: String) = ScheduleRule(UUID.randomUUID().toString().take(8), name, emptySet(), emptySet(), ScheduleRule.ALL_DAYS, 22 * 60, 7 * 60, allApps = true)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleEditor(initial: ScheduleRule, onDismiss: () -> Unit, onSave: (ScheduleRule) -> Unit) {
    val context = LocalContext.current
    var rule by remember { mutableStateOf(initial) }
    var domains by remember { mutableStateOf(initial.domains.joinToString(", ")) }
    var choosing by remember { mutableStateOf(false) }
    val defaultName = stringResource(R.string.sched_rule)
    var picker by remember { mutableStateOf(false) }
    if (picker) {
        AppPickerDialog(selected = rule.apps, onDismiss = { picker = false }, onDone = { rule = rule.copy(apps = it); picker = false })
    }
    fun hm(m: Int) = "%d:%02d".format(m / 60, m % 60)
    fun pick(current: Int, set: (Int) -> Unit) {
        TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, current / 60, current % 60, true).show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sch_10)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedTextField(value = rule.name, onValueChange = { rule = rule.copy(name = it) }, label = { Text(stringResource(R.string.sch_11)) }, singleLine = true)
                Text(stringResource(R.string.rules_24), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    ContentCategory.entries.forEach { c ->
                        FilterChip(
                            selected = c in rule.categories,
                            onClick = { rule = rule.copy(categories = if (c in rule.categories) rule.categories - c else rule.categories + c) },
                            label = { Text(stringResource(c.label)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = domains, onValueChange = { domains = it },
                    label = { Text(stringResource(R.string.sch_12)) },
                )
                Text(stringResource(R.string.sch_13), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    FilterChip(selected = !rule.cutsInternet && !choosing, onClick = { choosing = false; rule = rule.copy(allApps = false, apps = emptySet()) }, label = { Text(stringResource(R.string.sch_14)) })
                    FilterChip(
                        selected = !rule.allApps && (rule.apps.isNotEmpty() || choosing),
                        onClick = { choosing = true; rule = rule.copy(allApps = false); picker = true },
                        label = { Text(if (rule.apps.isEmpty()) stringResource(R.string.sched_chosen) else stringResource(R.string.sched_chosen_n, rule.apps.size)) },
                    )
                    FilterChip(selected = rule.allApps, onClick = { choosing = false; rule = rule.copy(allApps = true, apps = emptySet()) }, label = { Text(stringResource(R.string.sch_15)) })
                }
                if (rule.allApps) {
                    Text(
                        stringResource(R.string.sch_16),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (rule.apps.isNotEmpty() || choosing) {
                    TextButton(onClick = { picker = true }) { Text(if (rule.apps.isEmpty()) stringResource(R.string.sched_pick_apps) else stringResource(R.string.sched_change_apps, rule.apps.size)) }
                }
                Text(stringResource(R.string.sch_17), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                    (0 until 7).forEach { i ->
                        val label = io.github.jack4b.shield.ui.components.dayShort(java.time.DayOfWeek.of(i + 1), locale).replaceFirstChar { it.uppercase() }
                        val bit = 1 shl i
                        FilterChip(selected = rule.days and bit != 0, onClick = { rule = rule.copy(days = rule.days xor bit) }, label = { Text(label) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    OutlinedButton(onClick = { pick(rule.startMinute) { rule = rule.copy(startMinute = it) } }) { Text(stringResource(R.string.sched_from, hm(rule.startMinute))) }
                    OutlinedButton(onClick = { pick(rule.endMinute) { rule = rule.copy(endMinute = it) } }) { Text(stringResource(R.string.sched_to, hm(rule.endMinute))) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val parsed = domains.split(',', ' ', '\n').mapNotNull { AdblockRepository.normalizeDomain(it) }.toSet()
                    onSave(rule.copy(domains = parsed, name = rule.name.ifBlank { defaultName }))
                },
                enabled = rule.days != 0 && (rule.categories.isNotEmpty() || domains.isNotBlank() || rule.cutsInternet),
            ) { Text(stringResource(R.string.sch_19)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Wybór aplikacji (z wyszukiwaniem) — do cichych godzin. */
@Composable
fun AppPickerDialog(selected: Set<String>, onDismiss: () -> Unit, onDone: (Set<String>) -> Unit) {
    val context = LocalContext.current
    val catalogApps = context.appContainer.appCatalog
    val all by catalogApps.apps.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { catalogApps.refresh() } }
    val apps = remember(all) { all?.filter { !it.system }?.sortedBy { it.label.lowercase() }?.map { it.toEntry() } }
    var chosen by remember { mutableStateOf(selected) }
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sch_20)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true, label = { Text(stringResource(R.string.sch_21)) }, modifier = Modifier.fillMaxWidth())
                val list = apps
                if (list == null) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    // Zaznaczone na górze.
                    val shown = list.filter { query.isBlank() || it.label.contains(query.trim(), true) }
                        .sortedBy { if (it.packageName in chosen) 0 else 1 }
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp())) {
                        items(shown, key = { it.packageName }) { app ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                                modifier = Modifier.fillMaxWidth()
                                    .toggleable(value = app.packageName in chosen, role = androidx.compose.ui.semantics.Role.Checkbox) { on ->
                                        chosen = if (on) chosen + app.packageName else chosen - app.packageName
                                    }
                                    .padding(vertical = Spacing.xs),
                            ) {
                                androidx.compose.material3.Checkbox(checked = app.packageName in chosen, onCheckedChange = null)
                                io.github.jack4b.shield.data.apps.AppIcon(app.packageName, 28.dp())
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(chosen) }) { Text(stringResource(R.string.done_n, chosen.size)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

