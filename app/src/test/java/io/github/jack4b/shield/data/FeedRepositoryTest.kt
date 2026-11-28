package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.feeds.FeedUpdateResult
import io.github.jack4b.shield.data.feeds.HttpStatusException
import io.github.jack4b.shield.data.links.LinkHistoryRepository
import io.github.jack4b.shield.data.links.LinkOrigin
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.ReputationHit
import io.github.jack4b.shield.engine.link.Verdict
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class FeedRepositoryTest {

    private lateinit var db: ShieldDatabase
    private var response: () -> ByteArray = { FEED.toByteArray() }
    private val requested = mutableListOf<String>()
    private lateinit var repo: FeedRepository

    @get:Rule
    val migrations = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ShieldDatabase::class.java)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ShieldDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = newRepo()
    }

    private fun newRepo() = FeedRepository(db.feeds(), { 5_000L }) { url ->
        requested += url
        response()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `pobrany feed blokuje linki offline`() = runBlocking<Unit> {
        val result = repo.update(FeedSource.OPENPHISH, null)
        assertEquals(FeedUpdateResult.Success(2), result)
        assertEquals(listOf("https://openphish.com/feed.txt"), requested)
        assertIs<ReputationHit.Blocked>(repo.reputation.lookup("evil-login.example", "/x"))

        val report = LinkAnalyzer(repo.reputation).analyze("https://evil-login.example/konto")!!
        assertEquals(Verdict.DANGEROUS, report.verdict)
        assertEquals(2, repo.status.first()[FeedSource.OPENPHISH]?.entryCount)
    }

    @Test
    fun `wylaczony feed nie jest uzywany`() = runBlocking<Unit> {
        repo.update(FeedSource.OPENPHISH, null)
        repo.enabledSources = emptySet()
        assertNull(repo.reputation.lookup("evil-login.example", "/"))
    }

    @Test
    fun `feed wczytuje sie z bazy po restarcie`() = runBlocking<Unit> {
        repo.update(FeedSource.OPENPHISH, null)
        val afterRestart = newRepo()
        afterRestart.load()
        assertIs<ReputationHit.Blocked>(afterRestart.reputation.lookup("evil-login.example", "/"))
    }

    @Test
    fun `urlhaus wymaga klucza i wstawia go w sciezke`() = runBlocking<Unit> {
        assertEquals(FeedUpdateResult.MissingKey, repo.update(FeedSource.URLHAUS, null))
        assertEquals(emptyList(), requested)

        response = { "\"1\",\"2026-11-27\",\"http://malware.example/a.apk\",\"online\"".toByteArray() }
        assertEquals(FeedUpdateResult.Success(1), repo.update(FeedSource.URLHAUS, "abc123"))
        assertEquals("https://urlhaus-api.abuse.ch/v2/files/exports/abc123/recent.csv", requested.single())
    }

    @Test
    fun `odrzucony klucz i blad sieci nie kasuja poprzedniej bazy`() = runBlocking<Unit> {
        repo.update(FeedSource.OPENPHISH, null)
        response = { throw HttpStatusException(403) }
        assertEquals(FeedUpdateResult.InvalidKey, repo.update(FeedSource.OPENPHISH, null))
        response = { throw IOException("Brak sieci") }
        assertIs<FeedUpdateResult.Failure>(repo.update(FeedSource.OPENPHISH, null))
        response = { "<html>nie lista</html>".toByteArray() }
        assertIs<FeedUpdateResult.Failure>(repo.update(FeedSource.OPENPHISH, null))
        assertIs<ReputationHit.Blocked>(repo.reputation.lookup("evil-login.example", "/"))
    }

    @Test
    fun `feed spakowany gzipem`() = runBlocking<Unit> {
        response = {
            ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(FEED.toByteArray()) } }.toByteArray()
        }
        assertEquals(FeedUpdateResult.Success(2), repo.update(FeedSource.OPENPHISH, null))
    }

    @Test
    fun `historia zapisuje tylko oznaczone linki`() = runBlocking<Unit> {
        val history = LinkHistoryRepository(db.checkedLinks()) { 1L }
        val analyzer = LinkAnalyzer()
        history.recordIfFlagged(analyzer.analyze("https://allegro.pl/oferta")!!, LinkOrigin.APP)
        history.recordIfFlagged(analyzer.analyze("http://inpost-doplata.top/p?fbclid=x")!!, LinkOrigin.SHARE)
        val saved = history.history.first().single()
        assertEquals("http://inpost-doplata.top/p", saved.url)
        assertEquals(LinkOrigin.SHARE, saved.origin)
        assertEquals(Verdict.DANGEROUS, saved.verdict)
    }

    @Test
    fun `migracja 1 do 3 zachowuje dane`() {
        migrations.createDatabase(TEST_DB, 1).apply {
            execSQL("INSERT INTO call_rules (list, kind, value, createdAt) VALUES ('BLOCK', 'PREFIX', '+48801', 1)")
            close()
        }
        val db3 = migrations.runMigrationsAndValidate(TEST_DB, 3, true)
        db3.query("SELECT value FROM call_rules").use {
            it.moveToFirst()
            assertEquals("+48801", it.getString(0))
        }
        db3.query("SELECT COUNT(*) FROM feed_entries").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
    }

    private companion object {
        const val TEST_DB = "migration-test-3"
        val FEED = """
            https://evil-login.example/konto
            http://phish.example.net/a
            https://docs.google.com/
        """.trimIndent()
    }
}
