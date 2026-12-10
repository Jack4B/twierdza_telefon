package io.github.jack4b.shield.data

import android.app.Application
import androidx.compose.ui.graphics.luminance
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
    fun `DayStats porownuje zawartosc tablic a pickInitialRecentWindow wybiera najkrotsze niepuste okno`() {
        val a = io.github.jack4b.shield.data.adblock.DayStats(10, IntArray(24) { if (it == 5) 3 else 0 }, IntArray(24) { if (it == 5) 1 else 0 })
        val b = io.github.jack4b.shield.data.adblock.DayStats(10, a.total.copyOf(), a.blocked.copyOf())
        val c = io.github.jack4b.shield.data.adblock.DayStats(10, a.total.copyOf(), IntArray(24))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertFalse(a == c)

        val now = 5_000_000L
        assertEquals(
            io.github.jack4b.shield.feature.network.RecentBlockWindow.SEC_30,
            io.github.jack4b.shield.feature.network.pickInitialRecentWindow(emptyList(), now),
        )
        val entry45s = listOf(QueryLogEntry(now - 45_000, "shop.huawei.com", true, "HaGeZi", "Chrome", "com.android.chrome"))
        assertEquals(
            io.github.jack4b.shield.feature.network.RecentBlockWindow.MIN_2,
            io.github.jack4b.shield.feature.network.pickInitialRecentWindow(entry45s, now),
        )
        val entry5m = listOf(QueryLogEntry(now - 300_000, "shop.huawei.com", true, "HaGeZi", "Chrome", "com.android.chrome"))
        assertEquals(
            io.github.jack4b.shield.feature.network.RecentBlockWindow.MIN_10,
            io.github.jack4b.shield.feature.network.pickInitialRecentWindow(entry5m, now),
        )
        val entry30m = listOf(QueryLogEntry(now - 1_800_000, "shop.huawei.com", true, "HaGeZi", "Chrome", "com.android.chrome"))
        assertEquals(
            io.github.jack4b.shield.feature.network.RecentBlockWindow.ALL,
            io.github.jack4b.shield.feature.network.pickInitialRecentWindow(entry30m, now),
        )
    }

    @Test
    fun `ShieldCustomTabsService odpowiada na IPC CustomTabs a RedirectUnwrapper rozpakowuje linki Pepper i afiliacyjne`() {
        val binder = io.github.jack4b.shield.feature.links.ShieldCustomTabsService.CustomTabsStubBinder()
        for (code in listOf(
            io.github.jack4b.shield.feature.links.ShieldCustomTabsService.TRANSACTION_WARMUP,
            io.github.jack4b.shield.feature.links.ShieldCustomTabsService.TRANSACTION_NEW_SESSION,
            io.github.jack4b.shield.feature.links.ShieldCustomTabsService.TRANSACTION_MAY_LAUNCH_URL,
            io.github.jack4b.shield.feature.links.ShieldCustomTabsService.TRANSACTION_NEW_SESSION_WITH_EXTRAS,
        )) {
            val data = android.os.Parcel.obtain()
            val reply = android.os.Parcel.obtain()
            try {
                data.writeInterfaceToken(io.github.jack4b.shield.feature.links.ShieldCustomTabsService.DESCRIPTOR)
                assertTrue(binder.transact(code, data, reply, 0))
                reply.readException()
                assertEquals(1, reply.readInt())
            } finally {
                data.recycle()
                reply.recycle()
            }
        }

        // Pepper.pl (digidip.net) + parametry śledzące utm/awc → czysty link sklepu offline.
        val analyzer = io.github.jack4b.shield.engine.link.LinkAnalyzer()
        val pepperUrl = "https://pepper-pl.digidip.net/visit?url=https%3A%2F%2Fwww.x-kom.pl%2Fp%2F12345.html%3Futm_source%3Dpepper%26awc%3D999%26tduid%3Dabc%26id%3D7"
        val report = analyzer.analyze(pepperUrl)!!
        assertEquals("https://www.x-kom.pl/p/12345.html?id=7", report.cleanedUrl)
        assertTrue(report.removedParams.containsAll(listOf("utm_source", "awc", "tduid")))
        assertTrue("pepper-pl.digidip.net" in report.via)

        // Awin (ued) i Allegro (/events/clicks?redirect=...)
        val awin = io.github.jack4b.shield.engine.link.ParsedUrl.parse("https://www.awin1.com/cread.php?awinmid=1&ued=https%3A%2F%2Fmediaexpert.pl%2Ftv")!!
        assertEquals("https://mediaexpert.pl/tv", io.github.jack4b.shield.engine.link.RedirectUnwrapper.unwrap(awin))

        val allegro = io.github.jack4b.shield.engine.link.ParsedUrl.parse("https://allegro.pl/events/clicks?redirect=https%3A%2F%2Fallegro.pl%2Foferta%2F123")!!
        assertEquals("https://allegro.pl/oferta/123", io.github.jack4b.shield.engine.link.RedirectUnwrapper.unwrap(allegro))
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
            settings.setHeroAccentColor(0xFF10B981.toInt())
            settings.setHeroTintTitle(false)
            settings.setHeroTitleColor(0xFFF8FAFC.toInt())
            settings.setHeroBarColor(0xFFF59E0B.toInt())
            settings.setHeroRingColor(0xFF06B6D4.toInt())
            val saved = settings.settings.first()
            assertTrue(saved.hideRecents)
            assertTrue(saved.appLockEnabled)
            assertEquals(0xFF10B981.toInt(), saved.heroAccentColor)
            assertFalse(saved.heroTintTitle)
            assertEquals(0xFFF8FAFC.toInt(), saved.heroTitleColor)
            assertEquals(0xFFF59E0B.toInt(), saved.heroBarColor)
            assertEquals(0xFF06B6D4.toInt(), saved.heroRingColor)

            val exported = backup.export()
            settings.setHideRecents(false)
            settings.setAppLockEnabled(false)
            settings.resetHeroColors()
            assertEquals(0, settings.settings.first().heroTitleColor)
            assertEquals(0, settings.settings.first().heroBarColor)
            assertEquals(0, settings.settings.first().heroRingColor)

            backup.restore(backup.preview(exported))
            val restored = settings.settings.first()
            assertTrue(restored.hideRecents)
            assertTrue(restored.appLockEnabled)
            assertEquals(0xFF10B981.toInt(), restored.heroAccentColor)
            assertFalse(restored.heroTintTitle)
            assertEquals(0xFFF8FAFC.toInt(), restored.heroTitleColor)
            assertEquals(0xFFF59E0B.toInt(), restored.heroBarColor)
            assertEquals(0xFF06B6D4.toInt(), restored.heroRingColor)
        } finally {
            settings.setHideRecents(false)
            settings.setAppLockEnabled(false)
            settings.resetHeroColors()
            db.close()
        }
    }

    @Test
    fun `resolveHeroColors wspiera niezalezne kolory elementow Hero i dba o kontrast na jasnym oraz ciemnym motywie`() {
        val darkScheme = androidx.compose.material3.darkColorScheme()
        val lightScheme = androidx.compose.material3.lightColorScheme()

        val themeDefault = io.github.jack4b.shield.feature.home.resolveHeroColors(scheme = darkScheme)
        assertEquals(darkScheme.primary, themeDefault.ringStart)
        assertEquals(darkScheme.primary, themeDefault.barStart)
        assertEquals(darkScheme.onSurface, themeDefault.titleColor)

        val custom = io.github.jack4b.shield.feature.home.resolveHeroColors(
            heroTitleColor = 0xFF38BDF8.toInt(),
            heroBarColor = 0xFFF59E0B.toInt(),
            heroRingColor = 0xFF10B981.toInt(),
            scheme = darkScheme,
        )
        assertFalse(custom.titleColor == custom.barStart)
        assertFalse(custom.barStart == custom.ringStart)
        assertFalse(custom.titleColor == custom.ringStart)

        // Kompatybilność wsteczna z pojedynczym heroAccentColor (3.6.0)
        val noTint = io.github.jack4b.shield.feature.home.resolveHeroColors(0xFF10B981.toInt(), darkScheme, tintTitle = false)
        assertEquals(darkScheme.onSurface, noTint.titleColor)

        // Platyna na jasnym motywie musi zostać przyciemniona (wysoki kontrast na białym tle).
        val platinumLight = io.github.jack4b.shield.feature.home.resolveHeroColors(
            heroTitleColor = 0xFFF1F5F9.toInt(),
            heroBarColor = 0xFFF1F5F9.toInt(),
            heroRingColor = 0xFFF1F5F9.toInt(),
            scheme = lightScheme,
        )
        val platinumDark = io.github.jack4b.shield.feature.home.resolveHeroColors(
            heroTitleColor = 0xFFF1F5F9.toInt(),
            heroBarColor = 0xFFF1F5F9.toInt(),
            heroRingColor = 0xFFF1F5F9.toInt(),
            scheme = darkScheme,
        )
        assertTrue(platinumLight.ringStart.luminance() < 0.25f)
        assertTrue(platinumLight.titleColor.luminance() < 0.25f)
        assertTrue(platinumDark.ringStart.luminance() > 0.55f)
    }

    @Test
    fun `appAllowed i userAllowed dopasowuja subdomeny bez wzgledu na wielkosc liter, wspoldzielone UID oraz chronia Proton Mail`() = runBlocking<Unit> {
        val s = io.github.jack4b.shield.data.adblock.AdblockSettings(
            userAllowed = setOf("example.org"),
            appAllowed = mapOf(
                "ch.protonmail.android" to setOf("proton.me", "dns.google"),
                "com.shared.b" to setOf("api.service.pl"),
            ),
        )
        // Normalizacja wielkości liter, kropki końcowej i ścieżki HTTPS
        assertTrue(s.isAllowedInApp("ch.protonmail.android", "MAIL-API.PROTON.ME."))
        assertEquals("proton.me", s.matchedAllowedInApp("ch.protonmail.android", "mail.proton.me/api/v4"))
        assertFalse(s.isAllowedInApp("com.android.chrome", "mail.proton.me"))

        // Współdzielony UID (kilka pakietów pod jednym UID)
        assertTrue(s.isAllowedInAnyApp(listOf("com.shared.a", "com.shared.b"), "sub.api.service.pl"))
        assertFalse(s.isAllowedInAnyApp(listOf("com.shared.a"), "sub.api.service.pl"))

        // Globalne dopasowanie sufiksowe
        assertTrue(s.isUserAllowed("Sub.Example.Org."))
        assertFalse(s.isUserAllowed("other.org"))

        // Proton Mail + detekcja DoH allow w aplikacji
        assertTrue(io.github.jack4b.shield.data.adblock.AdblockSettings.isProtonApp("ch.protonmail.android"))
        assertTrue(io.github.jack4b.shield.data.adblock.AdblockSettings.isProtonApp(listOf("com.other", "me.proton.android.drive")))
        assertFalse(io.github.jack4b.shield.data.adblock.AdblockSettings.isProtonApp("com.android.chrome"))
        assertTrue(s.hasAllowedDohInApp(listOf("ch.protonmail.android")))
        assertFalse(s.hasAllowedDohInApp(listOf("com.android.chrome")))

        // recentBlockedByApp ukrywa subdomeny dozwolone regułą domeny nadrzędnej
        val now = 3_000_000L
        val entries = listOf(
            QueryLogEntry(now - 2_000, "mail-api.proton.me", true, "list", "Proton Mail", "ch.protonmail.android"),
            QueryLogEntry(now - 3_000, "sub.example.org", true, "list", "Chrome", "com.android.chrome"),
            QueryLogEntry(now - 4_000, "ads.other.com", true, "list", "Chrome", "com.android.chrome"),
        )
        val grouped = io.github.jack4b.shield.feature.network.recentBlockedByApp(
            entries = entries,
            nowMs = now,
            windowMs = 30_000L,
            alreadyAllowedGlobal = s.userAllowed,
            alreadyAllowedPerApp = s.appAllowed,
        )
        assertEquals(listOf("com.android.chrome"), grouped.map { it.packageName })
        assertEquals(listOf("ads.other.com"), grouped.single().domains.map { it.domain })

        // Krótki TTL (2 s) odpowiedzi zablokowanej DNS (żeby wyjątek działał od razu po powrocie do aplikacji)
        val rawQ = byteArrayOf(
            0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x06, 'p'.code.toByte(), 'r'.code.toByte(), 'o'.code.toByte(), 't'.code.toByte(), 'o'.code.toByte(), 'n'.code.toByte(),
            0x02, 'm'.code.toByte(), 'e'.code.toByte(), 0x00,
            0x00, 0x01, 0x00, 0x01,
        )
        val q = io.github.jack4b.shield.engine.dns.DnsQuery.parse(rawQ)!!
        val ans = q.blockedResponse(nxdomain = false)
        // Ostatnie 6 bajtów: RDLENGTH(2) + 0.0.0.0(4), przed nimi TTL(4)
        val ttlOffset = ans.size - 10
        val ttl = ((ans[ttlOffset].toInt() and 0xFF) shl 24) or
            ((ans[ttlOffset + 1].toInt() and 0xFF) shl 16) or
            ((ans[ttlOffset + 2].toInt() and 0xFF) shl 8) or
            (ans[ttlOffset + 3].toInt() and 0xFF)
        assertEquals(2, ttl)

        // Atomowe applyAppMode (BYPASS ↔ FILTERED ↔ WIFI_ONLY ↔ BLOCKED) + explain appAllowedEntry
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(ctx, ShieldDatabase::class.java).allowMainThreadQueries().build()
        val repo = AdblockRepository(ctx, db.feeds()) { emptySet() }
        try {
            val pkg = "ch.protonmail.android"
            repo.applyAppMode(pkg, bypass = true, blocked = false, wifiOnly = false)
            assertTrue(pkg in repo.current().excludedApps)
            assertFalse(pkg in repo.current().blockedApps)

            repo.applyAppMode(pkg, bypass = false, blocked = false, wifiOnly = true)
            assertTrue(pkg in repo.current().cellularBlockedApps)
            assertFalse(pkg in repo.current().excludedApps)

            repo.applyAppMode(pkg, bypass = false, blocked = false, wifiOnly = false)
            assertFalse(pkg in repo.current().excludedApps)
            assertFalse(pkg in repo.current().cellularBlockedApps)
            assertFalse(pkg in repo.current().blockedApps)

            repo.setAppAllowed(pkg, "proton.me", true)
            val exp = repo.explain("mail-api.proton.me", repo.current(), pkg)
            assertTrue(exp.appAllowed)
            assertEquals("proton.me", exp.appAllowedEntry)
            repo.setAppAllowed(pkg, exp.appAllowedEntry!!, false)
            assertFalse(repo.current().isAllowedInApp(pkg, "mail-api.proton.me"))
        } finally {
            repo.applyAppMode("ch.protonmail.android", bypass = false, blocked = false, wifiOnly = false)
            repo.setAppAllowed("ch.protonmail.android", "proton.me", false)
            db.close()
        }
    }

    @Test
    fun `WifiGuard isGlobalUnicastIpv6 odrzuca lokalne ULA fd00 routera a przepuszcza globalne 2000`() {
        assertFalse(io.github.jack4b.shield.data.security.WifiGuard.isGlobalUnicastIpv6(java.net.InetAddress.getByName("fd00::1")))
        assertFalse(io.github.jack4b.shield.data.security.WifiGuard.isGlobalUnicastIpv6(java.net.InetAddress.getByName("fc12:3456::1")))
        assertFalse(io.github.jack4b.shield.data.security.WifiGuard.isGlobalUnicastIpv6(java.net.InetAddress.getByName("fe80::1")))
        assertFalse(io.github.jack4b.shield.data.security.WifiGuard.isGlobalUnicastIpv6(java.net.InetAddress.getByName("::1")))
        assertFalse(io.github.jack4b.shield.data.security.WifiGuard.isGlobalUnicastIpv6(java.net.InetAddress.getByName("192.168.1.10")))
        assertTrue(io.github.jack4b.shield.data.security.WifiGuard.isGlobalUnicastIpv6(java.net.InetAddress.getByName("2606:4700:4700::1111")))
        assertTrue(io.github.jack4b.shield.data.security.WifiGuard.isGlobalUnicastIpv6(java.net.InetAddress.getByName("2a01:110f:1234::1")))
    }

    @Test
    fun `TrustedWifiEntry koduje SSID i notatke, zachowuje wsteczna zgodnosc i dopasowuje po ID oraz SSID`() {
        val legacy = io.github.jack4b.shield.data.adblock.TrustedWifiEntry.decode("Wi-Fi 192.168.1.1")!!
        assertEquals("Wi-Fi 192.168.1.1", legacy.id)
        assertEquals("", legacy.ssid)
        assertEquals("", legacy.note)
        assertEquals("Wi-Fi 192.168.1.1", legacy.displayLabel())
        assertTrue(legacy.matches("Wi-Fi 192.168.1.1"))

        val rich = io.github.jack4b.shield.data.adblock.TrustedWifiEntry(
            id = "Wi-Fi 192.168.0.1",
            ssid = "FunBox-5G",
            note = "Teść",
        )
        val encoded = rich.encode()
        assertEquals("Wi-Fi 192.168.0.1|FunBox-5G|Teść", encoded)
        val decoded = io.github.jack4b.shield.data.adblock.TrustedWifiEntry.decode(encoded)!!
        assertEquals("Teść · FunBox-5G", decoded.displayLabel())
        assertEquals("Wi-Fi 192.168.0.1", decoded.technicalSubtitle())
        assertTrue(decoded.matches("Wi-Fi 192.168.0.1"))
        assertTrue(decoded.matches("funbox-5g"))
        assertFalse(decoded.matches("Hotel-Free"))

        val settings = io.github.jack4b.shield.data.adblock.AdblockSettings(
            trustedWifiNetworks = setOf("Wi-Fi 192.168.1.1", encoded),
            httpsBypassDomains = setOf("login.wp.pl"),
        )
        assertTrue(settings.isTrustedWifi("Wi-Fi 192.168.1.1"))
        assertTrue(settings.isTrustedWifi("Wi-Fi 192.168.0.1"))
        assertTrue(settings.isTrustedWifi("FunBox-5G"))
        assertFalse(settings.isTrustedWifi("Wi-Fi 10.0.0.1"))
        assertTrue(settings.isHttpsBypassedDomain("sub.login.wp.pl"))
        assertFalse(settings.isHttpsBypassedDomain("www.wp.pl"))
    }
}
