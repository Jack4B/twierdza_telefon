package io.github.jack4b.shield.data.profiles

import android.content.Context
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.DnsUpstream
import io.github.jack4b.shield.data.adblock.FilterCatalog
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.backup.ProtectionProfile
import io.github.jack4b.shield.engine.backup.QrConfigCodec
import io.github.jack4b.shield.engine.backup.QrConfigPayload
import io.github.jack4b.shield.engine.call.PrefixPack
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Edytowalne ustawienia pojedynczego profilu ochrony (Codzienny / Prywatność / Podróż). */
@Serializable
data class ProfilePreset(
    val fullFirewall: Boolean = false,
    val httpsFiltering: Boolean = false,
    val blockNewApps: Boolean = false,
    val cleanViewNoJs: Boolean = false,
    val silenceForeignCalls: Boolean = false,
    val strongPrivacyLists: Boolean = false,
    val nrdPhishingList: Boolean = false,
    val dnsUpstream: String = DnsUpstream.QUAD9.name,
)

/**
 * Zarządza edytowalnymi profilami 1-tap (Codzienny / Maksymalna prywatność / Podróż i publiczne Wi-Fi)
 * oraz eksportem/importem kompaktowej konfiguracji przez kod QR (bez kluczy API i haseł).
 */
class ProfileManager(
    private val settings: SettingsRepository,
    private val adblock: AdblockRepository,
    private val calls: CallShieldRepository,
    private val messages: MessageShieldRepository,
    context: Context? = null,
) {
    private val prefs = context?.applicationContext?.getSharedPreferences("profile_presets", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun defaultPreset(profile: ProtectionProfile): ProfilePreset = when (profile) {
        ProtectionProfile.DAILY -> ProfilePreset(
            fullFirewall = false,
            httpsFiltering = false,
            blockNewApps = false,
            cleanViewNoJs = false,
            silenceForeignCalls = false,
            strongPrivacyLists = false,
            nrdPhishingList = false,
            dnsUpstream = DnsUpstream.QUAD9.name,
        )
        ProtectionProfile.MAX_PRIVACY -> ProfilePreset(
            fullFirewall = true,
            httpsFiltering = false,
            blockNewApps = true,
            cleanViewNoJs = true,
            silenceForeignCalls = true,
            strongPrivacyLists = true,
            nrdPhishingList = true,
            dnsUpstream = DnsUpstream.QUAD9.name,
        )
        ProtectionProfile.TRAVEL -> ProfilePreset(
            fullFirewall = true,
            httpsFiltering = false,
            blockNewApps = false,
            cleanViewNoJs = true,
            silenceForeignCalls = false,
            strongPrivacyLists = false,
            nrdPhishingList = true,
            dnsUpstream = DnsUpstream.QUAD9.name,
        )
    }

    /** Zwraca zapisaną przez użytkownika konfigurację profilu (albo domyślną). */
    fun presetFor(profile: ProtectionProfile): ProfilePreset {
        val raw = prefs?.getString(profile.name, null) ?: return defaultPreset(profile)
        return runCatching { json.decodeFromString<ProfilePreset>(raw) }.getOrElse { defaultPreset(profile) }
    }

    fun isCustomized(profile: ProtectionProfile): Boolean = prefs?.contains(profile.name) == true

    /** Zapisuje własną konfigurację profilu i opcjonalnie natychmiast ją stosuje. */
    suspend fun savePreset(profile: ProtectionProfile, preset: ProfilePreset, applyNow: Boolean = true) {
        prefs?.edit()?.putString(profile.name, json.encodeToString(preset))?.apply()
        if (applyNow) applyProfile(profile)
    }

    /** Przywraca fabryczne ustawienia danego profilu. */
    suspend fun resetPreset(profile: ProtectionProfile, applyNow: Boolean = true): ProfilePreset {
        prefs?.edit()?.remove(profile.name)?.apply()
        val def = defaultPreset(profile)
        if (applyNow) applyProfile(profile)
        return def
    }

    /** Przełącza telefon jednym tapnięciem na wybrany profil ochrony wg jego zapisanej konfiguracji. */
    suspend fun applyProfile(profile: ProtectionProfile) {
        settings.setActiveProfile(profile)
        val p = presetFor(profile)
        val privacyLists = setOf("hagezi_pro", "easyprivacy", "kadhosts")

        settings.setCleanViewNoJs(p.cleanViewNoJs)
        settings.setAntiVishingAlert(true)
        settings.updateCallPolicy {
            it.copy(
                silenceForeign = p.silenceForeignCalls,
                prefixPacks = if (p.strongPrivacyLists) setOf(PrefixPack.WANGIRI, PrefixPack.PL_VOIP) else setOf(PrefixPack.WANGIRI),
                blockNeighborPools = true,
            )
        }
        runCatching { DnsUpstream.valueOf(p.dnsUpstream) }.getOrNull()?.let { adblock.setUpstream(it) }
        adblock.setEncryptedDns(true)
        adblock.setDnsRebindingGuard(true)
        adblock.setPublicWifiGuard(true)
        adblock.setBlockNewApps(p.blockNewApps)
        adblock.setCnameUncloaking(true)
        adblock.setBlockBrowserDoh(true)
        adblock.setSecurityFeeds(true)
        adblock.setExcludeBankingApps(true)
        adblock.setFullFirewall(p.fullFirewall || p.httpsFiltering)
        adblock.setHttpsFiltering(p.httpsFiltering)

        FilterCatalog.defaults.forEach { adblock.setList(it, true) }
        privacyLists.forEach { adblock.setList(it, p.strongPrivacyLists) }
        adblock.setList("hagezi_nrd", p.nrdPhishingList)
    }

    /** Cykliczne przełączenie na kolejny profil (dla kafelka Quick Settings). */
    suspend fun cycleProfile(): ProtectionProfile {
        val current = settings.settings.first().activeProfile
        val entries = ProtectionProfile.entries
        val next = entries[(entries.indexOf(current) + 1) % entries.size]
        applyProfile(next)
        return next
    }

    /** Eksportuje bieżący profil, kluczowe przełączniki i reguły do kompaktowego ciągu QR (bez kluczy API). */
    suspend fun exportQrConfig(): QrConfigPayload {
        val s = settings.settings.first()
        val ab = adblock.current()
        val callRules = calls.currentRules()
        val msgRules = messages.rules.first()
        return QrConfigPayload(
            profile = s.activeProfile,
            upstream = ab.upstream.name,
            encryptedDns = ab.encryptedDns,
            dnsRebindingGuard = ab.dnsRebindingGuard,
            blockNewApps = ab.blockNewApps,
            publicWifiGuard = ab.publicWifiGuard,
            cleanViewNoJs = s.cleanViewNoJs,
            antiVishingAlert = s.antiVishingAlert,
            lists = ab.lists.sorted(),
            blockedDomains = ab.userBlocked.sorted(),
            allowedDomains = ab.userAllowed.sorted(),
            callBlockedNumbers = callRules.filter { it.list == RuleList.BLOCK && it.kind == RuleKind.NUMBER }.map { it.value },
            callTrustedNumbers = callRules.filter { it.list == RuleList.ALLOW && it.kind == RuleKind.NUMBER }.map { it.value },
            messageKeywords = msgRules.filter { it.type == MessageRuleType.KEYWORD }.map { it.value },
        )
    }

    /** Importuje i stosuje konfigurację z zeskanowanego kodu QR (np. konfiguracja telefonu rodziców). */
    suspend fun importQrConfig(payload: QrConfigPayload) {
        applyProfile(payload.profile)
        runCatching { DnsUpstream.valueOf(payload.upstream) }.getOrNull()?.let { adblock.setUpstream(it) }
        adblock.setEncryptedDns(payload.encryptedDns)
        adblock.setDnsRebindingGuard(payload.dnsRebindingGuard)
        adblock.setBlockNewApps(payload.blockNewApps)
        adblock.setPublicWifiGuard(payload.publicWifiGuard)
        settings.setCleanViewNoJs(payload.cleanViewNoJs)
        settings.setAntiVishingAlert(payload.antiVishingAlert)

        for (id in payload.lists) {
            if (FilterCatalog.byId(id) != null) adblock.setList(id, true)
        }
        for (d in payload.blockedDomains) adblock.addUserDomain(d, block = true)
        for (d in payload.allowedDomains) adblock.addUserDomain(d, block = false)
        for (n in payload.callBlockedNumbers) calls.addRule(RuleList.BLOCK, RuleKind.NUMBER, n)
        for (n in payload.callTrustedNumbers) calls.addRule(RuleList.ALLOW, RuleKind.NUMBER, n)
        for (k in payload.messageKeywords) messages.addRule(MessageRuleType.KEYWORD, k)
    }

    suspend fun exportQrString(): String = QrConfigCodec.encode(exportQrConfig())
}
