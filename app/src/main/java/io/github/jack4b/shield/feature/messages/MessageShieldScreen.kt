package io.github.jack4b.shield.feature.messages

import androidx.compose.foundation.background
import io.github.jack4b.shield.ui.components.res
import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import io.github.jack4b.shield.ui.components.breakableHost
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SpeakerNotesOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.data.settings.MessageScope
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageReport
import io.github.jack4b.shield.engine.message.MessageSignal
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupDivider
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusBadge
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.components.visual
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

data class MessageShieldActions(
    val onGrantAccess: () -> Unit = {},
    val onOpenAppInfo: () -> Unit = {},
    val onEnabled: (Boolean) -> Unit = {},
    val onScope: (MessageScope) -> Unit = {},
    val onStoreText: (Boolean) -> Unit = {},
    val onTestInput: (String) -> Unit = {},
    val onRunTest: () -> Unit = {},
    val onOpenRules: () -> Unit = {},
    val onOpenHistory: () -> Unit = {},
    /** Zgłoszenie treści z testera do 8080 / 7726. */
    val onReportScam: () -> Unit = {},
    val onOpenFamily: () -> Unit = {},
    /** Zrzut rozmowy → odczyt tekstu i ta sama ocena. */
    val onScreenshot: () -> Unit = {},
)

@Composable
fun MessageShieldScreen(onBack: () -> Unit, onOpenRules: () -> Unit, onOpenHistory: () -> Unit, testText: String? = null, onOpenScamGuide: () -> Unit = {}, onOpenFamily: () -> Unit = {}, onScreenshot: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appSettings by context.appContainer.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.settings.AppSettings())
    val family by context.appContainer.familyStore.family.collectAsStateWithLifecycle(initialValue = io.github.jack4b.shield.data.family.Family())
    val viewModel: MessageShieldViewModel = viewModel(factory = MessageShieldViewModel.Factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Tekst ze Startu: wpisz do testera i sprawdź od razu (raz — nie po każdym obrocie ekranu).
    androidx.compose.runtime.LaunchedEffect(testText) {
        if (!testText.isNullOrBlank() && state.testInput != testText) {
            viewModel.onTestInput(testText)
            viewModel.runTest()
        }
    }
    val access = rememberMessageAccess()
    var reporting by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (reporting) {
        io.github.jack4b.shield.feature.security.ReportScamDialog(io.github.jack4b.shield.feature.security.ScamReport(text = state.testInput, url = null, sms = true), onDismiss = { reporting = false }, onOpenGuide = onOpenScamGuide)
    }
    MessageShieldContent(
        state = state,
        accessGranted = access.granted,
        onBack = onBack,
        scrollToTester = !testText.isNullOrBlank(),
        easyMode = appSettings.isEasy,
        familyPassword = family.hasPassword,
        actions = MessageShieldActions(
            onGrantAccess = access.openSettings,
            onOpenAppInfo = access.openAppInfo,
            onEnabled = viewModel::setEnabled,
            onScope = viewModel::setScope,
            onStoreText = viewModel::setStoreText,
            onTestInput = viewModel::onTestInput,
            onRunTest = viewModel::runTest,
            onOpenRules = onOpenRules,
            onOpenHistory = onOpenHistory,
            onReportScam = { reporting = true },
            onOpenFamily = onOpenFamily,
            onScreenshot = onScreenshot,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageShieldContent(
    state: MessageShieldUiState,
    accessGranted: Boolean,
    actions: MessageShieldActions,
    onBack: () -> Unit,
    /** Wejście z pola „Sprawdź” na Starcie — przewiń do testera z wynikiem. */
    scrollToTester: Boolean = false,
    easyMode: Boolean = false,
    familyPassword: Boolean = false,
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(scrollToTester) {
        if (scrollToTester) listState.scrollToItem(1)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.onb_feat_messages)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
        ) {
            item { StatusCard(state, accessGranted, actions) }

            item { SectionHeader(stringResource(R.string.msg_1)) }
            item { TesterCard(state, actions, familyPassword) }

            if (!easyMode) {
                item { SectionHeader(stringResource(R.string.msg_what_we_check)) }
                item {
                    GroupCard {
                        GroupItem(Modifier.padding(Spacing.l)) {
                            // Opcje jako wiersze z przełącznikiem radiowym — na wąskim ekranie przyciski segmentowe ucinały etykiety.
                            Column(Modifier.selectableGroup()) {
                                listOf(MessageScope.MESSAGING to stringResource(R.string.msg_scope_messaging), MessageScope.ALL to stringResource(R.string.msg_2)).forEach { (scope, label) ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .selectable(selected = state.scope == scope, role = Role.RadioButton) { actions.onScope(scope) }
                                            .padding(vertical = Spacing.xs),
                                    ) {
                                        RadioButton(selected = state.scope == scope, onClick = null)
                                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = Spacing.m))
                                    }
                                }
                            }
                            Text(
                                when (state.scope) {
                                    MessageScope.MESSAGING -> stringResource(R.string.msg_3)
                                    MessageScope.ALL -> stringResource(R.string.msg_4)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item { SectionHeader(stringResource(R.string.set_privacy)) }
                item {
                    GroupCard {
                        ListRow(
                            title = stringResource(R.string.msg_5),
                            subtitle = stringResource(R.string.msg_6),
                            leading = { IconBubble(Icons.Rounded.CloudOff, size = 40) },
                            trailing = null,
                        )
                        GroupDivider()
                        SwitchRow(
                            title = stringResource(R.string.msg_7),
                            subtitle = if (state.storeText) {
                                stringResource(R.string.msg_8)
                            } else {
                                stringResource(R.string.msg_9)
                            },
                            checked = state.storeText,
                            onCheckedChange = actions.onStoreText,
                            icon = if (state.storeText) Icons.Rounded.Notes else Icons.Rounded.SpeakerNotesOff,
                        )
                    }
                }

                if (accessGranted) {
                    item { SectionHeader(stringResource(R.string.msg_10)) }
                    item {
                        GroupCard {
                            ListRow(
                                title = stringResource(R.string.msg_11),
                                subtitle = stringResource(R.string.msg_12) +
                                    stringResource(R.string.msg_13),
                                leading = { IconBubble(Icons.Rounded.BatteryChargingFull, size = 40) },
                                modifier = Modifier.clickable(onClick = actions.onOpenAppInfo),
                            )
                        }
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.calls_30)) }
            item {
                GroupCard {
                    if (!easyMode) {
                        ListRow(
                            title = stringResource(R.string.msg_14),
                            subtitle = if (state.ruleCount == 0) stringResource(R.string.msg_15) else stringResource(R.string.rules_count, state.ruleCount),
                            leading = { IconBubble(Icons.Rounded.FilterAlt, size = 40) },
                            modifier = Modifier.clickable(onClick = actions.onOpenRules),
                        )
                    }
                    GroupDivider()
                    ListRow(
                        title = stringResource(R.string.msg_16),
                        subtitle = stringResource(R.string.msg_17),
                        leading = { IconBubble(Icons.Rounded.History, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onOpenHistory),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusCard(state: MessageShieldUiState, accessGranted: Boolean, actions: MessageShieldActions) {
    val s = ShieldTheme.status
    val active = accessGranted && state.enabled
    io.github.jack4b.shield.ui.components.ModuleHero(
        stateLabel = stringResource(
            when {
                !accessGranted -> R.string.mh_msgs_access
                active -> R.string.mh_msgs_on
                else -> R.string.mh_off
            },
        ),
        color = when {
            active -> s.safe
            !accessGranted -> s.suspicious
            else -> s.unknown
        },
        title = when {
            !accessGranted -> stringResource(R.string.msg_18)
            active -> stringResource(R.string.msg_19)
            else -> stringResource(R.string.msg_20)
        },
        checked = if (accessGranted) state.enabled else null,
        onCheckedChange = actions.onEnabled,
        switchLabel = stringResource(R.string.module_messages),
        stats = if (accessGranted) listOf(stringResource(R.string.mh_today) to state.flaggedToday.toString()) else emptyList(),
    ) {
        if (!accessGranted) {
            Text(stringResource(R.string.msg_21), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = actions.onGrantAccess, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().height(Spacing.primaryButtonHeight)) {
                Text(stringResource(R.string.msg_22))
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        stringResource(R.string.msg_23) +
                            stringResource(R.string.msg_24),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = actions.onOpenAppInfo) { Text(stringResource(R.string.msg_25)) }
                }
            }
        }
    }
}

@Composable
private fun TesterCard(state: MessageShieldUiState, actions: MessageShieldActions, familyPassword: Boolean) {
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            OutlinedTextField(
                value = state.testInput,
                onValueChange = actions.onTestInput,
                placeholder = { Text(stringResource(R.string.msg_28)) },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = actions.onRunTest,
                enabled = state.testInput.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Rounded.Search, null, Modifier.size(18.dp))
                Text(stringResource(R.string.msg_29))
            }
            TextButton(onClick = actions.onScreenshot, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.msg_from_shot)) }
            state.testReport?.let { r ->
                MessageReportView(r)
                if (r.asksForFamilyPassword) io.github.jack4b.shield.feature.family.FamilyPasswordHint(familyPassword, actions.onOpenFamily)
                if (r.verdict != Verdict.SAFE) {
                    androidx.compose.material3.OutlinedButton(onClick = actions.onReportScam, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.srep_menu))
                    }
                }
            }
        }
    }
}

/** „Mamo, to mój nowy numer”: jedyna sytuacja, w której hasło rodzinne coś rozstrzyga. */
internal val MessageReport.asksForFamilyPassword: Boolean get() = findings.any { it.signal == MessageSignal.FAMILY_NEW_NUMBER }

/** Werdykt wiadomości + powody + linki. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun MessageReportView(report: MessageReport) {
    // Wygląd jak werdykt linku (0.36): kafelek z obramowaniem i gradientem w kolorze stanu zamiast pełnego tła.
    val visual = report.verdict.visual()
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Surface(
        color = surface,
        shape = MaterialTheme.shapes.large,
        border = androidx.compose.foundation.BorderStroke(1.dp, visual.color.content.copy(alpha = 0.35f)),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(androidx.compose.ui.graphics.Brush.linearGradient(0f to visual.color.container.copy(alpha = 0.7f), 0.7f to surface))
                .padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            io.github.jack4b.shield.ui.components.TechLabel(stringResource(R.string.lr_verdict), color = visual.color.content)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Icon(visual.icon, null, Modifier.size(28.dp), tint = visual.color.content)
                Text(MessageTexts.headline(res(), report.verdict), style = MaterialTheme.typography.titleLarge, color = visual.color.content)
            }
            if (report.findings.isEmpty()) {
                Text(stringResource(R.string.msg_30), style = MaterialTheme.typography.bodyMedium)
            }
            report.findings.forEach { f ->
                val strong = f.signal.points >= MessageSignal.ACCOUNT_THREAT.points
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Icon(
                        when {
                            strong -> Icons.Rounded.Error
                            f.signal.points >= MessageSignal.PAYMENT_REQUEST.points -> Icons.Rounded.Warning
                            else -> Icons.Rounded.Info
                        },
                        null,
                        Modifier.size(18.dp).padding(top = 2.dp),
                        tint = if (strong) ShieldTheme.status.danger.content else ShieldTheme.status.suspicious.content,
                    )
                    Column {
                        Text(MessageTexts.title(res(), f.signal), style = MaterialTheme.typography.titleSmall)
                        Text(MessageTexts.description(res(), f.signal, f.detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            report.links.forEach { link ->
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(link.verdict.visual())
                    Text(breakableHost(link.url.unicodeHost), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (report.verdict == Verdict.SAFE && report.links.isNotEmpty()) {
                Text(stringResource(R.string.msg_31), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
