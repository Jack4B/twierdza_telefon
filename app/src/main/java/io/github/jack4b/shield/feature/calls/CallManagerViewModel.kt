package io.github.jack4b.shield.feature.calls

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.AppContainer
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.calls.CallLogReader
import io.github.jack4b.shield.data.calls.LoggedCall
import io.github.jack4b.shield.data.calls.UnblockResult
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.PhoneBlockReporter
import io.github.jack4b.shield.data.services.ReportResult
import io.github.jack4b.shield.data.services.SpamCategory
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CallManagerUiState(
    /** Zgoda na odczyt rejestru połączeń. */
    val permission: Boolean = false,
    val loaded: Boolean = false,
    val callers: List<Caller> = emptyList(),
    /** Call Shield włączony w ustawieniach (rola sprawdzana osobno na ekranie). */
    val shieldEnabled: Boolean = true,
    val homeCountryCode: String = PhoneNumbers.DEFAULT_COUNTRY_CODE,
)

sealed interface CallManagerEvent {
    data class Blocked(val number: String, val rule: CallRule) : CallManagerEvent
    data class AlreadyBlocked(val number: String) : CallManagerEvent
    data class Trusted(val number: String, val result: UnblockResult) : CallManagerEvent
    data class Unblocked(val number: String, val result: UnblockResult) : CallManagerEvent
    data class TrustRemoved(val number: String, val rule: CallRule) : CallManagerEvent
    data class Reported(val number: String, val result: ReportResult) : CallManagerEvent
    data class PhoneBlockChecked(val number: String, val result: io.github.jack4b.shield.data.services.PhoneBlockCheck) : CallManagerEvent
    data object Invalid : CallManagerEvent
}

/** [context] to zawsze kontekst aplikacji (fabryka) — nie wycieka aktywność. */
@android.annotation.SuppressLint("StaticFieldLeak")
@OptIn(ExperimentalCoroutinesApi::class)
class CallManagerViewModel(
    private val c: AppContainer,
    private val context: Context,
    private val reporter: PhoneBlockReporter = PhoneBlockReporter(),
    private val lookup: io.github.jack4b.shield.data.services.PhoneBlockLookup = io.github.jack4b.shield.data.services.PhoneBlockLookup(),
) : ViewModel() {

    private val log = MutableStateFlow<List<LoggedCall>?>(null)
    private val permission = MutableStateFlow(CallLogReader.hasPermission(context))
    private val _events = Channel<CallManagerEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val uiState: StateFlow<CallManagerUiState> = combine(
        log, permission, c.settingsRepository.settings, c.callShieldRepository.rules,
    ) { calls, perm, settings, rules ->
        val home = c.countryCodeProvider.current()
        CallManagerUiState(
            permission = perm,
            loaded = calls != null,
            callers = CallManagerLogic.build(calls.orEmpty(), home, rules, settings.callPolicy, c.callScreeningEngine, c.feedRepository.numberReputation),
            shieldEnabled = settings.callPolicy.enabled,
            homeCountryCode = home,
        )
    }.mapLatest { it }.flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CallManagerUiState(permission = permission.value))

    /** Ponowny odczyt rejestru (po zgodzie i przy każdym powrocie na ekran). */
    fun reload() {
        viewModelScope.launch(Dispatchers.IO) {
            val granted = CallLogReader.hasPermission(context)
            permission.value = granted
            log.value = if (granted) CallLogReader.read(context) else emptyList()
        }
    }

    /** Ocena wpisanego numeru — kontakt, reguły, PhoneBlock, zestawy prefiksów. */
    suspend fun check(text: String): Caller? = withContext(Dispatchers.IO) {
        val home = c.countryCodeProvider.current()
        val number = PhoneNumbers.normalize(text, home) ?: return@withContext null
        val settings = c.settingsRepository.settings.first()
        CallManagerLogic.evaluate(
            number, Contacts.name(context, text), home, c.callShieldRepository.currentRules(),
            settings.callPolicy, c.callScreeningEngine, c.feedRepository.numberReputation,
        )
    }

    fun block(number: String) = launch {
        val rule = c.callShieldRepository.blockNumber(number)
        _events.send(if (rule != null) CallManagerEvent.Blocked(number, rule) else CallManagerEvent.AlreadyBlocked(number))
    }

    /** Blokada prefiksu wpisanego ręcznie (np. „+48 22”, „800”, „#8080”). */
    fun blockPrefix(text: String) = launch {
        val prefix = PhoneNumbers.normalizePrefix(text, c.countryCodeProvider.current())
        if (prefix == null) {
            _events.send(CallManagerEvent.Invalid)
            return@launch
        }
        val rule = c.callShieldRepository.addRule(RuleList.BLOCK, RuleKind.PREFIX, prefix)
        _events.send(if (rule != null) CallManagerEvent.Blocked(prefix, rule) else CallManagerEvent.AlreadyBlocked(prefix))
    }

    fun undoBlock(rule: CallRule) = launch { c.callShieldRepository.deleteRule(rule) }

    /** Zaufaj = jak „Odblokuj” z powiadomienia: usuwa blokadę numeru i dodaje go do zaufanych. */
    fun trust(number: String) = launch { _events.send(CallManagerEvent.Trusted(number, c.callShieldRepository.unblock(number))) }

    fun unblock(number: String) = launch { _events.send(CallManagerEvent.Unblocked(number, c.callShieldRepository.unblock(number))) }

    fun undoUnblock(result: UnblockResult) = launch { c.callShieldRepository.undoUnblock(result) }

    fun removeTrust(number: String) = launch {
        val rule = c.callShieldRepository.currentRules().firstOrNull { it.list == RuleList.ALLOW && it.kind == RuleKind.NUMBER && it.value == number }
            ?: return@launch
        c.callShieldRepository.deleteRule(rule)
        _events.send(CallManagerEvent.TrustRemoved(number, rule))
    }

    fun restoreRule(rule: CallRule) = launch { c.callShieldRepository.restoreRule(rule) }

    fun report(number: String, category: SpamCategory) = launch {
        val key = c.apiKeyStore.get(ExternalService.PHONEBLOCK)
        _events.send(CallManagerEvent.Reported(number, reporter.report(key, number, category)))
    }

    /** Anonimowe sprawdzenie w PhoneBlock (wysyłany tylko fragment skrótu numeru) — na żądanie. */
    fun checkPhoneBlock(number: String) = launch {
        val key = c.apiKeyStore.get(ExternalService.PHONEBLOCK)
        _events.send(CallManagerEvent.PhoneBlockChecked(number, lookup.check(key, number)))
    }

    private fun launch(block: suspend () -> Unit) = viewModelScope.launch { block() }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ShieldApp
                CallManagerViewModel(app.container, app.applicationContext)
            }
        }
    }
}
