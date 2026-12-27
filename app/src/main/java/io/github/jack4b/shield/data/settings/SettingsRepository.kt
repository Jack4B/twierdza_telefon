package io.github.jack4b.shield.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.engine.call.BlockAction
import io.github.jack4b.shield.engine.call.PrefixPack
import io.github.jack4b.shield.engine.call.CallPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** Paleta akcentu (1.4.0+): domyślnie Szafir, do wyboru także Ametyst, Bursztyn, Morski oraz Własny kolor (3.4.0). */
enum class ThemePalette { SAPPHIRE, AMETHYST, EMBER, TEAL, CUSTOM }

/** Domyślny kolor własnego motywu (żywa malina/fuksja) — zawsze z pełnym kanałem alfa. */
const val DEFAULT_CUSTOM_ACCENT: Int = 0xFFEC4899.toInt()

/** Poziom złożoności interfejsu: Łatwy (bez API i trudnych opcji) albo Ekspert (pełna kontrola). */
enum class UiExperienceMode { EASY, EXPERT }

/** Z których aplikacji Message Shield czyta powiadomienia. */
enum class MessageScope {
    /** Aplikacje SMS i popularne komunikatory (domyślnie). */
    MESSAGING,

    /** Wszystkie aplikacje (np. poczta, sklepy). */
    ALL,
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val themePalette: ThemePalette = ThemePalette.SAPPHIRE,
    val dynamicColor: Boolean = false,
    /** Własny kolor akcentu ARGB (używany gdy [themePalette] == [ThemePalette.CUSTOM]). */
    val customAccentColor: Int = DEFAULT_CUSTOM_ACCENT,
    /** Czysta czerń OLED (#000000) dla ciemnego motywu. */
    val amoledBlack: Boolean = false,
    /** Własny kolor akcentu karty głównej Start (3.6.0, zachowany jako zapas); 0 = jak motyw aplikacji. */
    val heroAccentColor: Int = 0,
    /** Czy napis „Pełna ochrona” ma przyjmować kolor akcentu (zapas gdy heroTitleColor == 0). */
    val heroTintTitle: Boolean = true,
    /** Niezależny kolor napisu „Pełna ochrona” (0 = domyślny). */
    val heroTitleColor: Int = 0,
    /** Niezależny kolor pasków 4/4 na karcie głównej (0 = domyślny). */
    val heroBarColor: Int = 0,
    /** Niezależny kolor pierścienia tarczy i impulsu na karcie głównej (0 = domyślny). */
    val heroRingColor: Int = 0,
    /** Ukryj zawartość Tarczy w przełączniku ostatnich aplikacji (FLAG_SECURE). */
    val hideRecents: Boolean = false,
    /** Blokada dostępu do Tarczy odciskiem palca / PIN-em urządzenia. */
    val appLockEnabled: Boolean = false,
    /** Tryb interfejsu: domyślnie EXPERT dla obecnych użytkowników; nowi wybierają w kreatorze. */
    val uiMode: UiExperienceMode = UiExperienceMode.EXPERT,
    val linkShieldEnabled: Boolean = true,
    /** Serwisy, na których zapytania użytkownik wyraził zgodę. */
    val serviceConsent: Set<ExternalService> = emptySet(),
    val callPolicy: CallPolicy = CallPolicy(),
    /** Powiadomienie po zatrzymaniu połączenia (z akcją "Odblokuj"). */
    val callNotifications: Boolean = true,
    /** „Kto dzwoni” — powiadomienie z identyfikacją nieznanego numeru w trakcie połączenia. */
    val callerId: Boolean = true,
    /** Link Shield: domeny zaufane i zablokowane przez użytkownika (host ASCII bez „www.”, obejmują subdomeny). */
    val trustedDomains: Set<String> = emptySet(),
    val blockedDomains: Set<String> = emptySet(),
    val messageShieldEnabled: Boolean = true,
    val messageScope: MessageScope = MessageScope.MESSAGING,
    /** Zapisywać fragment treści oznaczonych wiadomości w historii. */
    val storeMessageText: Boolean = true,
    /** Skanuj automatycznie nowo instalowane i aktualizowane aplikacje. */
    val scanNewApps: Boolean = true,
    /** 1.1.0: nowe aplikacje i ryzykowne pliki sprawdzane też online (po skrócie) w gotowych serwisach. Domyślnie wył. */
    val autoFileCheck: Boolean = false,
    /** Link Shield: bezpieczne linki otwieraj od razu (bez arkusza) — tryb "domyślna przeglądarka". */
    val autoOpenSafeLinks: Boolean = false,
    /** Pakiet przeglądarki, do której Tarcza przekazuje linki (null = systemowy wybór). */
    val targetBrowser: String? = null,
    /** Automatyczne odświeżanie pobranych baz (tylko już pobranych, z zgodą). */
    val autoRefresh: Boolean = true,
    val autoRefreshDays: Int = 1,
    val autoRefreshWifiOnly: Boolean = true,
    /** Kreator pierwszego uruchomienia zakończony (albo pominięty). */
    val onboardingDone: Boolean = false,
    /** Ciche podsumowanie tygodnia w niedzielę. */
    val weeklySummary: Boolean = true,
    /** Tarcza Anti-Vishing: ostrzegaj przy połączeniu z nieznanego numeru, jeśli wykryto AnyDesk/TeamViewer/RustDesk/AirDroid. */
    val antiVishingAlert: Boolean = true,
    /** Strażnik rozmowy: ostrzeżenie, gdy w rozmowie z nieznanym numerem otwiera się bank lub zdalny pulpit. */
    val callGuard: Boolean = false,
    /** Aktualizacje Tarczy z GitHuba bez pytania: raz dziennie po Wi-Fi, przy wygaszonym ekranie. */
    val autoUpdate: Boolean = false,
    /** Podpowiedź o strażniku na Starcie schowana przez użytkownika. */
    val guardTipHidden: Boolean = false,
    /** Clean View 2.0: domyślnie otwieraj podejrzane strony bez JavaScriptu. */
    val cleanViewNoJs: Boolean = false,
    /** Aktywny profil ochrony 1-tap (Codzienny / Maksymalna prywatność / Podróż). */
    val activeProfile: io.github.jack4b.shield.engine.backup.ProtectionProfile = io.github.jack4b.shield.engine.backup.ProtectionProfile.DAILY,
) {
    val isEasy: Boolean get() = uiMode == UiExperienceMode.EASY
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Ustawienia nie-tajne. Klucze API → [io.github.jack4b.shield.data.secrets.ApiKeyStore]. */
class SettingsRepository(context: Context) {

    private val store = context.applicationContext.settingsDataStore

    val settings: Flow<AppSettings> = store.data.map { p ->
        AppSettings(
            themeMode = p[THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
            themePalette = p[THEME_PALETTE]?.let { runCatching { ThemePalette.valueOf(it) }.getOrNull() } ?: ThemePalette.SAPPHIRE,
            dynamicColor = p[DYNAMIC_COLOR] ?: false,
            customAccentColor = p[CUSTOM_ACCENT_COLOR] ?: DEFAULT_CUSTOM_ACCENT,
            amoledBlack = p[AMOLED_BLACK] ?: false,
            heroAccentColor = p[HERO_ACCENT_COLOR] ?: 0,
            heroTintTitle = p[HERO_TINT_TITLE] ?: true,
            heroTitleColor = p[HERO_TITLE_COLOR] ?: 0,
            heroBarColor = p[HERO_BAR_COLOR] ?: 0,
            heroRingColor = p[HERO_RING_COLOR] ?: 0,
            hideRecents = p[HIDE_RECENTS] ?: false,
            appLockEnabled = p[APP_LOCK_ENABLED] ?: false,
            uiMode = p[UI_MODE]?.let { runCatching { UiExperienceMode.valueOf(it) }.getOrNull() } ?: UiExperienceMode.EXPERT,
            linkShieldEnabled = p[LINK_SHIELD] ?: true,
            serviceConsent = p[SERVICE_CONSENT].orEmpty().mapNotNull { ExternalService.fromId(it) }.toSet(),
            callPolicy = callPolicyOf(p),
            callNotifications = p[CALL_NOTIFICATIONS] ?: true,
            callerId = p[CALLER_ID] ?: true,
            trustedDomains = p[TRUSTED_DOMAINS] ?: emptySet(),
            blockedDomains = p[BLOCKED_DOMAINS] ?: emptySet(),
            messageShieldEnabled = p[MESSAGE_ENABLED] ?: true,
            messageScope = p[MESSAGE_SCOPE]?.let { runCatching { MessageScope.valueOf(it) }.getOrNull() } ?: MessageScope.MESSAGING,
            storeMessageText = p[MESSAGE_STORE_TEXT] ?: true,
            scanNewApps = p[SCAN_NEW_APPS] ?: true,
            autoFileCheck = p[AUTO_FILE_CHECK] ?: false,
            autoOpenSafeLinks = p[AUTO_OPEN_SAFE] ?: false,
            targetBrowser = p[TARGET_BROWSER],
            autoRefresh = p[AUTO_REFRESH] ?: true,
            autoRefreshDays = p[AUTO_REFRESH_DAYS] ?: 1,
            autoRefreshWifiOnly = p[AUTO_REFRESH_WIFI] ?: true,
            onboardingDone = p[ONBOARDING_DONE] ?: false,
            weeklySummary = p[WEEKLY_SUMMARY] ?: true,
            antiVishingAlert = p[ANTI_VISHING] ?: true,
            callGuard = p[CALL_GUARD] ?: false,
            autoUpdate = p[AUTO_UPDATE] ?: false,
            guardTipHidden = p[GUARD_TIP_HIDDEN] ?: false,
            cleanViewNoJs = p[CLEAN_VIEW_NO_JS] ?: false,
            activeProfile = p[ACTIVE_PROFILE]?.let { runCatching { io.github.jack4b.shield.engine.backup.ProtectionProfile.valueOf(it) }.getOrNull() }
                ?: io.github.jack4b.shield.engine.backup.ProtectionProfile.DAILY,
        )
    }

    suspend fun updateCallPolicy(transform: (CallPolicy) -> CallPolicy) = store.edit { p ->
        val current = callPolicyOf(p)
        val next = transform(current)
        p[CALL_ENABLED] = next.enabled
        p[CALL_ACTION] = next.blockAction.name
        p[CALL_ALLOW_CONTACTS] = next.allowContacts
        p[CALL_ALLOW_REPEATED] = next.allowRepeated
        p[CALL_BLOCK_HIDDEN] = next.blockHidden
        p[CALL_SILENCE_UNVERIFIED] = next.silenceFailedVerification
        p[CALL_PACKS] = next.prefixPacks.map { it.name }.toSet()
        p[CALL_PACK_ACTION] = next.packAction.name
        p[CALL_SILENCE_FOREIGN] = next.silenceForeign
        p[CALL_CONTACTS_ONLY] = next.contactsOnly
        p[CALL_NEIGHBOR_POOLS] = next.blockNeighborPools
        p[CALL_LIVE_LOOKUP] = next.liveLookup
        p[CALL_LIVE_LOOKUP_BLOCK] = next.liveLookupBlock
        p[CALL_AUTO_REPORT_SPAM] = next.autoReportSpam
    }

    suspend fun setCallNotifications(enabled: Boolean) = store.edit { it[CALL_NOTIFICATIONS] = enabled }

    suspend fun setCallerId(enabled: Boolean) = store.edit { it[CALLER_ID] = enabled }

    /** Ufaj albo blokuj domenę — domena trafia tylko na jedną z list. */
    suspend fun setDomainRule(domain: String, trusted: Boolean) = store.edit {
        val add = if (trusted) TRUSTED_DOMAINS else BLOCKED_DOMAINS
        val remove = if (trusted) BLOCKED_DOMAINS else TRUSTED_DOMAINS
        it[add] = (it[add] ?: emptySet()) + domain
        it[remove] = (it[remove] ?: emptySet()) - domain
    }

    suspend fun removeDomainRule(domain: String) = store.edit {
        it[TRUSTED_DOMAINS] = (it[TRUSTED_DOMAINS] ?: emptySet()) - domain
        it[BLOCKED_DOMAINS] = (it[BLOCKED_DOMAINS] ?: emptySet()) - domain
    }

    suspend fun setMessageShieldEnabled(enabled: Boolean) = store.edit { it[MESSAGE_ENABLED] = enabled }

    suspend fun setMessageScope(scope: MessageScope) = store.edit { it[MESSAGE_SCOPE] = scope.name }

    suspend fun setStoreMessageText(enabled: Boolean) = store.edit { it[MESSAGE_STORE_TEXT] = enabled }

    suspend fun exportPrefs(): org.json.JSONObject = io.github.jack4b.shield.data.backup.PrefsJson.encode(store.data.first())

    suspend fun importPrefs(json: org.json.JSONObject) = store.edit { io.github.jack4b.shield.data.backup.PrefsJson.decodeInto(it, json) }

    suspend fun setWeeklySummary(v: Boolean) = store.edit { it[WEEKLY_SUMMARY] = v }

    suspend fun setAntiVishingAlert(v: Boolean) = store.edit { it[ANTI_VISHING] = v }

    suspend fun setCallGuard(v: Boolean) = store.edit { it[CALL_GUARD] = v }
    suspend fun setAutoUpdate(v: Boolean) = store.edit { it[AUTO_UPDATE] = v }

    suspend fun hideGuardTip() = store.edit { it[GUARD_TIP_HIDDEN] = true }

    suspend fun setCleanViewNoJs(v: Boolean) = store.edit { it[CLEAN_VIEW_NO_JS] = v }

    suspend fun setActiveProfile(profile: io.github.jack4b.shield.engine.backup.ProtectionProfile) = store.edit { it[ACTIVE_PROFILE] = profile.name }

    suspend fun setOnboardingDone(done: Boolean) = store.edit { it[ONBOARDING_DONE] = done }

    suspend fun setAutoRefresh(enabled: Boolean) = store.edit { it[AUTO_REFRESH] = enabled }
    suspend fun setAutoRefreshDays(days: Int) = store.edit { it[AUTO_REFRESH_DAYS] = days }
    suspend fun setAutoRefreshWifiOnly(v: Boolean) = store.edit { it[AUTO_REFRESH_WIFI] = v }

    suspend fun setScanNewApps(enabled: Boolean) = store.edit { it[SCAN_NEW_APPS] = enabled }
    suspend fun setAutoFileCheck(enabled: Boolean) = store.edit { it[AUTO_FILE_CHECK] = enabled }

    suspend fun setAutoOpenSafeLinks(enabled: Boolean) = store.edit { it[AUTO_OPEN_SAFE] = enabled }

    suspend fun setTargetBrowser(packageName: String?) = store.edit {
        if (packageName == null) it.remove(TARGET_BROWSER) else it[TARGET_BROWSER] = packageName
    }

    suspend fun setThemeMode(mode: ThemeMode) = store.edit { it[THEME_MODE] = mode.name }

    suspend fun setThemePalette(palette: ThemePalette) = store.edit { it[THEME_PALETTE] = palette.name }

    suspend fun setDynamicColor(enabled: Boolean) = store.edit { it[DYNAMIC_COLOR] = enabled }

    suspend fun setCustomAccentColor(argb: Int) = store.edit { it[CUSTOM_ACCENT_COLOR] = argb or 0xFF000000.toInt() }

    suspend fun setAmoledBlack(enabled: Boolean) = store.edit { it[AMOLED_BLACK] = enabled }

    suspend fun setHeroAccentColor(argb: Int) = store.edit { it[HERO_ACCENT_COLOR] = argb }

    suspend fun setHeroTintTitle(tint: Boolean) = store.edit { it[HERO_TINT_TITLE] = tint }

    suspend fun setHeroTitleColor(argb: Int) = store.edit { it[HERO_TITLE_COLOR] = argb }

    suspend fun setHeroBarColor(argb: Int) = store.edit { it[HERO_BAR_COLOR] = argb }

    suspend fun setHeroRingColor(argb: Int) = store.edit { it[HERO_RING_COLOR] = argb }

    suspend fun resetHeroColors() = store.edit {
        it[HERO_ACCENT_COLOR] = 0
        it[HERO_TINT_TITLE] = true
        it[HERO_TITLE_COLOR] = 0
        it[HERO_BAR_COLOR] = 0
        it[HERO_RING_COLOR] = 0
    }

    suspend fun setHideRecents(enabled: Boolean) = store.edit { it[HIDE_RECENTS] = enabled }

    suspend fun setAppLockEnabled(enabled: Boolean) = store.edit { it[APP_LOCK_ENABLED] = enabled }

    suspend fun setUiMode(mode: UiExperienceMode) = store.edit { it[UI_MODE] = mode.name }

    suspend fun setLinkShieldEnabled(enabled: Boolean) = store.edit { it[LINK_SHIELD] = enabled }

    suspend fun setServiceConsent(service: ExternalService, granted: Boolean) = store.edit { p ->
        val current = p[SERVICE_CONSENT].orEmpty()
        p[SERVICE_CONSENT] = if (granted) current + service.id else current - service.id
    }

    private fun callPolicyOf(p: Preferences) = CallPolicy(
        enabled = p[CALL_ENABLED] ?: true,
        blockAction = p[CALL_ACTION]?.let { runCatching { BlockAction.valueOf(it) }.getOrNull() } ?: BlockAction.REJECT,
        allowContacts = p[CALL_ALLOW_CONTACTS] ?: true,
        allowRepeated = p[CALL_ALLOW_REPEATED] ?: true,
        blockHidden = p[CALL_BLOCK_HIDDEN] ?: false,
        silenceFailedVerification = p[CALL_SILENCE_UNVERIFIED] ?: true,
        prefixPacks = p[CALL_PACKS]?.mapNotNull { runCatching { PrefixPack.valueOf(it) }.getOrNull() }?.toSet() ?: setOf(PrefixPack.WANGIRI),
        packAction = p[CALL_PACK_ACTION]?.let { runCatching { BlockAction.valueOf(it) }.getOrNull() } ?: BlockAction.SILENCE,
        silenceForeign = p[CALL_SILENCE_FOREIGN] ?: false,
        contactsOnly = p[CALL_CONTACTS_ONLY] ?: false,
        blockNeighborPools = p[CALL_NEIGHBOR_POOLS] ?: true,
        liveLookup = p[CALL_LIVE_LOOKUP] ?: false,
        liveLookupBlock = p[CALL_LIVE_LOOKUP_BLOCK] ?: true,
        autoReportSpam = p[CALL_AUTO_REPORT_SPAM] ?: false,
    )

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val CUSTOM_ACCENT_COLOR = androidx.datastore.preferences.core.intPreferencesKey("custom_accent_color")
        val AMOLED_BLACK = booleanPreferencesKey("amoled_black")
        val HERO_ACCENT_COLOR = androidx.datastore.preferences.core.intPreferencesKey("hero_accent_color")
        val HERO_TINT_TITLE = booleanPreferencesKey("hero_tint_title")
        val HERO_TITLE_COLOR = androidx.datastore.preferences.core.intPreferencesKey("hero_title_color")
        val HERO_BAR_COLOR = androidx.datastore.preferences.core.intPreferencesKey("hero_bar_color")
        val HERO_RING_COLOR = androidx.datastore.preferences.core.intPreferencesKey("hero_ring_color")
        val HIDE_RECENTS = booleanPreferencesKey("hide_recents")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val UI_MODE = stringPreferencesKey("ui_experience_mode")
        val LINK_SHIELD = booleanPreferencesKey("link_shield_enabled")
        val SERVICE_CONSENT = stringSetPreferencesKey("service_consent")
        val CALL_ENABLED = booleanPreferencesKey("call_enabled")
        val CALL_ACTION = stringPreferencesKey("call_block_action")
        val CALL_ALLOW_CONTACTS = booleanPreferencesKey("call_allow_contacts")
        val CALL_ALLOW_REPEATED = booleanPreferencesKey("call_allow_repeated")
        val CALL_BLOCK_HIDDEN = booleanPreferencesKey("call_block_hidden")
        val CALL_SILENCE_UNVERIFIED = booleanPreferencesKey("call_silence_unverified")
        val CALL_NOTIFICATIONS = booleanPreferencesKey("call_notifications")
        val CALLER_ID = booleanPreferencesKey("caller_id")
        val TRUSTED_DOMAINS = stringSetPreferencesKey("link_trusted_domains")
        val BLOCKED_DOMAINS = stringSetPreferencesKey("link_blocked_domains")
        val CALL_PACKS = stringSetPreferencesKey("call_prefix_packs")
        val CALL_PACK_ACTION = stringPreferencesKey("call_pack_action")
        val CALL_SILENCE_FOREIGN = booleanPreferencesKey("call_silence_foreign")
        val CALL_CONTACTS_ONLY = booleanPreferencesKey("call_contacts_only")
        val CALL_NEIGHBOR_POOLS = booleanPreferencesKey("call_neighbor_pools")
        val CALL_LIVE_LOOKUP = booleanPreferencesKey("call_live_lookup")
        val CALL_LIVE_LOOKUP_BLOCK = booleanPreferencesKey("call_live_lookup_block")
        val CALL_AUTO_REPORT_SPAM = booleanPreferencesKey("call_auto_report_spam")
        val MESSAGE_ENABLED = booleanPreferencesKey("message_enabled")
        val MESSAGE_SCOPE = stringPreferencesKey("message_scope")
        val MESSAGE_STORE_TEXT = booleanPreferencesKey("message_store_text")
        val SCAN_NEW_APPS = booleanPreferencesKey("scan_new_apps")
        val AUTO_FILE_CHECK = booleanPreferencesKey("auto_file_check")
        val AUTO_OPEN_SAFE = booleanPreferencesKey("auto_open_safe_links")
        val TARGET_BROWSER = stringPreferencesKey("target_browser")
        val AUTO_REFRESH = booleanPreferencesKey("auto_refresh")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val WEEKLY_SUMMARY = booleanPreferencesKey("weekly_summary")
        val AUTO_REFRESH_DAYS = androidx.datastore.preferences.core.intPreferencesKey("auto_refresh_days")
        val AUTO_REFRESH_WIFI = booleanPreferencesKey("auto_refresh_wifi")
        val ANTI_VISHING = booleanPreferencesKey("anti_vishing_alert")
        val CALL_GUARD = booleanPreferencesKey("call_guard")
        val AUTO_UPDATE = booleanPreferencesKey("auto_update")
        val GUARD_TIP_HIDDEN = booleanPreferencesKey("guard_tip_hidden")
        val CLEAN_VIEW_NO_JS = booleanPreferencesKey("clean_view_no_js")
        val ACTIVE_PROFILE = stringPreferencesKey("active_profile")
    }
}
