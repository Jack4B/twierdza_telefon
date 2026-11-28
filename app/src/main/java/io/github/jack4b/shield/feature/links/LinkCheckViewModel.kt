package io.github.jack4b.shield.feature.links

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.VirusTotalClient
import io.github.jack4b.shield.data.services.VirusTotalResult
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.LinkReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Dostępność VirusTotal — decyduje, co pokazuje przycisk skanowania. */
enum class VtAvailability { READY, NO_KEY, NO_CONSENT }

sealed interface VtState {
    data object Idle : VtState
    data object Loading : VtState
    data class Done(val result: VirusTotalResult) : VtState
}

data class LinkCheckUiState(
    val input: String = "",
    /** `null` = jeszcze nie sprawdzano. */
    val reports: List<LinkReport>? = null,
    val vt: Map<String, VtState> = emptyMap(),
    val vtAvailability: VtAvailability = VtAvailability.NO_KEY,
) {
    fun vtFor(report: LinkReport): VtState = vt[report.cleanedUrl] ?: VtState.Idle
}

class LinkCheckViewModel(
    initialText: String?,
    private val analyzer: LinkAnalyzer,
    private val apiKeyStore: ApiKeyStore,
    settingsRepository: SettingsRepository,
    private val virusTotal: VirusTotalClient,
) : ViewModel() {

    private val input = MutableStateFlow(initialText.orEmpty())
    private val reports = MutableStateFlow<List<LinkReport>?>(null)
    private val vt = MutableStateFlow<Map<String, VtState>>(emptyMap())

    private val vtAvailability = combine(apiKeyStore.savedKeys, settingsRepository.settings) { keys, settings ->
        when {
            ExternalService.VIRUSTOTAL !in keys -> VtAvailability.NO_KEY
            ExternalService.VIRUSTOTAL !in settings.serviceConsent -> VtAvailability.NO_CONSENT
            else -> VtAvailability.READY
        }
    }

    val uiState: StateFlow<LinkCheckUiState> =
        combine(input, reports, vt, vtAvailability) { input, reports, vt, availability ->
            LinkCheckUiState(input, reports, vt, availability)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            LinkCheckUiState(input = initialText.orEmpty()),
        )

    init {
        if (!initialText.isNullOrBlank()) analyze()
    }

    fun onInputChange(text: String) {
        input.value = text
    }

    /** Analiza offline — synchroniczna i natychmiastowa (bez sieci). */
    fun analyze() {
        reports.value = analyzer.analyzeText(input.value)
        vt.value = emptyMap()
    }

    /** Zapytanie sieciowe — tylko po jawnej akcji użytkownika i przy wyrażonej zgodzie. */
    fun scanWithVirusTotal(report: LinkReport) {
        if (uiState.value.vtAvailability != VtAvailability.READY) return
        val key = report.cleanedUrl
        if (vt.value[key] == VtState.Loading) return
        vt.update { it + (key to VtState.Loading) }
        viewModelScope.launch {
            val apiKey = apiKeyStore.get(ExternalService.VIRUSTOTAL)
            val result = if (apiKey == null) VirusTotalResult.InvalidKey else virusTotal.lookupUrl(apiKey, report.cleanedUrl)
            vt.update { it + (key to VtState.Done(result)) }
        }
    }

    companion object {
        fun factory(initialText: String?): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                LinkCheckViewModel(initialText, c.linkAnalyzer, c.apiKeyStore, c.settingsRepository, c.virusTotalClient)
            }
        }
    }
}
