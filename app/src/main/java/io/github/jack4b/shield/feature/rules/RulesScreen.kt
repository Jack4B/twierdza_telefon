package io.github.jack4b.shield.feature.rules

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.messages.MessageRule
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import io.github.jack4b.shield.feature.calls.CallTexts
import io.github.jack4b.shield.ui.components.EmptyState
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupDivider
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.TopLevelScaffold
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.engine.feed.RuleRecordType
import java.time.LocalDate

@Composable
fun RulesScreen() {
    val viewModel: RulesViewModel = viewModel(factory = RulesViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is RulesEvent.Added -> snackbar.showSnackbar("Dodano: ${event.description}")
                RulesEvent.Duplicate -> snackbar.showSnackbar("Taka reguła już istnieje")
                is RulesEvent.Deleted -> {
                    val r = snackbar.showSnackbar("Usunięto regułę", actionLabel = "Cofnij")
                    if (r == SnackbarResult.ActionPerformed) viewModel.restore(event.rule)
                }
                is RulesEvent.DeletedMessageRule -> {
                    val r = snackbar.showSnackbar("Usunięto regułę", actionLabel = "Cofnij")
                    if (r == SnackbarResult.ActionPerformed) viewModel.restore(event.rule)
                }
                is RulesEvent.Exported -> snackbar.showSnackbar("Zapisano ${event.count} reguł do pliku")
                is RulesEvent.Imported -> snackbar.showSnackbar(
                    "Dodano ${event.added}" +
                        (if (event.existing > 0) ", już było ${event.existing}" else "") +
                        (if (event.invalid > 0) ", pominięto ${event.invalid}" else ""),
                )
                is RulesEvent.FileError -> snackbar.showSnackbar(event.message)
            }
        }
    }
    val pendingImport by viewModel.pendingImport.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { viewModel.exportTo(resolver, it) }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.previewImport(resolver, it) }
    }

    RulesContent(
        state = state,
        snackbar = snackbar,
        normalize = viewModel::normalize,
        onAdd = viewModel::add,
        onDelete = viewModel::delete,
        onDeleteMessageRule = viewModel::delete,
        onExport = { exportLauncher.launch("tarcza-reguly-${LocalDate.now()}.csv") },
        onImport = { importLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")) },
    )

    pendingImport?.let { preview ->
        AlertDialog(
            onDismissRequest = viewModel::cancelImport,
            icon = { Icon(Icons.Rounded.FileOpen, null) },
            title = { Text("Zaimportować ${preview.records.size} reguł?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    listOf(
                        RuleRecordType.NUMBER to "Numery",
                        RuleRecordType.PREFIX to "Prefiksy",
                        RuleRecordType.KEYWORD to "Słowa kluczowe",
                        RuleRecordType.TRUSTED_SENDER to "Zaufani nadawcy",
                    ).forEach { (type, label) ->
                        val n = preview.count(type)
                        if (n > 0) Text("$label: $n")
                    }
                    if (preview.skippedLines.isNotEmpty()) {
                        Text(
                            "Pominięte linie (nieczytelne): ${preview.skippedLines.take(5).joinToString()}" +
                                if (preview.skippedLines.size > 5) "…" else "",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text("Istniejące reguły zostaną zachowane, duplikaty pominięte.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = viewModel::confirmImport) { Text("Importuj") } },
            dismissButton = { TextButton(onClick = viewModel::cancelImport) { Text("Anuluj") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesContent(
    state: RulesUiState,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    normalize: (RuleTarget, String) -> String? = { _, _ -> null },
    onAdd: (RuleList, RuleTarget, String) -> Unit = { _, _, _ -> },
    onDelete: (CallRule) -> Unit = {},
    onDeleteMessageRule: (MessageRule) -> Unit = {},
    onExport: () -> Unit = {},
    onImport: () -> Unit = {},
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        TopLevelScaffold(
            title = "Reguły",
            actions = {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Więcej") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Importuj z pliku CSV") },
                            leadingIcon = { Icon(Icons.Rounded.FileOpen, null) },
                            onClick = {
                                menu = false
                                onImport()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Eksportuj do pliku CSV") },
                            leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) },
                            enabled = !state.isEmpty,
                            onClick = {
                                menu = false
                                onExport()
                            },
                        )
                    }
                }
            },
        ) { padding ->
            LazyColumn(
                contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                if (state.loaded && state.isEmpty) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.FilterAlt,
                            title = "Brak własnych reguł",
                            message = "Dodaj numer, prefiks (np. +44 70 albo 801) lub słowo, które oznacza spam w SMS-ach. " +
                                "Najszybciej: „Odblokuj”, „Blokuj” lub „To nie oszustwo” prosto z Historii.",
                        )
                    }
                }
                ruleSection("Blokowane", state.blocked, onDelete)
                ruleSection("Zaufane numery — zawsze przepuszczane", state.allowed, onDelete)
                messageRuleSection("Słowa kluczowe w wiadomościach", state.keywords, onDeleteMessageRule)
                messageRuleSection("Zaufani nadawcy wiadomości", state.trustedSenders, onDeleteMessageRule)
            }
        }
        ExtendedFloatingActionButton(
            onClick = { adding = true },
            icon = { Icon(Icons.Rounded.Add, null) },
            text = { Text("Dodaj regułę") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.screen).semantics { contentDescription = "Dodaj regułę" },
        )
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
    }

    if (adding) {
        AddRuleSheet(
            normalize = normalize,
            onDismiss = { adding = false },
            onAdd = { list, kind, input ->
                onAdd(list, kind, input)
                adding = false
            },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.ruleSection(
    title: String,
    rules: List<CallRule>,
    onDelete: (CallRule) -> Unit,
) {
    if (rules.isEmpty()) return
    item { SectionHeader("$title (${rules.size})") }
    item {
        GroupCard {
            rules.forEachIndexed { index, rule ->
                if (index > 0) GroupDivider()
                RuleRow(rule, onDelete)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.messageRuleSection(
    title: String,
    rules: List<MessageRule>,
    onDelete: (MessageRule) -> Unit,
) {
    if (rules.isEmpty()) return
    item { SectionHeader("$title (${rules.size})") }
    item {
        GroupCard {
            rules.forEachIndexed { index, rule ->
                if (index > 0) GroupDivider()
                val s = ShieldTheme.status
                val keyword = rule.type == MessageRuleType.KEYWORD
                val color = if (keyword) s.danger else s.safe
                ListRow(
                    title = if (keyword) "„${rule.value}”" else rule.value,
                    subtitle = if (keyword) "Wiadomość z tym słowem = ostrzeżenie" else "Wiadomości od tego nadawcy nie są oznaczane",
                    leading = {
                        IconBubble(
                            if (keyword) Icons.Rounded.TextFields else Icons.Rounded.VerifiedUser,
                            container = color.container,
                            content = color.content,
                            size = 40,
                        )
                    },
                    trailing = { IconButton(onClick = { onDelete(rule) }) { Icon(Icons.Rounded.DeleteOutline, "Usuń regułę") } },
                )
            }
        }
    }
}

@Composable
private fun RuleRow(rule: CallRule, onDelete: (CallRule) -> Unit) {
    val s = ShieldTheme.status
    val color = if (rule.list == RuleList.BLOCK) s.danger else s.safe
    val icon = when {
        rule.kind == RuleKind.PREFIX -> Icons.Rounded.Dialpad
        rule.list == RuleList.BLOCK -> Icons.Rounded.Block
        else -> Icons.Rounded.VerifiedUser
    }
    ListRow(
        title = display(rule),
        subtitle = CallTexts.listLabel(rule.list, rule.kind),
        leading = { IconBubble(icon, container = color.container, content = color.onContainer, size = 40) },
        trailing = {
            IconButton(onClick = { onDelete(rule) }) { Icon(Icons.Rounded.DeleteOutline, "Usuń regułę") }
        },
    )
}

private fun display(rule: CallRule): String = RuleFormat.display(rule)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddRuleSheet(
    normalize: (RuleTarget, String) -> String?,
    onDismiss: () -> Unit,
    onAdd: (RuleList, RuleTarget, String) -> Unit,
    initialList: RuleList = RuleList.BLOCK,
) {
    var list by rememberSaveable { mutableStateOf(initialList) }
    var kind by rememberSaveable { mutableStateOf(RuleTarget.NUMBER) }
    var input by rememberSaveable { mutableStateOf("") }
    val normalized = normalize(kind, input)
    val submit = { if (normalized != null) onAdd(list, kind, input) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        AddRuleForm(
            list = list,
            kind = kind,
            input = input,
            normalized = normalized,
            onList = { list = it },
            onKind = {
                kind = it
                if (it == RuleTarget.KEYWORD) list = RuleList.BLOCK
            },
            onInput = { input = it },
            onSubmit = submit,
        )
    }
}

/** Formularz reguły — osobno, by dało się go podejrzeć bez arkusza. */
@Composable
fun AddRuleForm(
    list: RuleList,
    kind: RuleTarget,
    input: String,
    normalized: String?,
    onList: (RuleList) -> Unit,
    onKind: (RuleTarget) -> Unit,
    onInput: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.l),
        modifier = Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.xxl),
    ) {
        Text("Nowa reguła", style = MaterialTheme.typography.headlineSmall)
        Segmented(
            options = listOf(RuleTarget.NUMBER to "Numer", RuleTarget.PREFIX to "Prefiks", RuleTarget.KEYWORD to "Słowo w SMS"),
            selected = kind,
            onSelect = onKind,
        )
        if (kind != RuleTarget.KEYWORD) {
            Segmented(
                options = listOf(RuleList.BLOCK to "Blokuj", RuleList.ALLOW to "Zaufaj"),
                selected = list,
                onSelect = onList,
            )
        }
        OutlinedTextField(
            value = input,
            onValueChange = onInput,
            label = {
                Text(
                    when (kind) {
                        RuleTarget.NUMBER -> "Numer telefonu"
                        RuleTarget.PREFIX -> "Początek numeru"
                        RuleTarget.KEYWORD -> "Słowo lub fraza"
                    },
                )
            },
            placeholder = {
                Text(
                    when (kind) {
                        RuleTarget.NUMBER -> "np. 600 123 456"
                        RuleTarget.PREFIX -> "np. +44 70 lub 801"
                        RuleTarget.KEYWORD -> "np. fotowoltaika"
                    },
                )
            },
            singleLine = true,
            textStyle = if (kind == RuleTarget.KEYWORD) MaterialTheme.typography.bodyLarge else MonoStyle,
            isError = input.isNotBlank() && normalized == null,
            supportingText = {
                Text(
                    when {
                        input.isBlank() -> when (kind) {
                            RuleTarget.PREFIX -> "Numery krajowe uzupełnimy o kod kraju. „#” na początku = dosłownie (np. #8080)."
                            RuleTarget.KEYWORD -> "Wielkość liter i polskie znaki nie mają znaczenia."
                            RuleTarget.NUMBER -> " "
                        }
                        normalized == null -> if (kind == RuleTarget.KEYWORD) "Minimum 3 znaki" else "Za krótki lub niepoprawny numer"
                        kind == RuleTarget.KEYWORD -> "Każda wiadomość z „$normalized” dostanie ostrzeżenie"
                        kind == RuleTarget.NUMBER -> "${if (list == RuleList.BLOCK) "Zablokuje" else "Zawsze przepuści"}: ${PhoneNumbers.format(normalized)}"
                        else -> "${if (list == RuleList.BLOCK) "Zablokuje" else "Przepuści"} wszystkie numery: ${CallTexts.prefix(normalized)}"
                    },
                )
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = if (kind == RuleTarget.KEYWORD) KeyboardType.Text else KeyboardType.Phone,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = onSubmit,
            enabled = normalized != null,
            modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight),
        ) {
            Text(
                when {
                    kind == RuleTarget.KEYWORD -> "Dodaj słowo"
                    list == RuleList.BLOCK -> "Blokuj"
                    else -> "Dodaj do zaufanych"
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = selected == value,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
            ) { Text(label) }
        }
    }
}
