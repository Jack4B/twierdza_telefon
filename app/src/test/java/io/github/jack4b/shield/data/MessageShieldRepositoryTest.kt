package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.engine.message.MessageSignal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class MessageShieldRepositoryTest {

    private lateinit var db: ShieldDatabase
    private lateinit var repo: MessageShieldRepository
    private val analyzer = MessageAnalyzer()
    private val scam = "Twoja paczka InPost czeka. Dopłać 1,99 zł: http://inpost-doplata.top/p?utm_source=sms"

    @get:Rule
    val migrations = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ShieldDatabase::class.java)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ShieldDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MessageShieldRepository(db.screenedMessages(), db.messageRules()) { 1_000L }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `zapis oznaczonej wiadomosci z powodami i oczyszczonym linkiem`() = runBlocking {
        val report = analyzer.analyze("+48 512 345 678", scam)
        repo.record("com.google.android.apps.messaging", "Wiadomości", report, storeText = true)
        val saved = repo.history.first().single()
        assertEquals(Verdict.DANGEROUS, saved.verdict)
        assertEquals(MessageSignal.DANGEROUS_LINK, saved.signals.first())
        assertEquals(listOf("http://inpost-doplata.top/p"), saved.links)
        assertEquals(scam, saved.excerpt)
    }

    @Test
    fun `bez zgody na tresc zapisywany jest tylko nadawca i powody`() = runBlocking {
        repo.record("pkg", null, analyzer.analyze("+48 512 345 678", scam), storeText = false)
        assertNull(repo.history.first().single().excerpt)
    }

    @Test
    fun `reguly trafiaja do zestawu dla analizatora`() = runBlocking {
        repo.addRule(MessageRuleType.KEYWORD, "  fotowoltaika ")
        repo.addRule(MessageRuleType.TRUSTED_SENDER, "+48 600 111 222")
        assertNull(repo.addRule(MessageRuleType.KEYWORD, "fotowoltaika"), "duplikat")
        val set = repo.ruleSet()
        assertEquals(listOf("fotowoltaika"), set.keywords)
        assertEquals(setOf("+48 600 111 222"), set.trustedSenders)
    }

    @Test
    fun `migracja bazy z wersji 1 do 2 zachowuje reguly polaczen`() {
        migrations.createDatabase(TEST_DB, 1).apply {
            execSQL("INSERT INTO call_rules (list, kind, value, createdAt) VALUES ('BLOCK', 'NUMBER', '+48221112233', 1)")
            close()
        }
        val migrated = migrations.runMigrationsAndValidate(TEST_DB, 2, true)
        migrated.query("SELECT value FROM call_rules").use {
            it.moveToFirst()
            assertEquals("+48221112233", it.getString(0))
        }
        migrated.query("SELECT COUNT(*) FROM screened_messages").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
    }

    private companion object {
        const val TEST_DB = "migration-test"
    }
}
