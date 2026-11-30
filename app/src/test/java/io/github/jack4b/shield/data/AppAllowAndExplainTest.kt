package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockLifetime
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.BlockSource
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.data.adblock.FilterCatalog
import io.github.jack4b.shield.data.db.ShieldDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class AppAllowAndExplainTest {
    @Test
    fun `zezwolenie w aplikacji - subdomeny tak, inne aplikacje nie`() {
        val s = AdblockSettings(appAllowed = mapOf("com.twitter.android" to setOf("twimg.com")))
        assertTrue(s.isAllowedInApp("com.twitter.android", "pbs.twimg.com"))
        assertTrue(s.isAllowedInApp("com.twitter.android", "twimg.com"))
        assertFalse(s.isAllowedInApp("com.twitter.android", "nottwimg.com"))
        assertFalse(s.isAllowedInApp("jp.nonbili.nora", "pbs.twimg.com"))
        assertFalse(s.isAllowedInApp(null, "pbs.twimg.com"))
    }

    @Test
    fun `wyjasnienie blokady - listy, regula uzytkownika, zezwolenie w aplikacji`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val repo = AdblockRepository(ctx, db.feeds()) { emptySet() }
        val list = FilterCatalog.byId("majkiit_ads")!!
        File(ctx.filesDir, "adblock").mkdirs()
        // Reguły bez domeny (crash z telefonu: „||$popup”, „$third-party”) muszą być pomijane, nie wywracać sprawdzania.
        File(ctx.filesDir, "adblock/${list.id}.txt").writeText("||\$popup\n\$third-party\n||^\n0.0.0.0 fbcdn.net\n")
        repo.setList(list.id, true)
        repo.addUserDomain("facebook.com", block = true)

        val e1 = repo.explain("scontent-waw2-2.xx.fbcdn.net", repo.current(), "jp.nonbili.nora")
        assertEquals(listOf(list.id), e1.sources.filterIsInstance<BlockSource.List>().map { it.list.id })
        assertFalse(e1.appAllowed)
        assertNull(e1.userAllowed)

        val e2 = repo.explain("m.facebook.com", repo.current())
        assertEquals("facebook.com", (e2.sources.single() as BlockSource.User).entry)

        assertTrue(repo.setAppAllowed("jp.nonbili.nora", "fbcdn.net", true))
        val s = repo.current()
        assertEquals(setOf("fbcdn.net"), s.appAllowed["jp.nonbili.nora"])
        assertTrue(repo.explain("x.fbcdn.net", s, "jp.nonbili.nora").appAllowed)
        repo.setAppAllowed("jp.nonbili.nora", "fbcdn.net", false)
        assertTrue(repo.current().appAllowed.isEmpty())

        repo.setFavorite("com.twitter.android", true)
        assertEquals(setOf("com.twitter.android"), repo.current().favoriteApps)
        db.close()
    }

    @Test
    fun `licznik od poczatku - start z zapisanych dni i dodawanie`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val today = LocalDate.now()
        val days = listOf(DayReport(today.minusDays(3), 100, 40, emptyMap()), DayReport(today.minusDays(1), 50, 10, emptyMap()), DayReport(today, 9, 7, emptyMap()))
        val life = AdblockLifetime(ctx) { days }
        life.seedIfNeeded()
        assertEquals(50L, life.state.value.blocked)
        assertEquals(today.minusDays(3), life.state.value.since)
        life.add(25)
        assertEquals(75L, life.state.value.blocked)
        // Ponowny start nie liczy dni drugi raz.
        assertEquals(75L, AdblockLifetime(ctx) { days }.also { it.seedIfNeeded() }.state.value.blocked)
    }
}
