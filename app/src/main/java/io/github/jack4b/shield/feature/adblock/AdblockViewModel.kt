package io.github.jack4b.shield.feature.adblock

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.adblock.AdblockList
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
    val lists: Map<AdblockList, ListStatus> = emptyMap(),
    val log: List<QueryLogEntry> = emptyList(),
    val downloading: Set<AdblockList> = emptySet(),
    val message: String? = null,
)

class AdblockViewModel(private val repo: AdblockRepository, private val runtime: AdblockRuntime) : ViewModel() {
    private val local = MutableStateFlow(Pair(emptySet<AdblockList>(), null as String?))

    val uiState: StateFlow<AdblockUiState> = combine(repo.settings, runtime.state, repo.listStatus, runtime.log, local) { s, vpn, lists, log, l ->
        AdblockUiState(s, vpn, lists, log, l.first, l.second)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdblockUiState())

    /** Włączenie po zgodzie na VPN: najpierw brakujące listy (przy pierwszym uruchomieniu), potem usługa. */
    fun start(context: Context) {
        viewModelScope.launch {
            val s = repo.current()
            val missing = s.lists.filter { it !in repo.listStatus.value }
            missing.forEach { downloadInternal(it) }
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
    fun setList(list: AdblockList, on: Boolean) = launch {
        repo.setList(list, on)
        if (on && list !in repo.listStatus.value) downloadInternal(list)
    }
    fun refreshLists() = launch { repo.current().lists.forEach { downloadInternal(it) } }
    fun setSecurity(v: Boolean) = launch { repo.setSecurityFeeds(v) }
    fun setUpstream(v: DnsUpstream) = launch { repo.setUpstream(v) }
    fun setNxdomain(v: Boolean) = launch { repo.setNxdomain(v) }
    fun setLog(v: Boolean) = launch {
        repo.setLogEnabled(v)
        if (!v) runtime.clearLog()
    }
    fun clearLog() = runtime.clearLog()
    fun addDomain(domain: String, block: Boolean) = launch {
        val ok = repo.addUserDomain(domain, block)
        message(if (ok) null else "To nie wygląda na domenę (np. reklamy.example.pl)")
    }
    fun removeDomain(domain: String) = launch { repo.removeUserDomain(domain) }
    fun consumeMessage() = message(null)

    private fun message(m: String?) = local.update { it.copy(second = m) }

    private suspend fun downloadInternal(list: AdblockList) {
        local.update { it.copy(first = it.first + list) }
        repo.download(list).onFailure { e -> message("${list.displayName}: ${e.message ?: "błąd pobierania"}") }
        local.update { it.copy(first = it.first - list) }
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
