package io.github.jack4b.shield.feature.settings

import android.app.KeyguardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.NetworkProtections
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.data.wireguard.WireGuardSettings
import io.github.jack4b.shield.feature.adblock.AdblockUiState
import io.github.jack4b.shield.feature.adblock.AdblockViewModel
import io.github.jack4b.shield.feature.adblock.rememberAdblockActions
import io.github.jack4b.shield.feature.wireguard.WgQuick
import io.github.jack4b.shield.feature.wireguard.WireGuardControl
import kotlinx.coroutines.launch

/** Przełączniki dostępne poza swoim ekranem: na kafelkach Ochrony i w wynikach wyszukiwania. */
enum class SettingToggle {
    ADBLOCK, LINKS, CALLS, MESSAGES, SCAN_NEW,
    FEEDS, FRESH_DOMAINS, ANOMALY, HIDDEN_TRACKERS, BROWSER_DOH, FULL_FIREWALL, OPEN_WIFI, LOCAL_NETWORK, NEW_APPS,
    STRICT_DNS, BANKS, AUTOSTART, AMOLED, HIDE_RECENTS, APP_LOCK, CALL_GUARD, WIREGUARD, AUTO_UPDATE,
}

/** Bieżące wartości. Brak klucza = przełącznika nie da się teraz użyć (np. zapora wymagana przez czyszczenie stron). */
internal fun toggleValues(app: AppSettings, ad: AdblockSettings, blockerOn: Boolean, wireGuard: WgQuick = WgQuick.NO_SERVER): Map<SettingToggle, Boolean> = buildMap {
    val p = NetworkProtections.of(ad)
    put(SettingToggle.ADBLOCK, blockerOn)
    put(SettingToggle.LINKS, app.linkShieldEnabled)
    put(SettingToggle.CALLS, app.callPolicy.enabled)
    put(SettingToggle.MESSAGES, app.messageShieldEnabled)
    put(SettingToggle.SCAN_NEW, app.scanNewApps)
    put(SettingToggle.FEEDS, p.securityFeeds)
    put(SettingToggle.FRESH_DOMAINS, p.freshDomains)
    put(SettingToggle.ANOMALY, p.anomalyGuard)
    put(SettingToggle.HIDDEN_TRACKERS, p.hiddenTrackers)
    put(SettingToggle.BROWSER_DOH, p.browserDoh)
    if (!(ad.httpsFiltering && p.fullFirewall)) put(SettingToggle.FULL_FIREWALL, p.fullFirewall)
    put(SettingToggle.OPEN_WIFI, p.openWifi)
    put(SettingToggle.LOCAL_NETWORK, p.localNetwork)
    put(SettingToggle.NEW_APPS, p.blockNewApps)
    if (ad.isDnsEncryptedEffective) put(SettingToggle.STRICT_DNS, ad.strictEncryptedDns)
    put(SettingToggle.BANKS, ad.excludeBankingApps)
    put(SettingToggle.AUTOSTART, ad.autostart)
    put(SettingToggle.AMOLED, app.amoledBlack)
    put(SettingToggle.HIDE_RECENTS, app.hideRecents)
    put(SettingToggle.APP_LOCK, app.appLockEnabled)
    put(SettingToggle.AUTO_UPDATE, app.autoUpdate)
    // Bez wybranego serwera nie ma czego włączać — wynik prowadzi do listy serwerów.
    if (wireGuard != WgQuick.NO_SERVER) put(SettingToggle.WIREGUARD, wireGuard.running)
    // Bez dostępu do użycia przełącznik nic by nie dał — wtedy wynik prowadzi do ekranu ze zgodami.
    if (app.callGuard) put(SettingToggle.CALL_GUARD, true)
}

internal data class ToggleState(
    val app: AppSettings,
    val adblock: AdblockUiState,
    val values: Map<SettingToggle, Boolean>,
    val onToggle: (SettingToggle, Boolean) -> Unit,
)

/** Jedno miejsce, które wie, jak zmienić każde ustawienie — z PIN-em trybu rodzinnego i zgodą na VPN tam, gdzie trzeba. */
@Composable
internal fun rememberToggles(): ToggleState {
    val context = LocalContext.current
    val c = context.appContainer
    val scope = rememberCoroutineScope()
    val vm: AdblockViewModel = viewModel(factory = AdblockViewModel.Factory)
    val ad by vm.uiState.collectAsStateWithLifecycle()
    val app by c.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val wg by c.wireGuardStore.settings.collectAsStateWithLifecycle(initialValue = WireGuardSettings())
    val actions = rememberAdblockActions(vm, ad)
    val repo = c.settingsRepository
    // Czuwanie i tryb bankowy to wciąż „włączony” bloker: sam wróci, więc przełącznik nie udaje, że jest wyłączony.
    val blockerOn = ad.vpn.status == VpnStatus.ON || ad.vpn.status == VpnStatus.STANDBY || ad.vpn.isBankingMode()
    return ToggleState(app, ad, toggleValues(app, ad.settings, blockerOn, WgQuick.of(wg, ad.vpn))) { t, on ->
        when (t) {
            SettingToggle.ADBLOCK -> if (on) actions.onEnable() else actions.onDisable()
            SettingToggle.LINKS -> scope.launch { c.linkShieldToggle.setEnabled(on) }
            SettingToggle.CALLS -> scope.launch { repo.updateCallPolicy { it.copy(enabled = on) } }
            SettingToggle.MESSAGES -> scope.launch { repo.setMessageShieldEnabled(on) }
            SettingToggle.SCAN_NEW -> scope.launch { repo.setScanNewApps(on) }
            SettingToggle.FEEDS -> actions.onSecurity(on)
            SettingToggle.FRESH_DOMAINS -> actions.onNrdEnabled(on)
            SettingToggle.ANOMALY -> actions.onAnomalyGuard(on)
            SettingToggle.HIDDEN_TRACKERS -> actions.onCnameUncloaking(on)
            SettingToggle.BROWSER_DOH -> actions.onBlockBrowserDoh(on)
            SettingToggle.FULL_FIREWALL -> actions.onFullFirewall(on)
            SettingToggle.OPEN_WIFI -> actions.onPublicWifiGuard(on)
            SettingToggle.LOCAL_NETWORK -> actions.onDnsRebindingGuard(on)
            SettingToggle.NEW_APPS -> actions.onBlockNewApps(on)
            SettingToggle.STRICT_DNS -> actions.onStrictDns(on)
            SettingToggle.BANKS -> actions.onExcludeBankingApps(on)
            SettingToggle.AUTOSTART -> actions.onAutostart(on)
            SettingToggle.AMOLED -> scope.launch { repo.setAmoledBlack(on) }
            SettingToggle.CALL_GUARD -> scope.launch { repo.setCallGuard(on) }
            SettingToggle.WIREGUARD -> if (on) WireGuardControl.connect(context) else WireGuardControl.disconnect(context)
            SettingToggle.AUTO_UPDATE -> scope.launch { repo.setAutoUpdate(on) }
            SettingToggle.HIDE_RECENTS -> scope.launch { repo.setHideRecents(on) }
            SettingToggle.APP_LOCK -> if (canLockApp(context, on)) scope.launch { repo.setAppLockEnabled(on) }
        }
    }
}

/** Blokady Tarczy nie da się włączyć bez blokady ekranu telefonu — inaczej nie byłoby czym jej otworzyć. */
internal fun canLockApp(context: Context, want: Boolean): Boolean {
    if (!want || context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true) return true
    Toast.makeText(context, context.getString(R.string.set_app_lock_no_cred), Toast.LENGTH_LONG).show()
    return false
}
