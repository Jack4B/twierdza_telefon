package io.github.jack4b.shield.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.calls.ScreenedCall
import io.github.jack4b.shield.data.calls.UnblockResult
import io.github.jack4b.shield.data.links.CheckedLink
import io.github.jack4b.shield.data.links.LinkHistoryRepository
import io.github.jack4b.shield.data.messages.MessageRule
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.messages.ScreenedMessage
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Wpis historii — połączenie albo wiadomość. */
sealed interface HistoryEntry {
    val key: String
    val timestamp: Long
}

data class HistoryItem(
    val call: ScreenedCall,
    /** Numer jest już na liście zaufanych. */
    val trusted: Boolean,
    /** Numer jest jawnie zablokowany (reguła "numer"). */
    val blockedExplicitly: Boolean,
) : HistoryEntry {
    override val key: String get() = "c${call.id}"
    override val timestamp: Long get() = call.timestamp
}

data class MessageItem(val message: ScreenedMessage, val senderTrusted: Boolean) : HistoryEntry {
    override val key: String get() = "m${message.id}"
    override val timestamp: Long get() = message.timestamp
}

data class LinkItem(val link: CheckedLink) : HistoryEntry {
    override val key: String get() = "l${link.id}"
    override val timestamp: Long get() = link.timestamp
}

data class ScanAlertItem(val alert: io.github.jack4b.shield.data.scan.ScanAlert) : HistoryEntry {
    override val key: String get() = "s${alert.id}"
    override val timestamp: Long get() = alert.timestamp
}

enum class HistoryFilter { ALL, CALLS, MESSAGES, LINKS, ADS }

/** Zablokowane domeny (bloker reklam) — dziś i 7 dni, bez podziału na aplikacje. */
data class AdsHistory(
    val today: Map<String, Int> = emptyMap(),
    val week: Map<String, Int> = emptyMap(),
    val blockedToday: Int = 0,
    val adblockOn: Boolean = false,
    val userAllowed: Set<String> = emptySet(),
)

data class HistoryUiState(
    val loaded: Boolean = false,
    val filter: HistoryFilter = HistoryFilter.ALL,
    val entries: List<HistoryEntry> = emptyList(),
    val callCount: Int = 0,
    val messageCount: Int = 0,
    val linkCount: Int = 0,
    val scanAlertCount: Int = 0,
    val ads: AdsHistory = AdsHistory(),
) {
    val totalCount: Int get() = callCount + messageCount + linkCount + scanAlertCount
}

sealed interface HistoryEvent {
    data class Unblocked(val number: String, val result: UnblockResult) : HistoryEvent
    data class Blocked(val number: String, val rule: CallRule?) : HistoryEvent
    data class CallDeleted(val call: ScreenedCall) : HistoryEvent
    data class SenderTrusted(val sender: String, val rule: MessageRule?) : HistoryEvent
    data class MessageDeleted(val message: ScreenedMessage) : HistoryEvent
    data class LinkDeleted(val link: CheckedLink) : HistoryEvent
    data class Reported(val number: String, val result: io.github.jack4b.shield.data.services.ReportResult) : HistoryEvent
}

class HistoryViewModel(
    private val calls: CallShieldRepository,
    private val messages: MessageShieldRepository,
    private val links: LinkHistoryRepository,
    private val apiKeyStore: io.github.jack4b.shield.data.secrets.ApiKeyStore? = null,
    private val reporter: io.github.jack4b.shield.data.services.PhoneBlockReporter = io.github.jack4b.shield.data.services.PhoneBlockReporter(),
    private val adblockRuntime: io.github.jack4b.shield.data.adblock.AdblockRuntime? = null,
    private val adblockStats: io.github.jack4b.shield.data.adblock.AdblockStatsStore? = null,
    private val adblockRepo: io.github.jack4b.shield.data.adblock.AdblockRepository? = null,
    private val scanAlerts: io.github.jack4b.shield.data.scan.ScanAlertStore? = null,
) : ViewModel() {

    /** Poprzednie 6 dni z plików statystyk (raz przy otwarciu) + dziś na żywo. */
    private val pastDomains = kotlinx.coroutines.flow.flow {
        emit(io.github.jack4b.shield.data.adblock.mergeDomains(adblockStats?.week()?.dropLast(1)?.map { it.domains }.orEmpty()))
    }.flowOn(kotlinx.coroutines.Dispatchers.IO)

    private val ads: kotlinx.coroutines.flow.Flow<AdsHistory> = if (adblockRuntime == null) {
        kotlinx.coroutines.flow.flowOf(AdsHistory())
    } else {
        combine(adblockRuntime.domainsToday, adblockRuntime.today, adblockRuntime.state, pastDomains, adblockRepo?.settings ?: kotlinx.coroutines.flow.flowOf(null)) { today, day, vpn, past, settings ->
            AdsHistory(
                today = today,
                week = io.github.jack4b.shield.data.adblock.mergeDomains(listOf(past, today)),
                blockedToday = day.blockedSum,
                adblockOn = vpn.status == io.github.jack4b.shield.data.adblock.VpnStatus.ON,
                userAllowed = settings?.userAllowed.orEmpty(),
            )
        }
    }

    private val filter = MutableStateFlow(HistoryFilter.ALL)

    private val filterLinksAndAlerts = combine(
        filter,
        links.history,
        scanAlerts?.alerts ?: kotlinx.coroutines.flow.flowOf(emptyList()),
    ) { f, l, a -> Triple(f, l, a) }

    fun allowDomain(domain: String) = launch { adblockRepo?.addUserDomain(domain, block = false) }

    val uiState: StateFlow<HistoryUiState> = combine(
        calls.history,
        calls.rules,
        messages.history,
        messages.rules,
        filterLinksAndAlerts,
    ) { callHistory, callRules, messageHistory, messageRules, (filter, linkHistory, alertHistory) ->
        val trusted = callRules.filter { it.list == RuleList.ALLOW && it.kind == RuleKind.NUMBER }.map { it.value }.toSet()
        val blocked = callRules.filter { it.list == RuleList.BLOCK && it.kind == RuleKind.NUMBER }.map { it.value }.toSet()
        val trustedSenders = messageRules.filter { it.type == MessageRuleType.TRUSTED_SENDER }
            .map { MessageAnalyzer.normalizeSender(it.value) }.toSet()

        val callItems = callHistory.map { HistoryItem(it, it.number in trusted, it.number in blocked) }
        val messageItems = messageHistory.map { m ->
            MessageItem(m, m.sender != null && MessageAnalyzer.normalizeSender(m.sender) in trustedSenders)
        }
        val linkItems = linkHistory.map(::LinkItem)
        val scanItems = alertHistory.map(::ScanAlertItem)
        val entries = when (filter) {
            HistoryFilter.ALL -> (callItems + messageItems + linkItems + scanItems).sortedByDescending { it.timestamp }
            HistoryFilter.CALLS -> callItems
            HistoryFilter.MESSAGES -> messageItems
            HistoryFilter.LINKS -> linkItems
            HistoryFilter.ADS -> emptyList()
        }
        HistoryUiState(true, filter, entries, callItems.size, messageItems.size, linkItems.size, scanItems.size)
    }.let { base -> combine(base, ads) { st, a -> st.copy(ads = a) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    private val _events = Channel<HistoryEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun setFilter(value: HistoryFilter) {
        filter.value = value
    }

    fun unblock(item: HistoryItem) {
        val number = item.call.number ?: return
        viewModelScope.launch { _events.send(HistoryEvent.Unblocked(number, calls.unblock(number))) }
    }

    fun undoUnblock(result: UnblockResult) = launch { calls.undoUnblock(result) }

    fun block(item: HistoryItem) {
        val number = item.call.number ?: return
        viewModelScope.launch { _events.send(HistoryEvent.Blocked(number, calls.blockNumber(number))) }
    }

    fun undoBlock(rule: CallRule) = launch { calls.deleteRule(rule) }

    /** Zgłoszenie do PhoneBlock — tylko numer i kategoria, z kluczem użytkownika. */
    fun report(item: HistoryItem, category: io.github.jack4b.shield.data.services.SpamCategory) {
        val number = item.call.number ?: return
        launch {
            val key = apiKeyStore?.get(io.github.jack4b.shield.data.services.ExternalService.PHONEBLOCK)
            _events.send(HistoryEvent.Reported(number, reporter.report(key, number, category)))
        }
    }

    fun delete(item: HistoryItem) {
        viewModelScope.launch {
            calls.deleteHistory(item.call)
            _events.send(HistoryEvent.CallDeleted(item.call))
        }
    }

    fun restore(call: ScreenedCall) = launch { calls.restoreHistory(call) }

    /** "To nie oszustwo" — nadawca do zaufanych (fałszywy alarm). */
    fun trustSender(item: MessageItem) {
        val sender = item.message.sender ?: return
        viewModelScope.launch {
            _events.send(HistoryEvent.SenderTrusted(sender, messages.addRule(MessageRuleType.TRUSTED_SENDER, sender)))
        }
    }

    fun undoTrust(rule: MessageRule) = launch { messages.deleteRule(rule) }

    fun delete(item: MessageItem) {
        viewModelScope.launch {
            messages.delete(item.message)
            _events.send(HistoryEvent.MessageDeleted(item.message))
        }
    }

    fun restore(message: ScreenedMessage) = launch { messages.restore(message) }

    fun delete(item: LinkItem) {
        viewModelScope.launch {
            links.delete(item.link)
            _events.send(HistoryEvent.LinkDeleted(item.link))
        }
    }

    fun restore(link: CheckedLink) = launch { links.restore(link) }

    fun deleteScanAlert(id: Long) {
        scanAlerts?.remove(id)
    }

    fun clearAll() = launch {
        when (uiState.value.filter) {
            HistoryFilter.ALL -> {
                calls.clearHistory()
                messages.clearHistory()
                links.clear()
                scanAlerts?.clear()
            }
            HistoryFilter.CALLS -> calls.clearHistory()
            HistoryFilter.MESSAGES -> messages.clearHistory()
            HistoryFilter.LINKS -> links.clear()
            HistoryFilter.ADS -> {
                withContext(kotlinx.coroutines.Dispatchers.IO) { adblockStats?.clear() }
                adblockRuntime?.domainCounter?.clear()
                adblockRuntime?.appStats?.clear()
                adblockRuntime?.publishApps()
            }
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                HistoryViewModel(
                    c.callShieldRepository, c.messageShieldRepository, c.linkHistoryRepository, c.apiKeyStore,
                    adblockRuntime = c.adblockRuntime, adblockStats = c.adblockStats, adblockRepo = c.adblockRepository,
                    scanAlerts = c.scanAlertStore,
                )
            }
        }
    }
}
