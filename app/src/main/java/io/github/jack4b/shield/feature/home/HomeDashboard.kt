package io.github.jack4b.shield.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PhoneDisabled
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import io.github.jack4b.shield.ui.components.fits
import io.github.jack4b.shield.ui.components.TileGrid
import io.github.jack4b.shield.ui.components.TileAccents
import io.github.jack4b.shield.ui.components.ActionTile
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jack4b.shield.R
import io.github.jack4b.shield.feature.calls.CallTexts
import io.github.jack4b.shield.feature.history.timeLabel
import io.github.jack4b.shield.feature.links.LinkTexts
import io.github.jack4b.shield.feature.messages.MessageTexts
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.breakableHost
import io.github.jack4b.shield.ui.components.res
import io.github.jack4b.shield.ui.components.segmentBackground
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import io.github.jack4b.shield.ui.theme.StatusColor

data class HomeActions(
    val onScanQr: () -> Unit = {},
    val onPauseAdblock: () -> Unit = {},
    val onResumeAdblock: () -> Unit = {},
    val onOpenAdblock: () -> Unit = {},
    val onOpenScanner: () -> Unit = {},
    val onOpenRules: () -> Unit = {},
    val onOpenHistory: () -> Unit = {},
    val onOpenLinks: () -> Unit = {},
    val onOpenCalls: () -> Unit = {},
    val onOpenMessages: () -> Unit = {},
    val onLinkToggle: (Boolean) -> Unit = {},
    val onCallToggle: (Boolean) -> Unit = {},
    val onSetupCalls: () -> Unit = {},
    val onMessageToggle: (Boolean) -> Unit = {},
    val onSetupMessages: () -> Unit = {},
)

/**
 * Szybkie akcje (0.25): siatka kolorowych kafelków 2 kolumny (3 na szerokim ekranie) — każdy z krótkim
 * stanem na żywo (zablokowane dziś, sygnatury, zatrzymane). Bloker: wstrzymaj / wznów / włącz.
 */
@Composable
fun QuickActions(state: HomeUiState, actions: HomeActions, onSelfTest: () -> Unit = {}) {
    val a = TileAccents
    val blockerTitle = when {
        state.adblockOn && state.adblockPaused -> R.string.qa_resume
        state.adblockOn -> R.string.qa_pause
        else -> R.string.qa_enable_blocker
    }
    val blockerClick = when {
        state.adblockOn && state.adblockPaused -> actions.onResumeAdblock
        state.adblockOn && !state.adblockLocked -> actions.onPauseAdblock
        else -> actions.onOpenAdblock
    }
    val stoppedToday = state.blockedToday + state.flaggedToday
    val full = state.activeCount == state.availableCount && state.availableCount > 0
    val tiles: List<@Composable (Modifier) -> Unit> = listOf(
        { m ->
            ActionTile(
                icon = when {
                    state.adblockOn && state.adblockPaused -> Icons.Rounded.PlayCircle
                    state.adblockOn -> Icons.Rounded.PauseCircle
                    else -> Icons.Rounded.Block
                },
                title = stringResource(blockerTitle),
                subtitle = when {
                    state.adblockOn && state.adblockPaused -> stringResource(R.string.mod_adblock_paused)
                    state.adblockOn -> stringResource(R.string.mod_adblock_on, compact(state.adblockBlockedToday))
                    else -> stringResource(R.string.qa_blocker_sub)
                },
                accent = when {
                    state.adblockOn && state.adblockPaused -> a.warn
                    state.adblockOn -> a.safe
                    else -> a.neutral
                },
                onClick = blockerClick,
                modifier = m,
            )
        },
        { m -> ActionTile(Icons.Rounded.Dialpad, stringResource(R.string.qa_block_number), stringResource(R.string.qa_block_number_sub), a.primary, actions.onOpenRules, m) },
        { m ->
            ActionTile(
                Icons.Rounded.BugReport, stringResource(R.string.qa_scan),
                if (state.signatures > 0) stringResource(R.string.mod_scanner_sigs, compact(state.signatures)) else stringResource(R.string.mod_scanner_setup),
                a.tertiary, actions.onOpenScanner, m,
            )
        },
        { m -> ActionTile(Icons.Rounded.QrCodeScanner, stringResource(R.string.qa_qr), stringResource(R.string.qa_qr_sub), a.secondary, actions.onScanQr, m) },
        { m ->
            ActionTile(
                Icons.Rounded.History, stringResource(R.string.nav_history), stringResource(R.string.qa_history_sub, stoppedToday),
                if (stoppedToday > 0) a.danger else a.neutral, actions.onOpenHistory, m,
            )
        },
        { m ->
            ActionTile(
                Icons.Rounded.TaskAlt, stringResource(R.string.home_selftest),
                stringResource(if (full) R.string.qa_selftest_ok else R.string.qa_selftest_fix),
                if (full) a.safe else a.warn, onSelfTest, m,
            )
        },
    )
    TileGrid(tiles, columns = 2, wideColumns = 3, wideColumnsFrom = 600.dp)
}

/** Moduły z przełącznikami — włączanie bez wchodzenia w ekran modułu; wiersz prowadzi do szczegółów. */
@Composable
fun ModulesCard(state: HomeUiState, actions: HomeActions) {
    GroupCard {
        ModuleRow(
            icon = Icons.Rounded.Link,
            title = stringResource(R.string.module_links),
            detail = if (state.feedEntries > 0) stringResource(R.string.mod_links_db, compact(state.feedEntries)) else stringResource(R.string.mod_links_heur),
            status = state.linkShield,
            onClick = actions.onOpenLinks,
            trailing = { Switch(checked = state.linkShieldEnabled, onCheckedChange = actions.onLinkToggle) },
        )
        ModuleRow(
            icon = Icons.Rounded.Call,
            title = stringResource(R.string.module_calls),
            detail = if (state.callShield == ModuleStatus.NEEDS_SETUP) stringResource(R.string.mod_calls_setup) else stringResource(R.string.mod_calls_today, state.blockedToday),
            status = state.callShield,
            onClick = actions.onOpenCalls,
            trailing = {
                if (state.callShield == ModuleStatus.NEEDS_SETUP) FilledTonalButton(onClick = actions.onSetupCalls) { Text(stringResource(R.string.action_enable)) }
                else Switch(checked = state.callShieldEnabled, onCheckedChange = actions.onCallToggle)
            },
        )
        ModuleRow(
            icon = Icons.Rounded.Sms,
            title = stringResource(R.string.module_messages),
            detail = if (state.messageShield == ModuleStatus.NEEDS_SETUP) stringResource(R.string.mod_msgs_setup) else stringResource(R.string.mod_msgs_today, state.flaggedToday),
            status = state.messageShield,
            onClick = actions.onOpenMessages,
            trailing = {
                if (state.messageShield == ModuleStatus.NEEDS_SETUP) FilledTonalButton(onClick = actions.onSetupMessages) { Text(stringResource(R.string.action_enable)) }
                else Switch(checked = state.messageShieldEnabled, onCheckedChange = actions.onMessageToggle)
            },
        )
        ModuleRow(
            icon = Icons.Rounded.BugReport,
            title = stringResource(R.string.module_scanner),
            detail = if (state.signatures > 0) stringResource(R.string.mod_scanner_sigs, compact(state.signatures)) else stringResource(R.string.mod_scanner_setup),
            status = state.scanner,
            onClick = actions.onOpenScanner,
        )
        ModuleRow(
            icon = Icons.Rounded.Block,
            title = stringResource(R.string.module_adblock),
            detail = when {
                state.adblockOn && state.adblockPaused -> stringResource(R.string.mod_adblock_paused)
                state.adblockOn -> stringResource(R.string.mod_adblock_on, compact(state.adblockBlockedToday))
                else -> stringResource(R.string.mod_off)
            },
            status = when {
                state.adblockOn && !state.adblockPaused -> ModuleStatus.ACTIVE
                else -> ModuleStatus.OFF
            },
            onClick = actions.onOpenAdblock,
            neutralOff = true,
        )
    }
}

@Composable
private fun ModuleRow(
    icon: ImageVector,
    title: String,
    detail: String,
    status: ModuleStatus,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    neutralOff: Boolean = false,
) {
    val s = ShieldTheme.status
    val color: StatusColor = when (status) {
        ModuleStatus.ACTIVE -> s.safe
        ModuleStatus.OFF -> if (neutralOff) s.unknown else s.suspicious
        ModuleStatus.NEEDS_SETUP -> s.suspicious
        ModuleStatus.COMING_SOON -> s.unknown
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        modifier = Modifier
            .fillMaxWidth()
            .segmentBackground()
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = Spacing.l, vertical = Spacing.m),
    ) {
        IconBubble(icon, container = color.container, content = color.onContainer, size = 40)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke() ?: Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Ostatnio zatrzymane: 3 najnowsze wpisy z Historii (połączenia, wiadomości, linki). */
@Composable
fun RecentCard(items: List<RecentItem>, onOpenHistory: () -> Unit) {
    val s = ShieldTheme.status
    GroupCard {
        items.forEach { item ->
            val (icon, color, title, subtitle) = when (item) {
                is RecentItem.Call -> Quad(
                    Icons.Rounded.Call, s.danger,
                    CallTexts.number(res(), item.call.number),
                    CallTexts.reason(res(), item.call),
                )
                is RecentItem.Message -> Quad(
                    Icons.Rounded.Sms, s.suspicious,
                    item.message.sender ?: item.message.appLabel ?: stringResource(R.string.hist_13),
                    item.message.signals.firstOrNull()?.let { MessageTexts.title(res(), it) } ?: MessageTexts.headline(res(), item.message.verdict),
                )
                is RecentItem.Link -> Quad(
                    Icons.Rounded.Link, s.danger,
                    breakableHost(item.link.host),
                    item.link.primaryCode?.let { LinkTexts.title(io.github.jack4b.shield.engine.link.LinkFinding(it, io.github.jack4b.shield.engine.link.Severity.INFO, item.link.primaryDetail)) }
                        ?: LinkTexts.headline(item.link.verdict),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.fillMaxWidth().segmentBackground().clickable(onClick = onOpenHistory).padding(horizontal = Spacing.l, vertical = Spacing.m),
            ) {
                IconBubble(icon, container = color.container, content = color.onContainer, size = 36)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    Text("$subtitle · ${timeLabel(item.timestamp)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
