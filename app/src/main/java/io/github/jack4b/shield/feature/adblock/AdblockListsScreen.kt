package io.github.jack4b.shield.feature.adblock

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.FilterCatalog
import io.github.jack4b.shield.data.adblock.FilterList
import io.github.jack4b.shield.data.adblock.ListCategory
import io.github.jack4b.shield.feature.scan.ScanTexts
import io.github.jack4b.shield.ui.components.ShieldAlertDialog
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Akcje edytora list. */
data class ListsActions(
    val onToggle: (FilterList, Boolean) -> Unit = { _, _ -> },
    val onRefresh: (FilterList) -> Unit = {},
    val onRefreshAll: () -> Unit = {},
    val onClearData: (FilterList) -> Unit = {},
    val onHide: (FilterList) -> Unit = {},
    val onUnhide: (String) -> Unit = {},
    val onDeleteCustom: (FilterList) -> Unit = {},
    val onEditCustom: (FilterList, String, String) -> Unit = { _, _, _ -> },
    val onAddCustom: (String, String) -> Unit = { _, _ -> },
    val onCheckDomain: (String) -> Unit = {},
    val onClearCheck: () -> Unit = {},
    val onAllowDomain: (String) -> Unit = {},
)

private enum class ListFilter { ALL, ON, POLISH, ADS, PRIVACY, SECURITY, CATEGORY, CUSTOM }

@Composable
fun AdblockListsScreen(onBack: () -> Unit, subscribe: String? = null) {
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val check by vm.domainCheck.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) { state.message?.let { snackbar.showSnackbar(it, withDismissAction = it.length > 80, duration = if (it.length > 80) androidx.compose.material3.SnackbarDuration.Long else androidx.compose.material3.SnackbarDuration.Short); vm.consumeMessage() } }
    val (gate, pinDialog) = rememberPinGate(state.settings.family)
    pinDialog()
    // „Subskrybuj” na stronie z listami → dodaj od razu i pokaż wynik z „Cofnij” (raz na link, także po obrocie ekranu).
    var handled by rememberSaveable(subscribe) { mutableStateOf(false) }
    LaunchedEffect(subscribe) {
        val link = subscribe ?: return@LaunchedEffect
        if (handled) return@LaunchedEffect
        handled = true
        val text = { id: Int, args: Array<out Any> -> io.github.jack4b.shield.data.AppText.get(id, *args) }
        val title = io.github.jack4b.shield.engine.dns.ListSubscription.parse(link)?.let { it.title ?: it.url.substringAfterLast('/') }.orEmpty()
        val progress = launch { snackbar.showSnackbar(text(R.string.ab_sub_adding, arrayOf(title)), duration = androidx.compose.material3.SnackbarDuration.Indefinite) }
        val r = vm.subscribe(link)
        progress.cancel()
        val fmt = { v: Int -> "%,d".format(v).replace(',', '\u00A0') }
        val (msg, undo) = when (r) {
            is io.github.jack4b.shield.data.adblock.SubscribeResult.Builtin ->
                text(if (r.wasOn) R.string.ab_sub_builtin_on else R.string.ab_sub_builtin, arrayOf(r.list.displayName)) to !r.wasOn
            is io.github.jack4b.shield.data.adblock.SubscribeResult.Added ->
                (if (r.browserOnly > r.domains) text(R.string.ab_list_added_partial, arrayOf(r.list.displayName, fmt(r.domains), fmt(r.browserOnly)))
                else text(R.string.ab_list_added, arrayOf(r.list.displayName, fmt(r.domains)))) to true
            is io.github.jack4b.shield.data.adblock.SubscribeResult.Already -> text(R.string.ab_sub_already, arrayOf(r.list.displayName)) to false
            is io.github.jack4b.shield.data.adblock.SubscribeResult.Failed -> text(R.string.ab_add_failed, arrayOf(r.message)) to false
        }
        val res = snackbar.showSnackbar(
            msg, actionLabel = if (undo) text(R.string.action_undo, emptyArray()) else null,
            withDismissAction = true, duration = androidx.compose.material3.SnackbarDuration.Long,
        )
        if (res == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.undoSubscribe(r)
    }
    AdblockListsContent(
        state = state,
        check = check,
        snackbar = snackbar,
        onBack = onBack,
        downloads = { io.github.jack4b.shield.feature.setup.DownloadCardConnected() },
        actions = ListsActions(
            onToggle = { l, on -> if (on) vm.setList(l, true) else gate.guard { vm.setList(l, false) } },
            onRefresh = vm::refreshList,
            onRefreshAll = vm::refreshLists,
            onClearData = { l -> gate.guard { vm.clearListData(l) } },
            onHide = { l -> gate.guard { vm.hideList(l) } },
            onUnhide = vm::unhideList,
            onDeleteCustom = { l -> gate.guard { vm.removeCustomList(l) } },
            onEditCustom = vm::editCustomList,
            onAddCustom = vm::addCustomList,
            onCheckDomain = vm::checkDomain,
            onClearCheck = vm::clearDomainCheck,
            onAllowDomain = { d -> gate.guard { vm.addDomain(d, false); vm.checkDomain(d) } },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdblockListsContent(
    state: AdblockUiState,
    check: DomainCheck?,
    actions: ListsActions,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    downloads: (@Composable () -> Unit)? = null,
) {
    val settings = state.settings
    var filter by rememberSaveable { mutableStateOf(ListFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FilterList?>(null) }
    var confirmDelete by remember { mutableStateOf<FilterList?>(null) }
    var confirmHide by remember { mutableStateOf<FilterList?>(null) }
    var showHidden by rememberSaveable { mutableStateOf(false) }

    val visible = settings.allLists.filter { it.id !in settings.hiddenLists }
    val enabled = visible.filter { it.id in settings.lists }
    val totalDomains = enabled.sumOf { state.lists[it.id]?.entries ?: 0 }
    val totalBytes = state.lists.values.sumOf { it.bytes }
    val shown = visible
        .filter {
            when (filter) {
                ListFilter.ALL -> true
                ListFilter.ON -> it.id in settings.lists
                ListFilter.POLISH -> it.category == ListCategory.POLISH
                ListFilter.ADS -> it.category == ListCategory.ADS
                ListFilter.PRIVACY -> it.category == ListCategory.PRIVACY
                ListFilter.SECURITY -> it.category == ListCategory.SECURITY
                ListFilter.CATEGORY -> it.category == ListCategory.CATEGORY
                ListFilter.CUSTOM -> it.custom
            }
        }
    val listNames = shown.associateWith { FilterListTexts.name(it) }
    val filtered = shown.filter { query.isBlank() || listNames.getValue(it).contains(query.trim(), true) || it.id.contains(query.trim(), true) }
        .sortedWith(compareBy<FilterList> { it.id !in settings.lists }.thenBy { it.category.ordinal })
    val hidden = FilterCatalog.builtin.filter { it.id in settings.hiddenLists }

    adding.takeIf { it }?.let {
        ListEditDialog(
            title = stringResource(R.string.ab_64),
            initialName = "",
            initialUrl = "",
            onDismiss = { adding = false },
            onSave = { name, url -> actions.onAddCustom(name, url); adding = false },
        )
    }
    editing?.let { l ->
        ListEditDialog(
            title = stringResource(R.string.lists_edit_title),
            initialName = l.displayName,
            initialUrl = l.url,
            onDismiss = { editing = null },
            onSave = { name, url -> actions.onEditCustom(l, name, url); editing = null },
        )
    }
    confirmDelete?.let { l ->
        ConfirmDialog(
            title = stringResource(R.string.lists_delete_title, l.displayName),
            text = stringResource(R.string.lists_delete_text),
            confirm = stringResource(R.string.action_delete),
            onConfirm = { actions.onDeleteCustom(l); confirmDelete = null },
            onDismiss = { confirmDelete = null },
        )
    }
    confirmHide?.let { l ->
        ConfirmDialog(
            title = stringResource(R.string.lists_hide_title, FilterListTexts.name(l)),
            text = stringResource(R.string.lists_hide_text),
            confirm = stringResource(R.string.lists_hide),
            onConfirm = { actions.onHide(l); confirmHide = null },
            onDismiss = { confirmHide = null },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ab_14)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
                actions = {
                    IconButton(onClick = actions.onRefreshAll, enabled = state.downloading.isEmpty()) {
                        Icon(Icons.Rounded.Refresh, stringResource(R.string.ab_17))
                    }
                },
            )
        },
        floatingActionButton = {
            val addLabel = stringResource(R.string.ab_68)
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text(addLabel) },
                modifier = Modifier.semantics { contentDescription = addLabel },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                Text(
                    stringResource(R.string.lists_summary, enabled.size, fmt(totalDomains), ScanTexts.size(totalBytes)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs),
                )
            }
            if (state.downloading.isNotEmpty()) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            downloads?.let { slot -> item(key = "downloads") { slot() } }
            item { DomainChecker(check, settings.securityFeeds, actions) }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    ListFilter.entries.forEach { f ->
                        val n = when (f) {
                            ListFilter.ALL -> visible.size
                            ListFilter.ON -> enabled.size
                            ListFilter.CUSTOM -> settings.customLists.size
                            else -> null
                        }
                        if (f == ListFilter.CUSTOM && n == 0) return@forEach
                        val label = when (f) {
                            ListFilter.ALL -> stringResource(R.string.cat_all)
                            ListFilter.ON -> stringResource(R.string.lists_on)
                            ListFilter.POLISH -> stringResource(ListCategory.POLISH.label)
                            ListFilter.ADS -> stringResource(ListCategory.ADS.label)
                            ListFilter.PRIVACY -> stringResource(ListCategory.PRIVACY.label)
                            ListFilter.SECURITY -> stringResource(ListCategory.SECURITY.label)
                            ListFilter.CATEGORY -> stringResource(ListCategory.CATEGORY.label)
                            ListFilter.CUSTOM -> stringResource(ListCategory.CUSTOM.label)
                        }
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = { Text(if (n == null) label else stringResource(R.string.chip_count, label, n)) },
                        )
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    label = { Text(stringResource(R.string.lists_search)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (filtered.isEmpty()) {
                item { Text(stringResource(R.string.netl_10), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(Spacing.s)) }
            }
            items(filtered, key = { it.id }) { list ->
                ListCard(
                    list = list,
                    name = listNames.getValue(list),
                    state = state,
                    actions = actions,
                    onEdit = { editing = list },
                    onDelete = { confirmDelete = list },
                    onHide = { confirmHide = list },
                )
            }
            if (hidden.isNotEmpty()) {
                item {
                    TextButton(onClick = { showHidden = !showHidden }) {
                        Icon(if (showHidden) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                        Text("  " + stringResource(R.string.lists_hidden_n, hidden.size))
                    }
                }
                if (showHidden) {
                    items(hidden, key = { "hidden_" + it.id }) { list ->
                        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(start = Spacing.l, end = Spacing.s, top = Spacing.s, bottom = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                                Text(FilterListTexts.name(list), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                TextButton(onClick = { actions.onUnhide(list.id) }) { Text(stringResource(R.string.bk_11)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListCard(
    list: FilterList,
    name: String,
    state: AdblockUiState,
    actions: ListsActions,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
) {
    var expanded by rememberSaveable(list.id) { mutableStateOf(false) }
    val st = state.lists[list.id]
    val on = list.id in state.settings.lists
    val busy = list.id in state.downloading
    val s = ShieldTheme.status
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (on) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.clickable(onClickLabel = stringResource(R.string.lists_more_actions, name)) { expanded = !expanded }.padding(start = Spacing.l, end = Spacing.m, top = Spacing.m, bottom = Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            busy -> stringResource(R.string.ab_63)
                            st != null -> stringResource(R.string.ab_list_entries, fmt(st.entries), SimpleDateFormat("d.MM", Locale.getDefault()).format(Date(st.updatedAt))) +
                                " · " + ScanTexts.size(st.bytes)
                            else -> stringResource(R.string.svc_not_downloaded)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (st == null && on) s.suspicious.content else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = on, onCheckedChange = { actions.onToggle(list, it) }, enabled = !busy)
            }
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs))
            }
            if (expanded) {
                Column(Modifier.padding(top = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        if (list.custom) stringResource(R.string.lists_custom) else FilterListTexts.description(list),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.scan_source, breakableHost(list.url.substringAfter("://").substringBefore('/'))) +
                            if (list.custom) "" else " · " + stringResource(R.string.lists_license, list.license),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        OutlinedButton(onClick = { actions.onRefresh(list) }, enabled = !busy) {
                            Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp)); Text("  " + stringResource(R.string.action_refresh))
                        }
                        if (list.custom) {
                            OutlinedButton(onClick = onEdit, enabled = !busy) {
                                Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Text("  " + stringResource(R.string.sch_9))
                            }
                            OutlinedButton(onClick = onDelete, enabled = !busy) {
                                Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp)); Text("  " + stringResource(R.string.action_delete))
                            }
                        } else {
                            if (st != null) {
                                OutlinedButton(onClick = { actions.onClearData(list) }, enabled = !busy) {
                                    Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp)); Text("  " + stringResource(R.string.lists_clear_data))
                                }
                            }
                            OutlinedButton(onClick = onHide, enabled = !busy) {
                                Icon(Icons.Rounded.VisibilityOff, null, Modifier.size(18.dp)); Text("  " + stringResource(R.string.lists_hide))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** „Sprawdź domenę”: które listy ją zawierają i czy jest blokowana — z szybkim „Zezwól”. */
@Composable
private fun DomainChecker(check: DomainCheck?, securityFeeds: Boolean, actions: ListsActions) {
    var input by rememberSaveable { mutableStateOf("") }
    val s = ShieldTheme.status
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(stringResource(R.string.lists_check_title), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = input, onValueChange = { input = it; if (check != null) actions.onClearCheck() }, singleLine = true,
                placeholder = { Text(stringResource(R.string.lists_check_hint)) },
                trailingIcon = {
                    IconButton(onClick = { actions.onCheckDomain(input) }, enabled = input.isNotBlank()) {
                        Icon(Icons.Rounded.Search, stringResource(R.string.action_check))
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (input.isNotBlank()) actions.onCheckDomain(input) }),
                modifier = Modifier.fillMaxWidth(),
            )
            when {
                check == null -> Unit
                check.running -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> {
                    val color = if (check.blocked) s.danger else s.safe
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        Icon(if (check.blocked) Icons.Rounded.Shield else Icons.Rounded.CheckCircle, null, tint = color.content)
                        Text(
                            stringResource(if (check.blocked) R.string.lists_check_blocked else R.string.lists_check_allowed, breakableHost(check.domain)),
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        )
                    }
                    when {
                        check.userAllowed -> Text(stringResource(R.string.lists_check_user_allowed), style = MaterialTheme.typography.bodyMedium)
                        check.userBlocked -> Text(stringResource(R.string.lists_check_user_blocked), style = MaterialTheme.typography.bodyMedium)
                    }
                    if (check.lists.isEmpty()) {
                        Text(
                            stringResource(R.string.lists_check_none) + if (check.blocked && securityFeeds) " " + stringResource(R.string.lists_check_security) else "",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        check.lists.forEach { (l, entry) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                Surface(shape = CircleShape, color = s.danger.content, modifier = Modifier.size(8.dp)) {}
                                Text(stringResource(R.string.lists_check_in, FilterListTexts.name(l), breakableHost(entry)), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if (check.blocked && !check.userAllowed) {
                        TextButton(onClick = { actions.onAllowDomain(check.domain) }) { Text(stringResource(R.string.hist_25)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListEditDialog(title: String, initialName: String, initialUrl: String, onDismiss: () -> Unit, onSave: (String, String) -> Unit, inline: Boolean = false) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var url by rememberSaveable { mutableStateOf(initialUrl) }
    ShieldAlertDialog(
        inline = inline,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { v ->
                        url = v.trim()
                        // Wklejony link „abp:subscribe?…&title=…” — nazwa z linku, jeśli pole puste.
                        if (name.isBlank()) io.github.jack4b.shield.engine.dns.ListSubscription.parse(url)?.title?.let { name = it }
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.ab_65)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text(stringResource(R.string.ab_66)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.ab_67), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, url) }, enabled = io.github.jack4b.shield.engine.dns.ListSubscription.parse(url)?.isHttps == true) { Text(stringResource(R.string.sch_19)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ShieldAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private fun fmt(n: Int) = "%,d".format(n).replace(',', ' ')
