package io.github.jack4b.shield.feature.history

import io.github.jack4b.shield.ui.components.res
import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.material3.SegmentedButton
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import io.github.jack4b.shield.data.services.SpamCategory
import io.github.jack4b.shield.data.services.ReportResult
import androidx.compose.foundation.clickable
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.RadioButton
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneDisabled
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.data.links.LinkOrigin
import io.github.jack4b.shield.engine.link.LinkFinding
import io.github.jack4b.shield.engine.link.Severity
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.feature.links.LinkTexts
import io.github.jack4b.shield.ui.components.MetaRow
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.components.visual
import io.github.jack4b.shield.feature.calls.CallTexts
import io.github.jack4b.shield.feature.messages.MessageTexts
import io.github.jack4b.shield.ui.components.EmptyState
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.StatusVisual
import io.github.jack4b.shield.ui.components.TopLevelScaffold
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HistoryScreen(onCheckLink: (String) -> Unit = {}, onOpenPhoneBlock: () -> Unit = {}, onOpenAdblock: () -> Unit = {}) {
    val viewModel: HistoryViewModel = viewModel(factory = HistoryViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val strings = androidx.compose.ui.platform.LocalResources.current
    // Tryb rodzinny z PIN-em: „Zezwól tej domenie” wymaga PIN-u także tutaj.
    val adSettings by io.github.jack4b.shield.appContainerOf(androidx.compose.ui.platform.LocalContext.current).adblockRepository.settings
        .collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.adblock.AdblockSettings())
    val (adGate, adPinDialog) = io.github.jack4b.shield.feature.adblock.rememberPinGate(adSettings.family)
    adPinDialog()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is HistoryEvent.Unblocked -> {
                    val r = snackbar.showSnackbar(strings.getString(R.string.hist_trusted_number, PhoneNumbers.format(event.number)), strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) viewModel.undoUnblock(event.result)
                }
                is HistoryEvent.Blocked -> {
                    val r = snackbar.showSnackbar(strings.getString(R.string.hist_blocked_number, PhoneNumbers.format(event.number)), strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) event.rule?.let(viewModel::undoBlock)
                }
                is HistoryEvent.CallDeleted -> {
                    val r = snackbar.showSnackbar(strings.getString(R.string.hist_deleted), strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) viewModel.restore(event.call)
                }
                is HistoryEvent.SenderTrusted -> {
                    val r = snackbar.showSnackbar(strings.getString(R.string.hist_trusted_sender, event.sender), strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) event.rule?.let(viewModel::undoTrust)
                }
                is HistoryEvent.MessageDeleted -> {
                    val r = snackbar.showSnackbar(strings.getString(R.string.hist_deleted), strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) viewModel.restore(event.message)
                }
                is HistoryEvent.Reported -> when (event.result) {
                    ReportResult.Sent -> snackbar.showSnackbar(strings.getString(R.string.hist_reported, PhoneNumbers.format(event.number)))
                    ReportResult.MissingKey, ReportResult.InvalidKey -> {
                        val text = strings.getString(if (event.result == ReportResult.MissingKey) R.string.hist_pb_key_missing else R.string.hist_pb_key_invalid)
                        val r = snackbar.showSnackbar(text, strings.getString(R.string.action_set_up), duration = SnackbarDuration.Long)
                        if (r == SnackbarResult.ActionPerformed) onOpenPhoneBlock()
                    }
                    is ReportResult.Failure -> snackbar.showSnackbar(strings.getString(R.string.hist_report_failed, event.result.message))
                }
                is HistoryEvent.LinkDeleted -> {
                    val r = snackbar.showSnackbar(strings.getString(R.string.hist_deleted), strings.getString(R.string.action_undo))
                    if (r == SnackbarResult.ActionPerformed) viewModel.restore(event.link)
                }
            }
        }
    }
    HistoryContent(
        state = state,
        snackbar = snackbar,
        actions = HistoryActions(
            onFilter = viewModel::setFilter,
            onUnblock = viewModel::unblock,
            onBlock = viewModel::block,
            onReport = viewModel::report,
            onAllowDomain = { d -> adGate.guard { viewModel.allowDomain(d) } },
            onOpenAdblock = onOpenAdblock,
            onDeleteCall = viewModel::delete,
            onTrustSender = viewModel::trustSender,
            onDeleteMessage = viewModel::delete,
            onDeleteLink = viewModel::delete,
            onCheckLink = onCheckLink,
            onClearAll = viewModel::clearAll,
        ),
    )
}

data class HistoryActions(
    val onFilter: (HistoryFilter) -> Unit = {},
    val onUnblock: (HistoryItem) -> Unit = {},
    val onBlock: (HistoryItem) -> Unit = {},
    val onReport: (HistoryItem, SpamCategory) -> Unit = { _, _ -> },
    val onAllowDomain: (String) -> Unit = {},
    val onOpenAdblock: () -> Unit = {},
    val onDeleteCall: (HistoryItem) -> Unit = {},
    val onTrustSender: (MessageItem) -> Unit = {},
    val onDeleteMessage: (MessageItem) -> Unit = {},
    val onDeleteLink: (LinkItem) -> Unit = {},
    val onCheckLink: (String) -> Unit = {},
    val onClearAll: () -> Unit = {},
)

@Composable
fun HistoryContent(
    state: HistoryUiState,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    actions: HistoryActions = HistoryActions(),
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        TopLevelScaffold(
            title = stringResource(R.string.nav_history),
            actions = {
                if (state.entries.isNotEmpty() || (state.filter == HistoryFilter.ADS && state.ads.week.isNotEmpty())) {
                    IconButton(onClick = { confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, stringResource(R.string.hist_1)) }
                }
            },
        ) { padding ->
            LazyColumn(
                contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                if (state.totalCount > 0 || state.ads.today.isNotEmpty() || state.ads.week.isNotEmpty()) {
                    item { FilterRow(state, actions.onFilter) }
                }
                if (state.filter == HistoryFilter.ADS) {
                    item { AdsHistorySection(state.ads, actions) }
                } else if (state.loaded && state.entries.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.History,
                            title = stringResource(R.string.hist_2),
                            message = stringResource(R.string.hist_3) +
                                stringResource(R.string.hist_4),
                        )
                    }
                }
                items(state.entries, key = { it.key }) { entry ->
                    when (entry) {
                        is HistoryItem -> HistoryRow(entry, actions.onUnblock, actions.onBlock, actions.onDeleteCall, actions.onReport)
                        is MessageItem -> MessageRow(entry, actions)
                        is LinkItem -> LinkRow(entry, actions)
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.l))
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(if (state.filter == HistoryFilter.ALL) stringResource(R.string.hist_5) else stringResource(R.string.hist_6)) },
            text = { Text(stringResource(R.string.hist_7)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    actions.onClearAll()
                }) { Text(stringResource(R.string.hist_8)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun HistoryRow(
    item: HistoryItem,
    onUnblock: (HistoryItem) -> Unit,
    onBlock: (HistoryItem) -> Unit,
    onDelete: (HistoryItem) -> Unit,
    onReport: (HistoryItem, SpamCategory) -> Unit = { _, _ -> },
) {
    val s = ShieldTheme.status
    val call = item.call
    val color = if (call.decision == Decision.REJECT) s.danger else s.suspicious
    var menu by remember { mutableStateOf(false) }
    var reportDialog by remember { mutableStateOf(false) }
    if (reportDialog && call.number != null) {
        ReportDialog(call.number, onDismiss = { reportDialog = false }) { category ->
            reportDialog = false
            onReport(item, category)
        }
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = Spacing.l, top = Spacing.m, bottom = Spacing.m, end = Spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                IconBubble(
                    if (call.decision == Decision.REJECT) Icons.Rounded.PhoneDisabled else Icons.Rounded.NotificationsOff,
                    container = color.container,
                    content = color.content,
                    size = 40,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        CallTexts.number(res(), call.number),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                    )
                    Text(
                        CallTexts.reason(res(), call),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.hist_9)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (call.number != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.hist_10)) },
                                leadingIcon = { Icon(Icons.Rounded.Campaign, null) },
                                onClick = {
                                    menu = false
                                    reportDialog = true
                                },
                            )
                        }
                        if (call.number != null && !item.blockedExplicitly) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.hist_11)) },
                                leadingIcon = { Icon(Icons.Rounded.Block, null) },
                                onClick = {
                                    menu = false
                                    onBlock(item)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.hist_12)) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                            onClick = {
                                menu = false
                                onDelete(item)
                            },
                        )
                    }
                }
            }
            // Druga linia: kiedy + najważniejsza akcja (wyrównane do tekstu, nie do ikony).
            MetaRow(
                "${CallTexts.decision(res(), call.decision)} · ${timeLabel(call.timestamp)}",
                Modifier.padding(start = 52.dp, end = Spacing.m, top = Spacing.xs),
            ) {
                when {
                    item.trusted -> StatusBadge(StatusVisual("Zaufany", Icons.Rounded.VerifiedUser, s.safe))
                    call.number != null -> FilledTonalButton(onClick = { onUnblock(item) }) { Text(stringResource(R.string.action_unblock)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterRow(state: HistoryUiState, onFilter: (HistoryFilter) -> Unit) {
    val scroll = rememberScrollState()
    // Cztery filtry nie mieszczą się na wąskim ekranie — wybrany zawsze przewijamy do widoku.
    LaunchedEffect(state.filter, scroll.maxValue) {
        scroll.animateScrollTo(if (state.filter.ordinal >= 2) scroll.maxValue else 0)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        modifier = Modifier.horizontalScroll(scroll).padding(bottom = Spacing.xs),
    ) {
        listOf(
            HistoryFilter.ALL to stringResource(R.string.filter_all_n, state.totalCount),
            HistoryFilter.CALLS to stringResource(R.string.filter_calls_n, state.callCount),
            HistoryFilter.MESSAGES to stringResource(R.string.filter_messages_n, state.messageCount),
            HistoryFilter.LINKS to stringResource(R.string.filter_links_n, state.linkCount),
            HistoryFilter.ADS to stringResource(R.string.filter_ads_n, "%,d".format(state.ads.blockedToday).replace(',', '\u00A0')),
        ).forEach { (filter, label) ->
            FilterChip(selected = state.filter == filter, onClick = { onFilter(filter) }, label = { Text(label, maxLines = 1) })
        }
    }
}

@Composable
private fun MessageRow(item: MessageItem, actions: HistoryActions) {
    val s = ShieldTheme.status
    val m = item.message
    val color = if (m.verdict == Verdict.DANGEROUS) s.danger else s.suspicious
    var menu by remember { mutableStateOf(false) }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = Spacing.l, top = Spacing.m, bottom = Spacing.m, end = Spacing.xs)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                IconBubble(Icons.Rounded.Sms, container = color.container, content = color.onContainer, size = 40)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(m.sender ?: m.appLabel ?: stringResource(R.string.hist_13), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        m.signals.firstOrNull()?.let { MessageTexts.title(res(), it) } ?: MessageTexts.headline(res(), m.verdict),
                        style = MaterialTheme.typography.bodyMedium,
                        color = color.content,
                    )
                    m.excerpt?.let {
                        Text(
                            "„${it.replace('\n', ' ')}”",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.hist_9)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (m.sender != null && !item.senderTrusted) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.hist_14)) },
                                leadingIcon = { Icon(Icons.Rounded.VerifiedUser, null) },
                                onClick = {
                                    menu = false
                                    actions.onTrustSender(item)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.hist_12)) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                            onClick = {
                                menu = false
                                actions.onDeleteMessage(item)
                            },
                        )
                    }
                }
            }
            MetaRow(
                listOfNotNull(m.appLabel, timeLabel(m.timestamp)).joinToString(" · "),
                Modifier.padding(start = 52.dp, end = Spacing.m, top = Spacing.xs),
            ) {
                when {
                    item.senderTrusted -> StatusBadge(StatusVisual("Zaufany", Icons.Rounded.VerifiedUser, s.safe))
                    m.links.isNotEmpty() -> FilledTonalButton(onClick = { actions.onCheckLink(m.links.first()) }) { Text(stringResource(R.string.hist_15)) }
                }
            }
        }
    }
}

@Composable
private fun LinkRow(item: LinkItem, actions: HistoryActions) {
    val l = item.link
    val visual = l.verdict.visual()
    var menu by remember { mutableStateOf(false) }
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = Spacing.l, top = Spacing.m, bottom = Spacing.m, end = Spacing.xs)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                IconBubble(Icons.Rounded.Link, container = visual.color.container, content = visual.color.onContainer, size = 40)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(breakableHost(l.host), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        l.primaryCode?.let { LinkTexts.title(LinkFinding(it, Severity.INFO, l.primaryDetail)) } ?: LinkTexts.headline(l.verdict),
                        style = MaterialTheme.typography.bodyMedium,
                        color = visual.color.content,
                    )
                    Text(
                        l.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.hist_9)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.hist_12)) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                            onClick = {
                                menu = false
                                actions.onDeleteLink(item)
                            },
                        )
                    }
                }
            }
            MetaRow(
                listOf(if (l.origin == LinkOrigin.SHARE) stringResource(R.string.hist_16) else stringResource(R.string.hist_link_checked_in_app), timeLabel(l.timestamp)).joinToString(" · "),
                Modifier.padding(start = 52.dp, end = Spacing.m, top = Spacing.xs),
            ) {
                FilledTonalButton(onClick = { actions.onCheckLink(l.url) }) { Text(stringResource(R.string.hist_17)) }
            }
        }
    }
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private val DATE = DateTimeFormatter.ofPattern("d.MM")

@Composable
internal fun timeLabel(epochMillis: Long): String =
    formatTime(epochMillis, todayWord = stringResource(R.string.day_today), yesterdayWord = stringResource(R.string.day_yesterday))

internal fun formatTime(
    epochMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone),
    todayWord: String = "dziś",
    yesterdayWord: String = "wczoraj",
): String {
    val dateTime = Instant.ofEpochMilli(epochMillis).atZone(zone)
    val day = when (dateTime.toLocalDate()) {
        today -> todayWord
        today.minusDays(1) -> yesterdayWord
        else -> dateTime.format(DATE)
    }
    return "$day ${dateTime.format(TIME)}"
}

/** Wybór kategorii i jasna informacja, co zostanie wysłane. */
@Composable
internal fun ReportDialog(number: String, onDismiss: () -> Unit, onReport: (SpamCategory) -> Unit) {
    var selected by remember { mutableStateOf(SpamCategory.FRAUD) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Campaign, null) },
        title = { Text(stringResource(R.string.hist_report_title, PhoneNumbers.format(number))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                SpamCategory.entries.forEach { category ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { selected = category },
                    ) {
                        RadioButton(selected = selected == category, onClick = { selected = category })
                        Text(stringResource(category.label), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Text(
                    stringResource(R.string.hist_18),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.s),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onReport(selected) }) { Text(stringResource(R.string.hist_19)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Najczęściej blokowane domeny (bloker reklam) — szybki dostęp z Historii, bez podziału na aplikacje. */
@Composable
fun AdsHistorySection(ads: AdsHistory, actions: HistoryActions) {
    var week by rememberSaveable { mutableStateOf(false) }
    val s = ShieldTheme.status
    val data = if (week) ads.week else ads.today
    val top = data.entries.filter { it.key != io.github.jack4b.shield.data.adblock.AppStatsCollector.OTHER }.sortedByDescending { it.value }.take(25)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        androidx.compose.material3.SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf(false to stringResource(R.string.period_today), true to stringResource(R.string.period_7days)).forEachIndexed { i, (w, label) ->
                SegmentedButton(
                    selected = week == w, onClick = { week = w },
                    shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, 2),
                ) { Text(label) }
            }
        }
        if (top.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.History,
                title = if (ads.adblockOn) stringResource(R.string.hist_20) else stringResource(R.string.hist_21),
                message = stringResource(R.string.hist_22),
                actionLabel = if (ads.adblockOn) null else stringResource(R.string.hist_23),
                onAction = if (ads.adblockOn) null else actions.onOpenAdblock,
            )
        } else {
            Text(
                stringResource(R.string.hist_ads_summary, "%,d".format(data.values.sum()).replace(',', '\u00A0'), top.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val max = top.first().value
            top.forEachIndexed { i, (domain, count) ->
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(start = Spacing.l, top = Spacing.m, bottom = Spacing.m), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            Text("${i + 1}.", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(breakableHost(domain), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text("%,d".format(count).replace(',', '\u00A0'), style = MaterialTheme.typography.titleSmall, color = s.danger.content)
                        }
                        Box(
                            Modifier.padding(end = Spacing.s).fillMaxWidth().height(6.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        ) {
                            Box(
                                Modifier.fillMaxWidth(count / max.toFloat()).height(6.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape).background(s.danger.content),
                            )
                        }
                        if (domain in ads.userAllowed) {
                            Text(stringResource(R.string.hist_24), style = MaterialTheme.typography.labelMedium, color = s.safe.content)
                        }
                    }
                    if (domain in ads.userAllowed) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = s.safe.content, modifier = Modifier.padding(12.dp))
                    } else {
                        IconButton(onClick = { actions.onAllowDomain(domain) }) {
                            Icon(Icons.Rounded.CheckCircle, stringResource(R.string.allow_domain_desc, domain), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    }
                }
            }
            TextButton(onClick = actions.onOpenAdblock) { Text(stringResource(R.string.hist_26)) }
        }
    }
}
