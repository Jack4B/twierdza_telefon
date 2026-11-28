package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.backup.BackupManager
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class BackupTest {
    @Test
    fun `kopia i przywrocenie regul oraz ustawien`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(ctx)
        val adblock = AdblockRepository(ctx, db.feeds()) { emptySet() }
        val calls = CallShieldRepository(db.callRules(), db.screenedCalls())
        val messages = MessageShieldRepository(db.screenedMessages(), db.messageRules())
        val backup = BackupManager(settings, adblock, calls, messages, "test")

        calls.addRule(RuleList.BLOCK, RuleKind.PREFIX, "+4839")
        messages.addRule(MessageRuleType.KEYWORD, "fotowoltaika")
        settings.setScanNewApps(false)
        adblock.addUserDomain("tiktok.com", block = true)
        adblock.setAppBlocked("com.game", true)
        val text = backup.export()
        assertFalse("kopia nie zawiera kluczy API", "apiKey" in text)

        // „Nowy telefon”: czyste ustawienia i pusta baza.
        settings.setScanNewApps(true)
        adblock.removeUserDomain("tiktok.com")
        db.clearAllTables()

        val preview = backup.preview(text)
        assertEquals(1, preview.callRules)
        assertEquals(1, preview.messageRules)
        val r = backup.restore(preview)
        assertEquals(2, r.rulesAdded)
        assertFalse(settings.settings.first().scanNewApps)
        val a = adblock.current()
        assertTrue("tiktok.com" in a.userBlocked)
        assertTrue("com.game" in a.blockedApps)
        assertEquals(listOf("+4839"), calls.currentRules().map { it.value })
        db.close()
    }

    private class MemoryKeys : io.github.jack4b.shield.data.secrets.ApiKeyStore {
        val map = HashMap<io.github.jack4b.shield.data.services.ExternalService, String>()
        override val savedKeys = kotlinx.coroutines.flow.MutableStateFlow(emptySet<io.github.jack4b.shield.data.services.ExternalService>())
        override suspend fun load() = Unit
        override suspend fun get(service: io.github.jack4b.shield.data.services.ExternalService) = map[service]
        override suspend fun put(service: io.github.jack4b.shield.data.services.ExternalService, key: String) { map[service] = key }
        override suspend fun remove(service: io.github.jack4b.shield.data.services.ExternalService) { map.remove(service) }
    }

    @Test
    fun `kopia szyfrowana haslem z kluczami API`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val keys = MemoryKeys()
        val vt = io.github.jack4b.shield.data.services.ExternalService.VIRUSTOTAL
        keys.put(vt, "sekretny-klucz-vt-1234567890")
        val backup = BackupManager(
            SettingsRepository(ctx), AdblockRepository(ctx, db.feeds()) { emptySet() },
            CallShieldRepository(db.callRules(), db.screenedCalls()), MessageShieldRepository(db.screenedMessages(), db.messageRules()),
            "test", keys, iterations = 10_000,
        )
        val plain = backup.export()
        assertFalse("jawna kopia bez kluczy", "sekretny-klucz" in plain)

        val enc = backup.export("dobre hasło 123".toCharArray())
        assertTrue(io.github.jack4b.shield.data.backup.BackupCrypto.isEncrypted(enc))
        assertFalse("klucz nie jest widoczny w pliku", "sekretny-klucz" in enc)
        assertFalse("ustawienia też są zaszyfrowane", "callRules" in enc)

        // Bez hasła / złe hasło / zmieniony plik.
        assertTrue(runCatching { backup.preview(enc) }.exceptionOrNull() is io.github.jack4b.shield.data.backup.PasswordRequiredException)
        assertTrue(runCatching { backup.preview(enc, "złe".toCharArray()) }.exceptionOrNull() is io.github.jack4b.shield.data.backup.WrongPasswordException)
        val j = org.json.JSONObject(enc)
        val data = java.util.Base64.getDecoder().decode(j.getString("data"))
        data[5] = (data[5].toInt() xor 1).toByte()
        val tampered = j.put("data", java.util.Base64.getEncoder().encodeToString(data)).toString()
        assertTrue(runCatching { backup.preview(tampered, "dobre hasło 123".toCharArray()) }.exceptionOrNull() is io.github.jack4b.shield.data.backup.WrongPasswordException)

        // „Nowy telefon”: brak klucza → przywrócony z kopii.
        keys.map.clear()
        val p = backup.preview(enc, "dobre hasło 123".toCharArray())
        assertTrue(p.encrypted)
        assertEquals(1, p.apiKeys)
        val r = backup.restore(p)
        assertEquals(1, r.keysRestored)
        assertEquals("sekretny-klucz-vt-1234567890", keys.get(vt))
        db.close()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `obcy plik jest odrzucany`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        BackupManager(SettingsRepository(ctx), AdblockRepository(ctx, db.feeds()) { emptySet() },
            CallShieldRepository(db.callRules(), db.screenedCalls()), MessageShieldRepository(db.screenedMessages(), db.messageRules()), "t")
            .preview("""{"cos":"innego"}""")
    }
}
