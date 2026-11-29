package io.github.jack4b.shield.feature.settings

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.refresh.WeeklySummary
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

data class NotificationActions(
    val onCalls: (Boolean) -> Unit = {},
    val onNewApps: (Boolean) -> Unit = {},
    val onAdblockStats: (Boolean) -> Unit = {},
    val onWeekly: (Boolean) -> Unit = {},
    val onPreviewWeekly: () -> Unit = {},
    val onSystemSettings: () -> Unit = {},
)

@Composable
fun NotificationsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val settings by c.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val ad by c.adblockRepository.settings.collectAsStateWithLifecycle(initialValue = AdblockSettings())
    val scope = rememberCoroutineScope()
    NotificationsContent(
        settings = settings,
        adblock = ad,
        onBack = onBack,
        actions = NotificationActions(
            onCalls = { scope.launch { c.settingsRepository.setCallNotifications(it) } },
            onNewApps = { scope.launch { c.settingsRepository.setScanNewApps(it) } },
            onAdblockStats = { scope.launch { c.adblockRepository.setNotificationStats(it) } },
            onWeekly = { scope.launch { c.settingsRepository.setWeeklySummary(it) } },
            onPreviewWeekly = { c.applicationScope.launch { WeeklySummary.maybePost(context.applicationContext, force = true) } },
            onSystemSettings = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
            },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsContent(settings: AppSettings, adblock: AdblockSettings, actions: NotificationActions, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.onb_perm_notifications)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, androidx.compose.ui.res.stringResource(io.github.jack4b.shield.R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                Text(
                    stringResource(R.string.notif_1),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs),
                )
            }
            item { SectionHeader(stringResource(R.string.set_protection)) }
            item {
                GroupCard {
                    SwitchRow(stringResource(R.string.notif_2), settings.callNotifications, actions.onCalls, "Z przyciskiem „Odblokuj”", Icons.Rounded.Call)
                    ListRow(
                        title = stringResource(R.string.notif_3),
                        subtitle = stringResource(R.string.notif_4),
                        leading = { IconBubble(Icons.Rounded.Sms, size = 40) },
                        trailing = null,
                    )
                    SwitchRow(stringResource(R.string.notif_5), settings.scanNewApps, actions.onNewApps, stringResource(R.string.notif_6), Icons.Rounded.BugReport)
                    SwitchRow(stringResource(R.string.notif_7), adblock.notificationStats, actions.onAdblockStats, stringResource(R.string.notif_8), Icons.Rounded.Block)
                }
            }
            item { SectionHeader(stringResource(R.string.notif_9)) }
            item {
                GroupCard {
                    SwitchRow(stringResource(R.string.notif_10), settings.weeklySummary, actions.onWeekly, stringResource(R.string.notif_11), Icons.Rounded.Insights)
                    ListRow(
                        title = stringResource(R.string.notif_12),
                        subtitle = stringResource(R.string.notif_13),
                        leading = { IconBubble(Icons.Rounded.Notifications, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onPreviewWeekly),
                    )
                }
            }
            item {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.notif_14),
                        subtitle = stringResource(R.string.notif_15),
                        leading = { IconBubble(Icons.Rounded.Notifications, size = 40) },
                        modifier = Modifier.clickable(onClick = actions.onSystemSettings),
                    )
                }
            }
        }
    }
}
