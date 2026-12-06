package io.github.jack4b.shield.data.scan

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Zapisany wpis wykrycia skanera plików i aplikacji (VirusTotal / Kaspersky / Koodous / baza lokalna).
 * Dzięki niemu każde powiadomienie z VirusTotal zostaje na trwałe widoczne w Skanerze i w Zdarzeniach
 * razem z dokładną ścieżką pliku lub nazwą pakietu aplikacji.
 */
@Serializable
data class ScanAlert(
    val id: Long = System.currentTimeMillis(),
    val timestamp: Long = System.currentTimeMillis(),
    val isApp: Boolean = false,
    val name: String,
    /** Dokładna ścieżka pliku (np. `Download/Telegram/plik.apk`) albo nazwa pakietu aplikacji. */
    val location: String,
    /** `DANGEROUS` lub `SUSPICIOUS`. */
    val verdict: String,
    /** Szczegóły źródeł (np. „VirusTotal 12 / 70 silników · Kaspersky: …”). */
    val summary: String,
    val sha256: String = "",
    val uriString: String? = null,
)

class ScanAlertStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("scan_alerts", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _alerts = MutableStateFlow(load())
    val alerts: StateFlow<List<ScanAlert>> = _alerts.asStateFlow()

    @Synchronized
    fun record(alert: ScanAlert) {
        val current = _alerts.value
        // Deduplikacja tego samego pliku/aplikacji o tym samym skrócie SHA-256 w ciągu ostatnich 60 min
        val filtered = current.filterNot {
            it.location == alert.location && it.sha256 == alert.sha256 &&
                (alert.timestamp - it.timestamp) < 3_600_000L
        }
        val next = (listOf(alert) + filtered).take(MAX_ALERTS)
        save(next)
    }

    @Synchronized
    fun remove(id: Long) {
        save(_alerts.value.filterNot { it.id == id })
    }

    @Synchronized
    fun clear() {
        save(emptyList())
    }

    private fun load(): List<ScanAlert> = runCatching {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        json.decodeFromString<List<ScanAlert>>(raw)
    }.getOrDefault(emptyList())

    private fun save(items: List<ScanAlert>) {
        prefs.edit().putString(KEY_ITEMS, json.encodeToString(items)).apply()
        _alerts.value = items
    }

    companion object {
        private const val KEY_ITEMS = "items_v1"
        private const val MAX_ALERTS = 60

        /** Wyciąga czytelną ścieżkę folderu i pliku z `file://` albo SAF `content://` URI. */
        fun readablePath(uri: Uri?, fallbackName: String): String {
            if (uri == null) return fallbackName
            if (uri.scheme == "file") {
                val p = uri.path.orEmpty()
                return p.removePrefix("/storage/emulated/0/").ifBlank { fallbackName }
            }
            val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
            if (!docId.isNullOrBlank()) {
                val clean = docId.substringAfter(':', docId)
                if (clean.isNotBlank()) return clean
            }
            val decoded = Uri.decode(uri.lastPathSegment.orEmpty()).substringAfter(':', "")
            return decoded.ifBlank { fallbackName }
        }

        /** Czy plik na dysku wskazany przez alert jeszcze istnieje i można go usunąć bezpośrednio. */
        fun fileFor(alert: ScanAlert): File? {
            if (alert.isApp) return null
            val uri = alert.uriString?.let(Uri::parse) ?: return null
            if (uri.scheme != "file") return null
            val f = File(uri.path ?: return null)
            return f.takeIf { it.isFile }
        }
    }
}
