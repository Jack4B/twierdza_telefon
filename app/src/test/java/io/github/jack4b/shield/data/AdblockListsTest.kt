package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.FilterCatalog
import io.github.jack4b.shield.data.db.ShieldDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class AdblockListsTest {
    @Test
    fun `edytor list - sprawdzanie domeny, ukrywanie i przywracanie`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val repo = AdblockRepository(ctx, db.feeds()) { emptySet() }
        val hosts = FilterCatalog.byId("majkiit_ads")!!
        val abp = FilterCatalog.byId("easylist")!!
        File(ctx.filesDir, "adblock").mkdirs()
        File(ctx.filesDir, "adblock/${hosts.id}.txt").writeText("# komentarz\n0.0.0.0 gemius.pl\n0.0.0.0 ads.example.com\n")
        File(ctx.filesDir, "adblock/${abp.id}.txt").writeText("! tytuł\n||doubleclick.net^\n@@||gemius.pl^\n")

        val hit = repo.listsContaining("https://hit.gemius.pl/x", listOf(hosts, abp))
        assertEquals(listOf(hosts.id to "gemius.pl"), hit.map { it.first.id to it.second })
        assertEquals("doubleclick.net", repo.listsContaining("ad.doubleclick.net", listOf(hosts, abp)).single().second)
        assertTrue(repo.listsContaining("example.org", listOf(hosts, abp)).isEmpty())

        repo.setList(hosts.id, true)
        repo.hideList(hosts)
        val s = repo.current()
        assertTrue(hosts.id in s.hiddenLists)
        assertFalse(hosts.id in s.lists)
        assertFalse(File(ctx.filesDir, "adblock/${hosts.id}.txt").exists())
        repo.unhideList(hosts.id)
        assertFalse(hosts.id in repo.current().hiddenLists)
        db.close()
    }
}
