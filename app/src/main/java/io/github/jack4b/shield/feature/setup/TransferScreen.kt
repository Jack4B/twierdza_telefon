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
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import io.github.jack4b.shield.data.refresh.DownloadProgress
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.settings.UiExperienceMode
import io.github.jack4b.shield.data.shizuku.ShizukuStatus
import io.github.jack4b.shield.feature.adblock.VpnResumeActivity
import io.github.jack4b.shield.feature.calls.CallScreeningRole
import io.github.jack4b.shield.feature.diagnostics.SystemChecks
import io.github.jack4b.shield.feature.messages.NotificationAccess
import io.github.jack4b.shield.ui.components.GroupCard
import io.github.jack4b.shield.ui.components.IconBubble
import io.github.jack4b.shield.ui.components.ListRow
import io.github.jack4b.shield.ui.components.SectionHeader
import io.github.jack4b.shield.ui.components.StatusCard
import io.github.jack4b.shield.ui.components.SwitchRow
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import kotlinx.coroutines.launch

data class TransferUi(
    val setup: PhoneSetup = PhoneSetup(),
    val progress: DownloadProgress = DownloadProgress(),
    val maker: PhoneMaker = PhoneMaker.OTHER,
    /** Kopia właśnie wczytana. Bez niej ten sam ekran prowadzi przez brakujące zgody z Ochrony. */
    val restored: Boolean = false,
    val easy: Boolean = false,
    val shizuku: ShizukuStatus = ShizukuStatus.NotInstalled,
    val busy: Boolean = false,
)

data class TransferActions(
    val onDownload: () -> Unit = {},
    val onDone: () -> Unit = {},
    val onStep: (TransferStep) -> Unit = {},
    val onEasy: (Boolean) -> Unit = {},
    val shizuku: ShizukuCardActions = ShizukuCardActions(),
)

/**
 * Prowadzi przez to, czego Tarczy brakuje na tym telefonie: jeden duży przycisk nadaje kolejne zgody po kolei, a bazy
 * pobierają się obok same. Otwiera się po wczytaniu kopii, ze Startu i z karty na górze Ochrony.
 */
@Composable
fun TransferScreen(onBack: () -> Unit, onDone: () -> Unit, onOpenServices: () -> Unit, onOpenHttps: () -> Unit, onOpenGuard: () -> Unit, onOpenKeepAlive: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val scope = rememberCoroutineScope()
    val settings by c.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
    val progress by c.setupDownloader.progress.collectAsStateWithLifecycle()
    val transfer by c.transferStore.state.collectAsStateWithLifecycle()
    val shizuku by c.shizukuManager.status.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        c.shizukuManager.refresh()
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
    val setup = rememberPhoneSetup(tick) ?: return
    TransferContent(
        ui = TransferUi(setup, progress, remember { PhoneMaker.current() }, transfer.open, settings?.isEasy == true, shizuku, busy),
        onBack = onBack,
        actions = TransferActions(
            onDownload = { c.setupDownloader.start() },
            onDone = {
                val restored = transfer.open
                c.transferStore.finish()
                if (restored) onDone() else onBack()
            },
            onEasy = { easy -> scope.launch { c.settingsRepository.setUiMode(if (easy) UiExperienceMode.EASY else UiExperienceMode.EXPERT) } },
            onStep = { step ->
                when (step) {
                    TransferStep.NOTIFICATIONS ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else BackgroundGuide.openFirst(context, SystemChecks.notificationSettingsIntents(context))
                    TransferStep.CALLS -> runCatching { role.launch(CallScreeningRole.requestIntent(context)) }
                    TransferStep.CONTACTS -> contacts.launch(Manifest.permission.READ_CONTACTS)
                    TransferStep.MESSAGES -> BackgroundGuide.openFirst(context, listOf(NotificationAccess.settingsIntent(context), NotificationAccess.listIntent()))
                    TransferStep.BLOCKER -> BackgroundGuide.openFirst(context, listOf(VpnResumeActivity.intent(context)))
                    TransferStep.GUARD -> onOpenGuard()
                    TransferStep.BACKGROUND -> onOpenKeepAlive()
                    TransferStep.HTTPS -> onOpenHttps()
                    TransferStep.KEYS -> onOpenServices()
                }
            },
            shizuku = shizukuActions(context) { todo ->
                scope.launch {
                    busy = true
                    KeepAlive.apply(context, c.shizukuManager, todo)
                    busy = false
                    tick++
                }
            },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferContent(ui: TransferUi, onBack: () -> Unit, actions: TransferActions) {
    val items = ui.setup.items
    val missing = ui.setup.missing
    val optional = items.filter { it.step.optional }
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
                Text(
                    stringResource(if (ui.restored) R.string.mv_intro else R.string.mv_intro_phone),
                    style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.padding(horizontal = Spacing.xs),
                )
            }
            item { NextCard(missing, TransferSteps.required(items).size, ui, actions) }
            item { SectionHeader(stringResource(R.string.mv_downloads)) }
            item { DownloadCard(ui.setup.plan, ui.progress, actions.onDownload, showWhenDone = true) }
            // Karta Shizuku tylko tam, gdzie już jest: komuś, kto go nie zna, dołożyłaby kolejną rzecz do zrozumienia.
            val todo = TransferSteps.byShizuku(items, ui.setup.keep)
            if (ui.shizuku != ShizukuStatus.NotInstalled && (todo.isNotEmpty() || ui.busy)) {
                item { ShizukuCard(ui.shizuku, todo, ui.maker, ui.busy, actions.shizuku) }
            }
            item { SectionHeader(stringResource(R.string.mv_consents)) }
            item { GroupCard { TransferSteps.required(items).forEach { StepRow(it, ui) { actions.onStep(it.step) } } } }
            if (optional.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.mv_optional)) }
                item { GroupCard { optional.forEach { StepRow(it, ui) { actions.onStep(it.step) } } } }
            }
            if (ui.restored) {
                item { SectionHeader(stringResource(R.string.mode_card_title)) }
                item {
                    GroupCard {
                        SwitchRow(
                            title = stringResource(R.string.mv_simple),
                            subtitle = stringResource(R.string.mv_simple_text),
                            checked = ui.easy,
                            onCheckedChange = actions.onEasy,
                        )
                    }
                }
                item {
                    Text(stringResource(R.string.mv_not_moved), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s))
                }
            }
        }
    }
}

/** Jedna rzecz naraz: co teraz, po co i jeden przycisk. Po powrocie z ustawień sam przechodzi do następnej. */
@Composable
private fun NextCard(missing: List<TransferStep>, total: Int, ui: TransferUi, actions: TransferActions) {
    val s = ShieldTheme.status
    val step = missing.firstOrNull()
    val button = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    if (step == null) {
        StatusCard(Icons.Rounded.CheckCircle, s.safe, stringResource(R.string.mv_all_set), stringResource(R.string.mv_all_set_text)) {
            Button(onClick = actions.onDone, modifier = button) { Text(stringResource(R.string.action_done)) }
        }
        return
    }
    val (icon, text) = stepLook(step, ui)
    StatusCard(icon, s.suspicious, stringResource(R.string.mv_step, total - missing.size + 1, total, stringResource(step.title)), text) {
        if (step == TransferStep.MESSAGES) {
            Text(stringResource(R.string.onb_restricted_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(onClick = { actions.onStep(step) }, modifier = button) { Text(stringResource(stepAction(step))) }
        TextButton(onClick = actions.onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.mv_later)) }
    }
}

private fun stepAction(step: TransferStep): Int = when (step) {
    TransferStep.KEYS, TransferStep.HTTPS, TransferStep.GUARD, TransferStep.BACKGROUND -> R.string.mv_open
    TransferStep.BLOCKER -> R.string.action_enable
    else -> R.string.cg_grant
}

@Composable
private fun stepLook(step: TransferStep, ui: TransferUi): Pair<ImageVector, String> = when (step) {
    TransferStep.NOTIFICATIONS -> Icons.Rounded.Notifications to stringResource(R.string.onb_perm_notifications_text)
    TransferStep.CALLS -> Icons.Rounded.Call to stringResource(R.string.onb_perm_calls_text)
    TransferStep.CONTACTS -> Icons.Rounded.Contacts to stringResource(R.string.mv_contacts_text)
    TransferStep.MESSAGES -> Icons.Rounded.Sms to stringResource(R.string.onb_perm_messages_text)
    TransferStep.BLOCKER -> Icons.Rounded.Block to stringResource(R.string.mv_blocker_text)
    TransferStep.GUARD -> Icons.Rounded.PhoneInTalk to stringResource(R.string.mv_guard_text)
    TransferStep.BACKGROUND -> {
        val open = ui.setup.keep.items.filter { it.ok != true }
        Icons.Rounded.BatteryChargingFull to
            if (open.isEmpty()) stringResource(R.string.ka_row_ok) else stringResource(R.string.ka_row_todo, open.map { stringResource(it.setting.label) }.joinToString(", "))
    }
    TransferStep.HTTPS -> Icons.Rounded.Lock to stringResource(R.string.mv_https_text)
    TransferStep.KEYS -> Icons.Rounded.Key to
        stringResource(R.string.mv_keys_text, ui.setup.plan.missingKeys.distinctBy(ExternalService::keyId).joinToString { it.displayName })
}

@Composable
private fun StepRow(item: TransferItem, ui: TransferUi, onClick: () -> Unit) {
    val s = ShieldTheme.status
    val (icon, text) = stepLook(item.step, ui)
    val done = item.done == true
    ListRow(
        title = stringResource(item.step.title),
        subtitle = text,
        leading = {
            if (item.done == false && !item.step.optional) IconBubble(icon, container = s.suspicious.container, content = s.suspicious.content, size = 40)
            else IconBubble(icon, size = 40)
        },
        trailing = {
            if (done) Icon(Icons.Rounded.CheckCircle, stringResource(R.string.cg_ok), tint = s.safe.content)
            else Text(stringResource(stepAction(item.step)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        },
        modifier = if (done) Modifier else Modifier.clickable(onClick = onClick),
    )
}
