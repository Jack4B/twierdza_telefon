package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.AdblockRuntime
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.FamilySettings
import io.github.jack4b.shield.data.adblock.FilterCatalog
import io.github.jack4b.shield.data.adblock.FilterList
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.refresh.DownloadItem
import io.github.jack4b.shield.data.refresh.DownloadPlanner
import io.github.jack4b.shield.data.refresh.SetupDownloader
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/** Nowy telefon po wczytaniu kopii: wszystko, co było włączone, pobiera się bez dotykania każdej pozycji. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "pl-rPL")
class SetupDownloaderTest {
    private val ctx = ApplicationProvider.getApplicationContext<Application>()
    private val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
    private val settings = SettingsRepository(ctx)
    private val adblock = AdblockRepository(ctx, db.feeds()) { emptySet() }
    private val requested = Collections.synchronizedList(mutableListOf<String>())
    private val lists = Collections.synchronizedList(mutableListOf<String>())
    private val atOnce = AtomicInteger()
    private val peak = AtomicInteger()
    private var feedDown = false

    private val feeds = FeedRepository(db.feeds(), db.numberReputation(), db.malwareHashes()) { r ->
        requested += r.url
        if (feedDown) throw IOException("brak sieci")
        "oszustwo.example\nphishing.example\n".toByteArray()
    }
    private val keys = Keys()

    private class Keys : ApiKeyStore {
        val map = HashMap<ExternalService, String>()
        override val savedKeys = MutableStateFlow(emptySet<ExternalService>())
        override suspend fun load() { savedKeys.value = map.keys.toSet() }
        override suspend fun get(service: ExternalService) = map[service]
        override suspend fun put(service: ExternalService, key: String) { map[service] = key }
        override suspend fun remove(service: ExternalService) { map.remove(service) }
    }

    private fun downloader(list: suspend (FilterList) -> Result<Int> = { l ->
        peak.accumulateAndGet(atOnce.incrementAndGet(), ::maxOf)
        delay(20)
        atOnce.decrementAndGet()
        lists += l.id
        Result.success(1)
    }) = SetupDownloader(ctx, CoroutineScope(Dispatchers.IO), settings, feeds, keys, adblock, AdblockRuntime(), list)

    @Before
    fun clean() = runBlocking<Unit> {
        ExternalService.entries.forEach { settings.setServiceConsent(it, false) }
        FilterCatalog.builtin.forEach { adblock.setList(it.id, it.defaultOn) }
        ctx.getSharedPreferences("setup_download", 0).edit().clear().commit()
    }

    @After
    fun close() = db.close()

    @Test
    fun `pobiera wszystkie bazy ze zgoda i wlaczone listy naraz`() = runBlocking<Unit> {
        settings.setServiceConsent(ExternalService.CERT_POLSKA, true)
        settings.setServiceConsent(ExternalService.HAGEZI, true)
        val d = downloader()
        val p = d.run(suggest = false)
        assertEquals(emptyList<Any>(), p.failed)
        assertEquals(setOf(FeedSource.CERT_POLSKA, FeedSource.HAGEZI), feeds.status.first().keys)
        assertEquals(FilterCatalog.defaults, lists.toSet())
        assertEquals(p.total, p.done)
        assertFalse(p.running)
        assertTrue("najwyżej 3 listy naraz: ${peak.get()}", peak.get() in 2..3)
    }

    @Test
    fun `bez zgody niczego nie pobiera samo, a po dotknieciu proponuje podstawowe bazy`() = runBlocking<Unit> {
        val d = downloader()
        d.run(suggest = false)
        assertTrue(requested.isEmpty())
        d.run(suggest = true)
        val expected = setOf(FeedSource.CERT_POLSKA, FeedSource.KADHOSTS, FeedSource.HAGEZI)
        // KAD ma inny format, więc z tą odpowiedzią się nie wczyta — ważne, że został poproszony i nie dostał zgody.
        assertEquals(3, requested.size)
        val consent = settings.settings.first().serviceConsent
        assertTrue(ExternalService.CERT_POLSKA in consent)
        assertEquals(feeds.status.first().keys.map { it.service }.toSet(), consent.intersect(expected.map { it.service }.toSet()))
    }

    @Test
    fun `po awarii pamieta, ze trzeba dokonczyc, i dokancza po powrocie sieci`() = runBlocking<Unit> {
        settings.setServiceConsent(ExternalService.CERT_POLSKA, true)
        FilterCatalog.builtin.forEach { adblock.setList(it.id, false) }
        ctx.getSharedPreferences("setup_download", 0).edit().putBoolean("pending", true).commit()
        val d = downloader()
        feedDown = true
        assertFalse(d.resumeIfPending())
        assertTrue(d.pending)
        assertEquals(listOf("CERT Polska"), d.progress.value.failed.map { it.name })
        feedDown = false
        assertTrue(d.resumeIfPending())
        assertFalse(d.pending)
        assertTrue(FeedSource.CERT_POLSKA in feeds.status.first())
    }

    @Test
    fun `lista, ktorej juz nie ma, nie jest pobierana bez konca`() = runBlocking<Unit> {
        ctx.getSharedPreferences("setup_download", 0).edit().putBoolean("pending", true).commit()
        val d = downloader { Result.failure(IOException("HTTP 404")) }
        repeat(SetupDownloader.MAX_ATTEMPTS - 1) { assertFalse(d.resumeIfPending()) }
        assertTrue(d.resumeIfPending())
        assertFalse(d.pending)
    }

    @Test
    fun `plan - klucz wspolny, listy kategorii i ukryte`() {
        val consent = setOf(ExternalService.URLHAUS, ExternalService.PHONEBLOCK, ExternalService.CERT_POLSKA)
        val a = AdblockSettings(lists = setOf("majkiit_ads", "easylist"), hiddenLists = setOf("easylist"), family = FamilySettings(enabled = true))
        val plan = DownloadPlanner.plan(consent, setOf(ExternalService.THREATFOX), setOf(FeedSource.CERT_POLSKA), a, emptySet())
        // Klucz abuse.ch zapisany przy ThreatFox działa też dla URLhaus; PhoneBlock czeka na swój.
        assertEquals(listOf(FeedSource.URLHAUS), plan.items.filterIsInstance<DownloadItem.Feed>().map { it.source })
        assertEquals(listOf(ExternalService.PHONEBLOCK), plan.missingKeys)
        val ids = plan.items.filterIsInstance<DownloadItem.Blocklist>().map { it.list.id }
        assertTrue("majkiit_ads" in ids)
        assertFalse("easylist" in ids)
        assertTrue("listy trybu rodzinnego: $ids", ids.size > 1)
        // Gdy użytkownik wybrał własne bazy, Tarcza nie dorzuca swoich propozycji.
        assertTrue(plan.recommended.isEmpty())
    }
}
