package io.github.jack4b.shield.feature.adblock

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.BlockExplanation
import io.github.jack4b.shield.data.adblock.BlockSource
import io.github.jack4b.shield.data.apps.AppIcon
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.SegmentChoice
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.TechType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Co wynika z tekstu wpisanego w pole: nic, to nie domena, trwa sprawdzanie albo gotowa ocena. */
sealed interface DomainQuery {
    data object Empty : DomainQuery
    data object Invalid : DomainQuery
    data object Checking : DomainQuery
    data class Result(val explanation: BlockExplanation) : DomainQuery
}

data class DomainsUi(
    val settings: AdblockSettings = AdblockSettings(),
    val input: String = "",
    val query: DomainQuery = DomainQuery.Empty,
    /** Zatrzymane dziś zapytania wg domeny. */
    val hitsToday: Map<String, Int> = emptyMap(),
    /** Nazwy aplikacji wg pakietu. */
    val appLabels: Map<String, String> = emptyMap(),
    val tab: Int = 0,
)

data class DomainsActions(
    val onInput: (String) -> Unit = {},
    val onTab: (Int) -> Unit = {},
    val onBlock: (String) -> Unit = {},
    val onAllow: (String) -> Unit = {},
    val onAllowInApp: (String) -> Unit = {},
    /** Usuń regułę „blokuj” / „zezwól”. */
    val onRemove: (String) -> Unit = {},
    val onRemoveInApp: (pkg: String, domain: String) -> Unit = { _, _ -> },
)

/** Bloker → Moje domeny: jedno pole mówi, czy strona jest teraz blokowana i przez co, i pozwala to zmienić. */
@Composable
fun AdblockDomainsScreen(onBack: () -> Unit) {
    val c = LocalContext.current.appContainer
    val focus = LocalFocusManager.current
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val hits by c.adblockRuntime.domainsToday.collectAsStateWithLifecycle()
    val catalog by c.appCatalog.apps.collectAsStateWithLifecycle()
    val labels = remember(catalog) { catalog.orEmpty().associate { it.packageName to it.label } }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val (gate, pinDialog) = rememberPinGate(settings.family)
    pinDialog()

    var input by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var pickAppFor by rememberSaveable { mutableStateOf<String?>(null) }

    val query by produceState<DomainQuery>(DomainQuery.Empty, input, settings) {
        if (input.isBlank()) { value = DomainQuery.Empty; return@produceState }
        val domain = AdblockRepository.normalizeDomain(input)
        if (domain == null) { value = DomainQuery.Invalid; return@produceState }
        // Zmiana reguły odświeża ocenę bez migania „Sprawdzam…”; pisanie czeka chwilę, żeby nie czytać list po każdej literze.
        val same = (value as? DomainQuery.Result)?.explanation?.domain == domain
        if (!same) { value = DomainQuery.Checking; delay(300) }
        value = DomainQuery.Result(c.adblockRepository.explain(domain, settings))
    }

    val res = LocalResources.current
    fun notify(text: String, undo: (() -> Unit)? = null) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(text, actionLabel = undo?.let { res.getString(R.string.action_undo) }, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }

    pickAppFor?.let { domain ->
        SingleAppPickerDialog(
            title = stringResource(R.string.dom_pick_app),
            onDismiss = { pickAppFor = null },
            onPick = { pkg, label ->
                pickAppFor = null
                gate.guard {
                    vm.allowDomainInApp(pkg, domain)
                    tab = 2
                    notify(res.getString(R.string.dom_added_app, domain, label)) { vm.setDomainAllowedInApp(pkg, domain, false) }
                }
            },
        )
    }

    AdblockDomainsContent(
        ui = DomainsUi(settings, input, query, hits, labels, tab),
        actions = DomainsActions(
            onInput = { input = it },
            onTab = { tab = it },
            onBlock = { d ->
                vm.addDomain(d, true); tab = 0; focus.clearFocus()
                notify(res.getString(R.string.dom_added_block, d)) { vm.removeDomain(d) }
            },
            onAllow = { d ->
                // Zezwolenie zastępuje ewentualną blokadę tej samej domeny — „Cofnij” ma ją przywrócić.
                val wasBlocked = d in settings.userBlocked
                gate.guard {
                    vm.addDomain(d, false); tab = 1; focus.clearFocus()
                    notify(res.getString(R.string.dom_added_allow, d)) { if (wasBlocked) vm.addDomain(d, true) else vm.removeDomain(d) }
                }
            },
            onAllowInApp = { d -> focus.clearFocus(); pickAppFor = d },
            onRemove = { d ->
                val wasBlocked = d in settings.userBlocked
                val remove = {
                    vm.removeDomain(d)
                    notify(res.getString(R.string.dom_removed, d)) { vm.addDomain(d, wasBlocked) }
                }
                if (wasBlocked) gate.guard(remove) else remove()
            },
            onRemoveInApp = { pkg, d ->
                vm.setDomainAllowedInApp(pkg, d, false)
                notify(res.getString(R.string.dom_removed, d)) { gate.guard { vm.setDomainAllowedInApp(pkg, d, true) } }
            },
        ),
        onBack = onBack,
        snackbar = snackbar,
    )
}

@Composable
fun AdblockDomainsContent(
    ui: DomainsUi,
    actions: DomainsActions,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val settings = ui.settings
    val focus = LocalFocusManager.current
    val inApps = settings.appAllowed.flatMap { (pkg, domains) -> domains.map { pkg to it } }.sortedBy { it.second }
    AdblockSubpage(stringResource(R.string.blk_domains), onBack, snackbar) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedTextField(
                    value = ui.input,
                    onValueChange = actions.onInput,
                    placeholder = { Text(stringResource(R.string.dom_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Language, null) },
                    trailingIcon = if (ui.input.isEmpty()) null else {
                        { IconButton(onClick = { actions.onInput("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) } }
                    },
                    singleLine = ui.input.isNotEmpty(),
                    isError = ui.query == DomainQuery.Invalid,
                    supportingText = if (ui.query == DomainQuery.Invalid) { { Text(stringResource(R.string.dom_not_domain)) } } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                when (val q = ui.query) {
                    DomainQuery.Checking -> Text(
                        stringResource(R.string.dom_checking),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.xs),
                    )
                    is DomainQuery.Result -> VerdictTile(q.explanation, actions)
                    else -> Unit
                }
            }
        }
        item {
            SegmentChoice(
                labels = listOf(
                    stringResource(R.string.dom_tab_blocked, settings.userBlocked.size),
                    stringResource(R.string.dom_tab_allowed, settings.userAllowed.size),
                    stringResource(R.string.dom_tab_app, inApps.size),
                ),
                selected = ui.tab,
                onSelect = actions.onTab,
                minWidth = 320.dp,
                segmentRole = Role.Tab,
            )
        }
        val rows: List<DomainRowData> = when (ui.tab) {
            0 -> settings.userBlocked.sorted().map { DomainRowData(it) }
            1 -> settings.userAllowed.sorted().map { DomainRowData(it) }
            else -> inApps.map { (pkg, d) -> DomainRowData(d, pkg) }
        }
        item {
            GroupCard {
                if (rows.isEmpty()) {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Text(
                            stringResource(when (ui.tab) { 0 -> R.string.dom_empty_blocked; 1 -> R.string.dom_empty_allowed; else -> R.string.dom_empty_app }),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                rows.forEach { row ->
                    val subtitle = when {
                        row.pkg != null -> stringResource(R.string.dom_row_app, ui.appLabels[row.pkg] ?: row.pkg)
                        ui.tab == 1 -> stringResource(R.string.dom_row_allowed)
                        else -> {
                            val n = hitsFor(row.domain, ui.hitsToday)
                            if (n == 0) stringResource(R.string.dom_row_none) else pluralStringResource(R.plurals.dom_row_hits, n, n)
                        }
                    }
                    GroupItem(Modifier.padding(start = Spacing.l, top = Spacing.xs, bottom = Spacing.xs)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(breakableHost(row.domain), style = TechType.value.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize))
                                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { if (row.pkg != null) actions.onRemoveInApp(row.pkg, row.domain) else actions.onRemove(row.domain) }) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.remove_item_desc, row.domain))
                            }
                        }
                    }
                }
            }
        }
        item {
            Text(
                stringResource(R.string.dom_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.xs),
            )
        }
    }
}

private data class DomainRowData(val domain: String, val pkg: String? = null)

/** Reguła obejmuje subdomeny, więc trafienia subdomen też się liczą. */
internal fun hitsFor(domain: String, hits: Map<String, Int>): Int =
    hits.entries.sumOf { (d, n) -> if (d == domain || d.endsWith(".$domain")) n else 0 }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VerdictTile(e: BlockExplanation, actions: DomainsActions) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    val userRule = e.sources.filterIsInstance<BlockSource.User>().firstOrNull()
    val blocked = e.userAllowed == null && e.sources.isNotEmpty()
    val color = when { blocked -> s.danger; e.userAllowed != null -> s.safe; else -> s.unknown }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, color.content.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            TechLabel(
                stringResource(when { blocked -> R.string.dom_v_blocked; e.userAllowed != null -> R.string.dom_v_allowed; else -> R.string.dom_v_free }),
                color = color.content,
            )
            Text(breakableHost(e.domain), style = TechType.number.copy(fontSize = MaterialTheme.typography.titleLarge.fontSize))
            Text(
                when {
                    blocked -> stringResource(R.string.dom_on_lists, e.sources.map { sourceName(it) }.distinct().joinToString(", "))
                    e.userAllowed != null -> stringResource(R.string.dom_v_allowed_sub, e.userAllowed)
                    else -> stringResource(R.string.dom_v_free_sub)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                when {
                    e.userAllowed != null -> OutlinedButton(onClick = { actions.onRemove(e.userAllowed) }, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.dom_remove_rule)) }
                    // Blokada tylko z Twojej reguły: usunięcie jej jest prostsze niż dopisywanie wyjątku.
                    blocked && userRule != null && e.sources.size == 1 ->
                        OutlinedButton(onClick = { actions.onRemove(userRule.entry) }, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.dom_remove_rule)) }
                    blocked -> {
                        Button(onClick = { actions.onAllow(e.domain) }, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.dom_allow_all)) }
                        OutlinedButton(onClick = { actions.onAllowInApp(e.domain) }, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.dom_allow_app)) }
                    }
                    else -> Button(onClick = { actions.onBlock(e.domain) }, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.dom_block)) }
                }
            }
        }
    }
}

/** Krótka nazwa źródła blokady: lista, baza bezpieczeństwa, Twoja reguła, kategoria trybu rodzinnego. */
@Composable
private fun sourceName(source: BlockSource): String = when (source) {
    is BlockSource.List -> FilterListTexts.name(source.list)
    is BlockSource.Security -> source.feed.service.displayName
    is BlockSource.User -> stringResource(R.string.di_user_rule)
    is BlockSource.Family -> stringResource(source.category.label)
    BlockSource.BrowserDoh -> stringResource(R.string.di_doh)
}

/** Wybór jednej aplikacji (tapnięcie od razu wybiera). */
@Composable
internal fun SingleAppPickerDialog(title: String, onDismiss: () -> Unit, onPick: (pkg: String, label: String) -> Unit) {
    val catalogApps = LocalContext.current.appContainer.appCatalog
    val all by catalogApps.apps.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { runCatching { catalogApps.refresh() } }
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true, label = { Text(stringResource(R.string.sch_21)) }, modifier = Modifier.fillMaxWidth())
                val apps = all
                if (apps == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    val shown = remember(apps, query) {
                        apps.filter { !it.system && (query.isBlank() || it.label.contains(query.trim(), ignoreCase = true)) }.sortedBy { it.label.lowercase() }
                    }
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(shown, key = { it.packageName }) { app ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(app.packageName, app.label) }.heightIn(min = 48.dp).padding(vertical = Spacing.xs),
                            ) {
                                AppIcon(app.packageName, 28.dp)
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
