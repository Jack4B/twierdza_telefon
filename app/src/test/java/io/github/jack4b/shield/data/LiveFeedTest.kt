package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.feeds.FeedUpdateResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Prawdziwe pobranie feedów przez kod aplikacji (sieć!). Domyślnie pomijany.
 * `LIVE_FEEDS=1 URLHAUS_KEY=… ./gradlew :app:testDebugUnitTest --tests '*LiveFeedTest*'`
 * (W środowisku z proxy wstrzykującym Auth-Key wystarczy dowolna wartość URLHAUS_KEY.)
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class LiveFeedTest {

    @Test
    fun `pobranie prawdziwych feedow`() = runBlocking<Unit> {
        assumeTrue(System.getenv("LIVE_FEEDS") == "1")
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ShieldDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = FeedRepository(db.feeds(), db.numberReputation(), db.malwareHashes())
            val openPhish = repo.update(FeedSource.OPENPHISH, null)
            println("LIVE openphish=$openPhish")
            assertIs<FeedUpdateResult.Success>(openPhish)

            val cert = repo.update(FeedSource.CERT_POLSKA, null)
            println("LIVE cert=$cert")
            assertIs<FeedUpdateResult.Success>(cert)

            for (source in listOf(FeedSource.KADHOSTS, FeedSource.HAGEZI)) {
                val t0 = System.currentTimeMillis()
                val result = repo.update(source, null)
                println("LIVE ${source.name.lowercase()}=$result w ${System.currentTimeMillis() - t0} ms")
                assertIs<FeedUpdateResult.Success>(result)
            }
            // Próbka z bazy musi zostać zablokowana (to samo robi Test działania).
            val sample = repo.sampleBlockedHost()
            println("LIVE sample=$sample")
            assertTrue(sample != null && repo.reputation.lookup(sample.second, "/") != null)

            val key = System.getenv("URLHAUS_KEY")
            if (!key.isNullOrBlank()) {
                val urlhaus = repo.update(FeedSource.URLHAUS, key)
                println("LIVE urlhaus=$urlhaus")
                assertIs<FeedUpdateResult.Success>(urlhaus)
                val threatFox = repo.update(FeedSource.THREATFOX, key)
                println("LIVE threatfox=$threatFox")
                assertIs<FeedUpdateResult.Success>(threatFox)
                val bazaar = repo.update(FeedSource.MALWAREBAZAAR, key)
                println("LIVE malwarebazaar=$bazaar hashes=${repo.malwareHashCount.first()}")
                assertIs<FeedUpdateResult.Success>(bazaar)
            }
            val status = repo.status.first()
            println("LIVE status=${status.values.map { "${it.source}:${it.entryCount}" }}")
            assertTrue(status.isNotEmpty())
            val start = System.nanoTime()
            repeat(1000) { repo.reputation.lookup("sub$it.example-safe-domain.pl", "/") }
            println("LIVE lookup avg=${(System.nanoTime() - start) / 1000 / 1000.0} µs")
            for (safe in listOf(
                "github.com", "raw.githubusercontent.com", "google.com", "allegro.pl", "inpost.pl", "gov.pl", "mbank.pl",
                "pkobp.pl", "olx.pl", "onet.pl", "wp.pl", "facebook.com", "vinted.pl", "poczta-polska.pl",
            )) {
                assertNull(repo.reputation.lookup(safe, "/"), "Nie wolno blokować: $safe")
            }
        } finally {
            db.close()
        }
    }
}
