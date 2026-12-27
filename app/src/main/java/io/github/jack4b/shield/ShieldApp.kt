package io.github.jack4b.shield

import android.app.Application
import android.content.Context
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.db.ShieldDatabase
import io.github.jack4b.shield.data.feeds.FeedRepository
import io.github.jack4b.shield.data.feeds.FeedSource
import io.github.jack4b.shield.data.links.LinkHistoryRepository
import io.github.jack4b.shield.data.scan.AppWatcher
import io.github.jack4b.shield.data.scan.FileInspector
import io.github.jack4b.shield.data.scan.MalwareScanner
import io.github.jack4b.shield.data.selftest.SelfTestBus
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.data.secrets.ApiKeyStore
import io.github.jack4b.shield.data.services.VirusTotalClient
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.call.CallScreeningEngine
import io.github.jack4b.shield.engine.link.DomainReputation
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import io.github.jack4b.shield.feature.calls.CallNotifier
import io.github.jack4b.shield.feature.calls.CountryCodeProvider
import io.github.jack4b.shield.feature.links.LinkShieldToggle
import io.github.jack4b.shield.feature.messages.MessageNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Ręczne DI — wystarczające na tym etapie, bez dodatkowych bibliotek. */
class AppContainer(context: Context) {
    val applicationScope = CoroutineScope(SupervisorJob())
    val settingsRepository = SettingsRepository(context)
    val apiKeyStore: ApiKeyStore = io.github.jack4b.shield.data.secrets.KeystoreApiKeyStore(context)
    /** Bliska osoba i hasło rodzinne — osobno od ustawień, poza kopią zapasową. */
    val familyStore = io.github.jack4b.shield.data.family.FamilyStore(context)
    /** Serwery WireGuard — zaszyfrowane, poza kopią zapasową. */
    val wireGuardStore = io.github.jack4b.shield.data.wireguard.WireGuardStore(context)
    val virusTotalClient = VirusTotalClient()
    val linkShieldToggle = LinkShieldToggle(context, settingsRepository)

    // Feedy (CERT Polska, OpenPhish, URLhaus, ThreatFox) w Room — LinkAnalyzer pyta je bez sieci.
    val database: ShieldDatabase by lazy { ShieldDatabase.create(context) }
    val feedRepository: FeedRepository by lazy { FeedRepository(database.feeds(), database.numberReputation(), database.malwareHashes()) }
    val linkHistoryRepository: LinkHistoryRepository by lazy { LinkHistoryRepository(database.checkedLinks()) }
    private val userDomains = io.github.jack4b.shield.data.links.UserDomainReputation(settingsRepository)
    // Najpierw reguły użytkownika (ufaj / blokuj domenę), potem bazy.
    private val domainReputation = DomainReputation { host, path ->
        userDomains.lookup(host, path) ?: feedRepository.reputation.lookup(host, path)
    }
    val linkAnalyzer = LinkAnalyzer(domainReputation)

    // Skaner plików i aplikacji (skróty SHA-256 z MalwareBazaar/ThreatFox)
    val malwareScanner: MalwareScanner by lazy { MalwareScanner(context.applicationContext, feedRepository) }
    val fileReputation: io.github.jack4b.shield.data.scan.FileReputationService by lazy {
        io.github.jack4b.shield.data.scan.FileReputationService(context.applicationContext, feedRepository, apiKeyStore, settingsRepository)
    }
    val scanAlertStore: io.github.jack4b.shield.data.scan.ScanAlertStore by lazy {
        io.github.jack4b.shield.data.scan.ScanAlertStore(context.applicationContext)
    }
    val folderWatcher: io.github.jack4b.shield.data.scan.FolderWatcher by lazy {
        io.github.jack4b.shield.data.scan.FolderWatcher(context.applicationContext, malwareScanner, fileReputation, settingsRepository, scanAlertStore)
    }
    val appWatcher: AppWatcher by lazy {
        AppWatcher(context.applicationContext, malwareScanner, settingsRepository, applicationScope, fileReputation, scanAlertStore)
    }
    val fileInspector: FileInspector by lazy { FileInspector(context.applicationContext, malwareScanner) }
    val selfTest = SelfTestBus()
    val adblockRuntime = io.github.jack4b.shield.data.adblock.AdblockRuntime()
    val refresher: io.github.jack4b.shield.data.refresh.Refresher by lazy {
        io.github.jack4b.shield.data.refresh.Refresher(context.applicationContext, settingsRepository, feedRepository, apiKeyStore, adblockRepository, adblockRuntime)
    }
    /** Pobiera naraz wszystkie włączone bazy i listy, których brakuje (po wczytaniu kopii albo z przycisku). */
    val setupDownloader: io.github.jack4b.shield.data.refresh.SetupDownloader by lazy {
        io.github.jack4b.shield.data.refresh.SetupDownloader(
            context.applicationContext, applicationScope, settingsRepository, feedRepository, apiKeyStore, adblockRepository, adblockRuntime,
        )
    }
    /** Przenosiny na ten telefon: kopia wczytana, zgody i pobieranie jeszcze do dokończenia. */
    val transferStore: io.github.jack4b.shield.data.backup.TransferStore by lazy {
        io.github.jack4b.shield.data.backup.TransferStore(context.applicationContext)
    }
    val backup: io.github.jack4b.shield.data.backup.BackupManager by lazy {
        io.github.jack4b.shield.data.backup.BackupManager(
            settingsRepository, adblockRepository, callShieldRepository, messageShieldRepository, BuildConfig.VERSION_NAME, apiKeyStore,
        )
    }
    val adblockStats: io.github.jack4b.shield.data.adblock.AdblockStatsStore by lazy {
        io.github.jack4b.shield.data.adblock.AdblockStatsStore(context.applicationContext)
    }
    /** Katalog zainstalowanych aplikacji (zapisany na dysku, odświeżany w tle). */
    val appCatalog: io.github.jack4b.shield.data.apps.AppCatalog by lazy { io.github.jack4b.shield.data.apps.AppCatalog(context) }
    val adblockLifetime: io.github.jack4b.shield.data.adblock.AdblockLifetime by lazy {
        io.github.jack4b.shield.data.adblock.AdblockLifetime(context) { adblockStats.week() }
    }
    val adblockRepository: io.github.jack4b.shield.data.adblock.AdblockRepository by lazy {
        io.github.jack4b.shield.data.adblock.AdblockRepository(context.applicationContext, database.feeds()) {
            val consent = settingsRepository.settings.first().serviceConsent
            FeedSource.entries.filter { it.service in consent }.toSet()
        }
    }

    // Call Shield
    val callShieldRepository: CallShieldRepository by lazy {
        CallShieldRepository(database.callRules(), database.screenedCalls())
    }

    // PhoneBlock + lokalna baza potwierdzonego spamu (bez zapytań przy połączeniu, chyba że włączono liveLookup).
    val callScreeningEngine: CallScreeningEngine by lazy { CallScreeningEngine(feedRepository.numberReputation) }
    val callLookupService: io.github.jack4b.shield.data.calls.CallLookupService by lazy {
        io.github.jack4b.shield.data.calls.CallLookupService(
            context.applicationContext, settingsRepository, apiKeyStore, feedRepository,
        )
    }
    val countryCodeProvider = CountryCodeProvider(context.applicationContext)
    val callNotifier = CallNotifier(context.applicationContext)
    val callGuard = io.github.jack4b.shield.feature.guard.CallGuard(context.applicationContext, applicationScope)

    // Message Shield
    val messageShieldRepository: MessageShieldRepository by lazy {
        MessageShieldRepository(database.screenedMessages(), database.messageRules())
    }
    val messageAnalyzer = MessageAnalyzer(linkAnalyzer)

    /** Odczyt tekstu ze zrzutów ekranu, na telefonie. */
    val textRecognizer: io.github.jack4b.shield.feature.qr.TextRecognizer = io.github.jack4b.shield.feature.qr.TesseractRecognizer(context.applicationContext)
    val messageNotifier = MessageNotifier(context.applicationContext)

    // 2.0: Tracker Radar (skaner DEX offline) i Profile 1-tap / QR
    val trackerRadar: io.github.jack4b.shield.data.privacy.TrackerRadarRepository by lazy {
        io.github.jack4b.shield.data.privacy.TrackerRadarRepository(context.applicationContext)
    }
    val profileManager: io.github.jack4b.shield.data.profiles.ProfileManager by lazy {
        io.github.jack4b.shield.data.profiles.ProfileManager(
            settingsRepository, adblockRepository, callShieldRepository, messageShieldRepository, context.applicationContext,
        )
    }
    // 2.3.0: opcjonalny Tryb Shizuku Pro (usypianie w tle, AppOps schowek/nakładki, Atomic Panic)
    val shizukuManager: io.github.jack4b.shield.data.shizuku.ShizukuManager by lazy {
        io.github.jack4b.shield.data.shizuku.ShizukuManager(context.applicationContext)
    }
    // 3.0.0: Lokalna Tarcza HTTPS (2-poziomowy lokalny CA z Name Constraints + kosmetyka CSS + ClearURLs + Anty-Phishing HTML)
    val httpsShieldManager: io.github.jack4b.shield.data.adblock.HttpsShieldManager by lazy {
        io.github.jack4b.shield.data.adblock.HttpsShieldManager(context.applicationContext)
    }
}

class ShieldApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        io.github.jack4b.shield.data.AppText.init(this)
        container = AppContainer(this)
        container.applicationScope.launch { container.apiKeyStore.load() }
        // Katalog aplikacji indeksowany w tle po starcie i przy instalacji / usunięciu aplikacji — Sieć ma listę od razu.
        container.applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.delay(3_000)
            runCatching { container.appCatalog.refresh() }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                    val pkg = i.data?.schemeSpecificPart
                    val isNewInstall = i.action == android.content.Intent.ACTION_PACKAGE_ADDED &&
                        !i.getBooleanExtra(android.content.Intent.EXTRA_REPLACING, false)
                    container.applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { container.appCatalog.refresh() }
                        if (isNewInstall && pkg != null && pkg != packageName) {
                            handleNewInstalledAppFirewall(pkg)
                        }
                    }
                }
            },
            android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_PACKAGE_ADDED)
                addAction(android.content.Intent.ACTION_PACKAGE_REMOVED)
                addAction(android.content.Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            },
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // Aplikacje zainstalowane/zaktualizowane od ostatniego uruchomienia — skan po skrótach (offline).
        container.appWatcher.checkChangedSinceLastRun()
        runCatching { io.github.jack4b.shield.feature.widget.ShieldWidget.update(this) }
        // Pilnowany folder: sprawdź zmiany od ostatniego razu i odnów wyzwalacz.
        if (container.folderWatcher.isWatching) {
            container.applicationScope.launch { runCatching { container.folderWatcher.check() } }
            runCatching { io.github.jack4b.shield.data.scan.FolderWatcher.schedule(this) }
        }
        // Zgoda na feed w Serwisach zewnętrznych = czy używać go przy sprawdzaniu linków.
        container.applicationScope.launch {
            container.settingsRepository.settings
                .map { s -> FeedSource.entries.filter { it.service in s.serviceConsent }.toSet() }
                .distinctUntilChanged()
                .collect { container.feedRepository.enabledSources = it }
        }
        container.applicationScope.launch {
            container.settingsRepository.settings.map { it.weeklySummary }.distinctUntilChanged()
                .collect { runCatching { io.github.jack4b.shield.data.refresh.WeeklySummary.schedule(this@ShieldApp, it) } }
        }
        container.applicationScope.launch {
            container.settingsRepository.settings.map { it.autoUpdate }.distinctUntilChanged()
                .collect { runCatching { io.github.jack4b.shield.data.update.AutoUpdater.schedule(this@ShieldApp, it) } }
        }
        // Xiaomi potrafi cofnąć autostart po restarcie: gdy Shizuku działa, a użytkownik się na to zgodził, ustaw go ponownie.
        container.applicationScope.launch {
            kotlinx.coroutines.delay(10_000)
            val guard = container.settingsRepository.settings.first().callGuard
            runCatching { io.github.jack4b.shield.feature.setup.KeepAlive.reapplyIfNeeded(this@ShieldApp, container.shizukuManager, guard) }
        }
        // Bloker, który miał działać: przywróć go po zamknięciu procesu przez telefon i pilnuj co jakiś czas.
        container.applicationScope.launch {
            kotlinx.coroutines.delay(5_000)
            runCatching { io.github.jack4b.shield.feature.adblock.VpnKeeper.restoreIfStopped(this@ShieldApp) }
        }
        container.applicationScope.launch {
            container.adblockRepository.settings.map { io.github.jack4b.shield.feature.adblock.VpnKeeper.keepsAlive(it) }.distinctUntilChanged()
                .collect { runCatching { io.github.jack4b.shield.feature.adblock.VpnKeeper.schedule(this@ShieldApp, it) } }
        }
        // Pobieranie po wczytaniu kopii, przerwane zamknięciem aplikacji.
        container.applicationScope.launch {
            if (container.setupDownloader.pending) runCatching { container.setupDownloader.resumeIfPending() }
        }
        // Automatyczne odświeżanie baz — planowane w systemie (JobScheduler), zgodnie z ustawieniami.
        container.applicationScope.launch {
            container.settingsRepository.settings.map { Triple(it.autoRefresh, it.autoRefreshDays, it.autoRefreshWifiOnly) }.distinctUntilChanged()
                .collect { (on, days, wifi) -> runCatching { io.github.jack4b.shield.data.refresh.Refresher.schedule(this@ShieldApp, on, days, wifi) } }
        }
        container.applicationScope.launch {
            container.settingsRepository.settings.map { it.targetBrowser }.distinctUntilChanged()
                .collect { io.github.jack4b.shield.feature.links.UrlOpener.preferredBrowser = it }
        }
    }

    /** Tryb „Blokuj nowe aplikacje”: nowo zainstalowana aplikacja dostaje blokadę sieci do czasu zgody użytkownika. */
    private suspend fun handleNewInstalledAppFirewall(pkg: String) {
        val ab = container.adblockRepository.current()
        if (!ab.blockNewApps) return
        val info = runCatching { packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: return
        val isSystem = (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
        if (isSystem) return
        container.adblockRepository.setAppBlocked(pkg, true)
        val label = runCatching { packageManager.getApplicationLabel(info).toString() }.getOrDefault(pkg)
        notifyNewAppBlocked(pkg, label)
    }

    private fun notifyNewAppBlocked(pkg: String, label: String) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(
            android.app.NotificationChannel("firewall_new_apps", getString(R.string.ch_firewall), android.app.NotificationManager.IMPORTANCE_HIGH).apply {
                description = getString(R.string.ch_firewall_desc)
            },
        )
        val id = 42_000 + (pkg.hashCode() and 0xFFF)
        fun action(act: String, code: Int) = android.app.PendingIntent.getBroadcast(
            this, id * 3 + code,
            android.content.Intent(this, io.github.jack4b.shield.feature.adblock.AdblockActionReceiver::class.java)
                .setAction(act)
                .putExtra(io.github.jack4b.shield.feature.adblock.AdblockActionReceiver.EXTRA_PACKAGE, pkg)
                .putExtra(io.github.jack4b.shield.feature.adblock.AdblockActionReceiver.EXTRA_NOTIFICATION_ID, id),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        @Suppress("MissingPermission")
        androidx.core.app.NotificationManagerCompat.from(this).notify(
            id,
            androidx.core.app.NotificationCompat.Builder(this, "firewall_new_apps")
                .setSmallIcon(R.drawable.ic_stat_shield)
                .setContentTitle(getString(R.string.fw_new_app_title, label))
                .setContentText(getString(R.string.fw_new_app_text))
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                .addAction(0, getString(R.string.action_allow), action(io.github.jack4b.shield.feature.adblock.AdblockActionReceiver.ACTION_ALLOW_NEW_APP, 1))
                .addAction(0, getString(R.string.mode_wifi_only), action(io.github.jack4b.shield.feature.adblock.AdblockActionReceiver.ACTION_WIFI_ONLY_NEW_APP, 2))
                .setAutoCancel(true)
                .build(),
        )
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as ShieldApp).container

fun appContainerOf(context: Context): AppContainer = context.appContainer
