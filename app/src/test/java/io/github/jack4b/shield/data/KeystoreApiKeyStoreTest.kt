package io.github.jack4b.shield.data

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.secrets.KeystoreApiKeyStore
import io.github.jack4b.shield.data.secrets.SecretCipher
import io.github.jack4b.shield.data.services.ExternalService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class KeystoreApiKeyStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Robolectric nie ma Android Keystore — ten sam AES-GCM z kluczem w pamięci. */
    private class TestCipher : SecretCipher {
        private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        override fun encrypt(plain: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key)
            return c.iv + c.doFinal(plain)
        }
        override fun decrypt(blob: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, 0, 12))
            return c.doFinal(blob, 12, blob.size - 12)
        }
    }

    private class OldStore(vararg keys: Pair<ExternalService, String>) : ApiKeyStore {
        val map = keys.toMap().toMutableMap()
        override val savedKeys: StateFlow<Set<ExternalService>> = MutableStateFlow(map.keys)
        override suspend fun load() = Unit
        override suspend fun get(service: ExternalService) = map[service]
        override suspend fun put(service: ExternalService, key: String) { map[service] = key }
        override suspend fun remove(service: ExternalService) { map.remove(service) }
    }

    private fun store(name: String, legacy: (() -> ApiKeyStore)? = null, onMigrated: () -> Unit = {}) = KeystoreApiKeyStore(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) { tmp.root.resolve("$name.preferences_pb") },
        TestCipher(), legacy, onMigrated,
    )

    @Test
    fun `klucze zaszyfrowane, odczyt i usuwanie`() = runBlocking<Unit> {
        val s = store("a")
        s.load()
        s.put(ExternalService.VIRUSTOTAL, "  vt-secret-1234 ")
        assertEquals("vt-secret-1234", s.get(ExternalService.VIRUSTOTAL))
        assertEquals(setOf(ExternalService.VIRUSTOTAL), s.savedKeys.value)
        val raw = s.rawValue(ExternalService.VIRUSTOTAL)!!
        assertFalse(raw.contains("vt-secret"))
        // URLhaus i ThreatFox dzielą klucz abuse.ch
        s.put(ExternalService.URLHAUS, "abuse-key")
        assertEquals("abuse-key", s.get(ExternalService.THREATFOX))
        s.remove(ExternalService.VIRUSTOTAL)
        assertNull(s.get(ExternalService.VIRUSTOTAL))
    }

    @Test
    fun `jednorazowe przeniesienie ze starego magazynu`() = runBlocking<Unit> {
        var deleted = 0
        val old = OldStore(ExternalService.VIRUSTOTAL to "old-vt", ExternalService.URLHAUS to "old-abuse")
        val s = store("b", legacy = { old }, onMigrated = { deleted++ })
        s.load()
        assertEquals("old-vt", s.get(ExternalService.VIRUSTOTAL))
        assertEquals("old-abuse", s.get(ExternalService.THREATFOX))
        assertTrue(ExternalService.VIRUSTOTAL in s.savedKeys.value)
        assertEquals(1, deleted)
        // Ponowne uruchomienie nie migruje drugi raz (nawet gdy stary magazyn coś ma).
        old.map[ExternalService.VIRUSTOTAL] = "changed"
        s.load()
        assertEquals("old-vt", s.get(ExternalService.VIRUSTOTAL))
        assertEquals(1, deleted)
    }
}
