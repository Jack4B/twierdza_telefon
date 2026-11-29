package io.github.jack4b.shield.feature.rules

import io.github.jack4b.shield.ui.components.res
import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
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
fun RulesScreen(onBack: (() -> Unit)? = null) {
    val viewModel: RulesViewModel = viewModel(factory = RulesViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val strings = androidx.compose.ui.platform.LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is RulesEvent.Added -> snackbar.showSnackbar(strings.getString(R.string.rules_added, event.description))
                RulesEvent.Duplicate -> snackbar.showSnackbar(strings.getString(R.string.rules_duplicate))
                is RulesEvent.Deleted -> {
                    val r = snackbar.showSnackbar(strings.getString(R.string.rules_deleted), actionLabel = strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) viewModel.restore(event.rule)
                }
                is RulesEvent.DeletedMessageRule -> {
                    val r = snackbar.showSnackbar(strings.getString(R.string.rules_deleted), actionLabel = strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) viewModel.restore(event.rule)
                }
                is RulesEvent.Exported -> snackbar.showSnackbar(strings.getQuantityString(R.plurals.rules_exported, event.count, event.count))
                is RulesEvent.Imported -> snackbar.showSnackbar(
                    strings.getString(R.string.rules_imported_added, event.added) +
                        (if (event.existing > 0) strings.getString(R.string.rules_imported_existing, event.existing) else "") +
                        (if (event.invalid > 0) strings.getString(R.string.rules_imported_invalid, event.invalid) else ""),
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
        onBack = onBack,
    )

    pendingImport?.let { preview ->
        AlertDialog(
            onDismissRequest = viewModel::cancelImport,
            icon = { Icon(Icons.Rounded.FileOpen, null) },
            title = { Text(stringResource(R.string.rules_import_title, preview.records.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    listOf(
                        RuleRecordType.NUMBER to stringResource(R.string.rules_1),
                        RuleRecordType.PREFIX to stringResource(R.string.rules_2),
                        RuleRecordType.KEYWORD to stringResource(R.string.rules_3),
                        RuleRecordType.TRUSTED_SENDER to stringResource(R.string.rules_4),
                    ).forEach { (type, label) ->
                        val n = preview.count(type)
                        if (n > 0) Text(stringResource(R.string.count_label, label, n))
                    }
                    if (preview.skippedLines.isNotEmpty()) {
                        Text(
                            stringResource(R.string.rules_skipped_lines, preview.skippedLines.take(5).joinToString()) +
                                if (preview.skippedLines.size > 5) "…" else "",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(stringResource(R.string.rules_5), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = viewModel::confirmImport) { Text(stringResource(R.string.rules_6)) } },
            dismissButton = { TextButton(onClick = viewModel::cancelImport) { Text(stringResource(R.string.action_cancel)) } },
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
    onBack: (() -> Unit)? = null,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    // Bez dolnego paska (ekran otwarty z Połączeń) — odstęp od paska nawigacji systemu.
    Box(Modifier.fillMaxSize().then(if (onBack != null) Modifier.navigationBarsPadding() else Modifier)) {
        TopLevelScaffold(
            title = stringResource(R.string.nav_rules),
            onBack = onBack,
            actions = {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.hist_9)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rules_8)) },
                            leadingIcon = { Icon(Icons.Rounded.FileOpen, null) },
                            onClick = {
                                menu = false
                                onImport()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rules_9)) },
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
            val blockedTitle = stringResource(R.string.rules_blocked)
            val allowedTitle = stringResource(R.string.rules_13)
            val keywordsTitle = stringResource(R.string.rules_14)
            val sendersTitle = stringResource(R.string.rules_15)
            LazyColumn(
                contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                if (state.loaded && state.isEmpty) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.FilterAlt,
                            title = stringResource(R.string.rules_10),
                            message = stringResource(R.string.rules_11) +
                                stringResource(R.string.rules_12),
                        )
                    }
                }
                ruleSection(blockedTitle, state.blocked, onDelete)
                ruleSection(allowedTitle, state.allowed, onDelete)
                messageRuleSection(keywordsTitle, state.keywords, onDeleteMessageRule)
                messageRuleSection(sendersTitle, state.trustedSenders, onDeleteMessageRule)
            }
        }
        val addLabel = stringResource(R.string.rules_16)
        ExtendedFloatingActionButton(
            onClick = { adding = true },
            icon = { Icon(Icons.Rounded.Add, null) },
            text = { Text(stringResource(R.string.rules_16)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.screen).semantics { contentDescription = addLabel },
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
                    subtitle = if (keyword) stringResource(R.string.rules_17) else stringResource(R.string.rules_18),
                    leading = {
                        IconBubble(
                            if (keyword) Icons.Rounded.TextFields else Icons.Rounded.VerifiedUser,
                            container = color.container,
                            content = color.content,
                            size = 40,
                        )
                    },
                    trailing = { IconButton(onClick = { onDelete(rule) }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.rules_19)) } },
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
        subtitle = CallTexts.listLabel(res(), rule.list, rule.kind),
        leading = { IconBubble(icon, container = color.container, content = color.onContainer, size = 40) },
        trailing = {
            IconButton(onClick = { onDelete(rule) }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.rules_19)) }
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
        Text(stringResource(R.string.rules_20), style = MaterialTheme.typography.headlineSmall)
        Segmented(
            options = listOf(RuleTarget.NUMBER to stringResource(R.string.rules_21), RuleTarget.PREFIX to stringResource(R.string.rules_22), RuleTarget.KEYWORD to stringResource(R.string.rules_23)),
            selected = kind,
            onSelect = onKind,
        )
        if (kind != RuleTarget.KEYWORD) {
            Segmented(
                options = listOf(RuleList.BLOCK to stringResource(R.string.rules_24), RuleList.ALLOW to stringResource(R.string.rules_25)),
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
                        RuleTarget.NUMBER -> stringResource(R.string.rules_26)
                        RuleTarget.PREFIX -> stringResource(R.string.rules_27)
                        RuleTarget.KEYWORD -> stringResource(R.string.rules_28)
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
                            RuleTarget.PREFIX -> stringResource(R.string.rules_29)
                            RuleTarget.KEYWORD -> stringResource(R.string.rules_30)
                            RuleTarget.NUMBER -> " "
                        }
                        normalized == null -> if (kind == RuleTarget.KEYWORD) stringResource(R.string.rules_min3) else stringResource(R.string.rules_31)
                        kind == RuleTarget.KEYWORD -> stringResource(R.string.rules_preview_keyword, normalized)
                        kind == RuleTarget.NUMBER -> stringResource(if (list == RuleList.BLOCK) R.string.rules_preview_block_number else R.string.rules_preview_allow_number, PhoneNumbers.format(normalized))
                        else -> stringResource(if (list == RuleList.BLOCK) R.string.rules_preview_block_prefix else R.string.rules_preview_allow_prefix, CallTexts.prefix(normalized))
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
                    kind == RuleTarget.KEYWORD -> stringResource(R.string.rules_32)
                    list == RuleList.BLOCK -> stringResource(R.string.rules_24)
                    else -> stringResource(R.string.rules_33)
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
