package io.github.jack4b.shield.feature.guard

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.engine.call.GuardTarget
import io.github.jack4b.shield.feature.calls.CallScreeningRole
import io.github.jack4b.shield.feature.diagnostics.SystemChecks
import io.github.jack4b.shield.feature.messages.NotificationAccess
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.ModuleHero
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

/** Stan strażnika: [ready] = naprawdę ostrzeże. [background] = Tarcza działa w tle, więc system jej nie uśpi w rozmowie. */
data class GuardUi(
    val enabled: Boolean = false,
    val role: Boolean = false,
    val usage: Boolean = false,
    val overlay: Boolean = false,
    val hangUp: Boolean = false,
    val notifications: Boolean = false,
    val background: Boolean = false,
) {
    val ready: Boolean get() = enabled && role && usage && (overlay || notifications)
}

data class GuardActions(
    val onBack: () -> Unit = {},
    val onEnabled: (Boolean) -> Unit = {},
    val onRole: () -> Unit = {},
    val onUsage: () -> Unit = {},
    val onOverlay: () -> Unit = {},
    val onHangUp: () -> Unit = {},
    val onNotifications: () -> Unit = {},
    val onBackground: () -> Unit = {},
    val onDemo: () -> Unit = {},
)

@Composable
fun CallGuardScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val scope = rememberCoroutineScope()
    val settings by c.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val vpn by c.adblockRuntime.state.collectAsStateWithLifecycle()
    var tick by remember { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    fun launchFirst(intents: List<Intent>) = intents.firstOrNull { runCatching { context.startActivity(it) }.isSuccess }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    val ui = remember(tick, settings, vpn.status) {
        GuardUi(
            enabled = settings.callGuard,
            role = CallScreeningRole.isHeld(context),
            usage = GuardAccess.usage(context),
            overlay = GuardAccess.overlay(context),
            hangUp = GuardAccess.hangUp(context),
            notifications = SystemChecks.notificationsAllowed(context),
            background = vpn.status == VpnStatus.ON || NotificationAccess.isGranted(context) || SystemChecks.ignoringBatteryOptimizations(context),
        )
    }
    CallGuardSettings(
        ui,
        GuardActions(
            onBack = onBack,
            onEnabled = { on ->
                scope.launch { c.settingsRepository.setCallGuard(on) }
                if (on && !ui.usage) launchFirst(GuardAccess.usageIntents(context))
            },
            onRole = { runCatching { role.launch(CallScreeningRole.requestIntent(context)) } },
            onUsage = { launchFirst(GuardAccess.usageIntents(context)) },
            onOverlay = { launchFirst(GuardAccess.overlayIntents(context)) },
            onHangUp = { permission.launch(Manifest.permission.ANSWER_PHONE_CALLS) },
            onNotifications = { launchFirst(SystemChecks.notificationSettingsIntents(context)) },
            onBackground = { launchFirst(SystemChecks.batteryIntents(context)) },
            onDemo = {
                context.startActivity(
                    CallGuardActivity.intent(context, "+48221234567", context.getString(R.string.cg_demo_app), GuardTarget.BANK, demo = true),
                )
            },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CallGuardSettings(ui: GuardUi, actions: GuardActions) {
    val s = ShieldTheme.status
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cg_title)) },
                navigationIcon = { IconButton(onClick = actions.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                ModuleHero(
                    stateLabel = stringResource(
                        when {
                            !ui.enabled -> R.string.cg_state_off
                            ui.ready -> R.string.cg_state_on
                            else -> R.string.cg_state_setup
                        },
                    ),
                    color = if (ui.ready) s.safe else if (ui.enabled) s.suspicious else s.unknown,
                    title = stringResource(R.string.cg_title),
                    checked = ui.enabled,
                    onCheckedChange = actions.onEnabled,
                    stats = emptyList(),
                    switchLabel = stringResource(R.string.cg_title),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        Text(stringResource(R.string.cg_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FilledTonalButton(onClick = actions.onDemo, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.cg_demo)) }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.cg_needs)) }
            item {
                GroupCard {
                    Need(Icons.Rounded.CallEnd, R.string.cg_p_role, R.string.cg_p_role_sub, ui.role, true, actions.onRole)
                    Need(Icons.Rounded.Visibility, R.string.cg_p_usage, R.string.cg_p_usage_sub, ui.usage, true, actions.onUsage)
                    Need(Icons.Rounded.Notifications, R.string.cg_p_notif, R.string.cg_p_notif_sub, ui.notifications, !ui.overlay, actions.onNotifications)
                }
            }
            item { SectionHeader(stringResource(R.string.cg_better)) }
            item {
                GroupCard {
                    Need(Icons.Rounded.Fullscreen, R.string.cg_p_overlay, R.string.cg_p_overlay_sub, ui.overlay, false, actions.onOverlay)
                    Need(Icons.Rounded.CallEnd, R.string.cg_p_hang, R.string.cg_p_hang_sub, ui.hangUp, false, actions.onHangUp)
                    Need(Icons.Rounded.Memory, R.string.cg_p_bg, R.string.cg_p_bg_sub, ui.background, false, actions.onBackground)
                }
            }
            item {
                Text(
                    stringResource(R.string.cg_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = Spacing.s),
                )
            }
        }
    }
}

@Composable
private fun Need(icon: ImageVector, title: Int, sub: Int, ok: Boolean, required: Boolean, onGrant: () -> Unit) {
    val s = ShieldTheme.status
    val okText = stringResource(R.string.cg_ok)
    ListRow(
        title = stringResource(title),
        subtitle = stringResource(sub),
        leading = {
            if (!ok && required) IconBubble(icon, container = s.suspicious.container, content = s.suspicious.content, size = 40)
            else IconBubble(icon, size = 40)
        },
        trailing = {
            if (ok) Icon(Icons.Rounded.CheckCircle, okText, tint = s.safe.content)
            else Text(stringResource(R.string.cg_grant), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        },
        modifier = if (ok) Modifier else Modifier.clickable(onClick = onGrant),
    )
}
