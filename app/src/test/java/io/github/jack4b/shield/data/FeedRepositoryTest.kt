package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.feeds.FeedRequest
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
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class FeedRepositoryTest {

    private lateinit var db: ShieldDatabase
    private var response: () -> ByteArray = { FEED.toByteArray() }
    private val requested = mutableListOf<FeedRequest>()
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

    private var now = 5_000L

    private fun newRepo() = FeedRepository(db.feeds(), db.numberReputation(), db.malwareHashes(), { now }) { url ->
        requested += url
        response()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `pobrany feed blokuje linki offline`() = runBlocking<Unit> {
        val result = repo.update(FeedSource.OPENPHISH, null)
        assertEquals(FeedUpdateResult.Success(2), result)
        assertEquals(listOf(FeedRequest("https://openphish.com/feed.txt")), requested)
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
    fun `feed dziala po restarcie bez wczytywania do pamieci`() = runBlocking<Unit> {
        repo.update(FeedSource.OPENPHISH, null)
        val afterRestart = newRepo()
        assertIs<ReputationHit.Blocked>(afterRestart.reputation.lookup("evil-login.example", "/"))
    }

    @Test
    fun `phoneblock pelna lista potem przyrostowo i prog glosow`() = runBlocking<Unit> {
        response = { """{"numbers":[{"phone":"+48221112233","votes":10},{"phone":"+48600000001","votes":2}],"version":100}""".toByteArray() }
        assertEquals(FeedUpdateResult.MissingKey, repo.update(FeedSource.PHONEBLOCK, null))
        assertEquals(FeedUpdateResult.Success(2), repo.update(FeedSource.PHONEBLOCK, "tok"))
        val first = requested.last()
        assertEquals("https://phoneblock.net/phoneblock/api/blocklist", first.url)
        assertEquals("Bearer tok", first.headers["Authorization"])

        val engine = io.github.jack4b.shield.engine.call.CallScreeningEngine(repo.numberReputation)
        val policy = io.github.jack4b.shield.engine.call.CallPolicy()
        fun decide(n: String) = engine.evaluate(io.github.jack4b.shield.engine.call.IncomingCall(n), emptyList(), policy)
        assertEquals(io.github.jack4b.shield.engine.call.DecisionReason.REPUTATION, decide("+48221112233").reason)
        // 2 głosy < progu 4 — przepuszczamy.
        assertEquals(io.github.jack4b.shield.engine.call.DecisionReason.NO_MATCH, decide("+48600000001").reason)

        // Przyrostowo: usuń jeden, dodaj nowy.
        now += 86_400_000L
        response = { """{"numbers":[{"phone":"+48221112233","votes":0},{"phone":"+48333444555","votes":20}],"version":101}""".toByteArray() }
        assertEquals(FeedUpdateResult.Success(2), repo.update(FeedSource.PHONEBLOCK, "tok"))
        assertEquals("https://phoneblock.net/phoneblock/api/blocklist?since=100", requested.last().url)
        assertEquals(io.github.jack4b.shield.engine.call.DecisionReason.NO_MATCH, decide("+48221112233").reason)
        assertEquals(io.github.jack4b.shield.engine.call.DecisionReason.REPUTATION, decide("+48333444555").reason)

        // Po 31 dniach znowu pełna lista.
        now += 31L * 86_400_000L
        response = { """{"numbers":[{"phone":"+48333444555","votes":20}],"version":150}""".toByteArray() }
        repo.update(FeedSource.PHONEBLOCK, "tok")
        assertEquals("https://phoneblock.net/phoneblock/api/blocklist", requested.last().url)

        // Brak zgody = brak reputacji.
        repo.enabledSources = emptySet()
        assertEquals(io.github.jack4b.shield.engine.call.DecisionReason.NO_MATCH, decide("+48333444555").reason)
    }

    @Test
    fun `lista cert polska i threatfox`() = runBlocking<Unit> {
        response = { "inpost-pl.top\n0-ilxrc-w285.p9bckp.sbs\nblogspot.com\n".toByteArray() }
        assertEquals(FeedUpdateResult.Success(2), repo.update(FeedSource.CERT_POLSKA, null))
        assertEquals("CERT Polska", (repo.reputation.lookup("www.inpost-pl.top", "/x") as ReputationHit.Blocked).source)

        response = { "{\"query_status\":\"ok\",\"data\":[{\"ioc\":\"188.225.24.152:443\",\"ioc_type\":\"ip:port\"}]}".toByteArray() }
        assertEquals(FeedUpdateResult.MissingKey, repo.update(FeedSource.THREATFOX, null))
        assertEquals(FeedUpdateResult.Success(1), repo.update(FeedSource.THREATFOX, "k"))
        val request = requested.last()
        assertEquals("POST", request.method)
        assertEquals("k", request.headers["Auth-Key"])
        assertIs<ReputationHit.Blocked>(repo.reputation.lookup("188.225.24.152", "/"))
    }

    @Test
    fun `urlhaus wymaga klucza i wstawia go w sciezke`() = runBlocking<Unit> {
        assertEquals(FeedUpdateResult.MissingKey, repo.update(FeedSource.URLHAUS, null))
        assertEquals(emptyList(), requested)

        response = { URLHAUS_JSON.toByteArray() }
        assertEquals(FeedUpdateResult.Success(2), repo.update(FeedSource.URLHAUS, " abc123 "))
        val request = requested.single()
        assertEquals("https://urlhaus-api.abuse.ch/v1/urls/recent/", request.url)
        assertEquals(mapOf("Auth-Key" to "abc123"), request.headers)
        assertTrue("abc123" !in request.url, "Klucz nie może trafić do adresu")
        assertIs<ReputationHit.Blocked>(repo.reputation.lookup("41.141.118.24", "/bin.sh"))
        // GitHub: blokowana tylko konkretna ścieżka, nie cały serwis.
        assertIs<ReputationHit.Blocked>(repo.reputation.lookup("raw.githubusercontent.com", "/evil/repo/main/payload.exe"))
        assertNull(repo.reputation.lookup("raw.githubusercontent.com", "/jack4b/twierdza_telefon/main/README.md"))
    }

    @Test
    fun `odrzucony klucz w tresci odpowiedzi urlhaus`() = runBlocking<Unit> {
        response = { "{\"query_status\": \"unknown_auth_key\"}".toByteArray() }
        assertEquals(FeedUpdateResult.InvalidKey, repo.update(FeedSource.URLHAUS, "zly"))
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
    fun `migracja 1 do 6 zachowuje dane`() {
        migrations.createDatabase(TEST_DB, 1).apply {
            execSQL("INSERT INTO call_rules (list, kind, value, createdAt) VALUES ('BLOCK', 'PREFIX', '+48801', 1)")
            close()
        }
        val db3 = migrations.runMigrationsAndValidate(TEST_DB, 6, true)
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
        val URLHAUS_JSON = """
            {"query_status": "ok", "urls": [
              {"id": 4078764, "urlhaus_reference": "https:\/\/urlhaus.abuse.ch\/url\/4078764\/",
               "url": "http:\/\/41.141.118.24:52556\/bin.sh", "url_status": "online", "host": "41.141.118.24"},
              {"id": 4078700, "urlhaus_reference": "https:\/\/urlhaus.abuse.ch\/url\/4078700\/",
               "url": "https:\/\/raw.githubusercontent.com\/evil\/repo\/main\/payload.exe", "url_status": "online"}
            ]}
        """.trimIndent()
        val FEED = """
            https://evil-login.example/konto
            http://phish.example.net/a
            https://docs.google.com/
        """.trimIndent()
    }
}
