package io.github.jack4b.shield.feature.scan

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.scan.Detection
import io.github.jack4b.shield.data.scan.MalwareScanner
import io.github.jack4b.shield.data.scan.ScanProgress
import io.github.jack4b.shield.data.scan.ScanTarget
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ScanUiState(
    val signatures: Int = 0,
    val includeSystem: Boolean = false,
    val progress: ScanProgress? = null,
    val scanKind: String = "",
    /** Gotowe serwisy sprawdzania plików online (nazwy) — 1.1.0. */
    val onlineSources: List<String> = emptyList(),
    /** Wyniki „Sprawdź online” po skrócie; `null` = trwa sprawdzanie. */
    val online: Map<String, io.github.jack4b.shield.data.scan.FileReputationReport?> = emptyMap(),
    val removed: Set<String> = emptySet(),
    val scanNewApps: Boolean = true,
    val autoFileCheck: Boolean = false,
) {
    val running: Boolean get() = progress is ScanProgress.Running
}

class ScanViewModel(
    private val scanner: MalwareScanner,
    feeds: FeedRepository,
    private val apiKeyStore: ApiKeyStore,
    private val settings: SettingsRepository,
    private val reputation: io.github.jack4b.shield.data.scan.FileReputationService,
) : ViewModel() {

    private val local = MutableStateFlow(ScanUiState())
    private var job: Job? = null

    val uiState: StateFlow<ScanUiState> = combine(local, feeds.malwareHashCount, apiKeyStore.savedKeys, settings.settings) { s, count, _, set ->
        s.copy(
            signatures = count,
            onlineSources = reputation.readyServices().map { it.displayName },
            scanNewApps = set.scanNewApps,
            autoFileCheck = set.autoFileCheck,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanUiState())

    fun setAutoFileCheck(value: Boolean) {
        viewModelScope.launch { settings.setAutoFileCheck(value) }
    }

    fun setIncludeSystem(value: Boolean) = local.update { it.copy(includeSystem = value) }

    fun setScanNewApps(value: Boolean) {
        viewModelScope.launch { settings.setScanNewApps(value) }
    }

    fun scanApps() = start("apps") { scanner.appTargets(local.value.includeSystem) }

    fun scanFolder(treeUri: Uri) = start("files") { scanner.documentTargets(treeUri) }

    fun cancel() {
        job?.cancel()
        local.update { it.copy(progress = null) }
    }

    private fun start(kind: String, targets: () -> List<ScanTarget>) {
        if (local.value.running) return
        job = viewModelScope.launch {
            local.update { it.copy(progress = ScanProgress.Running(0, 0, io.github.jack4b.shield.data.AppText.get(io.github.jack4b.shield.R.string.scan_preparing_list)), scanKind = kind, online = emptyMap(), removed = emptySet()) }
            val list = withContext(Dispatchers.IO) { targets() }
            scanner.scan(list).collect { p -> local.update { it.copy(progress = p) } }
        }
    }

    /** „Sprawdź online” — wszystkie gotowe źródła po skrócie SHA-256 (nigdy sam plik). */
    fun checkOnline(detection: Detection) {
        val key = detection.sha256
        if (local.value.online.containsKey(key)) return
        local.update { it.copy(online = it.online + (key to null)) }
        val apk = detection.target is ScanTarget.App || io.github.jack4b.shield.engine.scan.OnlineCheckPolicy.isAndroidPackage(detection.target.label)
        viewModelScope.launch {
            val report = reputation.check(key, apk)
            local.update { it.copy(online = it.online + (key to report)) }
        }
    }

    fun deleteDocument(resolver: ContentResolver, detection: Detection) {
        val doc = detection.target as? ScanTarget.Document ?: return
        viewModelScope.launch(Dispatchers.IO) {
            // Plik z pilnowania po ścieżce (file://, pełny dostęp do plików) albo dokument SAF.
            val ok = if (doc.uri.scheme == "file") runCatching { java.io.File(doc.uri.path!!).delete() }.getOrDefault(false)
            else runCatching { DocumentsContract.deleteDocument(resolver, doc.uri) }.getOrDefault(false)
            if (ok) local.update { it.copy(removed = it.removed + detection.sha256) }
        }
    }

    fun markRemoved(detection: Detection) = local.update { it.copy(removed = it.removed + detection.sha256) }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ShieldApp).container
                ScanViewModel(c.malwareScanner, c.feedRepository, c.apiKeyStore, c.settingsRepository, c.fileReputation)
            }
        }
    }
}
