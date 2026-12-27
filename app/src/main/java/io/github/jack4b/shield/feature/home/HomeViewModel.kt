package io.github.jack4b.shield.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.feature.calls.startOfToday
import io.github.jack4b.shield.feature.links.LinkShieldToggle
import io.github.jack4b.shield.feature.wireguard.WgQuick
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ModuleStatus { ACTIVE, OFF, NEEDS_SETUP, COMING_SOON }

/** Wpis „Ostatnio zatrzymane” na Pulpicie. */
sealed interface RecentItem {
    val timestamp: Long
    data class Call(val call: io.github.jack4b.shield.data.calls.ScreenedCall) : RecentItem { override val timestamp get() = call.timestamp }
    data class Message(val message: io.github.jack4b.shield.data.messages.ScreenedMessage) : RecentItem { override val timestamp get() = message.timestamp }
    data class Link(val link: io.github.jack4b.shield.data.links.CheckedLink) : RecentItem { override val timestamp get() = link.timestamp }
}

data class HomeUiState(
    val linkShieldEnabled: Boolean = true,
    val callShieldEnabled: Boolean = true,
    /** Uzupełniane przez ekran (stan roli systemowej odświeżany przy powrocie). */
    val callRoleHeld: Boolean = false,
    val blockedToday: Int = 0,
    val messageShieldEnabled: Boolean = true,
    /** Uzupełniane przez ekran (dostęp do powiadomień). */
    val messageAccessGranted: Boolean = false,
    val flaggedToday: Int = 0,
    /** Adresy w pobranych i włączonych feedach (0 = tylko heurystyki). */
    val feedEntries: Int = 0,
    /** Sygnatury skanera (skróty złośliwych plików). */
    val signatures: Int = 0,
    /** Bloker reklam (VPN) — moduł opcjonalny, nie wlicza się do „Jesteś chroniony”. */
    val adblockOn: Boolean = false,
    val adblockStandby: Boolean = false,
    val adblockPaused: Boolean = false,
    /** Serwer WireGuard nie odpowiada, więc internet stoi. */
    val serverDown: Boolean = false,
    /** Szybkie włączanie WireGuarda; null = nie dodano żadnego serwera. */
    val wireGuard: WgHome? = null,
    /** Tryb rodzinny z PIN-em — wstrzymanie blokera tylko przez jego ekran. */
    val adblockLocked: Boolean = false,
    val adblockBlockedToday: Int = 0,
    /** Szacowany zaoszczędzony transfer dziś (w bajtach) z zablokowanych reklam/trackerów. */
    val savedBytesToday: Long = 0L,
    /** Tryb Bankowy: do kiedy tunel VPN jest całkowicie zamknięty (0 = nieaktywny). */
    val bankingModeUntil: Long = 0L,
    /** Tryb Paniki / Lockdown — odcięcie internetu wszystkim obcym aplikacjom. */
    val lockdownMode: Boolean = false,
    /** Szybkie przełączniki z Centrum Ochrony / Ustawień. */
    val dnsRebindingGuard: Boolean = true,
    val publicWifiGuard: Boolean = true,
    val blockNewApps: Boolean = false,
    /** Ostatnio zatrzymane (połączenia, wiadomości, linki) — najnowsze na górze. */
    val recent: List<RecentItem> = emptyList(),
    /** Strażnik rozmowy jeszcze niewłączony, a podpowiedź nie została schowana. */
    val guardTip: Boolean = false,
    /** Kopia wczytana na tym telefonie, a zgody lub pobieranie jeszcze niedokończone. */
    val transfer: io.github.jack4b.shield.data.refresh.DownloadProgress? = null,
    /** Aktywny profil ochrony 1-tap. */
    val activeProfile: io.github.jack4b.shield.engine.backup.ProtectionProfile = io.github.jack4b.shield.engine.backup.ProtectionProfile.DAILY,
    /** Poziom złożoności interfejsu (Łatwy / Ekspert). */
    val uiMode: io.github.jack4b.shield.data.settings.UiExperienceMode = io.github.jack4b.shield.data.settings.UiExperienceMode.EXPERT,
    /** Własny kolor karty głównej Start (0 = z motywu aplikacji). */
    val heroAccentColor: Int = 0,
    /** Czy napis „Pełna ochrona” ma przyjmować kolor akcentu karty głównej. */
    val heroTintTitle: Boolean = true,
    /** Niezależny kolor napisu „Pełna ochrona” (0 = domyślny). */
    val heroTitleColor: Int = 0,
    /** Niezależny kolor pasków 4/4 (0 = domyślny). */
    val heroBarColor: Int = 0,
    /** Niezależny kolor pierścienia tarczy i impulsu (0 = domyślny). */
    val heroRingColor: Int = 0,
) {
    /** Podpowiedź ma sens dopiero, gdy filtr połączeń działa — bez niego strażnik nie wie, kto dzwoni. */
    val showGuardTip: Boolean get() = guardTip && callShieldEnabled && callRoleHeld

    val isEasy: Boolean get() = uiMode == io.github.jack4b.shield.data.settings.UiExperienceMode.EASY
    val isBankingMode: Boolean get() = bankingModeUntil > System.currentTimeMillis()
    val linkShield: ModuleStatus get() = if (linkShieldEnabled) ModuleStatus.ACTIVE else ModuleStatus.OFF
    val callShield: ModuleStatus
        get() = when {
            !callRoleHeld -> ModuleStatus.NEEDS_SETUP
            callShieldEnabled -> ModuleStatus.ACTIVE
            else -> ModuleStatus.OFF
        }
    val messageShield: ModuleStatus
        get() = when {
            !messageAccessGranted -> ModuleStatus.NEEDS_SETUP
            messageShieldEnabled -> ModuleStatus.ACTIVE
            else -> ModuleStatus.OFF
        }

    val scanner: ModuleStatus get() = if (signatures > 0) ModuleStatus.ACTIVE else ModuleStatus.NEEDS_SETUP

    /** Nazwy modułów, które nie działają (pasek stanu: „Do włączenia: …”). */
    val missingModules: List<Int>
        get() = listOf(
            linkShield to io.github.jack4b.shield.R.string.module_links,
            callShield to io.github.jack4b.shield.R.string.module_calls,
            messageShield to io.github.jack4b.shield.R.string.module_messages,
            scanner to io.github.jack4b.shield.R.string.module_scanner,
        ).filter { it.first != ModuleStatus.ACTIVE }.map { it.second }

    private val modules get() = listOf(linkShield, callShield, messageShield, scanner)
    val activeCount: Int get() = modules.count { it == ModuleStatus.ACTIVE }
    val availableCount: Int get() = modules.count { it != ModuleStatus.COMING_SOON }
}

class HomeViewModel(
    private val settings: SettingsRepository,
    private val calls: CallShieldRepository,
    private val messages: MessageShieldRepository,
    feeds: FeedRepository,
    private val linkShieldToggle: LinkShieldToggle,
    private val adblock: io.github.jack4b.shield.data.adblock.AdblockRuntime? = null,
    private val adblockRepo: io.github.jack4b.shield.data.adblock.AdblockRepository? = null,
    links: io.github.jack4b.shield.data.links.LinkHistoryRepository? = null,
    private val profileManager: io.github.jack4b.shield.data.profiles.ProfileManager? = null,
    wireGuard: io.github.jack4b.shield.data.wireguard.WireGuardStore? = null,
    private val transferStore: io.github.jack4b.shield.data.backup.TransferStore? = null,
    downloader: io.github.jack4b.shield.data.refresh.SetupDownloader? = null,
) : ViewModel() {

    /** „Odblokuj” z sekcji Wymaga uwagi — jak w Historii (zawsze z „Cofnij”). */
    suspend fun unblock(number: String) = calls.unblock(number)
    suspend fun undoUnblock(result: io.github.jack4b.shield.data.calls.UnblockResult) = calls.undoUnblock(result)

    /** „To nie oszustwo” — nadawca do zaufanych (zawsze z „Cofnij”). */
    suspend fun trustSender(sender: String) = messages.addRule(io.github.jack4b.shield.data.messages.MessageRuleType.TRUSTED_SENDER, sender)
    suspend fun undoTrust(rule: io.github.jack4b.shield.data.messages.MessageRule) = messages.deleteRule(rule)

    private val recent = combine(
        calls.history,
        messages.history,
        links?.history ?: kotlinx.coroutines.flow.flowOf(emptyList()),
    ) { c, m, l ->
        (c.map { RecentItem.Call(it) } + m.map { RecentItem.Message(it) } + l.map { RecentItem.Link(it) })
            .sortedByDescending { it.timestamp }.take(3)
    }

    private val base = combine(
        settings.settings,
        calls.blockedSince(startOfToday()),
        messages.flaggedSince(startOfToday()),
        feeds.status,
        feeds.malwareHashCount,
    ) { s, blocked, flagged, feedStatus, hashCount ->
        HomeUiState(
            signatures = hashCount,
            feedEntries = feedStatus.values
                .filter { it.source.service in s.serviceConsent && it.source.service.area == io.github.jack4b.shield.data.services.ServiceArea.LINKS }
                .sumOf { it.entryCount },
            linkShieldEnabled = s.linkShieldEnabled,
            callShieldEnabled = s.callPolicy.enabled,
            blockedToday = blocked,
            guardTip = !s.callGuard && !s.guardTipHidden,
            messageShieldEnabled = s.messageShieldEnabled,
            flaggedToday = flagged,
            activeProfile = s.activeProfile,
            uiMode = s.uiMode,
            heroAccentColor = s.heroAccentColor,
            heroTintTitle = s.heroTintTitle,
            heroTitleColor = s.heroTitleColor,
            heroBarColor = s.heroBarColor,
            heroRingColor = s.heroRingColor,
        )
    }

    private val withAdblock = if (adblock != null && adblockRepo != null) {
        combine(base, adblock.state, adblock.today, adblock.domainsToday, adblockRepo.settings) { b, v, today, domains, s ->
            b.copy(
                adblockOn = v.status == io.github.jack4b.shield.data.adblock.VpnStatus.ON,
                adblockStandby = v.status == io.github.jack4b.shield.data.adblock.VpnStatus.STANDBY,
                adblockPaused = s.isPaused(),
                serverDown = v.serverDown,
                adblockLocked = s.family.locked,
                adblockBlockedToday = today.blockedSum,
                savedBytesToday = io.github.jack4b.shield.engine.dns.DataSaved.estimateBytesForDomains(domains, today.blockedSum.toLong()),
                bankingModeUntil = v.bankingModeUntil,
                lockdownMode = s.lockdownMode,
                dnsRebindingGuard = s.dnsRebindingGuard,
                publicWifiGuard = s.publicWifiGuard,
                blockNewApps = s.blockNewApps,
            )
        }
    } else {
        base
    }

    private val wgHome = if (wireGuard != null && adblock != null) {
        combine(wireGuard.settings, adblock.state) { s, vpn -> WgHome(s, WgQuick.of(s, vpn)).takeIf { s.servers.isNotEmpty() } }.distinctUntilChanged()
    } else {
        kotlinx.coroutines.flow.flowOf(null)
    }

    private val transfer = if (transferStore != null && downloader != null) {
        combine(transferStore.state, downloader.progress) { t, p -> p.takeIf { t.open } }.distinctUntilChanged()
    } else {
        kotlinx.coroutines.flow.flowOf(null)
    }

    val uiState: StateFlow<HomeUiState> = combine(withAdblock, recent, wgHome, transfer) { s, r, wg, t -> s.copy(recent = r, wireGuard = wg, transfer = t) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    /** Ostatnie blokady dla żywej tarczy i paska na żywo — próbkowane, żeby lawina zapytań nie męczyła ekranu. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val live: StateFlow<List<LiveBlock>> = (adblock?.recentBlocks ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .sample(300)
        .map { entries -> entries.take(8).map { LiveBlock(it.id, it.name.substringBefore('/'), it.app) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun hideTransfer() = transferStore?.finish()
    fun hideGuardTip() = viewModelScope.launch { settings.hideGuardTip() }
    fun pauseAdblock() = viewModelScope.launch { adblockRepo?.pauseFor(60) }
    fun resumeAdblock() = viewModelScope.launch { adblockRepo?.resume() }
    fun setDnsRebindingGuard(v: Boolean) = viewModelScope.launch { adblockRepo?.setDnsRebindingGuard(v) }
    fun setPublicWifiGuard(v: Boolean) = viewModelScope.launch { adblockRepo?.setPublicWifiGuard(v) }
    fun setBlockNewApps(v: Boolean) = viewModelScope.launch { adblockRepo?.setBlockNewApps(v) }
    fun setLockdownMode(v: Boolean) = viewModelScope.launch { adblockRepo?.setLockdownMode(v) }
    fun setHeroAccentColor(argb: Int) = viewModelScope.launch { settings.setHeroAccentColor(argb) }
    fun setHeroTintTitle(tint: Boolean) = viewModelScope.launch { settings.setHeroTintTitle(tint) }
    fun setHeroTitleColor(argb: Int) = viewModelScope.launch { settings.setHeroTitleColor(argb) }
    fun setHeroRingColor(argb: Int) = viewModelScope.launch { settings.setHeroRingColor(argb) }
    fun resetHeroColors() = viewModelScope.launch { settings.resetHeroColors() }

    fun selectProfile(profile: io.github.jack4b.shield.engine.backup.ProtectionProfile) {
        viewModelScope.launch {
            profileManager?.applyProfile(profile) ?: settings.setActiveProfile(profile)
        }
    }

    fun setMessageShieldEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setMessageShieldEnabled(enabled) }
    }

    fun setLinkShieldEnabled(enabled: Boolean) {
        viewModelScope.launch { linkShieldToggle.setEnabled(enabled) }
    }

    fun setCallShieldEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.updateCallPolicy { it.copy(enabled = enabled) } }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                HomeViewModel(
                    c.settingsRepository, c.callShieldRepository, c.messageShieldRepository, c.feedRepository, c.linkShieldToggle,
                    c.adblockRuntime, c.adblockRepository, c.linkHistoryRepository, c.profileManager, c.wireGuardStore,
                    c.transferStore, c.setupDownloader,
                )
            }
        }
    }
}
