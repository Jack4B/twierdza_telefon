package io.github.jack4b.shield.data.secrets

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.jack4b.shield.data.services.ExternalService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Szyfrowanie sekretów; w aplikacji klucz AES w Android Keystore, w testach — klucz w pamięci. */
interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(blob: ByteArray): ByteArray
}

/**
 * AES-256-GCM z kluczem w Android Keystore (nie da się go odczytać z aplikacji ani z kopii danych).
 * Blob = IV (12 B) + szyfrogram ze znacznikiem 128 bit.
 */
class AndroidKeystoreCipher(private val alias: String = "tarcza_api_keys") : SecretCipher {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    override fun encrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain)
    }

    override fun decrypt(blob: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob, 0, 12))
        return c.doFinal(blob, 12, blob.size - 12)
    }
}

private val Context.apiKeysStore: DataStore<Preferences> by preferencesDataStore(name = "api_keys")

/**
 * Magazyn kluczy API od 0.30: Android Keystore + DataStore (zamiast przestarzałego EncryptedSharedPreferences).
 * Przy pierwszym uruchomieniu przenosi klucze ze starego magazynu ([legacy]) i usuwa jego plik — jednorazowo.
 * Klucz, którego nie da się odszyfrować (np. Keystore wyczyszczony), jest traktowany jak brak klucza.
 */
class KeystoreApiKeyStore(
    private val store: DataStore<Preferences>,
    private val cipher: SecretCipher,
    private val legacy: (() -> ApiKeyStore)? = null,
    private val onLegacyMigrated: () -> Unit = {},
) : ApiKeyStore {

    constructor(context: Context) : this(
        context.applicationContext.apiKeysStore,
        AndroidKeystoreCipher(),
        legacy = { EncryptedApiKeyStore(context.applicationContext) },
        onLegacyMigrated = { EncryptedApiKeyStore.deleteFiles(context.applicationContext) },
    )

    private val _savedKeys = MutableStateFlow<Set<ExternalService>>(emptySet())
    override val savedKeys: StateFlow<Set<ExternalService>> = _savedKeys.asStateFlow()
    private val mutex = Mutex()

    private fun pref(id: String) = stringPreferencesKey("k_$id")

    private suspend fun ensureMigrated() = mutex.withLock {
        if (store.data.first()[MIGRATED] == true) return@withLock
        val old = legacy
        if (old != null) {
            runCatching {
                val source = old()
                source.load()
                val moved = ExternalService.entries.distinctBy { it.keyId }.mapNotNull { s -> source.get(s)?.let { s.keyId to it } }
                store.edit { p -> moved.forEach { (id, key) -> p[pref(id)] = encode(key) } }
                Log.i(TAG, "Przeniesiono klucze API: ${moved.size}")
            }.onFailure { Log.w(TAG, "Nie udało się odczytać starego magazynu kluczy", it) }
            runCatching { onLegacyMigrated() }
        }
        store.edit { it[MIGRATED] = true }
    }

    private fun encode(key: String): String = Base64.encodeToString(cipher.encrypt(key.trim().toByteArray()), Base64.NO_WRAP)

    private fun decode(value: String): String? = runCatching { String(cipher.decrypt(Base64.decode(value, Base64.NO_WRAP))) }.getOrNull()

    override suspend fun load() {
        ensureMigrated()
        refresh()
    }

    override suspend fun get(service: ExternalService): String? {
        ensureMigrated()
        val p = store.data.first()
        return (listOf(service.keyId) + legacyIds(service)).firstNotNullOfOrNull { id -> p[pref(id)]?.let(::decode) }
    }

    override suspend fun put(service: ExternalService, key: String) {
        ensureMigrated()
        store.edit { p ->
            p[pref(service.keyId)] = encode(key)
            legacyIds(service).filter { it != service.keyId }.forEach { p.remove(pref(it)) }
        }
        refresh()
    }

    override suspend fun remove(service: ExternalService) {
        ensureMigrated()
        store.edit { p -> (listOf(service.keyId) + legacyIds(service)).forEach { p.remove(pref(it)) } }
        refresh()
    }

    private suspend fun refresh() {
        val p = store.data.first()
        _savedKeys.value = ExternalService.entries.filter { s ->
            (listOf(s.keyId) + legacyIds(s)).any { id -> p[pref(id)]?.let(::decode) != null }
        }.toSet()
    }

    private fun legacyIds(service: ExternalService): List<String> =
        ExternalService.entries.filter { it.keyId == service.keyId }.map { it.id }

    /** Surowa wartość w magazynie (do testu: nie może być jawnym kluczem). */
    internal suspend fun rawValue(service: ExternalService): String? = store.data.first()[pref(service.keyId)]

    private companion object {
        const val TAG = "ApiKeyStore"
        val MIGRATED = booleanPreferencesKey("migrated_from_encrypted_prefs")
    }
}
