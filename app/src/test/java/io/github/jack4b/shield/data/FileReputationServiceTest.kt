package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.scan.FileReputationService
import io.github.jack4b.shield.data.scan.ReputationTexts
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.scan.FileSource
import io.github.jack4b.shield.engine.scan.FileVerdict
import io.github.jack4b.shield.engine.scan.SourceLevel
import io.github.jack4b.shield.engine.scan.SourceResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "pl-rPL")
class FileReputationServiceTest {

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
    fun `gotowe zrodla - zgoda i klucz tam, gdzie wymagany`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(ctx)
        val keys = MemoryKeys()
        val service = FileReputationService(ctx, FeedRepository(db.feeds(), db.numberReputation(), db.malwareHashes(), { 1L }) { ByteArray(0) }, keys, settings)
        assertEquals(emptyList(), service.readyServices())

        // CIRCL bez klucza, Koodous z kluczem opcjonalnym — wystarczy zgoda.
        settings.setServiceConsent(ExternalService.CIRCL_HASHLOOKUP, true)
        settings.setServiceConsent(ExternalService.KOODOUS, true)
        // VirusTotal i Kaspersky wymagają klucza — sama zgoda to za mało.
        settings.setServiceConsent(ExternalService.VIRUSTOTAL, true)
        settings.setServiceConsent(ExternalService.KASPERSKY_OPENTIP, true)
        assertEquals(setOf(ExternalService.KOODOUS, ExternalService.CIRCL_HASHLOOKUP), service.readyServices().toSet())
        keys.put(ExternalService.VIRUSTOTAL, "k".repeat(64))
        assertEquals(setOf(ExternalService.VIRUSTOTAL, ExternalService.KOODOUS, ExternalService.CIRCL_HASHLOOKUP), service.readyServices().toSet())
        // Serwisy plików nie trafiają do „Sprawdź online” przy linkach.
        assertEquals(false, ExternalService.KOODOUS.checksLinks)
        assertEquals(true, ExternalService.VIRUSTOTAL.checksLinks && ExternalService.VIRUSTOTAL.checksFiles)
        db.close()
    }

    @Test
    fun `bez serwisow online - tylko baza lokalna, wynik nie jest zapamietywany`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val evil = "d".repeat(64)
        val feeds = FeedRepository(db.feeds(), db.numberReputation(), db.malwareHashes(), { 1L }) {
            """{"query_status":"ok","data":[{"sha256_hash":"$evil","signature":"Hydra"}]}""".toByteArray()
        }
        FeedRepository.REQUEST_PAUSE_MS = 0
        feeds.update(FeedSource.MALWAREBAZAAR, "k")
        val settings = SettingsRepository(ctx)
        // DataStore jest wspólny w procesie testów — bez zgód nic nie idzie do sieci.
        ExternalService.entries.filter { it.checksFiles }.forEach { settings.setServiceConsent(it, false) }
        val service = FileReputationService(ctx, feeds, MemoryKeys(), settings)

        val bad = service.check(evil, isApk = true)
        assertEquals(FileVerdict.DANGEROUS, bad.verdict)
        assertEquals(listOf(FileSource.LOCAL), bad.results.map { it.source })
        assertEquals("Hydra · MalwareBazaar", bad.results.single().detail)
        assertNull(service.cached(evil))

        assertEquals(FileVerdict.UNKNOWN, service.check("e".repeat(64), isApk = false).verdict)
        db.close()
    }

    @Test
    fun `podsumowanie do powiadomienia - tylko zrodla, ktore cos znalazly`() {
        val text = ReputationTexts.summary(
            listOf(
                SourceResult(FileSource.LOCAL, SourceLevel.UNKNOWN),
                SourceResult(FileSource.VIRUSTOTAL, SourceLevel.MALICIOUS, "trojan.android/banker", detections = 12, engines = 70),
                SourceResult(FileSource.OPENTIP, SourceLevel.MALICIOUS, "HEUR:Trojan-Banker.AndroidOS.Agent.gen"),
                SourceResult(FileSource.CIRCL, SourceLevel.UNKNOWN),
            ),
        )
        assertEquals("VirusTotal: 12 / 70 silników · Kaspersky: HEUR:Trojan-Banker.AndroidOS.Agent.gen", text)
    }
}
