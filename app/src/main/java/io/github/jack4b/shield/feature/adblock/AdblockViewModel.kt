package io.github.jack4b.shield.feature.adblock

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.adblock.FilterList
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.AdblockRuntime
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.DnsUpstream
import io.github.jack4b.shield.data.adblock.ListStatus
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.data.adblock.VpnState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdblockUiState(
    val settings: AdblockSettings = AdblockSettings(),
    val vpn: VpnState = VpnState(),
    val lists: Map<String, ListStatus> = emptyMap(),
    val log: List<QueryLogEntry> = emptyList(),
    val downloading: Set<String> = emptySet(),
    val message: String? = null,
    val today: io.github.jack4b.shield.data.adblock.DayStats = io.github.jack4b.shield.data.adblock.DayStats(),
    val appsToday: Map<String, io.github.jack4b.shield.data.adblock.AppStat> = emptyMap(),
)

class AdblockViewModel(private val repo: AdblockRepository, private val runtime: AdblockRuntime) : ViewModel() {
    private val local = MutableStateFlow(Pair(emptySet<String>(), null as String?))

    val uiState: StateFlow<AdblockUiState> = combine(
        combine(repo.settings, runtime.state, repo.listStatus, runtime.log, local) { s, vpn, lists, log, l ->
            AdblockUiState(s, vpn, lists, log, l.first, l.second)
        },
        runtime.today,
        runtime.appToday,
    ) { st, today, apps -> st.copy(today = today, appsToday = apps) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdblockUiState())

    fun unblockApp(pkg: String, minutes: Int) = launch { repo.unblockAppFor(pkg, minutes) }
    fun blockApp(pkg: String) = launch { repo.setAppBlocked(pkg, true) }

    /** Włączenie po zgodzie na VPN: najpierw brakujące listy (przy pierwszym uruchomieniu), potem usługa. */
    fun start(context: Context) {
        viewModelScope.launch {
            val s = repo.current()
            s.allLists.filter { it.id in s.lists && it.id !in repo.listStatus.value }.forEach { downloadInternal(it) }
            repo.setEnabled(true)
            ShieldVpnService.start(context.applicationContext)
        }
    }

    fun stop(context: Context) {
        viewModelScope.launch {
            repo.setEnabled(false)
            ShieldVpnService.stop(context.applicationContext)
        }
    }

    fun pause(minutes: Int) = launch { repo.pauseFor(minutes) }
    fun resume() = launch { repo.resume() }
    fun setList(list: FilterList, on: Boolean) = launch {
        repo.setList(list.id, on)
        if (on && list.id !in repo.listStatus.value) downloadInternal(list)
    }
    fun refreshLists() = launch {
        val s = repo.current()
        s.allLists.filter { it.id in s.lists }.forEach { downloadInternal(it) }
    }
    fun addCustomList(name: String, url: String) = launch {
        local.update { it.copy(first = it.first + "custom_new") }
        repo.addCustomList(name, url)
            .onSuccess { (l, n) -> message("Dodano „${l.displayName}”: ${"%,d".format(n).replace(',', '\u00A0')} domen") }
            .onFailure { e -> message(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_add_failed, e.message ?: io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_generic))) }
        local.update { it.copy(first = it.first - "custom_new") }
    }
    fun removeCustomList(list: FilterList) = launch { repo.removeCustomList(list) }
    fun setSecurity(v: Boolean) = launch { repo.setSecurityFeeds(v) }
    fun setUpstream(v: DnsUpstream) = launch { repo.setUpstream(v) }
    fun setNxdomain(v: Boolean) = launch { repo.setNxdomain(v) }
    fun setLog(v: Boolean) = launch {
        repo.setLogEnabled(v)
        if (!v) runtime.clearLog()
    }
    fun clearLog() = runtime.clearLog()
    fun setBlockBrowserDoh(v: Boolean) = launch { repo.setBlockBrowserDoh(v) }
    fun setIpv6(v: Boolean) = launch { repo.setIpv6(v) }
    fun setAutostart(v: Boolean) = launch { repo.setAutostart(v) }
    fun setAutoRefresh(v: Boolean) = launch { repo.setAutoRefresh(v) }
    fun setNotificationStats(v: Boolean) = launch { repo.setNotificationStats(v) }
    fun setCacheSeconds(v: Int) = launch { repo.setCacheSeconds(v) }
    fun setEncryptedDns(v: Boolean) = launch { repo.setEncryptedDns(v) }
    fun addDomain(domain: String, block: Boolean) = launch {
        val ok = repo.addUserDomain(domain, block)
        message(if (ok) null else io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.ab_not_domain))
    }
    fun removeDomain(domain: String) = launch { repo.removeUserDomain(domain) }
    fun consumeMessage() = message(null)

    private fun message(m: String?) = local.update { it.copy(second = m) }

    private suspend fun downloadInternal(list: FilterList) {
        local.update { it.copy(first = it.first + list.id) }
        repo.download(list).onFailure { e -> message(list.displayName + ": " + (e.message ?: io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_download))) }
        local.update { it.copy(first = it.first - list.id) }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                AdblockViewModel(c.adblockRepository, c.adblockRuntime)
            }
        }
    }
}
