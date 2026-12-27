package io.github.jack4b.shield.feature.settings

import androidx.annotation.StringRes
import io.github.jack4b.shield.R
import io.github.jack4b.shield.feature.network.NetworkTab
import io.github.jack4b.shield.feature.troubleshoot.Problem
import io.github.jack4b.shield.ui.navigation.AdblockBackgroundRoute
import io.github.jack4b.shield.ui.navigation.AdblockDomainsRoute
import io.github.jack4b.shield.ui.navigation.AdblockFamilyRoute
import io.github.jack4b.shield.ui.navigation.AdblockListsRoute
import io.github.jack4b.shield.ui.navigation.AdblockRoute
import io.github.jack4b.shield.ui.navigation.AdblockScheduleRoute
import io.github.jack4b.shield.ui.navigation.BankingAppsRoute
import io.github.jack4b.shield.ui.navigation.CallGuardRoute
import io.github.jack4b.shield.ui.navigation.FamilyRoute
import io.github.jack4b.shield.ui.navigation.CallManagerRoute
import io.github.jack4b.shield.ui.navigation.CallShieldRoute
import io.github.jack4b.shield.ui.navigation.DiagnosticsRoute
import io.github.jack4b.shield.ui.navigation.DnsServerRoute
import io.github.jack4b.shield.ui.navigation.HardeningRoute
import io.github.jack4b.shield.ui.navigation.HelpRoute
import io.github.jack4b.shield.ui.navigation.HttpsShieldRoute
import io.github.jack4b.shield.ui.navigation.LinkCheckRoute
import io.github.jack4b.shield.ui.navigation.LinkShieldRoute
import io.github.jack4b.shield.ui.navigation.MessageShieldRoute
import io.github.jack4b.shield.ui.navigation.NetworkProtectionRoute
import io.github.jack4b.shield.ui.navigation.NetworkRoute
import io.github.jack4b.shield.ui.navigation.NotificationsRoute
import io.github.jack4b.shield.ui.navigation.PanicRoute
import io.github.jack4b.shield.ui.navigation.KeepAliveRoute
import io.github.jack4b.shield.ui.navigation.PermissionAuditRoute
import io.github.jack4b.shield.ui.navigation.PrivacyReportRoute
import io.github.jack4b.shield.ui.navigation.QrRoute
import io.github.jack4b.shield.ui.navigation.RulesRoute
import io.github.jack4b.shield.ui.navigation.ScamGuideRoute
import io.github.jack4b.shield.ui.navigation.ScanRoute
import io.github.jack4b.shield.ui.navigation.SecurityToolsRoute
import io.github.jack4b.shield.ui.navigation.SettingsSectionRoute
import io.github.jack4b.shield.ui.navigation.WireGuardRoute
import io.github.jack4b.shield.ui.navigation.TrackerRadarRoute
import io.github.jack4b.shield.ui.navigation.TroubleshootRoute
import io.github.jack4b.shield.ui.navigation.TransferRoute
import java.text.Normalizer

/**
 * Pozycja wyszukiwarki ustawień. [path] to miejsce w menu, [keywords] — potoczne nazwy (zasób, więc osobne dla języka),
 * [check] — rzecz do sprawdzenia lub naprawy zamiast ustawienia, [expert] — ukryta w trybie Łatwym jak jej ekran.
 */
data class SettingEntry(
    @StringRes val title: Int,
    val path: List<Int>,
    @StringRes val keywords: Int,
    val route: Any,
    val toggle: SettingToggle? = null,
    val check: Boolean = false,
    val expert: Boolean = false,
)

/** Pozycja z tekstami w bieżącym języku. */
data class ResolvedEntry(val entry: SettingEntry, val title: String, val path: String, val keywords: String)

object SettingsSearch {
    private val BLOCKER = R.string.module_adblock
    private val PROTECT = R.string.blk_protect
    private val HOME = R.string.nav_settings
    private val ADVANCED = R.string.adv_title

    val entries: List<SettingEntry> = listOf(
        SettingEntry(R.string.module_adblock, listOf(HOME), R.string.srch_k_ads, AdblockRoute, SettingToggle.ADBLOCK),
        SettingEntry(R.string.ab_14, listOf(BLOCKER), R.string.srch_k_lists, AdblockListsRoute()),
        SettingEntry(R.string.blk_domains, listOf(BLOCKER), R.string.srch_k_domains, AdblockDomainsRoute),
        SettingEntry(R.string.blk_https, listOf(BLOCKER), R.string.srch_k_https, HttpsShieldRoute, expert = true),
        SettingEntry(R.string.blk_dns, listOf(BLOCKER), R.string.srch_k_dns, DnsServerRoute, expert = true),
        SettingEntry(R.string.wg_title, listOf(BLOCKER), R.string.srch_k_wireguard, WireGuardRoute, SettingToggle.WIREGUARD, expert = true),
        SettingEntry(R.string.ab_strict_dns_title, listOf(BLOCKER, R.string.blk_dns), R.string.srch_k_strict, DnsServerRoute, SettingToggle.STRICT_DNS, expert = true),
        SettingEntry(R.string.blk_protect, listOf(BLOCKER), R.string.srch_k_level, NetworkProtectionRoute, expert = true),
        SettingEntry(R.string.prot_feeds, listOf(BLOCKER, PROTECT), R.string.srch_k_feeds, NetworkProtectionRoute, SettingToggle.FEEDS, expert = true),
        SettingEntry(R.string.prot_nrd, listOf(BLOCKER, PROTECT), R.string.srch_k_nrd, NetworkProtectionRoute, SettingToggle.FRESH_DOMAINS, expert = true),
        SettingEntry(R.string.prot_anomaly, listOf(BLOCKER, PROTECT), R.string.srch_k_anomaly, NetworkProtectionRoute, SettingToggle.ANOMALY, expert = true),
        SettingEntry(R.string.prot_cname, listOf(BLOCKER, PROTECT), R.string.srch_k_cname, NetworkProtectionRoute, SettingToggle.HIDDEN_TRACKERS, expert = true),
        SettingEntry(R.string.prot_doh, listOf(BLOCKER, PROTECT), R.string.srch_k_browser, NetworkProtectionRoute, SettingToggle.BROWSER_DOH, expert = true),
        SettingEntry(R.string.prot_fw, listOf(BLOCKER, PROTECT), R.string.srch_k_fw, NetworkProtectionRoute, SettingToggle.FULL_FIREWALL, expert = true),
        SettingEntry(R.string.prot_wifi, listOf(BLOCKER, PROTECT), R.string.srch_k_wifi, NetworkProtectionRoute, SettingToggle.OPEN_WIFI, expert = true),
        SettingEntry(R.string.prot_rebind, listOf(BLOCKER, PROTECT), R.string.srch_k_rebind, NetworkProtectionRoute, SettingToggle.LOCAL_NETWORK, expert = true),
        SettingEntry(R.string.prot_newapps, listOf(BLOCKER, PROTECT), R.string.srch_k_newapps, NetworkProtectionRoute, SettingToggle.NEW_APPS, expert = true),
        SettingEntry(R.string.blk_banks, listOf(BLOCKER), R.string.srch_k_banks, BankingAppsRoute, SettingToggle.BANKS),
        SettingEntry(R.string.net_b_family, listOf(BLOCKER), R.string.srch_k_family, AdblockFamilyRoute),
        SettingEntry(R.string.sch_1, listOf(BLOCKER), R.string.srch_k_schedule, AdblockScheduleRoute, expert = true),
        SettingEntry(R.string.srch_t_autostart, listOf(BLOCKER, R.string.blk_bg), R.string.srch_k_bg, AdblockBackgroundRoute, SettingToggle.AUTOSTART),
        SettingEntry(R.string.srch_t_net_apps, listOf(R.string.nav_network, R.string.net_tab_apps), R.string.srch_k_netapps, NetworkRoute(NetworkTab.APPS.ordinal)),
        SettingEntry(R.string.module_links, listOf(HOME), R.string.srch_k_links, LinkShieldRoute, SettingToggle.LINKS),
        SettingEntry(R.string.module_calls, listOf(HOME), R.string.srch_k_calls, CallShieldRoute, SettingToggle.CALLS),
        SettingEntry(R.string.cg_title, listOf(HOME), R.string.srch_k_guard, CallGuardRoute, SettingToggle.CALL_GUARD),
        SettingEntry(R.string.fam_title, listOf(HOME), R.string.srch_k_family_person, FamilyRoute),
        SettingEntry(R.string.srch_t_block_number, listOf(R.string.nav_calls), R.string.srch_k_number, CallManagerRoute(focusInput = true)),
        SettingEntry(R.string.module_messages, listOf(HOME), R.string.srch_k_msgs, MessageShieldRoute(), SettingToggle.MESSAGES),
        SettingEntry(R.string.och_rules, listOf(HOME, ADVANCED), R.string.srch_k_rules, RulesRoute, expert = true),
        SettingEntry(R.string.module_scanner, listOf(HOME), R.string.srch_k_scan, ScanRoute),
        SettingEntry(R.string.srch_t_scan_new, listOf(R.string.module_scanner), R.string.srch_k_scannew, ScanRoute, SettingToggle.SCAN_NEW),
        SettingEntry(R.string.set_services, listOf(HOME, ADVANCED), R.string.srch_k_services, SettingsSectionRoute(SettingsSection.SERVICES.name), expert = true),
        SettingEntry(R.string.onb_perm_notifications, listOf(HOME), R.string.srch_k_notif, NotificationsRoute),
        SettingEntry(R.string.set_appearance, listOf(HOME), R.string.srch_k_theme, SettingsSectionRoute(SettingsSection.APPEARANCE.name)),
        SettingEntry(R.string.set_amoled, listOf(HOME, R.string.set_appearance), R.string.srch_k_amoled, SettingsSectionRoute(SettingsSection.APPEARANCE.name), SettingToggle.AMOLED),
        SettingEntry(R.string.set_app_lock, listOf(HOME, R.string.och_privacy), R.string.srch_k_lock, SettingsSectionRoute(SettingsSection.PRIVACY.name), SettingToggle.APP_LOCK),
        SettingEntry(R.string.set_hide_recents, listOf(HOME, R.string.och_privacy), R.string.srch_k_recents, SettingsSectionRoute(SettingsSection.PRIVACY.name), SettingToggle.HIDE_RECENTS),
        SettingEntry(R.string.set_backup, listOf(HOME), R.string.srch_k_backup, SettingsSectionRoute(SettingsSection.BACKUP.name)),
        SettingEntry(R.string.mv_title, listOf(HOME, R.string.set_backup), R.string.srch_k_transfer, TransferRoute, check = true),
        SettingEntry(R.string.mode_card_title, listOf(HOME), R.string.srch_k_mode, SettingsSectionRoute(SettingsSection.MODE.name)),
        SettingEntry(R.string.set_updates, listOf(HOME, R.string.set_about), R.string.srch_k_updates, SettingsSectionRoute(SettingsSection.UPDATES.name)),
        SettingEntry(R.string.au_title, listOf(HOME, R.string.set_about, R.string.set_updates), R.string.srch_k_autoupdate, SettingsSectionRoute(SettingsSection.UPDATES.name), SettingToggle.AUTO_UPDATE),
        SettingEntry(R.string.set_about, listOf(HOME), R.string.srch_k_about, SettingsSectionRoute(SettingsSection.ABOUT.name)),

        SettingEntry(R.string.trouble_title, listOf(BLOCKER), R.string.srch_k_trouble, TroubleshootRoute(), check = true),
        SettingEntry(R.string.srch_t_bank_problem, listOf(R.string.trouble_title), R.string.srch_k_bankp, TroubleshootRoute(Problem.BANK.name), check = true),
        SettingEntry(R.string.srch_t_no_net, listOf(R.string.trouble_title), R.string.srch_k_nonet, TroubleshootRoute(Problem.NO_INTERNET.name), check = true),
        SettingEntry(R.string.srch_t_battery, listOf(R.string.trouble_title), R.string.srch_k_battery, TroubleshootRoute(Problem.BATTERY.name), check = true),
        SettingEntry(R.string.ka_title, listOf(HOME), R.string.srch_k_keepalive, KeepAliveRoute, check = true),
        SettingEntry(R.string.home_selftest, listOf(HOME), R.string.srch_k_test, DiagnosticsRoute, check = true),
        SettingEntry(R.string.srch_t_test_dns, listOf(HOME, R.string.home_selftest), R.string.srch_k_strict, DiagnosticsRoute, check = true, expert = true),
        SettingEntry(R.string.srch_t_log, listOf(R.string.nav_network, R.string.net_tab_log), R.string.srch_k_log, NetworkRoute(NetworkTab.LOG.ordinal), check = true, expert = true),
        SettingEntry(R.string.nrep_title, listOf(R.string.nav_network), R.string.srch_k_report, PrivacyReportRoute, check = true),
        SettingEntry(R.string.srch_t_check_link, listOf(R.string.module_links), R.string.srch_k_checklink, LinkCheckRoute(), check = true),
        SettingEntry(R.string.srch_t_check_msg, listOf(R.string.module_messages), R.string.srch_k_checkmsg, MessageShieldRoute(), check = true),
        SettingEntry(R.string.qr_label, listOf(R.string.module_links), R.string.srch_k_qr, QrRoute, check = true),
        SettingEntry(R.string.pa_anti_trojan_title, listOf(R.string.module_scanner), R.string.srch_k_audit, PermissionAuditRoute, check = true),
        SettingEntry(R.string.tr_title, listOf(R.string.module_scanner), R.string.srch_k_radar, TrackerRadarRoute, check = true),
        SettingEntry(R.string.och_system, listOf(HOME, ADVANCED), R.string.srch_k_system, HardeningRoute, check = true, expert = true),
        SettingEntry(R.string.tools_chip_label, listOf(HOME), R.string.srch_k_tools, SecurityToolsRoute, check = true),
        SettingEntry(R.string.sg_title, listOf(HOME), R.string.srch_k_scam, ScamGuideRoute, check = true),
        SettingEntry(R.string.panic_title, listOf(HOME, ADVANCED), R.string.srch_k_panic, PanicRoute, check = true, expert = true),
        SettingEntry(R.string.help_title, listOf(HOME), R.string.srch_k_help, HelpRoute, check = true),
    )

    /** Małe litery bez znaków diakrytycznych: „śledzenie” znajduje się też po „sledzenie”. */
    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).replace(MARKS, "")

    private val MARKS = Regex("\\p{Mn}+")
    private val SPLIT = Regex("[^\\p{L}\\p{N}]+")

    private fun words(s: String) = normalize(s).split(SPLIT).filter { it.isNotEmpty() }

    /**
     * Każde słowo zapytania musi pasować do początku jakiegoś słowa (polskie końcówki: od 5 liter wystarczy wspólny
     * rdzeń, więc „reklama” znajduje „reklamy”). Kolejność: trafienie w nazwie, potem w ścieżce, potem w synonimach.
     */
    fun search(query: String, all: List<ResolvedEntry>): List<ResolvedEntry> {
        val terms = words(query)
        if (terms.isEmpty()) return emptyList()
        return all.mapNotNull { e ->
            val title = words(e.title)
            val keys = words(e.keywords)
            val path = words(e.path)
            var score = 0
            for (t in terms) {
                score += when {
                    title.any { it == t } -> 12
                    title.any { it.startsWith(t) } -> 10
                    title.any { sameStem(it, t) } -> 8
                    keys.any { it == t } -> 6
                    keys.any { it.startsWith(t) } -> 5
                    keys.any { sameStem(it, t) } -> 4
                    path.any { it.startsWith(t) } -> 2
                    else -> return@mapNotNull null
                }
            }
            if (title.isNotEmpty() && title.first().startsWith(terms.first())) score += 3
            e to score
        }.sortedByDescending { it.second }.map { it.first }
    }

    private fun sameStem(word: String, term: String): Boolean {
        if (term.length < 5 || word.length < 4) return false
        val stem = term.dropLast(if (term.length >= 8) 2 else 1)
        return word.startsWith(stem)
    }

    /** Fragmenty [text] pasujące do zapytania — do podświetlenia. Długość liter zostaje, bo zamieniamy znak na znak. */
    fun highlights(text: String, query: String): List<IntRange> {
        val plain = buildString { text.forEach { ch -> append(normalize(ch.toString()).firstOrNull() ?: ' ') } }
        return words(query).flatMap { t ->
            generateSequence(plain.indexOf(t)) { plain.indexOf(t, it + t.length) }
                .takeWhile { it >= 0 }
                .filter { it == 0 || !plain[it - 1].isLetterOrDigit() }
                .map { it until it + t.length }
                .toList()
        }.sortedBy { it.first }
    }
}
