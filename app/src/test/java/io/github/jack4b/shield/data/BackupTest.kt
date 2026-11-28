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

    @Test(expected = IllegalArgumentException::class)
    fun `obcy plik jest odrzucany`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        BackupManager(SettingsRepository(ctx), AdblockRepository(ctx, db.feeds()) { emptySet() },
            CallShieldRepository(db.callRules(), db.screenedCalls()), MessageShieldRepository(db.screenedMessages(), db.messageRules()), "t")
            .preview("""{"cos":"innego"}""")
    }
}
