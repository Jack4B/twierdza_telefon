package io.github.jack4b.shield.data

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.secrets.SecretCipher
import io.github.jack4b.shield.data.wireguard.WireGuardStore
import io.github.jack4b.shield.engine.wg.WgConfigError
import io.github.jack4b.shield.engine.wg.WgConfigException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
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
import java.util.Base64

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class WireGuardStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Zamiast Keystore: odwracalna zamiana bajtów; [broken] udaje wyczyszczony Keystore. */
    private class FakeCipher : SecretCipher {
        var broken = false
        override fun encrypt(plain: ByteArray) = plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun decrypt(blob: ByteArray) = if (broken) error("brak klucza") else encrypt(blob)
    }

    private val key = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 1).toByte() })
    private val peer = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 40).toByte() })

    private fun conf(allowed: String = "0.0.0.0/0, ::/0") = """
        [Interface]
        PrivateKey = $key
        Address = 10.64.0.2/32
        DNS = 10.64.0.1
        [Peer]
        PublicKey = $peer
        AllowedIPs = $allowed
        Endpoint = vpn.example.com:51820
    """.trimIndent()

    private fun store(cipher: SecretCipher) = WireGuardStore(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) { tmp.root.resolve("wg.preferences_pb") },
        cipher,
    )

    @Test
    fun `dodanie, wybor, usuniecie wybranego wylacza WireGuarda`() = runBlocking<Unit> {
        val store = store(FakeCipher())
        val vpn = store.add("  VPN\tz pracy ", conf())
        val home = store.add("", conf("192.168.1.0/24"))
        assertEquals("VPN z pracy", vpn.name)
        assertEquals("vpn.example.com", home.name)
        with(store.settings.first()) {
            // Drugi serwer nie przejmuje wybranego.
            assertEquals(vpn.id, activeId)
            assertFalse(on)
            assertEquals(listOf(true, false), servers.map { it.everything })
        }
        assertEquals(WireGuardStore.Active.Off, store.active())

        store.setEnabled(true)
        store.setLanDirect(true)
        with(store.active() as WireGuardStore.Active.On) {
            assertEquals("VPN z pracy", name)
            assertTrue(config.routesEverything && lanDirect)
        }
        store.select(home.id)
        assertFalse((store.active() as WireGuardStore.Active.On).config.routesEverything)
        store.rename(home.id, "Dom")

        store.remove(home.id)
        with(store.settings.first()) {
            assertNull(activeId)
            assertFalse(enabled || on)
            assertEquals(listOf(vpn.id), servers.map { it.id })
        }
        assertEquals(WireGuardStore.Active.Off, store.active())
    }

    @Test
    fun `szybkie laczenie wybiera serwer i wlacza jednym zapisem`() = runBlocking<Unit> {
        val store = store(FakeCipher())
        store.connect(null)
        assertFalse(store.settings.first().enabled)
        val vpn = store.add("VPN", conf())
        val home = store.add("Dom", conf("192.168.1.0/24"))
        store.connect(null)
        assertEquals("VPN", (store.active() as WireGuardStore.Active.On).name)
        store.setEnabled(false)
        store.connect(home.id)
        assertEquals("Dom", (store.active() as WireGuardStore.Active.On).name)
        // Serwer usunięty chwilę wcześniej nie psuje wyboru.
        store.connect("brak")
        assertEquals(home.id, store.settings.first().activeId)
        store.remove(home.id)
        store.connect(null)
        assertFalse(store.settings.first().enabled)
        store.connect(vpn.id)
        assertTrue(store.settings.first().on)
    }

    @Test
    fun `klucz nie lezy jawnie, a utracony Keystore nie konczy sie cichym wylaczeniem`() = runBlocking<Unit> {
        val cipher = FakeCipher()
        val store = store(cipher)
        store.add("Dom", conf())
        assertFalse(store.raw().contains(key) || store.raw().contains("PrivateKey"))
        assertFalse(store.settings.first().toString().contains(key))
        store.setEnabled(true)
        cipher.broken = true
        assertEquals(WireGuardStore.Active.Unreadable("Dom"), store.active())
    }

    @Test
    fun `zla konfiguracja nie jest zapisywana`() = runBlocking<Unit> {
        val store = store(FakeCipher())
        val e = runCatching { store.add("x", conf().replace("Endpoint = vpn.example.com:51820", "Endpoint = vpn.example.com")) }.exceptionOrNull()
        assertEquals(WgConfigError.ENDPOINT, (e as WgConfigException).error)
        assertTrue(store.settings.first().servers.isEmpty())
    }
}
