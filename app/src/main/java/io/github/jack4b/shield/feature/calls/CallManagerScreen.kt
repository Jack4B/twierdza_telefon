package io.github.jack4b.shield.feature.calls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.TechType

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneDisabled
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.PersonSearch
import io.github.jack4b.shield.ui.components.TileGrid
import io.github.jack4b.shield.ui.components.TileAccents
import io.github.jack4b.shield.ui.components.CountTile
import io.github.jack4b.shield.data.calls.LogType
import io.github.jack4b.shield.data.services.ReportResult
import io.github.jack4b.shield.data.services.SpamCategory
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.feature.history.ReportDialog
import io.github.jack4b.shield.feature.history.timeLabel
import io.github.jack4b.shield.feature.links.UrlOpener
import io.github.jack4b.shield.ui.components.EmptyState
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.components.res
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.StatusColor

/** Akcje Menedżera połączeń — osobno od ViewModelu, żeby testy zrzutów mogły rysować ekran ze stanem testowym. */
data class CallManagerActions(
    /** null = ekran z dolnego paska (bez strzałki wstecz). */
    val onBack: (() -> Unit)? = null,
    val onOpenRules: () -> Unit = {},
    val onCheck: suspend (String) -> Caller? = { null },
    val onBlock: (String) -> Unit = {},
    val onBlockPrefix: (String) -> Unit = {},
    val onTrust: (String) -> Unit = {},
    val onUnblock: (String) -> Unit = {},
    val onRemoveTrust: (String) -> Unit = {},
    val onReport: (String, SpamCategory) -> Unit = { _, _ -> },
    val onCall: (String) -> Unit = {},
    val onCopy: (String) -> Unit = {},
    val onSearchWeb: (String) -> Unit = {},
    val onPhoneBlock: (String) -> Unit = {},
    val onLookupPolish: (String) -> Unit = {},
    val onQuickReport: (String, io.github.jack4b.shield.engine.call.CombinedCallReputation) -> Unit = { _, _ -> },
    val onGrantLog: () -> Unit = {},
    val onOpenCallShield: () -> Unit = {},
)

@Composable
fun CallManagerScreen(focusInput: Boolean, number: String?, onOpenRules: () -> Unit, onOpenCallShield: () -> Unit, onOpenPhoneBlock: () -> Unit) {
    val vm: CallManagerViewModel = viewModel(factory = CallManagerViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val strings = res()
    val snackbar = remember { SnackbarHostState() }
    val access = rememberCallShieldAccess()
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    val logLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        askedOnce = true
        vm.reload()
    }
    LifecycleResumeEffect(Unit) {
        vm.reload()
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is CallManagerEvent.Blocked -> {
                    val r = snackbar.showSnackbar(strings.getString(R.string.cm_blocked, CallTexts.number(strings, e.number)), strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) vm.undoBlock(e.rule)
                }
                is CallManagerEvent.AlreadyBlocked -> snackbar.showSnackbar(strings.getString(R.string.cm_already_blocked))
                is CallManagerEvent.Trusted, is CallManagerEvent.Unblocked -> {
                    val (number, result) = if (e is CallManagerEvent.Trusted) e.number to e.result else (e as CallManagerEvent.Unblocked).number to e.result
                    val text = strings.getString(if (e is CallManagerEvent.Trusted) R.string.cm_trusted else R.string.cm_unblocked, PhoneNumbers.format(number))
                    val r = snackbar.showSnackbar(text, strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) vm.undoUnblock(result)
                }
                is CallManagerEvent.TrustRemoved -> {
                    val r = snackbar.showSnackbar(strings.getString(R.string.cm_trust_removed, PhoneNumbers.format(e.number)), strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) vm.restoreRule(e.rule)
                }
                is CallManagerEvent.Reported -> when (e.result) {
                    ReportResult.Sent -> snackbar.showSnackbar(strings.getString(R.string.hist_reported, PhoneNumbers.format(e.number)))
                    ReportResult.MissingKey, ReportResult.InvalidKey -> {
                        val text = strings.getString(if (e.result == ReportResult.MissingKey) R.string.hist_pb_key_missing else R.string.hist_pb_key_invalid)
                        val r = snackbar.showSnackbar(text, strings.getString(R.string.action_set_up), duration = SnackbarDuration.Long)
                        if (r == SnackbarResult.ActionPerformed) onOpenPhoneBlock()
                    }
                    is ReportResult.Failure -> snackbar.showSnackbar(strings.getString(R.string.hist_report_failed, e.result.message))
                }
                is CallManagerEvent.PhoneBlockChecked -> when (val r = e.result) {
                    is io.github.jack4b.shield.data.services.PhoneBlockCheck.Listed -> snackbar.showSnackbar(
                        when {
                            r.whitelisted -> strings.getString(R.string.pb_whitelisted)
                            r.votes == 0 -> strings.getString(R.string.pb_not_listed)
                            else -> strings.getQuantityString(
                                R.plurals.pb_votes, r.votes, r.votes,
                                SpamCategory.entries.firstOrNull { it.apiName == r.rating }?.let { strings.getString(it.label) } ?: strings.getString(R.string.cm_tag_spam),
                            )
                        },
                        duration = SnackbarDuration.Long,
                    )
                    io.github.jack4b.shield.data.services.PhoneBlockCheck.NotListed -> snackbar.showSnackbar(strings.getString(R.string.pb_not_listed))
                    io.github.jack4b.shield.data.services.PhoneBlockCheck.MissingKey, io.github.jack4b.shield.data.services.PhoneBlockCheck.InvalidKey -> {
                        val text = strings.getString(if (r == io.github.jack4b.shield.data.services.PhoneBlockCheck.MissingKey) R.string.hist_pb_key_missing else R.string.hist_pb_key_invalid)
                        val res = snackbar.showSnackbar(text, strings.getString(R.string.action_set_up), duration = SnackbarDuration.Long)
                        if (res == SnackbarResult.ActionPerformed) onOpenPhoneBlock()
                    }
                    is io.github.jack4b.shield.data.services.PhoneBlockCheck.Failure -> snackbar.showSnackbar(strings.getString(R.string.pb_failed, r.message))
                }
                CallManagerEvent.Invalid -> snackbar.showSnackbar(strings.getString(R.string.cm_invalid))
            }
        }
    }
    CallManagerContent(
        state = state,
        shieldActive = state.shieldEnabled && access.roleHeld,
        focusInput = focusInput,
        snackbar = snackbar,
        initialInput = number.orEmpty(),
        actions = CallManagerActions(
            onOpenRules = onOpenRules,
            onCheck = vm::check,
            onBlock = vm::block,
            onBlockPrefix = vm::blockPrefix,
            onTrust = vm::trust,
            onUnblock = vm::unblock,
            onRemoveTrust = vm::removeTrust,
            onReport = vm::report,
            onPhoneBlock = vm::checkPhoneBlock,
            onLookupPolish = vm::lookupPolish,
            onQuickReport = vm::quickReport,
            onCall = { number -> runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))) } },
            onCopy = { number ->
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(number, number))
            },
            onSearchWeb = { number ->
                val query = strings.getString(R.string.cm_search_query, PhoneNumbers.format(number))
                UrlOpener.open(context, "https://duckduckgo.com/?q=" + Uri.encode(query))
            },
            onGrantLog = {
                // Po odmowie „nie pytaj ponownie” system nie pokaże okna — wtedy ustawienia aplikacji.
                if (askedOnce && !CallLogReader.hasPermission(context)) {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                } else {
                    logLauncher.launch(Manifest.permission.READ_CALL_LOG)
                }
            },
            onOpenCallShield = onOpenCallShield,
        ),
    )
}

private typealias CallLogReader = io.github.jack4b.shield.data.calls.CallLogReader

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CallManagerContent(
    state: CallManagerUiState,
    shieldActive: Boolean,
    actions: CallManagerActions,
    focusInput: Boolean = false,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    initialInput: String = "",
    initialExpanded: String? = null,
    inlineDialogs: Boolean = false,
) {
    var filter by rememberSaveable { mutableStateOf(CallerFilter.ALL) }
    var shown by rememberSaveable(filter) { mutableIntStateOf(PAGE) }
    var expanded by rememberSaveable { mutableStateOf(initialExpanded) }
    var reportFor by rememberSaveable { mutableStateOf<String?>(null) }
    reportFor?.let { number ->
        ReportDialog(number, onDismiss = { reportFor = null }) { category ->
            reportFor = null
            actions.onReport(number, category)
        }
    }
    val visible = CallManagerLogic.filter(state.callers, filter)
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.cm_title), style = MaterialTheme.typography.headlineSmall)
                        TechLabel(
                            stringResource(if (shieldActive) R.string.cm_state_on else R.string.cm_state_off),
                            color = if (shieldActive) MaterialTheme.colorScheme.primary else ShieldTheme.status.suspicious.content,
                        )
                    }
                },
                navigationIcon = {
                    actions.onBack?.let { back -> IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } }
                },
                actions = {
                    OutlinedButton(
                        onClick = actions.onOpenRules,
                        shape = MaterialTheme.shapes.medium,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = Spacing.m),
                        modifier = Modifier.padding(end = Spacing.s),
                    ) {
                        Icon(Icons.Rounded.FilterAlt, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
                        Text(" " + stringResource(R.string.nav_rules), color = MaterialTheme.colorScheme.onSurface)
                    }
                },
            )
        },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = io.github.jack4b.shield.ui.components.LocalBarSpace.current)) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = Spacing.l + io.github.jack4b.shield.ui.components.LocalBarSpace.current),
            verticalArrangement = Arrangement.spacedBy(Spacing.tileGap),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { NumberCheck(actions, focusInput, initialInput, state.lookups, onReport = { reportFor = it }) }
            if (!shieldActive) {
                item { ShieldOffRow(actions.onOpenCallShield) }
            }
            if (!state.permission) {
                item { LogPermissionCard(actions.onGrantLog) }
            } else {
                item { SectionHeader(stringResource(R.string.cm_recent, CallLogReaderDays)) }
                item {
                    FilterStrip(
                        counts = CallerFilter.entries.associateWith { CallManagerLogic.filter(state.callers, it).size },
                        selected = filter,
                        onSelect = { filter = it },
                    )
                }
                if (state.loaded && visible.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.History,
                            title = stringResource(if (state.callers.isEmpty()) R.string.cm_empty else R.string.cm_empty_filter),
                            message = stringResource(R.string.cm_empty_text),
                        )
                    }
                } else {
                    items(visible.take(shown), key = { it.key }) { caller ->
                        CallerRow(
                            caller = caller,
                            lookupState = caller.number?.let { state.lookups[it] },
                            expanded = expanded == caller.key,
                            onToggle = { expanded = if (expanded == caller.key) null else caller.key },
                            actions = actions,
                            onReport = { reportFor = it },
                        )
                    }
                    val left = visible.size - shown
                    if (left > 0) {
                        item {
                            OutlinedButton(onClick = { shown += PAGE }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.show_more, minOf(PAGE, left), left))
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val PAGE = 30
private const val CallLogReaderDays = io.github.jack4b.shield.data.calls.CallLogReader.DAYS

/** Pole „Sprawdź lub zablokuj numer” z oceną na żywo i akcjami. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NumberCheck(
    actions: CallManagerActions,
    focus: Boolean,
    initial: String,
    lookups: Map<String, CallLookupUiState>,
    onReport: (String) -> Unit,
) {
    var text by rememberSaveable(initial) { mutableStateOf(initial) }
    var result by remember { mutableStateOf<Caller?>(null) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(text) {
        result = if (text.isBlank()) null else actions.onCheck(text)
    }
    if (focus) LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(stringResource(R.string.cm_check_title), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Rounded.Dialpad, null, tint = ShieldTheme.muted) },
            trailingIcon = {
                if (text.isNotEmpty()) IconButton(onClick = { text = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) }
            },
            singleLine = true,
            textStyle = MonoStyle.copy(fontSize = 16.sp),
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { result?.number?.let(actions.onBlock) }),
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        )
        val r = result
        if (r?.number != null) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = androidx.compose.foundation.BorderStroke(1.dp, r.visual().color.content.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    Verdict(r)
                    NumberActions(r, actions, onReport, prefix = { actions.onBlockPrefix(text) })
                    PolishLookupSection(r.number, lookups[r.number], actions)
                }
            }
        } else if (text.isNotBlank()) {
            Text(stringResource(R.string.cm_check_invalid), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(stringResource(R.string.cm_check_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Akcje numeru (0.33): 4 kafelki — Zablokuj / Odblokuj (w kolorze zagrożenia), Zaufaj / Usuń z zaufanych,
 * Zgłoś spam, Więcej (Zadzwoń, Jako prefiks, PhoneBlock, Szukaj w sieci, Kopiuj — z notą, co wysyłają).
 */
@Composable
private fun NumberActions(c: Caller, actions: CallManagerActions, onReport: (String) -> Unit, prefix: (() -> Unit)? = null) {
    val number = c.number ?: return
    val danger = ShieldTheme.status.danger
    val blocked = CallManagerLogic.isBlockedByNumber(c)
    val trusted = CallManagerLogic.isTrusted(c)
    var menu by remember { mutableStateOf(false) }
    val tiles: List<@Composable (Modifier) -> Unit> = listOf(
        { m ->
            if (blocked) {
                ActionCell(Icons.Rounded.VerifiedUser, R.string.action_unblock, m) { actions.onUnblock(number) }
            } else {
                ActionCell(Icons.Rounded.PhoneDisabled, R.string.cm_block, m, container = danger.container, content = danger.onContainer) { actions.onBlock(number) }
            }
        },
        { m ->
            if (trusted) {
                ActionCell(Icons.Rounded.Close, R.string.cm_untrust, m) { actions.onRemoveTrust(number) }
            } else {
                ActionCell(Icons.Rounded.VerifiedUser, R.string.cm_trust, m, enabled = !blocked) { actions.onTrust(number) }
            }
        },
        { m -> ActionCell(Icons.Rounded.Campaign, R.string.cm_report, m) { onReport(number) } },
        { m ->
            Box(m) {
                ActionCell(Icons.Rounded.MoreHoriz, R.string.hist_9, Modifier.fillMaxSize()) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    val item: @Composable (ImageVector, Int, () -> Unit) -> Unit = { icon, label, onClick ->
                        DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            leadingIcon = { Icon(icon, null) },
                            onClick = {
                                menu = false
                                onClick()
                            },
                        )
                    }
                    item(Icons.Rounded.Call, R.string.cm_call) { actions.onCall(number) }
                    prefix?.let { item(Icons.Rounded.Block, R.string.cm_prefix_short, it) }
                    item(Icons.Rounded.Shield, R.string.pb_check) { actions.onPhoneBlock(number) }
                    item(Icons.Rounded.Search, R.string.cm_search) { actions.onSearchWeb(number) }
                    item(Icons.Rounded.ContentCopy, R.string.action_copy) { actions.onCopy(number) }
                    Text(
                        stringResource(R.string.cm_search_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(max = 280.dp).padding(horizontal = Spacing.l, vertical = Spacing.s),
                    )
                }
            }
        },
    )
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        TileGrid(tiles, columns = if (io.github.jack4b.shield.ui.components.fits(maxWidth, 320.dp)) 4 else 2)
    }
}

/** Mały kafelek akcji: ikona nad etykietą, tło `surfaceContainerHighest` (albo kolor akcji). */
@Composable
private fun ActionCell(
    icon: ImageVector,
    label: Int,
    modifier: Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    content: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, enabled = enabled, shape = MaterialTheme.shapes.medium, color = container, contentColor = content, modifier = modifier) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            modifier = Modifier
                .heightIn(min = 56.dp)
                .padding(horizontal = 4.dp, vertical = Spacing.s)
                .then(if (enabled) Modifier else Modifier.alpha(0.4f)),
        ) {
            Icon(icon, null, Modifier.size(18.dp), tint = if (container == MaterialTheme.colorScheme.surfaceContainerHighest) MaterialTheme.colorScheme.primary else content)
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** Pasek filtrów: liczba (mono, w kolorze filtra) nad etykietą; wybrany na tle akcentu. Wąsko — 2×2. */
@Composable
private fun FilterStrip(counts: Map<CallerFilter, Int>, selected: CallerFilter, onSelect: (CallerFilter) -> Unit) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(4.dp)) {
            val perRow = if (io.github.jack4b.shield.ui.components.fits(maxWidth, 372.dp)) 4 else 2
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CallerFilter.entries.chunked(perRow).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.height(IntrinsicSize.Max)) {
                        row.forEach { f ->
                            val isSelected = f == selected
                            val numberColor = when {
                                isSelected -> scheme.primary
                                f == CallerFilter.MISSED && (counts[f] ?: 0) > 0 -> s.suspicious.content
                                f == CallerFilter.BLOCKED && (counts[f] ?: 0) > 0 -> s.danger.content
                                else -> scheme.onSurface
                            }
                            Surface(
                                onClick = { onSelect(f) },
                                shape = MaterialTheme.shapes.medium,
                                color = if (isSelected) scheme.primaryContainer else Color.Transparent,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .semantics {
                                        this.selected = isSelected
                                        role = Role.Tab
                                    },
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = Spacing.s),
                                ) {
                                    Text((counts[f] ?: 0).toString(), style = TechType.number.copy(fontSize = 18.sp, lineHeight = 22.sp), color = numberColor)
                                    TechLabel(
                                        stringResource(f.label),
                                        color = if (isSelected) scheme.onPrimaryContainer else ShieldTheme.muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** „Tarcza: odrzuci / wyciszy / przepuści” + powód i zgłoszenia PhoneBlock. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Verdict(c: Caller) {
    val visual = c.visual()
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(c.name ?: CallTexts.number(res(), c.number), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TNUM))
            c.tag?.let { StatusBadge(visual.copy(label = stringResource(it.label))) }
        }
        val sub = listOfNotNull(if (c.name != null) c.number?.let(PhoneNumbers::format) else null, c.info?.let { CallTexts.info(res(), it) }).joinToString(" · ")
        if (sub.isNotEmpty()) {
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            stringResource(
                when (c.decision.decision) {
                    Decision.REJECT -> R.string.cm_would_reject
                    Decision.SILENCE -> R.string.cm_would_silence
                    Decision.ALLOW -> R.string.cm_would_allow
                },
                CallTexts.reason(res(), c.decision.reason, c.decision.rule?.kind, c.decision.rule?.value, c.decision.reputation?.source),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        c.reputation?.takeIf { it.votes > 0 }?.let {
            Text(
                pluralStringResource(R.plurals.cm_votes, it.votes, it.votes, it.source),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ShieldOffRow(onClick: () -> Unit) {
    val s = ShieldTheme.status
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = s.suspicious.container, contentColor = s.suspicious.onContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.GppMaybe, null)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.cm_shield_off), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.cm_shield_off_text), style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
    }
}

@Composable
private fun LogPermissionCard(onGrant: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
                IconBubble(Icons.Rounded.History, size = 40)
                Text(stringResource(R.string.cm_log_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            Text(stringResource(R.string.cm_log_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onGrant, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.cm_log_grant)) }
        }
    }
}

/** Wiersz numeru: kto, ile razy, kiedy, stan; tapnięcie rozwija akcje. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CallerRow(
    caller: Caller,
    lookupState: CallLookupUiState?,
    expanded: Boolean,
    onToggle: () -> Unit,
    actions: CallManagerActions,
    onReport: (String) -> Unit,
) {
    val visual = caller.visual()
    val title = caller.name ?: CallTexts.number(res(), caller.number)
    val tone = caller.tag?.tone
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (tone == Tone.DANGER) visual.color.container else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.animateContentSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(Spacing.m),
            ) {
                IconBubble(visual.icon, container = visual.color.container, content = visual.color.content, size = 36)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        title,
                        style = if (caller.name != null) MaterialTheme.typography.titleSmall else MonoStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                    )
                    val infoText = caller.info?.let { CallTexts.info(res(), it) }
                    val sub = listOfNotNull(if (caller.name != null) caller.number?.let(PhoneNumbers::format) else null, infoText).joinToString(" · ")
                    if (sub.isNotEmpty()) {
                        Text(sub, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TNUM), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs), itemVerticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            Icon(caller.lastType.icon(), null, Modifier.size(16.dp), tint = caller.lastType.tint())
                            Text(
                                (if (caller.count > 1) "${caller.count}× · " else "") + timeLabel(caller.last),
                                style = TechType.value,
                                color = ShieldTheme.muted,
                            )
                        }
                        caller.tag?.let { StatusBadge(visual.copy(label = stringResource(it.label))) }
                    }
                }
            }
            if (expanded) {
                Column(Modifier.padding(start = Spacing.m, end = Spacing.m, bottom = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    Text(
                        stringResource(
                            when (caller.decision.decision) {
                                Decision.REJECT -> R.string.cm_would_reject
                                Decision.SILENCE -> R.string.cm_would_silence
                                Decision.ALLOW -> R.string.cm_would_allow
                            },
                            CallTexts.reason(res(), caller.decision.reason, caller.decision.rule?.kind, caller.decision.rule?.value, caller.decision.reputation?.source),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val number = caller.number
                    if (number != null) {
                        NumberActions(caller, actions, onReport)
                        PolishLookupSection(number, lookupState, actions)
                    } else {
                        Text(stringResource(R.string.cm_hidden_tip), style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = actions.onOpenCallShield) { Text(stringResource(R.string.cm_hidden_setting)) }
                    }
                }
            }
        }
    }
}

/** Przycisk „Sprawdź w polskich bazach” oraz karta zbiorczego wyniku z komentarzami użytkowników. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PolishLookupSection(
    number: String,
    lookupState: CallLookupUiState?,
    actions: CallManagerActions,
) {
    val s = ShieldTheme.status
    val scheme = MaterialTheme.colorScheme
    when (lookupState) {
        null -> OutlinedButton(
            onClick = { actions.onLookupPolish(number) },
            shape = MaterialTheme.shapes.medium,
            border = androidx.compose.foundation.BorderStroke(1.dp, scheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.PersonSearch, null, Modifier.size(18.dp))
            Text(" " + stringResource(R.string.cm_pl_check))
        }
        CallLookupUiState.Loading -> Surface(
            shape = MaterialTheme.shapes.medium,
            color = scheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(stringResource(R.string.cm_pl_checking), style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        is CallLookupUiState.Done -> {
            val rep = lookupState.reputation
            val statusColor = when (rep.level) {
                io.github.jack4b.shield.engine.call.CallVerdictLevel.SPAM -> s.danger
                io.github.jack4b.shield.engine.call.CallVerdictLevel.SUSPICIOUS -> s.suspicious
                io.github.jack4b.shield.engine.call.CallVerdictLevel.SAFE -> s.safe
                io.github.jack4b.shield.engine.call.CallVerdictLevel.NEUTRAL -> s.unknown
            }
            val headline = when (rep.level) {
                io.github.jack4b.shield.engine.call.CallVerdictLevel.SPAM ->
                    rep.primaryCategory?.let { stringResource(R.string.cm_pl_verdict_spam_cat, it) } ?: stringResource(R.string.cm_pl_verdict_spam)
                io.github.jack4b.shield.engine.call.CallVerdictLevel.SUSPICIOUS ->
                    rep.primaryCategory?.let { stringResource(R.string.cm_pl_verdict_susp_cat, it) } ?: stringResource(R.string.cm_pl_verdict_susp)
                io.github.jack4b.shield.engine.call.CallVerdictLevel.SAFE -> stringResource(R.string.cm_pl_verdict_safe)
                io.github.jack4b.shield.engine.call.CallVerdictLevel.NEUTRAL ->
                    stringResource(if (rep.sources.isEmpty()) R.string.cm_pl_no_response else R.string.cm_pl_verdict_neutral)
            }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = scheme.surfaceContainerHighest,
                border = androidx.compose.foundation.BorderStroke(1.dp, statusColor.content.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            TechLabel(stringResource(R.string.cm_pl_card_label), color = statusColor.content)
                            Text(headline, style = MaterialTheme.typography.titleSmall, color = statusColor.content)
                        }
                        TextButton(onClick = { actions.onLookupPolish(number) }) {
                            Text(stringResource(R.string.cm_pl_refresh))
                        }
                    }
                    if (rep.isSpam) {
                        Text(
                            stringResource(R.string.cm_pl_saved_local),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.primary,
                        )
                    }
                    rep.sources.forEach { src ->
                        val srcColor = when (src.level) {
                            io.github.jack4b.shield.engine.call.CallVerdictLevel.SPAM -> s.danger.content
                            io.github.jack4b.shield.engine.call.CallVerdictLevel.SUSPICIOUS -> s.suspicious.content
                            io.github.jack4b.shield.engine.call.CallVerdictLevel.SAFE -> s.safe.content
                            io.github.jack4b.shield.engine.call.CallVerdictLevel.NEUTRAL -> ShieldTheme.muted
                        }
                        val detail = buildList {
                            src.score?.let { add(stringResource(R.string.cm_pl_score, it)) }
                            if (src.negativeCount > 0) add(stringResource(R.string.cm_pl_neg_count, src.negativeCount))
                            else if (src.positiveCount > 0) add(stringResource(R.string.cm_pl_pos_count, src.positiveCount))
                            if (src.searches >= 10) add(stringResource(R.string.cm_pl_searches, src.searches))
                            src.category?.let(::add)
                            if (isEmpty()) add(stringResource(R.string.cm_pl_no_reports))
                        }.joinToString(" · ")
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(src.sourceName, style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = srcColor)
                        }
                    }
                    if (rep.comments.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            TechLabel(stringResource(R.string.cm_pl_comments_label))
                            rep.comments.take(3).forEach { comment ->
                                Text(
                                    "„$comment”",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (rep.isWarning) {
                        val pool = io.github.jack4b.shield.engine.call.CallScreeningEngine.neighborPoolPrefix(number)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            if (pool != null) {
                                OutlinedButton(
                                    onClick = { actions.onBlockPrefix(pool) },
                                    shape = MaterialTheme.shapes.small,
                                    contentPadding = PaddingValues(horizontal = Spacing.m, vertical = 4.dp),
                                ) {
                                    Text(stringResource(R.string.cm_pl_block_pool, CallTexts.prefix(pool)))
                                }
                            }
                            FilledTonalButton(
                                onClick = { actions.onQuickReport(number, rep) },
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = Spacing.m, vertical = 4.dp),
                            ) {
                                Text(stringResource(R.string.cm_pl_report_public))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val TNUM = "tnum"

@Composable
private fun Caller.visual(): StatusVisual {
    val s = ShieldTheme.status
    val color: StatusColor = when (tag?.tone) {
        Tone.SAFE -> s.safe
        Tone.DANGER -> s.danger
        Tone.WARN -> s.suspicious
        else -> s.unknown
    }
    val icon = when {
        tag == CallerTag.TRUSTED -> Icons.Rounded.VerifiedUser
        tag?.tone == Tone.DANGER -> Icons.Rounded.GppBad
        tag?.tone == Tone.WARN -> Icons.Rounded.GppMaybe
        name != null -> Icons.Rounded.Person
        else -> Icons.Rounded.Call
    }
    return StatusVisual("", icon, color)
}

private fun LogType.icon(): ImageVector = when (this) {
    LogType.INCOMING -> Icons.AutoMirrored.Rounded.CallReceived
    LogType.OUTGOING -> Icons.AutoMirrored.Rounded.CallMade
    LogType.MISSED -> Icons.AutoMirrored.Rounded.CallMissed
    LogType.REJECTED, LogType.BLOCKED -> Icons.Rounded.CallEnd
    LogType.OTHER -> Icons.Rounded.Call
}

@Composable
private fun LogType.tint(): Color = when (this) {
    LogType.MISSED, LogType.REJECTED, LogType.BLOCKED -> ShieldTheme.status.danger.content
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}
