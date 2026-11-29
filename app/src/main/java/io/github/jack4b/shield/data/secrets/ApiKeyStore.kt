package io.github.jack4b.shield.data.secrets

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import io.github.jack4b.shield.data.services.ExternalService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Magazyn kluczy API. Klucze nigdy nie opuszczają urządzenia inaczej niż w nagłówku
 * zapytania do serwisu, dla którego zostały podane. UI dostaje wyłącznie wersję zamaskowaną.
 */
interface ApiKeyStore {
    /** Serwisy, dla których zapisano klucz. */
    val savedKeys: StateFlow<Set<ExternalService>>

    suspend fun load()
    suspend fun get(service: ExternalService): String?
    suspend fun put(service: ExternalService, key: String)
    suspend fun remove(service: ExternalService)

    /** Np. `••••3f9a` — jedyna forma klucza, jaką widzi UI. */
    suspend fun masked(service: ExternalService): String? = get(service)?.let { mask(it) }

    companion object {
        fun mask(key: String): String = "••••" + key.takeLast(4)
    }
}

/**
 * Stara implementacja na EncryptedSharedPreferences — od 0.30 tylko do jednorazowego przeniesienia kluczy
 * do [KeystoreApiKeyStore]. (AES-256-GCM, klucz główny w Android Keystore.)
 *
 * Uwaga: API security-crypto jest oznaczone jako deprecated (1.1.0), ale nadal działa i jest
 * wymagane przez założenia projektu. Interfejs [ApiKeyStore] pozwala w przyszłości podmienić
 * implementację (np. Keystore + DataStore) bez zmian w UI.
 */
@Suppress("DEPRECATION")
class EncryptedApiKeyStore(context: Context) : ApiKeyStore {

    private val appContext = context.applicationContext
    private val _savedKeys = MutableStateFlow<Set<ExternalService>>(emptySet())
    override val savedKeys: StateFlow<Set<ExternalService>> = _savedKeys.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    private fun prefs(): SharedPreferences = prefs ?: synchronized(this) {
        prefs ?: create().also { prefs = it }
    }

    private fun create(): SharedPreferences = try {
        open()
    } catch (e: Exception) {
        // Uszkodzony keyset (np. po przywróceniu danych bez Keystore) — zaczynamy od czysta.
        Log.w(TAG, "Nie można otworzyć magazynu kluczy, resetuję", e)
        appContext.deleteSharedPreferences(FILE_NAME)
        open()
    }

    private fun open(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    override suspend fun load() = withContext(Dispatchers.IO) { refresh() }

    // Klucze zapisywane pod `keyId` — serwisy z tym samym kontem (URLhaus + ThreatFox) dzielą jeden klucz.
    // Odczyt ma też fallback na stary identyfikator (`id`) z wersji ≤ 0.4.

    override suspend fun get(service: ExternalService): String? = withContext(Dispatchers.IO) {
        val p = prefs()
        p.getString(service.keyId, null) ?: legacyIds(service).firstNotNullOfOrNull { p.getString(it, null) }
    }

    override suspend fun put(service: ExternalService, key: String) = withContext(Dispatchers.IO) {
        prefs().edit().putString(service.keyId, key.trim()).apply { if (service.id != service.keyId) remove(service.id) }.commit()
        refresh()
    }

    override suspend fun remove(service: ExternalService) = withContext(Dispatchers.IO) {
        prefs().edit().remove(service.keyId).apply { legacyIds(service).forEach { remove(it) } }.commit()
        refresh()
    }

    private fun refresh() {
        val p = prefs()
        _savedKeys.value = ExternalService.entries.filter { s -> p.contains(s.keyId) || legacyIds(s).any(p::contains) }.toSet()
    }

    /** Stare identyfikatory wszystkich serwisów dzielących ten klucz (np. "urlhaus" dla ThreatFox). */
    private fun legacyIds(service: ExternalService): List<String> =
        ExternalService.entries.filter { it.keyId == service.keyId }.map { it.id }

    companion object {
        private const val TAG = "ApiKeyStore"
        private const val FILE_NAME = "shield_api_keys"

        /** Po przeniesieniu kluczy do [KeystoreApiKeyStore] — usuń stary plik i jego keyset Tink. */
        fun deleteFiles(context: Context) {
            context.deleteSharedPreferences(FILE_NAME)
            context.deleteSharedPreferences("__androidx_security_crypto_encrypted_prefs__")
        }
    }
}
