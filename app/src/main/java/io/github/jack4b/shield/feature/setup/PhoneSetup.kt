package io.github.jack4b.shield.feature.setup

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jack4b.shield.AppContainer
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.refresh.DownloadPlan
import io.github.jack4b.shield.feature.calls.CallScreeningRole
import io.github.jack4b.shield.feature.calls.Contacts
import io.github.jack4b.shield.feature.diagnostics.SystemChecks
import io.github.jack4b.shield.feature.guard.GuardAccess
import io.github.jack4b.shield.feature.messages.NotificationAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Czego brakuje Tarczy na tym telefonie. Ta sama lista na karcie w Ochronie i na ekranie „Dokończ ustawianie telefonu”. */
data class PhoneSetup(
    val items: List<TransferItem> = emptyList(),
    val plan: DownloadPlan = DownloadPlan(),
    val keep: KeepState = KeepState(),
) {
    val missing: List<TransferStep> get() = TransferSteps.missing(items)
}

/** null, dopóki stan nie jest odczytany. Zmiana [tick] odczytuje go jeszcze raz (np. po powrocie z ustawień systemu). */
@Composable
fun rememberPhoneSetup(tick: Int): PhoneSetup? {
    val context = LocalContext.current
    val c = context.appContainer
    val settings by c.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
    val adblock by c.adblockRepository.settings.collectAsStateWithLifecycle(initialValue = null)
    val vpn by c.adblockRuntime.state.collectAsStateWithLifecycle()
    val plan by remember { c.setupDownloader.plan }.collectAsStateWithLifecycle(initialValue = null)
    val transfer by c.transferStore.state.collectAsStateWithLifecycle()
    val shizuku by c.shizukuManager.status.collectAsStateWithLifecycle()
    var setup by remember { mutableStateOf<PhoneSetup?>(null) }
    LaunchedEffect(tick, settings, adblock, vpn.status, plan, transfer, shizuku) {
        val s = settings ?: return@LaunchedEffect
        val a = adblock ?: return@LaunchedEffect
        val p = plan ?: return@LaunchedEffect
        val blocker = vpn.status == VpnStatus.ON || vpn.status == VpnStatus.STANDBY || vpn.isBankingMode()
        val phone = withContext(Dispatchers.Default) { readPhone(context, c, blocker, s.callGuard, transfer.openedSettings) }
        setup = PhoneSetup(TransferSteps.of(s, a, p.missingKeys, phone), p, phone.keep)
    }
    return setup
}

private suspend fun readPhone(context: Context, c: AppContainer, blocker: Boolean, guard: Boolean, opened: Set<String>) = PhoneState(
    notifications = SystemChecks.notificationsAllowed(context),
    callRoleAvailable = CallScreeningRole.isAvailable(context),
    callRole = CallScreeningRole.isHeld(context),
    contacts = Contacts.hasPermission(context),
    messageAccess = NotificationAccess.isGranted(context),
    blockerRunning = blocker,
    httpsCertificate = runCatching { c.httpsShieldManager.isCaInstalledInSystem() }.getOrDefault(false),
    usageAccess = GuardAccess.usage(context),
    keep = KeepAlive.read(context, c.shizukuManager, popups = guard),
    opened = opened,
)
