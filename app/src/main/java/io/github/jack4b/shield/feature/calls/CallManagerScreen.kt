package io.github.jack4b.shield.feature.calls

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
                    val (number, result) = when (e) {
                        is CallManagerEvent.Trusted -> e.number to e.result
                        is CallManagerEvent.Unblocked -> e.number to e.result
                        else -> return@collect
                    }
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
                title = { Text(stringResource(R.string.cm_title), style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    actions.onBack?.let { back -> IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } }
                },
                actions = {
                    TextButton(onClick = actions.onOpenRules) {
                        Icon(Icons.Rounded.FilterAlt, null, Modifier.size(18.dp))
                        Text(" " + stringResource(R.string.nav_rules))
                    }
                },
            )
        },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item { NumberCheck(actions, focusInput, initialInput, onReport = { reportFor = it }) }
            if (!shieldActive) {
                item { ShieldOffRow(actions.onOpenCallShield) }
            }
            if (!state.permission) {
                item { LogPermissionCard(actions.onGrantLog) }
            } else {
                item { SectionHeader(stringResource(R.string.cm_recent, CallLogReaderDays)) }
                item {
                    val a = TileAccents
                    val tiles: List<@Composable (Modifier) -> Unit> = CallerFilter.entries.map { f ->
                        { m ->
                            val (icon, accent) = when (f) {
                                CallerFilter.ALL -> Icons.Rounded.Call to a.primary
                                CallerFilter.UNKNOWN -> Icons.Rounded.PersonSearch to a.tertiary
                                CallerFilter.MISSED -> Icons.AutoMirrored.Rounded.CallMissed to a.warn
                                CallerFilter.BLOCKED -> Icons.Rounded.Block to a.danger
                            }
                            CountTile(
                                icon = icon,
                                count = CallManagerLogic.filter(state.callers, f).size.toString(),
                                label = stringResource(f.label),
                                accent = accent,
                                selected = filter == f,
                                onClick = { filter = f },
                                modifier = m,
                            )
                        }
                    }
                    TileGrid(tiles, columns = 2, wideColumns = 4, wideColumnsFrom = 520.dp)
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
private fun NumberCheck(actions: CallManagerActions, focus: Boolean, initial: String, onReport: (String) -> Unit) {
    var text by rememberSaveable(initial) { mutableStateOf(initial) }
    var result by remember { mutableStateOf<Caller?>(null) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(text) {
        result = if (text.isBlank()) null else actions.onCheck(text)
    }
    if (focus) LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.l).animateContentSize(), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(stringResource(R.string.cm_check_title), style = MaterialTheme.typography.titleMedium)
            TextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.cm_check_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Dialpad, null) },
                trailingIcon = {
                    if (text.isNotEmpty()) IconButton(onClick = { text = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) }
                },
                singleLine = true,
                shape = CircleShape,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { result?.number?.let(actions.onBlock) }),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).focusRequester(focusRequester),
            )
            val r = result
            if (r?.number != null) {
                Verdict(r)
                MainActions(r, actions)
                IconActions(
                    listOf(
                        Triple(Icons.Rounded.Block, R.string.cm_prefix_short) { actions.onBlockPrefix(text) },
                        Triple(Icons.Rounded.Campaign, R.string.cm_report) { onReport(r.number) },
                        Triple(Icons.Rounded.Shield, R.string.pb_check) { actions.onPhoneBlock(r.number) },
                        Triple(Icons.Rounded.Search, R.string.cm_search) { actions.onSearchWeb(r.number) },
                    ),
                )
            } else if (text.isNotBlank()) {
                Text(stringResource(R.string.cm_check_invalid), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(stringResource(R.string.cm_check_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Główne akcje numeru: Zablokuj / Odblokuj + Zaufaj / Usuń z zaufanych — dwa szerokie przyciski. */
@Composable
private fun MainActions(c: Caller, actions: CallManagerActions) {
    val number = c.number ?: return
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inRow = io.github.jack4b.shield.ui.components.fits(maxWidth, 300.dp)
        val buttons: List<@Composable (Modifier) -> Unit> = listOfNotNull(
            if (CallManagerLogic.isBlockedByNumber(c)) {
                { m -> FilledTonalButton(onClick = { actions.onUnblock(number) }, modifier = m) { ButtonLabel(Icons.Rounded.VerifiedUser, R.string.action_unblock) } }
            } else {
                { m ->
                    Button(
                        onClick = { actions.onBlock(number) },
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = ShieldTheme.status.danger.container,
                            contentColor = ShieldTheme.status.danger.onContainer,
                        ),
                        modifier = m,
                    ) { ButtonLabel(Icons.Rounded.PhoneDisabled, R.string.cm_block) }
                }
            },
            when {
                CallManagerLogic.isTrusted(c) -> { m -> OutlinedButton(onClick = { actions.onRemoveTrust(number) }, modifier = m) { ButtonLabel(Icons.Rounded.Close, R.string.cm_untrust) } }
                !CallManagerLogic.isBlockedByNumber(c) -> { m -> FilledTonalButton(onClick = { actions.onTrust(number) }, modifier = m) { ButtonLabel(Icons.Rounded.VerifiedUser, R.string.cm_trust) } }
                else -> null
            },
        )
        if (inRow) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) { buttons.forEach { it(Modifier.weight(1f).heightIn(min = 48.dp)) } }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) { buttons.forEach { it(Modifier.fillMaxWidth().heightIn(min = 48.dp)) } }
        }
    }
}

/** Akcje jak w aplikacji Kontakty: okrągła ikona z podpisem; 4 w wierszu, na wąskim ekranie 2. */
@Composable
private fun IconActions(items: List<Triple<ImageVector, Int, () -> Unit>>) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val perRow = if (io.github.jack4b.shield.ui.components.fits(maxWidth, 320.dp)) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            items.chunked(perRow).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { (icon, label, onClick) ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable(onClick = onClick)
                                .padding(vertical = Spacing.s),
                        ) {
                            IconBubble(icon, container = MaterialTheme.colorScheme.surfaceContainerHighest, content = MaterialTheme.colorScheme.primary, size = 44)
                            Text(
                                stringResource(label),
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ButtonLabel(icon: ImageVector, label: Int) {
    Icon(icon, null, Modifier.size(18.dp))
    Text(" " + stringResource(label))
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
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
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
private fun CallerRow(caller: Caller, expanded: Boolean, onToggle: () -> Unit, actions: CallManagerActions, onReport: (String) -> Unit) {
    val visual = caller.visual()
    val title = caller.name ?: CallTexts.number(res(), caller.number)
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.animateContentSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = Spacing.l, vertical = Spacing.m),
            ) {
                IconBubble(visual.icon, container = visual.color.container, content = visual.color.onContainer, size = 40)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TNUM))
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
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        caller.tag?.let { StatusBadge(visual.copy(label = stringResource(it.label))) }
                    }
                }
            }
            if (expanded) {
                Column(Modifier.padding(start = Spacing.l, end = Spacing.l, bottom = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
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
                        MainActions(caller, actions)
                        IconActions(
                            listOf(
                                Triple(Icons.Rounded.Call, R.string.cm_call) { actions.onCall(number) },
                                Triple(Icons.Rounded.Campaign, R.string.cm_report) { onReport(number) },
                                Triple(Icons.Rounded.Shield, R.string.pb_check) { actions.onPhoneBlock(number) },
                                Triple(Icons.Rounded.Search, R.string.cm_search) { actions.onSearchWeb(number) },
                                Triple(Icons.Rounded.ContentCopy, R.string.action_copy) { actions.onCopy(number) },
                            ),
                        )
                        Text(stringResource(R.string.cm_search_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(stringResource(R.string.cm_hidden_tip), style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = actions.onOpenCallShield) { Text(stringResource(R.string.cm_hidden_setting)) }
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
