package io.github.jack4b.shield.feature.links

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.links.LinkHistoryRepository
import io.github.jack4b.shield.data.links.LinkOrigin
import io.github.jack4b.shield.data.links.UnshortenResult
import io.github.jack4b.shield.data.links.Unshortener
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.AbuseIpDbClient
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.OnlineVerdict
import io.github.jack4b.shield.data.services.SafeBrowsingClient
import io.github.jack4b.shield.data.services.ServiceKind
import io.github.jack4b.shield.data.services.VirusTotalClient
import io.github.jack4b.shield.data.services.toVerdict
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.link.Domains
import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.LinkReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface OnlineState {
    data object Loading : OnlineState
    data class Done(val verdicts: List<OnlineVerdict>) : OnlineState
}

sealed interface UnshortenState {
    data object Loading : UnshortenState
    data class Failed(val message: String) : UnshortenState
}

data class LinkCheckUiState(
    val input: String = "",
    /** `null` = jeszcze nie sprawdzano. */
    val reports: List<LinkReport>? = null,
    val online: Map<String, OnlineState> = emptyMap(),
    val unshorten: Map<String, UnshortenState> = emptyMap(),
    /** Serwisy online gotowe do użycia (klucz + zgoda). */
    val onlineServices: Set<ExternalService> = emptySet(),
) {
    fun onlineFor(report: LinkReport): OnlineState? = online[report.cleanedUrl]
    fun unshortenFor(report: LinkReport): UnshortenState? = unshorten[report.cleanedUrl]

    /** Serwisy, które mają sens dla tego linku (AbuseIPDB tylko dla adresów IP). */
    fun servicesFor(report: LinkReport): List<ExternalService> = onlineServices.filter { s ->
        s != ExternalService.ABUSEIPDB || Domains.isIpAddress(report.url.hostKey)
    }.sortedBy { it.ordinal }
}

class LinkCheckViewModel(
    initialText: String?,
    private val origin: LinkOrigin,
    private val analyzer: LinkAnalyzer,
    private val linkHistory: LinkHistoryRepository,
    private val apiKeyStore: ApiKeyStore,
    private val settingsRepository: SettingsRepository,
    private val virusTotal: VirusTotalClient,
    private val safeBrowsing: SafeBrowsingClient = SafeBrowsingClient(),
    private val abuseIpDb: AbuseIpDbClient = AbuseIpDbClient(),
    private val unshortener: Unshortener = Unshortener(),
) : ViewModel() {

    private val input = MutableStateFlow(initialText.orEmpty())
    private val reports = MutableStateFlow<List<LinkReport>?>(null)
    private val online = MutableStateFlow<Map<String, OnlineState>>(emptyMap())
    private val unshorten = MutableStateFlow<Map<String, UnshortenState>>(emptyMap())

    private val onlineServices = combine(apiKeyStore.savedKeys, settingsRepository.settings) { keys, settings ->
        ExternalService.entries.filter {
            it.kind == ServiceKind.ONLINE && it in keys && it in settings.serviceConsent
        }.toSet()
    }

    private val transient = combine(online, unshorten) { o, u -> o to u }

    val uiState: StateFlow<LinkCheckUiState> =
        combine(input, reports, transient, onlineServices) { input, reports, (online, unshorten), services ->
            LinkCheckUiState(input, reports, online, unshorten, services)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            LinkCheckUiState(input = initialText.orEmpty()),
        )

    init {
        when {
            !initialText.isNullOrBlank() -> analyze()
            // Arkusz "Udostępnij" bez tekstu: od razu pokaż "brak linku" zamiast wiecznego ładowania.
            origin == LinkOrigin.SHARE -> reports.value = emptyList()
        }
    }

    fun onInputChange(text: String) {
        input.value = text
    }

    /**
     * Analiza offline (bez sieci, w tle — zapytania do lokalnej bazy feedów nie mogą iść z wątku głównego).
     * Podejrzane/niebezpieczne wyniki zapisuje w Historii.
     */
    fun analyze() {
        val text = input.value
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) { analyzer.analyzeText(text) }
            reports.value = result
            online.value = emptyMap()
            unshorten.value = emptyMap()
            result.forEach { linkHistory.recordIfFlagged(it, origin) }
        }
    }

    /** Ufaj / blokuj domenę (reguła użytkownika) i od razu oceń link jeszcze raz. */
    fun setDomainRule(domain: String, trusted: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDomainRule(domain, trusted)
            analyze()
        }
    }

    /** Wszystkie gotowe serwisy online naraz — jedno dotknięcie, wyniki w miarę napływania. */
    fun checkOnline(report: LinkReport) {
        val services = uiState.value.servicesFor(report)
        val key = report.cleanedUrl
        if (services.isEmpty() || online.value[key] == OnlineState.Loading) return
        online.update { it + (key to OnlineState.Loading) }
        viewModelScope.launch {
            val verdicts = services.map { service ->
                async {
                    val apiKey = apiKeyStore.get(service)
                        ?: return@async OnlineVerdict(service, OnlineVerdict.Level.ERROR, io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_no_key, service.displayName))
                    when (service) {
                        ExternalService.VIRUSTOTAL -> virusTotal.lookupUrl(apiKey, report.cleanedUrl).toVerdict()
                        ExternalService.GOOGLE_SAFE_BROWSING -> safeBrowsing.check(apiKey, report.cleanedUrl)
                        ExternalService.ABUSEIPDB -> abuseIpDb.check(apiKey, report.url.hostKey)
                        else -> OnlineVerdict(service, OnlineVerdict.Level.ERROR, io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.lc_unsupported))
                    }
                }
            }.awaitAll()
            online.update { it + (key to OnlineState.Done(verdicts)) }
        }
    }

    /**
     * Rozwija skrócony link (pyta TYLKO skracacz o przekierowanie) i ocenia cel offline.
     * Wynik zastępuje kartę skrótu — ze ścieżką "przez" w nagłówku.
     */
    fun unshorten(report: LinkReport) {
        val key = report.cleanedUrl
        if (unshorten.value[key] == UnshortenState.Loading) return
        unshorten.update { it + (key to UnshortenState.Loading) }
        viewModelScope.launch {
            when (val result = unshortener.resolve(report.originalUrl)) {
                is UnshortenResult.Failed -> unshorten.update { it + (key to UnshortenState.Failed(result.message)) }
                is UnshortenResult.Resolved -> {
                    val target = withContext(Dispatchers.Default) { analyzer.analyze(result.target) }
                    if (target == null) {
                        unshorten.update { it + (key to UnshortenState.Failed(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.lr_target_invalid))) }
                        return@launch
                    }
                    val hops = result.chain.dropLast(1).mapNotNull { io.github.jack4b.shield.engine.link.ParsedUrl.parse(it)?.unicodeHost }
                    val expanded = target.copy(via = hops + target.via)
                    reports.update { list -> list?.map { if (it.cleanedUrl == key) expanded else it } }
                    unshorten.update { it - key }
                    linkHistory.recordIfFlagged(expanded, origin)
                }
            }
        }
    }

    companion object {
        fun factory(initialText: String?, origin: LinkOrigin): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                LinkCheckViewModel(
                    initialText, origin, c.linkAnalyzer, c.linkHistoryRepository,
                    c.apiKeyStore, c.settingsRepository, c.virusTotalClient,
                )
            }
        }
    }
}

/** Czy karta powinna pokazać "Rozwiń skrócony link". */
val LinkReport.isShortened: Boolean get() = findings.any { it.code == FindingCode.URL_SHORTENER }
