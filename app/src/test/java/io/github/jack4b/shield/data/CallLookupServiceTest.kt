package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.calls.CallLookupService
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.HttpResponse
import io.github.jack4b.shield.data.services.PhoneBlockReporter
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.call.CallVerdictLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "pl-rPL")
class CallLookupServiceTest {

    private class MemoryKeys : ApiKeyStore {
        val map = HashMap<ExternalService, String>()
        override val savedKeys = MutableStateFlow(emptySet<ExternalService>())
        override suspend fun load() = Unit
        override suspend fun get(service: ExternalService) = map[service]
        override suspend fun put(service: ExternalService, key: String) {
            map[service] = key
            savedKeys.value = map.keys.toSet()
        }
        override suspend fun remove(service: ExternalService) {
            map.remove(service)
            savedKeys.value = map.keys.toSet()
        }
    }

    @Test
    fun `lookup caches result, persists confirmed spam to local DB, and auto-reports to PhoneBlock once`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(ctx)
        val keys = MemoryKeys()
        keys.put(ExternalService.PHONEBLOCK, "pb-secret-token")
        settings.setServiceConsent(ExternalService.ODEBRAC_TELEFON, true)
        settings.setServiceConsent(ExternalService.NIEZNANY_NUMER, true)
        settings.updateCallPolicy { it.copy(liveLookup = true, autoReportSpam = true) }

        val feeds = FeedRepository(db.feeds(), db.numberReputation(), db.malwareHashes(), { 10_000L }) { ByteArray(0) }
        val fetchCalls = AtomicInteger(0)
        val reportCalls = AtomicInteger(0)
        var reportedBody = ""

        val reporter = PhoneBlockReporter { _, _, body ->
            reportCalls.incrementAndGet()
            reportedBody = body
            HttpResponse(200, "{}")
        }

        val service = CallLookupService(
            context = ctx,
            settingsRepository = settings,
            apiKeyStore = keys,
            feedRepository = feeds,
            phoneBlockReporter = reporter,
            fetcher = { url, _ ->
                fetchCalls.incrementAndGet()
                when {
                    "odebractelefon.pl" in url -> HttpResponse(
                        200,
                        """<h1>+48 732 202 060 NEGATYWNA OSZUSTWO</h1><div>312x negatywna</div><div>159x Oszustwo</div>""",
                    )
                    "nieznany-numer.pl" in url -> HttpResponse(
                        200,
                        """<p>w sieci 3S</p><div>Reputacja numeru: Negatywna</div><div>Liczba wyszukań: 689 103</div><div>Liczba komentarzy: 1901</div><div>Intensywność połączeń: Bardzo wysoka</div>""",
                    )
                    else -> HttpResponse(404, "")
                }
            },
            clock = { 100_000L },
        )

        val live = service.lookupLive("+48732202060")
        assertNotNull(live)
        assertEquals(CallVerdictLevel.SPAM, live.level)
        assertEquals("Oszustwo", live.primaryCategory)
        assertEquals(2, fetchCalls.get())

        // 1. Wynik zapisany w lokalnej bazie telefonu (Room) — dostępny offline!
        val offline = feeds.numberReputation.lookup("+48732202060")
        assertNotNull(offline)
        assertTrue(offline.spam)
        assertEquals("Oszustwo", offline.category)

        // 2. Zasilona ochrona puli /1000 dla sąsiednich numerów z tego samego call-center
        assertEquals(1, feeds.neighborSpamCount("+48732202099"))

        // 3. Auto-zgłoszenie do publicznej bazy PhoneBlock z poprawną kategorią G_FRAUD
        assertEquals(1, reportCalls.get())
        assertTrue("\"rating\":\"G_FRAUD\"" in reportedBody)

        // 4. Kolejne lookupLive korzysta z cache (0 nowych zapytań HTTP, 0 duplikatów do PhoneBlock)
        val fromCache = service.lookupLive("+48732202060")
        assertNotNull(fromCache)
        assertEquals(2, fetchCalls.get())
        assertEquals(1, reportCalls.get())

        // 5. Wymuszone odświeżenie manualne nie wysyła duplikatu zgłoszenia do PhoneBlock w okresie karencji
        service.lookupManual("+48732202060", forceRefresh = true)
        assertEquals(1, reportCalls.get())

        db.close()
    }
}
