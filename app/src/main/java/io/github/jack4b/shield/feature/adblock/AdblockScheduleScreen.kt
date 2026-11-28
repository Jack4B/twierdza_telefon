package io.github.jack4b.shield.feature.adblock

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

private val DAY_LABELS = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd")

fun ScheduleRule.describe(): String {
    fun hm(m: Int) = "%d:%02d".format(m / 60, m % 60)
    val dayText = when (days) {
        ScheduleRule.ALL_DAYS -> "codziennie"
        ScheduleRule.WEEKDAYS -> "pn–pt"
        0b1100000 -> "weekend"
        else -> DAY_LABELS.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(", ").lowercase()
    }
    val what = (categories.map { it.label } + domains).joinToString()
    return "$dayText · ${hm(startMinute)}–${hm(endMinute)} · ${what.ifBlank { "nic nie wybrano" }}"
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
    val s = ShieldTheme.status
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Harmonogram") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Wstecz") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                modifier = Modifier.semantics { contentDescription = "Dodaj regułę harmonogramu" },
                onClick = { editing = newRule("Nowa reguła", setOf(ContentCategory.SOCIAL), ScheduleRule.WEEKDAYS, 9 * 60, 17 * 60) },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text("Dodaj regułę") },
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
                    "Blokuj wybrane kategorie lub strony o określonych porach — np. media społecznościowe w czasie pracy albo nauki. Działa, gdy bloker reklam jest włączony.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs),
                )
            }
            if (settings.schedules.isEmpty()) {
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            Text("Szybki start", style = MaterialTheme.typography.titleMedium)
                            listOf(
                                newRule("Praca", setOf(ContentCategory.SOCIAL), ScheduleRule.WEEKDAYS, 9 * 60, 17 * 60),
                                newRule("Nauka", setOf(ContentCategory.SOCIAL, ContentCategory.SHOPPING), ScheduleRule.WEEKDAYS, 16 * 60, 19 * 60),
                                newRule("Noc", setOf(ContentCategory.SOCIAL, ContentCategory.SHOPPING), ScheduleRule.ALL_DAYS, 22 * 60, 6 * 60),
                            ).forEach { preset ->
                                OutlinedButton(onClick = { onSave(preset) }, modifier = Modifier.fillMaxWidth()) {
                                    Text("${preset.name}: ${preset.describe()}")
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
                            if (rule.isActive()) StatusBadge(StatusVisual("Teraz aktywna", Icons.Rounded.Schedule, s.suspicious))
                            TextButton(onClick = { editing = rule }) { Text("Edytuj") }
                            IconButton(onClick = { onDelete(rule) }) { Icon(Icons.Rounded.DeleteOutline, "Usuń ${rule.name}") }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleEditor(initial: ScheduleRule, onDismiss: () -> Unit, onSave: (ScheduleRule) -> Unit) {
    val context = LocalContext.current
    var rule by remember { mutableStateOf(initial) }
    var domains by remember { mutableStateOf(initial.domains.joinToString(", ")) }
    fun hm(m: Int) = "%d:%02d".format(m / 60, m % 60)
    fun pick(current: Int, set: (Int) -> Unit) {
        TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, current / 60, current % 60, true).show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reguła harmonogramu") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedTextField(value = rule.name, onValueChange = { rule = rule.copy(name = it) }, label = { Text("Nazwa") }, singleLine = true)
                Text("Blokuj", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    ContentCategory.entries.forEach { c ->
                        FilterChip(
                            selected = c in rule.categories,
                            onClick = { rule = rule.copy(categories = if (c in rule.categories) rule.categories - c else rule.categories + c) },
                            label = { Text(c.label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = domains, onValueChange = { domains = it },
                    label = { Text("Inne strony, np. youtube.com, netflix.com") },
                )
                Text("Dni", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    DAY_LABELS.forEachIndexed { i, label ->
                        val bit = 1 shl i
                        FilterChip(selected = rule.days and bit != 0, onClick = { rule = rule.copy(days = rule.days xor bit) }, label = { Text(label) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    OutlinedButton(onClick = { pick(rule.startMinute) { rule = rule.copy(startMinute = it) } }) { Text("Od ${hm(rule.startMinute)}") }
                    OutlinedButton(onClick = { pick(rule.endMinute) { rule = rule.copy(endMinute = it) } }) { Text("Do ${hm(rule.endMinute)}") }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val parsed = domains.split(',', ' ', '\n').mapNotNull { AdblockRepository.normalizeDomain(it) }.toSet()
                    onSave(rule.copy(domains = parsed, name = rule.name.ifBlank { "Reguła" }))
                },
                enabled = rule.days != 0 && (rule.categories.isNotEmpty() || domains.isNotBlank()),
            ) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}
