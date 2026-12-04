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
import io.github.jack4b.shield.ui.components.QuickTile
import androidx.compose.material.icons.rounded.MonitorHeart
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
    val onQuickEnableAdblock: (() -> Unit)? = null,
    val onOpenAdblock: () -> Unit = {},
    val onOpenScanner: () -> Unit = {},
    val onOpenRules: () -> Unit = {},
    val onOpenHistory: () -> Unit = {},
)

/**
 * Szybkie akcje (0.32): 4 kwadratowe kafelki w rzędzie — bloker (włącz / wstrzymaj / wznów), zablokuj numer,
 * skanuj aplikacje, Test działania. Przy wąskim ekranie albo dużej czcionce — 2 w rzędzie.
 */
@Composable
fun QuickActions(state: HomeUiState, actions: HomeActions, onSelfTest: () -> Unit = {}) {
    val a = TileAccents
    val paused = state.adblockOn && state.adblockPaused
    val blockerClick = when {
        paused -> actions.onResumeAdblock
        state.adblockOn && !state.adblockLocked -> actions.onPauseAdblock
        !state.adblockOn && !state.adblockStandby && actions.onQuickEnableAdblock != null -> actions.onQuickEnableAdblock
        else -> actions.onOpenAdblock
    }
    val full = state.activeCount == state.availableCount && state.availableCount > 0
    val tiles: List<@Composable (Modifier) -> Unit> = listOf(
        { m ->
            QuickTile(
                icon = when {
                    paused -> Icons.Rounded.PlayCircle
                    state.adblockOn -> Icons.Rounded.PauseCircle
                    else -> Icons.Rounded.Block
                },
                label = stringResource(
                    when {
                        paused -> R.string.qa_short_resume
                        state.adblockOn -> R.string.qa_short_pause
                        state.adblockStandby -> R.string.vpn_standby_short
                        else -> R.string.qa_short_blocker
                    },
                ),
                accent = if (paused || state.adblockStandby) a.warn.content else MaterialTheme.colorScheme.primary,
                onClick = blockerClick,
                modifier = m,
            )
        },
        { m ->
            QuickTile(
                Icons.Rounded.PhoneDisabled, stringResource(R.string.qa_short_block),
                MaterialTheme.colorScheme.primary, actions.onOpenRules, m,
            )
        },
        { m ->
            QuickTile(
                Icons.Rounded.BugReport, stringResource(R.string.qa_short_scan),
                MaterialTheme.colorScheme.primary, actions.onOpenScanner, m,
            )
        },
        { m ->
            QuickTile(
                Icons.Rounded.MonitorHeart, stringResource(R.string.qa_short_test),
                if (full) MaterialTheme.colorScheme.primary else a.warn.content, onSelfTest, m,
            )
        },
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        TileGrid(tiles, columns = if (fits(maxWidth, 340.dp)) 4 else 2)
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
