package io.github.jack4b.shield.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.feeds.FeedStatus
import io.github.jack4b.shield.data.feeds.FeedUpdateResult
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.KeyTestResult
import io.github.jack4b.shield.data.services.KeyTester
import io.github.jack4b.shield.data.settings.SettingsRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ServiceDetailUiState(
    val service: ExternalService,
    val consent: Boolean = false,
    /** Zamaskowany zapisany klucz (np. `••••3f9a`) lub `null`. */
    val maskedKey: String? = null,
    val keyInput: String = "",
    /** Edycja klucza (nowy lub zamiana istniejącego). */
    val editing: Boolean = false,
    /** Stan lokalnej bazy (tylko serwisy typu feed). */
    val feedStatus: FeedStatus? = null,
    val feedUpdating: Boolean = false,
    /** Wynik "Testuj klucz": null = nie testowano, [KeyTestUi.Testing] = w toku. */
    val keyTest: KeyTestUi? = null,
) {
    val hasKey: Boolean get() = maskedKey != null

    /** Podpowiedź formatu — tylko ostrzeżenie, nie blokuje zapisu (formaty kluczy się zmieniają). */
    val formatWarning: Boolean
        get() = keyInput.isNotBlank() && service.keyPattern?.matches(keyInput.trim()) == false

    val canSave: Boolean get() = keyInput.isNotBlank()
}

sealed interface KeyTestUi {
    data object Testing : KeyTestUi
    data class Done(val result: KeyTestResult) : KeyTestUi
}

sealed interface ServiceEvent {
    data object KeySaved : ServiceEvent
    data object KeyRemoved : ServiceEvent
    data class FeedUpdated(val entryCount: Int) : ServiceEvent
    data class FeedFailed(val message: String) : ServiceEvent
    data object FeedCleared : ServiceEvent
}

class ServiceDetailViewModel(
    private val service: ExternalService,
    private val apiKeyStore: ApiKeyStore,
    private val settings: SettingsRepository,
    private val feeds: FeedRepository,
) : ViewModel() {

    private val maskedKey = MutableStateFlow<String?>(null)
    private val keyInput = MutableStateFlow("")
    private val editing = MutableStateFlow(false)
    private val feedUpdating = MutableStateFlow(false)
    private val keyTest = MutableStateFlow<KeyTestUi?>(null)
    private val feedSource = FeedSource.of(service)

    /** Ostatnio usunięty klucz — trzymany tylko w pamięci na potrzeby "Cofnij". */
    private var lastRemovedKey: String? = null

    private val _events = Channel<ServiceEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private val keyState = combine(maskedKey, keyInput, editing) { masked, input, edit -> Triple(masked, input, edit) }

    val uiState: StateFlow<ServiceDetailUiState> =
        combine(settings.settings, keyState, feeds.status, feedUpdating, keyTest) { s, (masked, input, edit), status, updating, test ->
            ServiceDetailUiState(
                service = service,
                consent = service in s.serviceConsent,
                maskedKey = masked,
                keyInput = input,
                editing = edit || masked == null,
                feedStatus = feedSource?.let { status[it] },
                feedUpdating = updating,
                keyTest = test,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ServiceDetailUiState(service))

    /** Lekkie zapytanie sprawdzające klucz — tylko po dotknięciu "Testuj klucz". */
    fun testKey() {
        if (keyTest.value == KeyTestUi.Testing) return
        viewModelScope.launch {
            val key = apiKeyStore.get(service) ?: return@launch
            keyTest.value = KeyTestUi.Testing
            keyTest.value = KeyTestUi.Done(KeyTester.test(service, key))
        }
    }

    /** Pobranie feedu = jawna akcja użytkownika (i zgoda na używanie bazy). */
    fun updateFeed() {
        val source = feedSource ?: return
        if (feedUpdating.value) return
        feedUpdating.value = true
        viewModelScope.launch {
            val result = feeds.update(source, apiKeyStore.get(service))
            feedUpdating.value = false
            _events.send(
                when (result) {
                    is FeedUpdateResult.Success -> {
                        settings.setServiceConsent(service, true)
                        ServiceEvent.FeedUpdated(result.entryCount)
                    }
                    FeedUpdateResult.MissingKey -> ServiceEvent.FeedFailed(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_add_key_first))
                    FeedUpdateResult.InvalidKey -> ServiceEvent.FeedFailed(io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.err_key_rejected))
                    is FeedUpdateResult.Failure -> ServiceEvent.FeedFailed(result.message)
                },
            )
        }
    }

    fun clearFeed() {
        val source = feedSource ?: return
        viewModelScope.launch {
            feeds.clear(source)
            settings.setServiceConsent(service, false)
            _events.send(ServiceEvent.FeedCleared)
        }
    }

    init {
        viewModelScope.launch { maskedKey.value = apiKeyStore.masked(service) }
    }

    fun onKeyInput(text: String) {
        // Klucze nie zawierają białych znaków — usuwamy je od razu (częsty błąd przy wklejaniu).
        keyInput.value = text.filterNot { it.isWhitespace() }
    }

    fun startEditing() {
        editing.value = true
    }

    fun cancelEditing() {
        editing.value = false
        keyInput.value = ""
    }

    fun saveKey() {
        val key = keyInput.value.trim()
        if (key.isEmpty()) return
        viewModelScope.launch {
            apiKeyStore.put(service, key)
            // Zapisanie klucza = wyraźna intencja użycia. Same zapytania i tak wymagają tapnięcia.
            settings.setServiceConsent(service, true)
            maskedKey.value = ApiKeyStore.mask(key)
            keyInput.value = ""
            editing.value = false
            keyTest.value = null
            _events.send(ServiceEvent.KeySaved)
        }
    }

    fun removeKey() {
        viewModelScope.launch {
            lastRemovedKey = apiKeyStore.get(service)
            apiKeyStore.remove(service)
            maskedKey.value = null
            keyTest.value = null
            _events.send(ServiceEvent.KeyRemoved)
        }
    }

    fun undoRemove() {
        val key = lastRemovedKey ?: return
        lastRemovedKey = null
        viewModelScope.launch {
            apiKeyStore.put(service, key)
            maskedKey.value = ApiKeyStore.mask(key)
            editing.value = false
        }
    }

    fun setConsent(granted: Boolean) {
        viewModelScope.launch { settings.setServiceConsent(service, granted) }
    }

    override fun onCleared() {
        lastRemovedKey = null
    }

    companion object {
        fun factory(service: ExternalService): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                ServiceDetailViewModel(service, c.apiKeyStore, c.settingsRepository, c.feedRepository)
            }
        }
    }
}
