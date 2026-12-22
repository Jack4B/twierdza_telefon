package io.github.jack4b.shield.feature.troubleshoot

import androidx.annotation.StringRes
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.DnsLink
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.feature.adblock.AdblockUiState

/** Z czym przychodzi użytkownik — opis objawu, nie nazwa funkcji. */
enum class Problem(@StringRes val title: Int, @StringRes val subtitle: Int) {
    APP(R.string.tr_p_app, R.string.tr_p_app_sub),
    BANK(R.string.tr_p_bank, R.string.tr_p_bank_sub),
    NO_INTERNET(R.string.tr_p_net, R.string.tr_p_net_sub),
    ADS(R.string.tr_p_ads, R.string.tr_p_ads_sub),
    BATTERY(R.string.tr_p_battery, R.string.tr_p_battery_sub),
    SILENT(R.string.tr_p_silent, R.string.tr_p_silent_sub),
}

/** Co robi przycisk przy ustaleniu. */
enum class TroubleFix(@StringRes val label: Int) {
    PANIC_OFF(R.string.tr_f_lockdown_fix),
    ENABLE(R.string.tr_f_off_fix),
    RESUME(R.string.tr_f_resume_fix),
    PAUSE(R.string.tr_f_pause_fix),
    FIREWALL_OFF(R.string.tr_f_fw_fix),
    BANK_MODE(R.string.tr_f_bank_fix),
    BANKS_BYPASS(R.string.tr_f_bank_off_fix),
    OPEN_BANKS(R.string.tr_f_bank_list_fix),
    OPEN_DNS(R.string.tr_f_dns_fix),
    OPEN_LISTS(R.string.tr_f_lists_fix),
    OPEN_HTTPS(R.string.tr_f_https_off_fix),
    CHECK_HTTPS(R.string.tr_f_https_bad_fix),
    OPEN_APPS(R.string.tr_f_apps_fix),
    PHONE_NETWORK(R.string.tr_f_net_fix),
    WIREGUARD_OFF(R.string.wg_turn_off),
    OPEN_WIREGUARD(R.string.wg_open),
    SELF_TEST(R.string.tr_f_test_fix),
}

/** Ustalenie: [CAUSE] = to prawie na pewno to, [TRY] = warto sprawdzić, [INFO] = wyjaśnienie bez winy Tarczy. */
data class Finding(val kind: Kind, @StringRes val title: Int, @StringRes val text: Int, val fix: TroubleFix? = null) {
    enum class Kind { CAUSE, TRY, INFO }
}

/**
 * Diagnoza na podstawie bieżącego stanu blokera, bez sieci i bez Androida (test JVM). Kolejność = kolejność na ekranie:
 * najpierw pewne przyczyny, potem rzeczy do sprawdzenia, na końcu wyjaśnienia.
 */
object Troubleshooter {
    fun diagnose(problem: Problem, state: AdblockUiState, now: Long = System.currentTimeMillis()): List<Finding> {
        val s = state.settings
        val vpn = state.vpn
        val banking = vpn.isBankingMode(now)
        val on = vpn.status == VpnStatus.ON
        val paused = on && s.isPaused(now)
        val out = mutableListOf<Finding>()
        fun cause(title: Int, text: Int, fix: TroubleFix? = null) { out += Finding(Finding.Kind.CAUSE, title, text, fix) }
        fun tryIt(title: Int, text: Int, fix: TroubleFix? = null) { out += Finding(Finding.Kind.TRY, title, text, fix) }
        fun info(title: Int, text: Int, fix: TroubleFix? = null) { out += Finding(Finding.Kind.INFO, title, text, fix) }

        // Tryb paniki odcina wszystkie aplikacje — bez jego wyłączenia reszta rad nic nie da.
        if (s.lockdownMode && on && problem in setOf(Problem.APP, Problem.BANK, Problem.NO_INTERNET)) {
            cause(R.string.tr_f_lockdown, R.string.tr_f_lockdown_sub, TroubleFix.PANIC_OFF)
        }
        if (on && vpn.serverDown && problem in setOf(Problem.APP, Problem.NO_INTERNET)) {
            cause(R.string.tr_f_wg_down, R.string.tr_f_wg_down_sub, TroubleFix.WIREGUARD_OFF)
        }
        val dnsDown = on && !paused && s.isDnsEncryptedEffective && vpn.dnsLink == DnsLink.ENCRYPTED_DOWN

        when (problem) {
            Problem.APP -> {
                when {
                    vpn.status == VpnStatus.STANDBY && !banking -> info(R.string.tr_f_standby, R.string.tr_f_standby_sub)
                    !on && !banking -> info(R.string.tr_f_off, R.string.tr_f_off_sub, TroubleFix.PHONE_NETWORK)
                    paused -> info(R.string.tr_f_paused, R.string.tr_f_paused_sub, TroubleFix.RESUME)
                }
                if (dnsDown) cause(R.string.tr_f_dns_down, R.string.tr_f_dns_down_sub, TroubleFix.OPEN_DNS)
                if (on && vpn.httpsPausedByServer && !vpn.serverDown) tryIt(R.string.tr_f_wg_on, R.string.tr_f_wg_on_sub, TroubleFix.OPEN_WIREGUARD)
                if (on && s.blockNewApps) tryIt(R.string.tr_f_newapps, R.string.tr_f_newapps_sub, TroubleFix.OPEN_APPS)
            }
            Problem.BANK -> {
                when {
                    banking -> info(R.string.tr_f_bank_now, R.string.tr_f_bank_now_sub)
                    vpn.status == VpnStatus.STANDBY -> info(R.string.tr_f_standby, R.string.tr_f_standby_sub)
                    !on -> info(R.string.tr_f_off, R.string.tr_f_off_sub, TroubleFix.PHONE_NETWORK)
                    else -> tryIt(R.string.tr_f_bank_mode, R.string.tr_f_bank_mode_sub, TroubleFix.BANK_MODE)
                }
                if (!s.excludeBankingApps) cause(R.string.tr_f_bank_off, R.string.tr_f_bank_off_sub, TroubleFix.BANKS_BYPASS)
                else tryIt(R.string.tr_f_bank_list, R.string.tr_f_bank_list_sub, TroubleFix.OPEN_BANKS)
            }
            Problem.NO_INTERNET -> {
                if (dnsDown) cause(R.string.tr_f_dns_down, R.string.tr_f_dns_down_sub, TroubleFix.OPEN_DNS)
                when {
                    vpn.status == VpnStatus.STANDBY && !banking -> info(R.string.tr_f_standby, R.string.tr_f_standby_sub, TroubleFix.PHONE_NETWORK)
                    !on -> info(R.string.tr_f_off, R.string.tr_f_off_sub, TroubleFix.PHONE_NETWORK)
                    paused -> info(R.string.tr_f_paused, R.string.tr_f_paused_sub, TroubleFix.PHONE_NETWORK)
                    else -> tryIt(R.string.tr_f_pause, R.string.tr_f_pause_sub, TroubleFix.PAUSE)
                }
                if (on && s.fullFirewall && !s.httpsFiltering) tryIt(R.string.tr_f_fw, R.string.tr_f_fw_net_sub, TroubleFix.FIREWALL_OFF)
            }
            Problem.ADS -> {
                when {
                    vpn.status == VpnStatus.STANDBY && !banking -> cause(R.string.tr_f_standby, R.string.tr_f_standby_sub)
                    !on && !banking -> cause(R.string.tr_f_off, R.string.tr_f_off_ads_sub, TroubleFix.ENABLE)
                    paused -> cause(R.string.tr_f_paused, R.string.tr_f_paused_ads_sub, TroubleFix.RESUME)
                }
                if (s.allLists.none { it.id in s.lists && (state.lists[it.id]?.entries ?: 0) > 0 }) {
                    cause(R.string.tr_f_lists, R.string.tr_f_lists_sub, TroubleFix.OPEN_LISTS)
                }
                if (on && vpn.privateDnsBypass) cause(R.string.tr_f_privdns, R.string.tr_f_privdns_sub, TroubleFix.PHONE_NETWORK)
                when {
                    !s.httpsFiltering -> tryIt(R.string.tr_f_https_off, R.string.tr_f_https_off_sub, TroubleFix.OPEN_HTTPS)
                    on && vpn.httpsPausedByServer -> info(R.string.tr_f_wg_https, R.string.wg_https_paused, TroubleFix.OPEN_WIREGUARD)
                    on && (!vpn.httpsActive || vpn.httpsBypassedApps.isNotEmpty()) -> cause(R.string.tr_f_https_bad, R.string.tr_f_https_bad_sub, TroubleFix.CHECK_HTTPS)
                }
                info(R.string.tr_f_app_ads, R.string.tr_f_app_ads_sub)
            }
            Problem.BATTERY -> {
                when {
                    s.fullFirewall && s.httpsFiltering -> cause(R.string.tr_f_fw, R.string.tr_f_fw_https_sub, TroubleFix.OPEN_HTTPS)
                    s.fullFirewall -> cause(R.string.tr_f_fw, R.string.tr_f_fw_bat_sub, TroubleFix.FIREWALL_OFF)
                    else -> info(R.string.tr_f_bat_ok, R.string.tr_f_bat_ok_sub)
                }
                info(R.string.tr_f_bat_note, R.string.tr_f_bat_note_sub)
            }
            Problem.SILENT -> tryIt(R.string.tr_f_test, R.string.tr_f_test_sub, TroubleFix.SELF_TEST)
        }
        return out.sortedBy { it.kind }
    }
}
