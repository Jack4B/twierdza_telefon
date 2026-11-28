package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.engine.call.CallDecision
import io.github.jack4b.shield.engine.call.CallPolicy
import io.github.jack4b.shield.engine.call.CallScreeningEngine
import io.github.jack4b.shield.engine.call.Decision
import io.github.jack4b.shield.engine.call.DecisionReason
import io.github.jack4b.shield.engine.call.IncomingCall
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import io.github.jack4b.shield.feature.history.formatTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class CallShieldRepositoryTest {

    private lateinit var db: ShieldDatabase
    private var now = 1_000_000_000L
    private lateinit var repo: CallShieldRepository
    private val spammer = "+48221112233"

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ShieldDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = CallShieldRepository(db.callRules(), db.screenedCalls()) { now }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `duplikat reguly nie jest dodawany`() = runBlocking {
        assertNotNull(repo.addRule(RuleList.BLOCK, RuleKind.NUMBER, spammer))
        assertNull(repo.addRule(RuleList.BLOCK, RuleKind.NUMBER, spammer))
        assertEquals(1, repo.rules.first().size)
    }

    @Test
    fun `odblokuj zamienia blokade na zaufanie i da sie cofnac`() = runBlocking {
        repo.addRule(RuleList.BLOCK, RuleKind.NUMBER, spammer)
        val result = repo.unblock(spammer)
        val rules = repo.rules.first()
        assertEquals(listOf(RuleList.ALLOW), rules.map { it.list })

        val engine = CallScreeningEngine()
        assertEquals(Decision.ALLOW, engine.evaluate(IncomingCall(spammer), repo.currentRules(), CallPolicy()).decision)

        repo.undoUnblock(result)
        assertEquals(listOf(RuleList.BLOCK), repo.rules.first().map { it.list })
    }

    @Test
    fun `powtorne proby liczone w oknie czasu`() = runBlocking {
        val blocked = CallDecision(Decision.SILENCE, DecisionReason.VERIFICATION_FAILED)
        repo.record(spammer, blocked)
        now += 4 * 60_000L
        assertEquals(1, repo.recentAttempts(spammer, windowMinutes = 5))
        now += 2 * 60_000L
        assertEquals(0, repo.recentAttempts(spammer, windowMinutes = 5))
    }

    @Test
    fun `historia zapisuje powod i regule oraz da sie przywrocic wpis`() = runBlocking {
        val rule = repo.addRule(RuleList.BLOCK, RuleKind.PREFIX, "+48801")!!
        repo.record("+48801555666", CallDecision(Decision.REJECT, DecisionReason.BLOCK_RULE, rule))
        val entry = repo.history.first().single()
        assertEquals(RuleKind.PREFIX, entry.ruleKind)
        assertEquals("+48801", entry.ruleValue)

        repo.deleteHistory(entry)
        assertEquals(0, repo.history.first().size)
        repo.restoreHistory(entry)
        assertEquals(entry, repo.history.first().single())
    }

    @Test
    fun `format czasu w historii`() {
        val zone = ZoneOffset.UTC
        val today = LocalDate.of(2026, 11, 28)
        val todayMillis = today.atTime(14, 32).toInstant(zone).toEpochMilli()
        assertEquals("dziś 14:32", formatTime(todayMillis, zone, today))
        assertEquals("wczoraj 14:32", formatTime(todayMillis - 86_400_000L, zone, today))
        assertEquals("20.11 14:32", formatTime(today.minusDays(8).atTime(14, 32).toInstant(zone).toEpochMilli(), zone, today))
    }
}
