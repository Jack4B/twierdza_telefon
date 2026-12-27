package io.github.jack4b.shield.feature.setup

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.refresh.DownloadPlan
import io.github.jack4b.shield.data.refresh.DownloadProgress
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.feature.adblock.VpnResumeActivity
import io.github.jack4b.shield.feature.calls.CallScreeningRole
import io.github.jack4b.shield.feature.calls.Contacts
import io.github.jack4b.shield.feature.diagnostics.SystemChecks
import io.github.jack4b.shield.feature.guard.GuardAccess
import io.github.jack4b.shield.feature.messages.NotificationAccess
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing

data class TransferUi(
    val items: List<TransferItem> = emptyList(),
    val plan: DownloadPlan = DownloadPlan(),
    val progress: DownloadProgress = DownloadProgress(),
    val maker: PhoneMaker = PhoneMaker.OTHER,
)

/**
 * Przenosiny na ten telefon: u góry pobieranie baz i list, pod spodem zgody, których potrzebują moduły włączone
 * w kopii. Otwiera się samo po wczytaniu kopii; można tu też wejść z Ochrona → Kopia zapasowa.
 */
@Composable
fun TransferScreen(onBack: () -> Unit, onDone: () -> Unit, onOpenServices: () -> Unit, onOpenHttps: () -> Unit, onOpenGuard: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val settings by c.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
    val adblock by c.adblockRepository.settings.collectAsStateWithLifecycle(initialValue = null)
    val vpn by c.adblockRuntime.state.collectAsStateWithLifecycle()
    val plan by remember { c.setupDownloader.plan }.collectAsStateWithLifecycle(initialValue = DownloadPlan())
    val progress by c.setupDownloader.progress.collectAsStateWithLifecycle()
    val transfer by c.transferStore.state.collectAsStateWithLifecycle()
    val maker = remember { PhoneMaker.current() }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        tick++
        // Po drugiej odmowie Android nie pokazuje już okna — wtedy zostaje ekran ustawień powiadomień.
        val canAsk = (context as? android.app.Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
        if (!granted && !canAsk) BackgroundGuide.openFirst(context, SystemChecks.notificationSettingsIntents(context))
    }
    val contacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        tick++
        val canAsk = (context as? android.app.Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS) == true
        if (!granted && !canAsk) BackgroundGuide.openFirst(context, listOf(BackgroundGuide.appInfo(context)))
    }
    val phone = remember(tick, vpn.status, transfer) {
        PhoneState(
            notifications = SystemChecks.notificationsAllowed(context),
            callRoleAvailable = CallScreeningRole.isAvailable(context),
            callRole = CallScreeningRole.isHeld(context),
            contacts = Contacts.hasPermission(context),
            messageAccess = NotificationAccess.isGranted(context),
            blockerRunning = vpn.status == VpnStatus.ON || vpn.status == VpnStatus.STANDBY,
            httpsCertificate = runCatching { c.httpsShieldManager.isCaInstalledInSystem() }.getOrDefault(false),
            usageAccess = GuardAccess.usage(context),
            batteryUnrestricted = SystemChecks.ignoringBatteryOptimizations(context),
            autostartOpened = TransferStep.AUTOSTART.name in transfer.openedSettings,
            maker = maker,
        )
    }
    val s: AppSettings = settings ?: return
    val a: AdblockSettings = adblock ?: return
    TransferContent(
        ui = TransferUi(TransferSteps.of(s, a, plan.missingKeys, phone), plan, progress, maker),
        onBack = onBack,
        onDownload = { c.setupDownloader.start() },
        onDone = { c.transferStore.finish(); onDone() },
        onStep = { step ->
            when (step) {
                TransferStep.NOTIFICATIONS ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else BackgroundGuide.openFirst(context, SystemChecks.notificationSettingsIntents(context))
                TransferStep.CALLS -> runCatching { role.launch(CallScreeningRole.requestIntent(context)) }
                TransferStep.CONTACTS -> contacts.launch(Manifest.permission.READ_CONTACTS)
                TransferStep.MESSAGES -> BackgroundGuide.openFirst(context, listOf(NotificationAccess.settingsIntent(context), NotificationAccess.listIntent()))
                TransferStep.BLOCKER -> BackgroundGuide.openFirst(context, listOf(VpnResumeActivity.intent(context)))
                TransferStep.HTTPS -> onOpenHttps()
                TransferStep.GUARD -> onOpenGuard()
                TransferStep.KEYS -> onOpenServices()
                TransferStep.BATTERY -> BackgroundGuide.openFirst(context, SystemChecks.batteryIntents(context))
                TransferStep.AUTOSTART -> if (BackgroundGuide.openFirst(context, BackgroundGuide.autostartIntents(context, maker))) c.transferStore.markOpened(step.name)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferContent(ui: TransferUi, onBack: () -> Unit, onDownload: () -> Unit, onDone: () -> Unit, onStep: (TransferStep) -> Unit) {
    val left = TransferSteps.left(ui.items)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.mv_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                Text(stringResource(R.string.mv_intro), style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.padding(horizontal = Spacing.xs))
            }
            item { SectionHeader(stringResource(R.string.mv_downloads)) }
            item { DownloadCard(ui.plan, ui.progress, onDownload, showWhenDone = true) }
            item { SectionHeader(stringResource(R.string.mv_consents)) }
            item {
                GroupCard { ui.items.forEach { StepRow(it, ui, onClick = { onStep(it.step) }) } }
            }
            if (ui.items.any { it.step == TransferStep.MESSAGES && it.done == false }) {
                item { Text(stringResource(R.string.onb_restricted_hint), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(horizontal = Spacing.xs)) }
            }
            item {
                Text(stringResource(R.string.mv_not_moved), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s))
            }
            item {
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(if (left == 0) stringResource(R.string.action_done) else pluralStringResource(R.plurals.mv_later, left, left))
                }
            }
        }
    }
}

@Composable
private fun StepRow(item: TransferItem, ui: TransferUi, onClick: () -> Unit) {
    val s = ShieldTheme.status
    val (icon, title, text) = when (item.step) {
        TransferStep.NOTIFICATIONS -> Triple(Icons.Rounded.Notifications, R.string.onb_perm_notifications, stringResource(R.string.onb_perm_notifications_text))
        TransferStep.CALLS -> Triple(Icons.Rounded.Call, R.string.module_calls, stringResource(R.string.onb_perm_calls_text))
        TransferStep.CONTACTS -> Triple(Icons.Rounded.Contacts, R.string.mv_contacts, stringResource(R.string.mv_contacts_text))
        TransferStep.MESSAGES -> Triple(Icons.Rounded.Sms, R.string.module_messages, stringResource(R.string.onb_perm_messages_text))
        TransferStep.BLOCKER -> Triple(Icons.Rounded.Block, R.string.onb_perm_adblock, stringResource(R.string.mv_blocker_text))
        TransferStep.HTTPS -> Triple(Icons.Rounded.Lock, R.string.mv_https, stringResource(R.string.mv_https_text))
        TransferStep.GUARD -> Triple(Icons.Rounded.PhoneInTalk, R.string.cg_title, stringResource(R.string.cg_p_usage))
        TransferStep.KEYS -> Triple(Icons.Rounded.Key, R.string.mv_keys, stringResource(R.string.mv_keys_text, ui.plan.missingKeys.distinctBy(ExternalService::keyId).joinToString { it.displayName }))
        TransferStep.BATTERY -> Triple(Icons.Rounded.BatteryChargingFull, R.string.mv_battery, stringResource(R.string.mv_battery_text))
        TransferStep.AUTOSTART -> Triple(Icons.Rounded.RestartAlt, R.string.mv_autostart, stringResource(ui.maker.autostartText ?: R.string.mv_autostart_oplus))
    }
    val done = item.done == true
    val action = when (item.step) {
        TransferStep.KEYS, TransferStep.HTTPS, TransferStep.GUARD, TransferStep.AUTOSTART -> R.string.mv_open
        TransferStep.BLOCKER -> R.string.action_enable
        else -> R.string.cg_grant
    }
    ListRow(
        title = stringResource(title),
        subtitle = if (item.done == null) text + " " + stringResource(R.string.mv_cannot_check) else text,
        leading = {
            if (item.done == false) IconBubble(icon, container = s.suspicious.container, content = s.suspicious.content, size = 40)
            else IconBubble(icon, size = 40)
        },
        trailing = {
            if (done) Icon(Icons.Rounded.CheckCircle, stringResource(R.string.cg_ok), tint = s.safe.content)
            else Text(stringResource(action), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        },
        modifier = if (done) Modifier else Modifier.clickable(onClick = onClick),
    )
}
