package io.github.jack4b.shield.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.adblock.AdblockRepository
import io.github.jack4b.shield.data.adblock.AdblockStatsStore
import io.github.jack4b.shield.data.adblock.DayReport
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.data.adblock.ScheduleRule
import io.github.jack4b.shield.data.backup.BackupManager
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.privacy.TrackerRadarRepository
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.feature.network.recentBlockedDomains
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class Shield350FeaturesTest {

    @Test
    fun `szybka naprawa 30s wybiera unikalne blokady z okna i pomija juz dozwolone`() {
        val now = 1_000_000L
        val log = listOf(
            QueryLogEntry(now - 5_000, "ads.example.com", blocked = true, reason = "list", app = "Chrome", packageName = "com.chrome"),
            QueryLogEntry(now - 8_000, "ads.example.com", blocked = true, reason = "list", app = "Chrome", packageName = "com.chrome"),
            QueryLogEntry(now - 10_000, "ok.example.com", blocked = false, reason = "", app = "Chrome", packageName = "com.chrome"),
            QueryLogEntry(now - 12_000, "allowed.example.com", blocked = true, reason = "list", app = "App", packageName = "com.app"),
            QueryLogEntry(now - 20_000, "api.shop.pl", blocked = true, reason = "list", app = "Shop", packageName = "pl.shop"),
            QueryLogEntry(now - 120_000, "old.tracker.net", blocked = true, reason = "list", app = "Old", packageName = "com.old"),
        )
        val recent = recentBlockedDomains(log, nowMs = now, alreadyAllowed = setOf("allowed.example.com"))
        assertEquals(listOf("ads.example.com", "api.shop.pl"), recent.map { it.domain })
        assertTrue(recent.all { it.withinWindow })

        // Brak blokad z 30 s → fallback do starszych blokad sesji.
        val fallback = recentBlockedDomains(log, nowMs = now + 60_000, alreadyAllowed = setOf("allowed.example.com"))
        assertEquals(listOf("ads.example.com", "api.shop.pl", "old.tracker.net"), fallback.map { it.domain })
        assertTrue(fallback.none { it.withinWindow })
    }

    @Test
    fun `ostatnie blokady grupuja domeny pod aplikacjami z licznikiem trafien i oznaczeniem telemetrii`() {
        val now = 2_000_000L
        val entries = listOf(
            QueryLogEntry(now - 3_000, "consumer.huawei.com/store", blocked = true, reason = "HaGeZi", app = "Chrome", packageName = "com.android.chrome"),
            QueryLogEntry(now - 6_000, "metrics.huawei.com", blocked = true, reason = "OEM Telemetry", app = "Chrome", packageName = "com.android.chrome"),
            QueryLogEntry(now - 8_000, "metrics.huawei.com", blocked = true, reason = "OEM Telemetry", app = "Chrome", packageName = "com.android.chrome"),
            QueryLogEntry(now - 10_000, "logservice.hicloud.com", blocked = true, reason = "OEM", app = "AppGallery", packageName = "com.huawei.appmarket"),
            QueryLogEntry(now - 90_000, "old.cdn.huawei.com", blocked = true, reason = "HaGeZi", app = "Chrome", packageName = "com.android.chrome"),
            QueryLogEntry(now - 4_000, "allowed-app.example.com", blocked = true, reason = "HaGeZi", app = "Chrome", packageName = "com.android.chrome"),
            QueryLogEntry(now - 2_000, "ok.huawei.com", blocked = false, reason = "", app = "Chrome", packageName = "com.android.chrome"),
        )

        // Okno 30 s: Chrome (2 domeny, metrics ×2 jako telemetria, consumer.huawei.com wyczyszczony ze ścieżki i NIE jako telemetria) + AppGallery (1 domena).
        val win30 = io.github.jack4b.shield.feature.network.recentBlockedByApp(
            entries = entries,
            nowMs = now,
            windowMs = 30_000L,
            alreadyAllowedPerApp = mapOf("com.android.chrome" to setOf("allowed-app.example.com")),
        )
        assertEquals(listOf("com.android.chrome", "com.huawei.appmarket"), win30.map { it.packageName })
        val chrome = win30.first()
        assertEquals(3, chrome.totalBlockedHits)
        assertEquals(listOf("consumer.huawei.com", "metrics.huawei.com"), chrome.domains.map { it.domain })
        assertFalse(chrome.domains[0].looksLikeTelemetry)
        assertTrue(chrome.domains[1].looksLikeTelemetry)
        assertEquals(2, chrome.domains[1].count)

        // Okno 2 min: pojawia się też starsza domena old.cdn.huawei.com (90 s temu).
        val win2m = io.github.jack4b.shield.feature.network.recentBlockedByApp(
            entries = entries,
            nowMs = now,
            windowMs = 120_000L,
            alreadyAllowedPerApp = mapOf("com.android.chrome" to setOf("allowed-app.example.com")),
        )
        assertEquals(
            listOf("consumer.huawei.com", "metrics.huawei.com", "old.cdn.huawei.com"),
            win2m.first().domains.map { it.domain },
        )
    }

    @Test
    fun `AdblockRuntime recordBlock zapisuje blokady w recentBlocks nawet bez wlaczonego pelnego dziennika`() {
        val runtime = io.github.jack4b.shield.data.adblock.AdblockRuntime()
        val entry = QueryLogEntry(1_000L, "ads.example.com", blocked = true, reason = "HaGeZi", app = "Chrome", packageName = "com.android.chrome")
        runtime.recordBlock(entry, fullLog = false)
        assertEquals(1, runtime.recentBlocks.value.size)
        assertEquals("ads.example.com", runtime.recentBlocks.value.single().name)
        assertTrue("Pełny dziennik pozostaje pusty, gdy logEnabled=false", runtime.log.value.isEmpty())

        runtime.recordBlock(entry.copy(name = "track.example.com"), fullLog = true)
        assertEquals(2, runtime.recentBlocks.value.size)
        assertEquals(1, runtime.log.value.size)

        runtime.clearLog()
        assertTrue(runtime.recentBlocks.value.isEmpty())
        assertTrue(runtime.log.value.isEmpty())
    }

    @Test
    fun `hurtowe akcje kategorii i sprzatanie osieroconych regul po odinstalowanych aplikacjach`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val adblock = AdblockRepository(ctx, db.feeds()) { emptySet() }
        try {
            // Hurtowe Tylko Wi-Fi i Omiń filtr
            adblock.setAppsCellularBlocked(listOf("com.shop.a", "com.shop.b"), true)
            var s = adblock.current()
            assertTrue("com.shop.a" in s.cellularBlockedApps)
            assertTrue("com.shop.b" in s.cellularBlockedApps)

            adblock.setAppsExcluded(listOf("com.shop.a"), true)
            s = adblock.current()
            assertTrue("com.shop.a" in s.excludedApps)
            assertFalse("com.shop.a" in s.cellularBlockedApps)

            // Zaufane sieci Wi-Fi
            adblock.setTrustedWifi("Domowe-WiFi", true)
            assertTrue("Domowe-WiFi" in adblock.current().trustedWifiNetworks)
            adblock.setTrustedWifi("Domowe-WiFi", false)
            assertFalse("Domowe-WiFi" in adblock.current().trustedWifiNetworks)

            val installed = setOf("com.shop.a", "com.shop.b")
            // Usuń ewentualne pozostałości z wcześniejszych testów Robolectric w tym samym DataStore.
            adblock.pruneUninstalledApps(installed)
            assertEquals(0, adblock.current().orphanedAppCount(installed))

            // Osierocone reguły po odinstalowanych aplikacjach
            adblock.setAppBlocked("com.gone.game", true)
            adblock.setFavorite("com.gone.game", true)
            adblock.setAppAllowed("com.gone.other", "api.test.pl", true)
            adblock.saveSchedule(
                ScheduleRule(
                    id = "s1",
                    name = "Noc",
                    categories = emptySet(),
                    domains = emptySet(),
                    apps = setOf("com.shop.b", "com.gone.sched"),
                    days = ScheduleRule.ALL_DAYS,
                    startMinute = 0,
                    endMinute = 360,
                ),
            )

            assertEquals(3, adblock.current().orphanedAppCount(installed))

            val removed = adblock.pruneUninstalledApps(installed)
            assertEquals(3, removed)
            val after = adblock.current()
            assertEquals(0, after.orphanedAppCount(installed))
            assertFalse("com.gone.game" in after.blockedApps)
            assertFalse("com.gone.game" in after.favoriteApps)
            assertFalse("com.gone.other" in after.appAllowed)
            assertEquals(setOf("com.shop.b"), after.schedules.single { it.id == "s1" }.apps)

            // TrackerRadar pruneUninstalled nie rzuca błędu na pustym cache
            assertEquals(0, TrackerRadarRepository(ctx).pruneUninstalled(installed))
        } finally {
            adblock.setAppsCellularBlocked(listOf("com.shop.a", "com.shop.b"), false)
            adblock.setAppsExcluded(listOf("com.shop.a", "com.shop.b"), false)
            adblock.deleteSchedule("s1")
            db.close()
        }
    }

    @Test
    fun `statystyki przechowuja do 30 dni dla Podsumowania prywatnosci`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val store = AdblockStatsStore(ctx)
        store.clear()
        val today = LocalDate.now()
        val day20 = today.minusDays(20)
        store.save(DayReport(day20, total = 500, blocked = 123, apps = emptyMap()))
        store.save(DayReport(today, total = 200, blocked = 45, apps = emptyMap()))

        val month = store.month(today)
        assertEquals(30, month.size)
        assertEquals(123, month.single { it.date == day20 }.blocked)
        assertEquals(45, month.last().blocked)
        store.clear()
    }

    @Test
    fun `hideRecents i appLockEnabled zapisuja sie w ustawieniach i kopii zapasowej`() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(ctx)
        val backup = BackupManager(
            settings,
            AdblockRepository(ctx, db.feeds()) { emptySet() },
            CallShieldRepository(db.callRules(), db.screenedCalls()),
            MessageShieldRepository(db.screenedMessages(), db.messageRules()),
            "test",
        )
        try {
            settings.setHideRecents(true)
            settings.setAppLockEnabled(true)
            val saved = settings.settings.first()
            assertTrue(saved.hideRecents)
            assertTrue(saved.appLockEnabled)

            val exported = backup.export()
            settings.setHideRecents(false)
            settings.setAppLockEnabled(false)
            backup.restore(backup.preview(exported))
            val restored = settings.settings.first()
            assertTrue(restored.hideRecents)
            assertTrue(restored.appLockEnabled)
        } finally {
            settings.setHideRecents(false)
            settings.setAppLockEnabled(false)
            db.close()
        }
    }
}
