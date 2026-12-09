package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.backup.BackupManager
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.data.settings.UiExperienceMode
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
class UiExperienceModeTest {
    @Test
    fun `domyslny tryb to ekspert dla istniejacych uzytkownikow`() {
        val defaults = AppSettings()
        assertEquals(UiExperienceMode.EXPERT, defaults.uiMode)
        assertFalse(defaults.isEasy)
    }

    @Test
    fun `przelaczenie na latwy i powrot do eksperta jest zapisywane`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val repo = SettingsRepository(ctx)
        try {
            repo.setUiMode(UiExperienceMode.EASY)
            val easy = repo.settings.first()
            assertEquals(UiExperienceMode.EASY, easy.uiMode)
            assertTrue(easy.isEasy)

            repo.setUiMode(UiExperienceMode.EXPERT)
            val back = repo.settings.first()
            assertEquals(UiExperienceMode.EXPERT, back.uiMode)
            assertFalse(back.isEasy)
        } finally {
            repo.setUiMode(UiExperienceMode.EXPERT)
        }
    }

    @Test
    fun `kopia zapasowa zachowuje wybrany tryb latwy`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(ctx)
        val backup = BackupManager(
            settings,
            AdblockRepository(ctx, db.feeds()) { emptySet() },
            CallShieldRepository(db.callRules(), db.screenedCalls()),
            MessageShieldRepository(db.screenedMessages(), db.messageRules()),
            "test",
        )
        try {
            settings.setUiMode(UiExperienceMode.EASY)
            val exported = backup.export()
            settings.setUiMode(UiExperienceMode.EXPERT)
            assertEquals(UiExperienceMode.EXPERT, settings.settings.first().uiMode)

            val preview = backup.preview(exported)
            backup.restore(preview)
            assertEquals(UiExperienceMode.EASY, settings.settings.first().uiMode)
        } finally {
            settings.setUiMode(UiExperienceMode.EXPERT)
            db.close()
        }
    }
}
