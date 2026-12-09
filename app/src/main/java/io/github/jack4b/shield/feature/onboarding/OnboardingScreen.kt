package io.github.jack4b.shield.feature.onboarding

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.feeds.FeedUpdateResult
import io.github.jack4b.shield.data.settings.UiExperienceMode
import io.github.jack4b.shield.feature.adblock.ShieldVpnService
import io.github.jack4b.shield.feature.calls.rememberCallShieldAccess
import io.github.jack4b.shield.feature.messages.rememberMessageAccess
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.GroupItem
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

/** Stan kroków kreatora (dla zrzutów i testów — bez systemu). */
data class OnboardingState(
    val step: Int = 0,
    val mode: UiExperienceMode = UiExperienceMode.EASY,
    val downloading: Boolean = false,
    val downloaded: Int = 0,
    val downloadError: String? = null,
    val callRole: Boolean = false,
    val callRoleAvailable: Boolean = true,
    val messageAccess: Boolean = false,
    val notifications: Boolean = false,
    val adblock: Boolean = false,
) {
    val totalSteps: Int get() = if (mode == UiExperienceMode.EASY) 3 else 4
    val lastStep: Int get() = totalSteps - 1
}

data class OnboardingActions(
    val onSelectMode: (UiExperienceMode) -> Unit = {},
    val onNext: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onSkip: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onDownload: () -> Unit = {},
    val onCallRole: () -> Unit = {},
    val onMessageAccess: () -> Unit = {},
    val onNotifications: () -> Unit = {},
    val onAdblock: () -> Unit = {},
    val onFinish: (openTest: Boolean, openHelp: Boolean) -> Unit = { _, _ -> },
)

/**
 * Kreator pierwszego uruchomienia z wyborem trybu Łatwy / Ekspert:
 * - Łatwy (3 krótkie kroki): wybór trybu → 1-tap bazy + 3 proste tarcze → Gotowe (z dostępem do Pomocy).
 * - Ekspert (4 kroki): wybór trybu → bazy → pełne uprawnienia → Gotowe (z Testem działania).
 */
@Composable
fun OnboardingScreen(
    onDone: (mode: UiExperienceMode, openTest: Boolean, openHelp: Boolean) -> Unit,
    onRestore: () -> Unit,
) {
    val context = LocalContext.current
    val strings = androidx.compose.ui.platform.LocalResources.current
    val c = context.appContainer
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(0) }
    var modeName by rememberSaveable { mutableStateOf(UiExperienceMode.EASY.name) }
    val mode = runCatching { UiExperienceMode.valueOf(modeName) }.getOrDefault(UiExperienceMode.EASY)
    val lastStep = if (mode == UiExperienceMode.EASY) 2 else 3

    var downloading by remember { mutableStateOf(false) }
    var downloaded by rememberSaveable { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val callAccess = rememberCallShieldAccess(onRoleGranted = { scope.launch { c.settingsRepository.updateCallPolicy { it.copy(enabled = true) } } })
    val messageAccess = rememberMessageAccess()
    var notifications by remember { mutableStateOf(notificationsGranted(context)) }
    var adblockOn by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        notifications = notificationsGranted(context)
        onPauseOrDispose {}
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = it }
    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) startAdblock(context) { adblockOn = true }
    }

    val doDownload = {
        downloading = true; error = null
        scope.launch {
            // Bazy bez klucza — najważniejsze dla Polski. Zgoda = „używaj tej bazy”.
            var ok = 0
            for (src in listOf(FeedSource.CERT_POLSKA, FeedSource.KADHOSTS, FeedSource.HAGEZI)) {
                when (val r = c.feedRepository.update(src, null)) {
                    is FeedUpdateResult.Success -> { ok++; c.settingsRepository.setServiceConsent(src.service, true) }
                    else -> error = strings.getString(R.string.onb_download_failed, src.service.displayName) + ((r as? FeedUpdateResult.Failure)?.message?.let { " ($it)" } ?: "")
                }
            }
            // W trybie Łatwym zapewniamy włączoną ochronę banków i eID domyślnie.
            if (mode == UiExperienceMode.EASY) {
                c.adblockRepository.setExcludeBankingApps(true)
            }
            downloaded = ok
            downloading = false
        }
    }

    OnboardingContent(
        state = OnboardingState(
            step = step.coerceAtMost(lastStep),
            mode = mode,
            downloading = downloading,
            downloaded = downloaded,
            downloadError = error,
            callRole = callAccess.roleHeld,
            callRoleAvailable = callAccess.roleAvailable,
            messageAccess = messageAccess.granted,
            notifications = notifications,
            adblock = adblockOn,
        ),
        actions = OnboardingActions(
            onSelectMode = { chosen -> modeName = chosen.name },
            onNext = { step = (step + 1).coerceAtMost(lastStep) },
            onBack = { step = (step - 1).coerceAtLeast(0) },
            onSkip = { onDone(mode, false, false) },
            onRestore = onRestore,
            onDownload = { doDownload() },
            onCallRole = callAccess.requestRole,
            onMessageAccess = messageAccess.openSettings,
            onNotifications = {
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else notifications = true
            },
            onAdblock = {
                val intent = VpnService.prepare(context)
                if (intent != null) vpnLauncher.launch(intent) else startAdblock(context) { adblockOn = true }
            },
            onFinish = { openTest, openHelp -> onDone(mode, openTest, openHelp) },
        ),
    )
}

private fun startAdblock(context: android.content.Context, done: () -> Unit) {
    val c = context.appContainer
    c.applicationScope.launch {
        val repo = c.adblockRepository
        val s = repo.current()
        s.allLists.filter { it.id in s.lists && it.id !in repo.listStatus.value }.forEach { repo.download(it) }
        repo.setEnabled(true)
        ShieldVpnService.start(context.applicationContext)
    }
    done()
}

private fun notificationsGranted(context: android.content.Context) =
    Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

@Composable
fun OnboardingContent(state: OnboardingState, actions: OnboardingActions) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Postęp: kropki (3 dla Łatwego, 4 dla Eksperta) + „Pomiń”.
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    repeat(state.totalSteps) { i ->
                        Surface(
                            shape = CircleShape,
                            color = if (i <= state.step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.size(if (i == state.step) 24.dp else 8.dp, 8.dp),
                        ) {}
                    }
                }
                if (state.step < state.lastStep) TextButton(onClick = actions.onSkip) { Text(stringResource(R.string.action_skip)) }
            }
            AnimatedContent(state.step, label = "step", modifier = Modifier.weight(1f)) { step ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing.l),
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen, vertical = Spacing.l),
                ) {
                    if (state.mode == UiExperienceMode.EASY) {
                        when (step) {
                            0 -> ChooseMode(state.mode, actions)
                            1 -> EasySetup(state, actions)
                            else -> Ready(state, actions)
                        }
                    } else {
                        when (step) {
                            0 -> ChooseMode(state.mode, actions)
                            1 -> Databases(state, actions)
                            2 -> Protection(state, actions)
                            else -> Ready(state, actions)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(Spacing.screen), horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                if (state.step > 0) TextButton(onClick = actions.onBack) { Text(stringResource(R.string.action_back)) }
                Box(Modifier.weight(1f))
                if (state.step < state.lastStep) {
                    Button(onClick = actions.onNext, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.action_next)) }
                } else {
                    Button(onClick = { actions.onFinish(false, false) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.action_done)) }
                }
            }
        }
    }
}

@Composable
private fun Hero(icon: ImageVector, title: String, text: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.m), modifier = Modifier.fillMaxWidth()) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(84.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(44.dp)) }
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ChooseMode(selected: UiExperienceMode, actions: OnboardingActions) {
    Hero(Icons.Rounded.Shield, stringResource(R.string.onb_mode_title), stringResource(R.string.onb_mode_text))
    ModeChoiceCard(
        icon = Icons.Rounded.AutoFixHigh,
        title = stringResource(R.string.mode_easy_title),
        badge = stringResource(R.string.mode_recommended),
        description = stringResource(R.string.mode_easy_onb_desc),
        selected = selected == UiExperienceMode.EASY,
        onClick = { actions.onSelectMode(UiExperienceMode.EASY) },
    )
    ModeChoiceCard(
        icon = Icons.Rounded.Tune,
        title = stringResource(R.string.mode_expert_title),
        badge = null,
        description = stringResource(R.string.mode_expert_onb_desc),
        selected = selected == UiExperienceMode.EXPERT,
        onClick = { actions.onSelectMode(UiExperienceMode.EXPERT) },
    )
    Text(
        stringResource(R.string.onb_mode_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    TextButton(onClick = actions.onRestore, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.onb_restore)) }
}

@Composable
private fun ModeChoiceCard(
    icon: ImageVector,
    title: String,
    badge: String?,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (selected) scheme.primaryContainer.copy(alpha = 0.45f) else scheme.surfaceContainer,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            verticalAlignment = Alignment.Top,
            modifier = Modifier.padding(Spacing.l),
        ) {
            IconBubble(
                icon,
                container = if (selected) scheme.primary else scheme.surfaceContainerHighest,
                content = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                size = 44,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (badge != null) {
                    Text(badge, style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                }
                Text(description, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            if (selected) {
                Icon(Icons.Rounded.CheckCircle, null, tint = scheme.primary, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun EasySetup(state: OnboardingState, actions: OnboardingActions) {
    Hero(Icons.Rounded.AutoFixHigh, stringResource(R.string.onb_easy_setup_title), stringResource(R.string.onb_easy_setup_text))
    GroupCard {
        GroupItem(Modifier.padding(Spacing.l)) {
            when {
                state.downloading -> {
                    Text(stringResource(R.string.onb_downloading), style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                state.downloaded > 0 -> Done(stringResource(R.string.onb_easy_db_ready))
                else -> Button(onClick = actions.onDownload, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.onb_easy_db_btn))
                }
            }
            state.downloadError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
        PermissionRow(Icons.Rounded.Block, stringResource(R.string.onb_perm_adblock), stringResource(R.string.onb_easy_adblock_text), state.adblock, actions.onAdblock)
        if (state.callRoleAvailable) {
            PermissionRow(Icons.Rounded.Call, stringResource(R.string.onb_feat_calls), stringResource(R.string.onb_perm_calls_text), state.callRole, actions.onCallRole)
        }
        PermissionRow(Icons.Rounded.Sms, stringResource(R.string.onb_feat_messages), stringResource(R.string.onb_perm_messages_text), state.messageAccess, actions.onMessageAccess)
        PermissionRow(Icons.Rounded.Notifications, stringResource(R.string.onb_perm_notifications), stringResource(R.string.onb_perm_notifications_text), state.notifications, actions.onNotifications)
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            IconBubble(icon, size = 40)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Databases(state: OnboardingState, actions: OnboardingActions) {
    Hero(Icons.Rounded.CloudDownload, stringResource(R.string.onb_feeds_title), stringResource(R.string.onb_feeds_text))
    when {
        state.downloading -> {
            Text(stringResource(R.string.onb_downloading), style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        state.downloaded > 0 -> Done(stringResource(R.string.onb_downloaded, state.downloaded))
        else -> Button(onClick = actions.onDownload, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.onb_download)) }
    }
    state.downloadError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Done(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Icon(Icons.Rounded.CheckCircle, null, tint = ShieldTheme.status.safe.content)
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Protection(state: OnboardingState, actions: OnboardingActions) {
    Hero(Icons.Rounded.Shield, stringResource(R.string.onb_enable_title), stringResource(R.string.onb_enable_text))
    GroupCard {
        if (state.callRoleAvailable) PermissionRow(Icons.Rounded.Call, stringResource(R.string.onb_feat_calls), stringResource(R.string.onb_perm_calls_text), state.callRole, actions.onCallRole)
        PermissionRow(Icons.Rounded.Notifications, stringResource(R.string.onb_perm_notifications), stringResource(R.string.onb_perm_notifications_text), state.notifications, actions.onNotifications)
        PermissionRow(Icons.Rounded.Sms, stringResource(R.string.onb_feat_messages), stringResource(R.string.onb_perm_messages_text), state.messageAccess, actions.onMessageAccess)
        PermissionRow(Icons.Rounded.Block, stringResource(R.string.onb_perm_adblock), stringResource(R.string.onb_perm_adblock_text), state.adblock, actions.onAdblock)
    }
    Text(
        stringResource(R.string.onb_restricted_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PermissionRow(icon: ImageVector, title: String, text: String, granted: Boolean, onClick: () -> Unit) {
    GroupItem(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            IconBubble(icon, size = 40)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (granted) Done(stringResource(R.string.state_enabled)) else FilledTonalButton(onClick = onClick) { Text(stringResource(R.string.action_enable)) }
    }
}

@Composable
private fun Ready(state: OnboardingState, actions: OnboardingActions) {
    val count = listOf(true, state.callRole, state.messageAccess, state.adblock).count { it }
    Hero(Icons.Rounded.CheckCircle, stringResource(R.string.onb_done_title), stringResource(R.string.onb_done_text, count))
    GroupCard {
        Feature(Icons.Rounded.Link, stringResource(R.string.onb_tip_fastest), stringResource(R.string.onb_tip_fastest_text))
        Feature(Icons.Rounded.Shield, stringResource(R.string.onb_tip_home), stringResource(R.string.onb_tip_home_text))
        Feature(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.onb_tip_help), stringResource(R.string.onb_tip_help_text))
    }
    if (state.mode == UiExperienceMode.EASY) {
        OutlinedButton(onClick = { actions.onFinish(false, true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.onb_open_help))
        }
    } else {
        OutlinedButton(onClick = { actions.onFinish(true, false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.onb_run_selftest))
        }
    }
}
