package io.github.jack4b.shield.feature.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import io.github.jack4b.shield.ui.components.TechLabel
import io.github.jack4b.shield.ui.theme.MonoStyle
import io.github.jack4b.shield.ui.theme.TechType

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
import androidx.compose.material.icons.rounded.Security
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
fun HistoryScreen(
    onCheckLink: (String) -> Unit = {},
    onOpenPhoneBlock: () -> Unit = {},
    onOpenAdblock: () -> Unit = {},
    onOpenScamGuide: () -> Unit = {},
) {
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
    var scamReport by remember { mutableStateOf<io.github.jack4b.shield.feature.security.ScamReport?>(null) }
    scamReport?.let { r -> io.github.jack4b.shield.feature.security.ReportScamDialog(r, onDismiss = { scamReport = null }, onOpenGuide = onOpenScamGuide) }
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
            onDeleteScanAlert = viewModel::deleteScanAlert,
            onCheckLink = onCheckLink,
            onReportScam = { scamReport = it },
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
    val onDeleteScanAlert: (Long) -> Unit = {},
    val onCheckLink: (String) -> Unit = {},
    /** Zgłoszenie do CERT Polska / NCSC (SMS albo formularz — wysyła użytkownik). */
    val onReportScam: (io.github.jack4b.shield.feature.security.ScamReport) -> Unit = {},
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
            subtitle = stringResource(R.string.ev_sub),
            actions = {
                if (state.entries.isNotEmpty() || (state.filter == HistoryFilter.ADS && state.ads.week.isNotEmpty())) {
                    IconButton(onClick = { confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, stringResource(R.string.hist_1)) }
                }
            },
        ) { padding ->
            LazyColumn(
                contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.l + io.github.jack4b.shield.ui.components.LocalBarSpace.current),
                verticalArrangement = Arrangement.spacedBy(Spacing.tileGap),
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
                // Oś czasu: nagłówek dnia przy każdej zmianie daty.
                val zone = ZoneId.systemDefault()
                state.entries.groupBy { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() }.forEach { (day, entries) ->
                    item(key = "day_$day") { DayHeader(day) }
                    items(entries, key = { it.key }) { entry ->
                        when (entry) {
                            is HistoryItem -> HistoryRow(entry, actions.onUnblock, actions.onBlock, actions.onDeleteCall, actions.onReport)
                            is MessageItem -> MessageRow(entry, actions)
                            is LinkItem -> LinkRow(entry, actions)
                            is ScanAlertItem -> ScanAlertHistoryRow(entry.alert, onDelete = { actions.onDeleteScanAlert(entry.alert.id) })
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = io.github.jack4b.shield.ui.components.LocalBarSpace.current))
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

/** Nagłówek dnia osi czasu: „dziś · pt 29.11”. */
@Composable
private fun DayHeader(day: LocalDate) {
    val today = LocalDate.now()
    val name = when (day) {
        today -> stringResource(R.string.day_today)
        today.minusDays(1) -> stringResource(R.string.day_yesterday)
        else -> null
    }
    val date = day.format(DateTimeFormatter.ofPattern("EEE d.MM", java.util.Locale.getDefault()))
    TechLabel(
        if (name != null) stringResource(R.string.ev_day, name, date) else date,
        Modifier.padding(start = Spacing.xs, top = Spacing.s),
    )
}

/**
 * Wiersz osi czasu (0.33): godzina (mono), kropka w kolorze stanu i kafelek ze zdarzeniem —
 * tytuł + rodzaj (tel / wiad. / link), powód w kolorze stanu, akcje w wierszu.
 */
@Composable
private fun TimelineRow(
    timestamp: Long,
    dot: Color,
    title: String,
    kind: Int,
    reason: String,
    reasonColor: Color,
    mono: Boolean,
    extra: (@Composable () -> Unit)? = null,
    buttons: @Composable () -> Unit,
) {
    val time = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(TIME)
    val timeWidth = 44.dp * LocalDensity.current.fontScale
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(time, style = TechType.value, color = ShieldTheme.muted, modifier = Modifier.width(timeWidth).padding(top = 12.dp))
        Box(Modifier.padding(top = 14.dp).size(10.dp).background(dot, CircleShape))
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.weight(1f),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(
                        title,
                        style = if (mono) MonoStyle.copy(fontWeight = FontWeight.SemiBold) else MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.weight(1f),
                    )
                    TechLabel(stringResource(kind), Modifier.padding(top = 2.dp))
                }
                Text(reason, style = MaterialTheme.typography.bodySmall, color = reasonColor)
                extra?.invoke()
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { buttons() }
            }
        }
    }
}

/** Mała akcja w wierszu zdarzenia. */
@Composable
private fun MiniButton(label: String, accent: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.heightIn(min = 36.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** „Więcej” z menu (usuń, zablokuj na stałe…). */
@Composable
private fun MoreButton(items: List<Triple<ImageVector, String, () -> Unit>>) {
    var menu by remember { mutableStateOf(false) }
    Box {
        MiniButton(stringResource(R.string.hist_9), accent = false) { menu = true }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            items.forEach { (icon, label, onClick) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    leadingIcon = { Icon(icon, null) },
                    onClick = {
                        menu = false
                        onClick()
                    },
                )
            }
        }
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
    var reportDialog by remember { mutableStateOf(false) }
    if (reportDialog && call.number != null) {
        ReportDialog(call.number, onDismiss = { reportDialog = false }) { category ->
            reportDialog = false
            onReport(item, category)
        }
    }
    TimelineRow(
        timestamp = call.timestamp,
        dot = color.content,
        title = CallTexts.number(res(), call.number),
        kind = R.string.ev_kind_call,
        reason = "${CallTexts.decision(res(), call.decision)} · ${CallTexts.reason(res(), call)}",
        reasonColor = color.content,
        // Numery mają twarde spacje — w kroju mono wyglądają jak podwójne; zwykły krój z cyframi tabelarycznymi.
        mono = false,
    ) {
        when {
            item.trusted -> StatusBadge(StatusVisual(stringResource(R.string.cm_tag_trusted), Icons.Rounded.VerifiedUser, s.safe))
            call.number != null -> MiniButton(stringResource(R.string.action_unblock)) { onUnblock(item) }
        }
        if (call.number != null) MiniButton(stringResource(R.string.ev_report), accent = false) { reportDialog = true }
        MoreButton(
            listOfNotNull(
                if (call.number != null && !item.blockedExplicitly) Triple(Icons.Rounded.Block, stringResource(R.string.hist_11)) { onBlock(item) } else null,
                Triple(Icons.Rounded.DeleteOutline, stringResource(R.string.hist_12)) { onDelete(item) },
            ),
        )
    }
}

@Composable
private fun FilterRow(state: HistoryUiState, onFilter: (HistoryFilter) -> Unit) {
    val scroll = rememberScrollState()
    // Filtry nie mieszczą się na wąskim ekranie — wybrany zawsze przewijamy do widoku.
    LaunchedEffect(state.filter, scroll.maxValue) {
        scroll.animateScrollTo(if (state.filter.ordinal >= 2) scroll.maxValue else 0)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.horizontalScroll(scroll).padding(bottom = Spacing.xs),
    ) {
        listOf(
            Triple(HistoryFilter.ALL, stringResource(R.string.ev_f_all), state.totalCount.toString()),
            Triple(HistoryFilter.CALLS, stringResource(R.string.stats_cell_calls), state.callCount.toString()),
            Triple(HistoryFilter.MESSAGES, stringResource(R.string.module_messages), state.messageCount.toString()),
            Triple(HistoryFilter.LINKS, stringResource(R.string.module_links), state.linkCount.toString()),
            Triple(HistoryFilter.ADS, stringResource(R.string.stats_cell_ads), "%,d".format(state.ads.blockedToday).replace(',', '\u00A0')),
        ).forEach { (filter, label, count) ->
            val selected = state.filter == filter
            val scheme = MaterialTheme.colorScheme
            Surface(
                onClick = { onFilter(filter) },
                shape = MaterialTheme.shapes.small,
                color = if (selected) scheme.primaryContainer else Color.Transparent,
                border = BorderStroke(1.dp, if (selected) scheme.primary.copy(alpha = 0.4f) else scheme.outlineVariant),
                modifier = Modifier.heightIn(min = 40.dp).semantics {
                    this.selected = selected
                    role = Role.Tab
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) scheme.onPrimaryContainer else scheme.onSurface, maxLines = 1)
                    Text(count, style = TechType.value, color = if (selected) scheme.primary else ShieldTheme.muted, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun MessageRow(item: MessageItem, actions: HistoryActions) {
    val s = ShieldTheme.status
    val m = item.message
    val color = if (m.verdict == Verdict.DANGEROUS) s.danger else s.suspicious
    TimelineRow(
        timestamp = m.timestamp,
        dot = color.content,
        title = m.sender ?: m.appLabel ?: stringResource(R.string.hist_13),
        kind = R.string.ev_kind_msg,
        reason = listOfNotNull(
            m.signals.firstOrNull()?.let { MessageTexts.title(res(), it) } ?: MessageTexts.headline(res(), m.verdict),
            m.appLabel?.takeIf { m.sender != null },
        ).joinToString(" · "),
        reasonColor = color.content,
        mono = false,
        extra = m.excerpt?.let { excerpt ->
            {
                Text(
                    "„${excerpt.replace('\n', ' ')}”",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    ) {
        if (m.links.isNotEmpty()) MiniButton(stringResource(R.string.hist_15)) { actions.onCheckLink(m.links.first()) }
        when {
            item.senderTrusted -> StatusBadge(StatusVisual(stringResource(R.string.cm_tag_trusted), Icons.Rounded.VerifiedUser, s.safe))
            m.sender != null -> MiniButton(stringResource(R.string.ev_not_scam), accent = false) { actions.onTrustSender(item) }
        }
        val context = androidx.compose.ui.platform.LocalContext.current
        val sms = remember(m.appPackage) { io.github.jack4b.shield.feature.messages.MessageApps.isSms(context, m.appPackage) }
        MoreButton(
            buildList {
                // Bez SMS-a i bez linku nie ma czego zgłosić: 8080 przyjmuje SMS-y, formularz — adresy stron.
                if (sms || m.links.isNotEmpty()) {
                    add(
                        Triple(Icons.Rounded.Campaign, stringResource(R.string.srep_menu)) {
                            actions.onReportScam(io.github.jack4b.shield.feature.security.ScamReport(text = m.excerpt, url = m.links.firstOrNull(), sms = sms))
                        },
                    )
                }
                add(Triple(Icons.Rounded.DeleteOutline, stringResource(R.string.hist_12)) { actions.onDeleteMessage(item) })
            },
        )
    }
}

@Composable
private fun LinkRow(item: LinkItem, actions: HistoryActions) {
    val l = item.link
    val visual = l.verdict.visual()
    TimelineRow(
        timestamp = l.timestamp,
        dot = visual.color.content,
        title = breakableHost(l.host),
        kind = R.string.ev_kind_link,
        reason = listOf(
            l.primaryCode?.let { LinkTexts.title(LinkFinding(it, Severity.INFO, l.primaryDetail)) } ?: LinkTexts.headline(l.verdict),
            if (l.origin == LinkOrigin.SHARE) stringResource(R.string.hist_16) else stringResource(R.string.hist_link_checked_in_app),
        ).joinToString(" · "),
        reasonColor = visual.color.content,
        mono = true,
        extra = {
            Text(
                l.url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        MiniButton(stringResource(R.string.hist_17)) { actions.onCheckLink(l.url) }
        MoreButton(
            listOf(
                Triple(Icons.Rounded.Campaign, stringResource(R.string.srep_menu)) {
                    actions.onReportScam(io.github.jack4b.shield.feature.security.ScamReport(text = null, url = l.url, sms = false))
                },
                Triple(Icons.Rounded.DeleteOutline, stringResource(R.string.hist_12)) { actions.onDeleteLink(item) },
            ),
        )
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

/** Wpis wykrycia skanera (VirusTotal / Kaspersky / Koodous / baza lokalna) z dokładną ścieżką pliku lub pakietem. */
@Composable
private fun ScanAlertHistoryRow(
    alert: io.github.jack4b.shield.data.scan.ScanAlert,
    onDelete: () -> Unit,
) {
    val s = ShieldTheme.status
    val danger = alert.verdict == "DANGEROUS"
    val color = if (danger) s.danger else s.suspicious
    val time = remember(alert.timestamp) {
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(alert.timestamp))
    }
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.padding(Spacing.l),
        ) {
            IconBubble(
                icon = Icons.Rounded.Security,
                container = color.container,
                content = color.onContainer,
                size = 40,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(alert.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    stringResource(if (danger) R.string.scan_alert_tag_danger else R.string.scan_alert_tag_sus),
                    style = MaterialTheme.typography.labelMedium,
                    color = color.content,
                )
                Text(
                    stringResource(if (alert.isApp) R.string.scan_alert_pkg else R.string.scan_alert_path, alert.location),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    alert.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (alert.sha256.isNotBlank()) {
                    Text(
                        "SHA-256: ${alert.sha256.take(16)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_delete))
            }
        }
    }
}

