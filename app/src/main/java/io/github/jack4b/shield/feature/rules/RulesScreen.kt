package io.github.jack4b.shield.feature.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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

@Composable
fun RulesScreen() {
    val viewModel: RulesViewModel = viewModel(factory = RulesViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is RulesEvent.Added -> snackbar.showSnackbar("Dodano: ${describe(event.rule)}")
                RulesEvent.Duplicate -> snackbar.showSnackbar("Taka reguła już istnieje")
                is RulesEvent.Deleted -> {
                    val r = snackbar.showSnackbar("Usunięto regułę", actionLabel = "Cofnij")
                    if (r == SnackbarResult.ActionPerformed) viewModel.restore(event.rule)
                }
            }
        }
    }
    RulesContent(state, snackbar, viewModel::normalize, viewModel::add, viewModel::delete)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesContent(
    state: RulesUiState,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    normalize: (RuleKind, String) -> String? = { _, _ -> null },
    onAdd: (RuleList, RuleKind, String) -> Unit = { _, _, _ -> },
    onDelete: (CallRule) -> Unit = {},
) {
    var adding by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        TopLevelScaffold(title = "Reguły") { padding ->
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
                            message = "Dodaj numer lub prefiks (np. +44 70 albo 801), który chcesz blokować. " +
                                "Najszybciej: „Odblokuj” lub „Blokuj” prosto z Historii.",
                        )
                    }
                }
                ruleSection("Blokowane", state.blocked, onDelete)
                ruleSection("Zaufane — zawsze przepuszczane", state.allowed, onDelete)
            }
        }
        ExtendedFloatingActionButton(
            onClick = { adding = true },
            icon = { Icon(Icons.Rounded.Add, null) },
            text = { Text("Dodaj regułę") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.screen),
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
        leading = { IconBubble(icon, container = color.container, content = color.content, size = 40) },
        trailing = {
            IconButton(onClick = { onDelete(rule) }) { Icon(Icons.Rounded.DeleteOutline, "Usuń regułę") }
        },
    )
}

private fun display(rule: CallRule): String =
    if (rule.kind == RuleKind.PREFIX) CallTexts.prefix(rule.value) else PhoneNumbers.format(rule.value)

private fun describe(rule: CallRule): String = "${CallTexts.listLabel(rule.list, rule.kind).lowercase()} ${display(rule)}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddRuleSheet(
    normalize: (RuleKind, String) -> String?,
    onDismiss: () -> Unit,
    onAdd: (RuleList, RuleKind, String) -> Unit,
    initialList: RuleList = RuleList.BLOCK,
) {
    var list by rememberSaveable { mutableStateOf(initialList) }
    var kind by rememberSaveable { mutableStateOf(RuleKind.NUMBER) }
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
            onKind = { kind = it },
            onInput = { input = it },
            onSubmit = submit,
        )
    }
}

/** Formularz reguły — osobno, by dało się go podejrzeć bez arkusza. */
@Composable
fun AddRuleForm(
    list: RuleList,
    kind: RuleKind,
    input: String,
    normalized: String?,
    onList: (RuleList) -> Unit,
    onKind: (RuleKind) -> Unit,
    onInput: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.l),
        modifier = Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.xxl),
    ) {
        Text("Nowa reguła", style = MaterialTheme.typography.headlineSmall)
        Segmented(
            options = listOf(RuleList.BLOCK to "Blokuj", RuleList.ALLOW to "Zaufaj"),
            selected = list,
            onSelect = onList,
        )
        Segmented(
            options = listOf(RuleKind.NUMBER to "Numer", RuleKind.PREFIX to "Prefiks"),
            selected = kind,
            onSelect = onKind,
        )
        OutlinedTextField(
            value = input,
            onValueChange = onInput,
            label = { Text(if (kind == RuleKind.NUMBER) "Numer telefonu" else "Początek numeru") },
            placeholder = { Text(if (kind == RuleKind.NUMBER) "np. 600 123 456" else "np. +44 70 lub 801") },
            singleLine = true,
            textStyle = MonoStyle,
            isError = input.isNotBlank() && normalized == null,
            supportingText = {
                Text(
                    when {
                        input.isBlank() -> if (kind == RuleKind.PREFIX) "Numery krajowe uzupełnimy o kod kraju. „#” na początku = dosłownie (np. #8080)." else " "
                        normalized == null -> "Za krótki lub niepoprawny numer"
                        kind == RuleKind.NUMBER -> "${if (list == RuleList.BLOCK) "Zablokuje" else "Zawsze przepuści"}: ${PhoneNumbers.format(normalized)}"
                        else -> "${if (list == RuleList.BLOCK) "Zablokuje" else "Przepuści"} wszystkie numery: ${CallTexts.prefix(normalized)}"
                    },
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = onSubmit,
            enabled = normalized != null,
            modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight),
        ) { Text(if (list == RuleList.BLOCK) "Blokuj" else "Dodaj do zaufanych") }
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
