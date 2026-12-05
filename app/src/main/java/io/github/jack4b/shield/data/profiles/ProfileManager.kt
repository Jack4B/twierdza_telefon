package io.github.jack4b.shield.data.profiles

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

/**
 * Zarządza gotowymi profilami 1-tap (Codzienny / Maksymalna prywatność / Podróż i publiczne Wi-Fi)
 * oraz eksportem/importem kompaktowej konfiguracji przez kod QR (bez kluczy API i haseł).
 */
class ProfileManager(
    private val settings: SettingsRepository,
    private val adblock: AdblockRepository,
    private val calls: CallShieldRepository,
    private val messages: MessageShieldRepository,
) {

    /** Przełącza telefon jednym tapnięciem na wybrany profil ochrony (z czystym cofnięciem cięższych reguł z poprzedniego profilu). */
    suspend fun applyProfile(profile: ProtectionProfile) {
        settings.setActiveProfile(profile)
        val profileExtraLists = setOf("hagezi_pro", "easyprivacy", "hagezi_nrd", "kadhosts")
        when (profile) {
            ProtectionProfile.DAILY -> {
                settings.setCleanViewNoJs(false)
                settings.setAntiVishingAlert(true)
                settings.updateCallPolicy {
                    it.copy(
                        silenceForeign = false,
                        prefixPacks = setOf(PrefixPack.WANGIRI),
                        blockNeighborPools = true,
                    )
                }
                adblock.setEncryptedDns(true)
                adblock.setDnsRebindingGuard(true)
                adblock.setPublicWifiGuard(true)
                adblock.setBlockNewApps(false)
                adblock.setCnameUncloaking(true)
                adblock.setBlockBrowserDoh(true)
                adblock.setSecurityFeeds(true)
                adblock.setExcludeBankingApps(true)
                // Przywróć zbalansowany zestaw list (cofnij ciężkie listy z profilu Maks. prywatność, zachowaj własne)
                profileExtraLists.forEach { adblock.setList(it, false) }
                FilterCatalog.defaults.forEach { adblock.setList(it, true) }
            }

            ProtectionProfile.MAX_PRIVACY -> {
                settings.setCleanViewNoJs(true)
                settings.setAntiVishingAlert(true)
                settings.updateCallPolicy {
                    it.copy(
                        silenceForeign = true,
                        prefixPacks = setOf(PrefixPack.WANGIRI, PrefixPack.PL_VOIP),
                        blockNeighborPools = true,
                    )
                }
                adblock.setEncryptedDns(true)
                adblock.setDnsRebindingGuard(true)
                adblock.setPublicWifiGuard(true)
                adblock.setBlockNewApps(true)
                adblock.setCnameUncloaking(true)
                adblock.setBlockBrowserDoh(true)
                adblock.setSecurityFeeds(true)
                // Mocniejsze listy prywatności + NRD
                (FilterCatalog.defaults + profileExtraLists)
                    .forEach { adblock.setList(it, true) }
            }

            ProtectionProfile.TRAVEL -> {
                settings.setCleanViewNoJs(true)
                settings.setAntiVishingAlert(true)
                settings.updateCallPolicy {
                    it.copy(
                        silenceForeign = false,
                        prefixPacks = setOf(PrefixPack.WANGIRI),
                        blockNeighborPools = true,
                    )
                }
                adblock.setUpstream(DnsUpstream.QUAD9)
                adblock.setEncryptedDns(true)
                adblock.setDnsRebindingGuard(true)
                adblock.setPublicWifiGuard(true)
                adblock.setBlockNewApps(false)
                adblock.setCnameUncloaking(true)
                adblock.setBlockBrowserDoh(true)
                adblock.setSecurityFeeds(true)
                (profileExtraLists - "hagezi_nrd").forEach { adblock.setList(it, false) }
                (FilterCatalog.defaults + setOf("hagezi_nrd", "hagezi_fake"))
                    .forEach { adblock.setList(it, true) }
            }
        }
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
