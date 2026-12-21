package io.github.jack4b.shield.feature.help

import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.data.settings.UiExperienceMode
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

private data class HelpTopic(
    val id: String,
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val summary: Int,
    @StringRes val body: Int,
)

private val HELP_TOPICS = listOf(
    HelpTopic(
        id = "modes",
        icon = Icons.Rounded.Tune,
        title = R.string.help_t_modes,
        summary = R.string.help_t_modes_sub,
        body = R.string.help_t_modes_body,
    ),
    HelpTopic(
        id = "modules",
        icon = Icons.Rounded.Shield,
        title = R.string.help_t_modules,
        summary = R.string.help_t_modules_sub,
        body = R.string.help_t_modules_body,
    ),
    HelpTopic(
        id = "vpn",
        icon = Icons.Rounded.VpnKey,
        title = R.string.help_t_vpn,
        summary = R.string.help_t_vpn_sub,
        body = R.string.help_t_vpn_body,
    ),
    HelpTopic(
        id = "troubleshoot",
        icon = Icons.Rounded.Build,
        title = R.string.help_t_fix,
        summary = R.string.help_t_fix_sub,
        body = R.string.help_t_fix_body,
    ),
    HelpTopic(
        id = "scam",
        icon = Icons.Rounded.ReportProblem,
        title = R.string.help_t_scam,
        summary = R.string.help_t_scam_sub,
        body = R.string.help_t_scam_body,
    ),
    HelpTopic(
        id = "banking",
        icon = Icons.Rounded.AccountBalance,
        title = R.string.help_t_bank,
        summary = R.string.help_t_bank_sub,
        body = R.string.help_t_bank_body,
    ),
    HelpTopic(
        id = "privacy",
        icon = Icons.Rounded.Lock,
        title = R.string.help_t_privacy,
        summary = R.string.help_t_privacy_sub,
        body = R.string.help_t_privacy_body,
    ),
)

@Composable
fun HelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = context.appContainer.settingsRepository
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()
    HelpContent(
        uiMode = settings.uiMode,
        onToggleMode = { next -> scope.launch { repo.setUiMode(next) } },
        onRestartOnboarding = { scope.launch { repo.setOnboardingDone(false) } },
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpContent(
    uiMode: UiExperienceMode,
    onToggleMode: (UiExperienceMode) -> Unit,
    onRestartOnboarding: () -> Unit,
    onBack: () -> Unit,
) {
    var expandedId by rememberSaveable { mutableStateOf("modes") }
    val isEasy = uiMode == UiExperienceMode.EASY
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.help_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                val scheme = MaterialTheme.colorScheme
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = scheme.surfaceContainer,
                    border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(Spacing.s),
                        modifier = Modifier.padding(Spacing.l),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                        ) {
                            IconBubble(
                                if (isEasy) Icons.Rounded.AutoFixHigh else Icons.Rounded.Tune,
                                container = scheme.primaryContainer,
                                content = scheme.primary,
                                size = 44,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    stringResource(if (isEasy) R.string.mode_active_easy else R.string.mode_active_expert),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    stringResource(if (isEasy) R.string.mode_easy_desc else R.string.mode_expert_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = { onToggleMode(if (isEasy) UiExperienceMode.EXPERT else UiExperienceMode.EASY) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(if (isEasy) R.string.mode_switch_to_expert else R.string.mode_switch_to_easy))
                        }
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.help_faq_header)) }

            items(HELP_TOPICS, key = { it.id }) { topic ->
                val open = expandedId == topic.id
                HelpTopicCard(
                    topic = topic,
                    expanded = open,
                    onClick = { expandedId = if (open) "" else topic.id },
                )
            }

            item { SectionHeader(stringResource(R.string.help_wizard_header)) }
            item {
                GroupCard {
                    GroupItem(Modifier.padding(Spacing.l)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                        ) {
                            IconBubble(Icons.AutoMirrored.Rounded.HelpOutline, size = 40)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(stringResource(R.string.help_wizard_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.help_wizard_sub),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onRestartOnboarding,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.padding(end = Spacing.xs))
                            Text(stringResource(R.string.help_wizard_btn))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HelpTopicCard(topic: HelpTopic, expanded: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, if (expanded) scheme.primary.copy(alpha = 0.4f) else scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.clickable(onClick = onClick).padding(Spacing.l),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                IconBubble(
                    topic.icon,
                    container = if (expanded) scheme.primaryContainer else scheme.surfaceContainerHighest,
                    content = if (expanded) scheme.primary else scheme.onSurfaceVariant,
                    size = 40,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(topic.title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(topic.summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = ShieldTheme.muted,
                )
            }
            if (expanded) {
                Text(
                    stringResource(topic.body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
            }
        }
    }
}
