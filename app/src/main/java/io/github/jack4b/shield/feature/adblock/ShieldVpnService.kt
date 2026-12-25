package io.github.jack4b.shield.feature.adblock

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.jack4b.shield.data.adblock.WgLink
import io.github.jack4b.shield.data.adblock.WgStatus
import io.github.jack4b.shield.data.wireguard.WireGuardStore
import io.github.jack4b.shield.engine.wg.IpRange
import io.github.jack4b.shield.engine.wg.TunnelDns
import io.github.jack4b.shield.engine.wg.TunnelFilter
import io.github.jack4b.shield.engine.wg.WgConfig
import io.github.jack4b.shield.engine.wg.WgTunnel
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.DnsUpstream
import io.github.jack4b.shield.data.adblock.DohClient
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.engine.dns.DataSaved
import io.github.jack4b.shield.engine.dns.DnsDecision
import io.github.jack4b.shield.engine.dns.DnsQuery
import io.github.jack4b.shield.engine.dns.DnsResponse
import io.github.jack4b.shield.engine.dns.DnsVerdict
import io.github.jack4b.shield.engine.dns.IpUdpPacket
import io.github.jack4b.shield.engine.dns.PacketFirewall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Bloker reklam: VPN „tylko DNS”. Do tunelu trafiają wyłącznie zapytania do wirtualnego serwera DNS
 * Tarczy — reszta ruchu omija VPN (bez wpływu na prędkość i baterię, bez podsłuchu HTTPS).
 * Zablokowane domeny (oraz trackery ukryte za CNAME cloaking) dostają 0.0.0.0 / :: (albo NXDOMAIN),
 * dozwolone idą do wybranego serwera DNS (domyślnie szyfrowany Quad9 DoH).
 *
 * Gdy użytkownik włączy inny VPN, usługa przechodzi w stan gotowości ([VpnStatus.STANDBY]) z zamkniętym
 * tunelem (0 CPU) i po rozłączeniu tamtego VPN automatycznie wznawia blokowanie (albo podaje 1-tap
 * powiadomienie, jeśli system wymaga ponownego kliknięcia „OK”).
 */
class ShieldVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tunnelMutex = Mutex()
    private var tun: ParcelFileDescriptor? = null
    private var reader: Thread? = null
    private val running = AtomicBoolean(false)
    private val pool = java.util.concurrent.ThreadPoolExecutor(
        4,
        24,
        30L,
        java.util.concurrent.TimeUnit.SECONDS,
        java.util.concurrent.ArrayBlockingQueue(256),
        { r -> Thread(r, "tarcza-dns-worker").apply { isDaemon = true } },
        java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy(),
    )
    private val cache = DnsCache()
    private val inFlightDns = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<ByteArray?>>()
    @Volatile private var settings = AdblockSettings()
    @Volatile private var upstreams: List<InetAddress> = emptyList()
    @Volatile private var onCellular: Boolean = false
    @Volatile private var hasGlobalIpv6: Boolean = false
    @Volatile private var tunnelIpv6Routed: Boolean = false
    @Volatile private var screenOff: Boolean = false
    @Volatile private var packetFirewall: PacketFirewall? = null
    /** Połączenie WireGuard zestawione razem z bieżącym tunelem; null = ruch idzie zwykłym łączem. */
    @Volatile private var wireGuard: WgLinkUp? = null
    /** Cały ruch idzie przez serwer WireGuard (albo stoi, gdy klucza nie da się odczytać). */
    @Volatile private var serverTakesAll = false
    /** DNS wolno wysyłać wyłącznie przez serwer WireGuard. */
    @Volatile private var dnsOnlyViaServer = false
    @Volatile private var httpsProxy: io.github.jack4b.shield.engine.web.LocalHttpsProxy? = null
    private val anomalyDetector = io.github.jack4b.shield.engine.dns.DnsAnomalyDetector()
    private var watchers: Job? = null
    private var standbyJob: Job? = null
    private var startJob: Job? = null
    /** Tunel ma być zamknięty (inny VPN albo Tryb Bankowy): zmiana sieci lub ustawień nie może go wtedy zestawić. */
    @Volatile private var suspended = false
    private var failedStarts = 0
    private var bankingJob: Job? = null
    private var activeNetCallback: ConnectivityManager.NetworkCallback? = null
    private var standbyVpnCallback: ConnectivityManager.NetworkCallback? = null
    private var screenReceiver: android.content.BroadcastReceiver? = null

    private val container get() = applicationContext.appContainer

    override fun onCreate() {
        super.onCreate()
        // Wyłącznik z kafelka i powiadomienia działa w każdym stanie, także w gotowości i Trybie Bankowym.
        scope.launch { container.adblockRuntime.stopRequests.collect { shutdown() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Bez intencji = system przywraca usługę po zamknięciu procesu.
        when (if (intent == null) ACTION_RESUME else intent.action) {
            ACTION_STOP -> {
                standbyJob?.cancel()
                bankingJob?.cancel()
                unregisterStandbyCallback()
                // Poza zakresem usługi, która zaraz się kończy: inaczej zapis mógłby przepaść i strażnik włączyłby bloker z powrotem.
                container.applicationScope.launch { container.adblockRepository.setEnabled(false) }
                shutdown()
                return START_NOT_STICKY
            }
            ACTION_BANKING_MODE -> {
                val mins = intent?.getIntExtra(EXTRA_MINUTES, 5)?.coerceIn(1, 30) ?: 5
                bankingJob?.cancel()
                bankingJob = scope.launch { enterBankingMode(mins) }
                return START_STICKY
            }
            ACTION_RESUME_BANKING -> {
                bankingJob?.cancel()
                bankingJob = null
                container.adblockRuntime.update { it.copy(bankingModeUntil = 0L) }
                if (!running.get()) {
                    runCatching { showNotification(initial = true) }
                    launchStart()
                }
                return START_STICKY
            }
            ACTION_RESTART_HTTPS -> {
                if (running.get()) {
                    scope.launch {
                        settings = container.adblockRepository.current()
                        restartTunnel()
                    }
                }
                return START_STICKY
            }
            ACTION_RESUME -> {
                val busy = running.get() || listOf(startJob, standbyJob, bankingJob).any { it?.isActive == true }
                if (!busy) {
                    container.adblockRuntime.update {
                        it.copy(status = if (hasOtherVpn(this)) VpnStatus.STANDBY else VpnStatus.STARTING, error = null, bankingModeUntil = 0L)
                    }
                    runCatching { showNotification(initial = true) }
                    startJob = scope.launch { resumeByItself() }
                }
            }
            else -> if (!running.get()) {
                standbyJob?.cancel()
                bankingJob?.cancel()
                bankingJob = null
                unregisterStandbyCallback()
                container.adblockRuntime.update { it.copy(bankingModeUntil = 0L) }
                NotificationManagerCompat.from(this).cancel(RESUME_NOTIFICATION_ID)
                // Od razu powiadomienie pierwszoplanowe (start z widżetu/kafelka/boot przez startForegroundService).
                runCatching { showNotification(initial = true) }
                launchStart()
            }
        }
        return START_STICKY
    }

    private fun launchStart() {
        if (startJob?.isActive == true) return
        startJob = scope.launch { start() }
    }

    /** Powrót bez udziału użytkownika: nigdy nie odbiera połączenia innemu VPN-owi. */
    private suspend fun resumeByItself() {
        settings = container.adblockRepository.current()
        when {
            !settings.enabled -> shutdown()
            hasOtherVpn(this) -> if (settings.autoResumeAfterVpn) enterStandby() else shutdown()
            VpnService.prepare(this) == null -> start()
            else -> stopAndAskToResume()
        }
    }

    /**
     * Tryb Bankowy: całkowicie zamyka interfejs `tun0` na [minutes] minut (żeby restrykcyjne
     * aplikacje bankowe typu TSB UK / AppShield nie widziały żadnego VPN w systemie),
     * a po upływie czasu samoczynnie wznawia ochronę.
     */
    private suspend fun enterBankingMode(minutes: Int) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        suspended = true
        standbyJob?.cancel()
        startJob?.cancel()
        watchers?.cancel()
        unregisterActiveNetworkCallback()
        unregisterScreenReceiver()
        saveDayStats()
        runCatching { saveDayReport() }
        closeTunnel()
        container.adblockRuntime.update { it.copy(status = VpnStatus.STANDBY, bankingModeUntil = until, error = null) }
        showNotification(initial = true)
        runCatching { io.github.jack4b.shield.feature.widget.ShieldWidget.update(applicationContext) }
        delay((until - System.currentTimeMillis()).coerceAtLeast(1_000L))
        container.adblockRuntime.update { it.copy(bankingModeUntil = 0L) }
        startJob = scope.launch { resumeByItself() }
    }

    private fun registerScreenReceiver() {
        unregisterScreenReceiver()
        val pm = getSystemService(android.os.PowerManager::class.java)
        screenOff = pm != null && !pm.isInteractive
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        screenOff = true
                        val cut = settings.screenOffBlockedApps
                        if (cut.isNotEmpty()) {
                            packetFirewall?.killSessions { o -> o != null && o.pkg in cut }
                            wireGuard?.filter?.killFlows { o -> o != null && o.pkg in cut }
                        }
                    }
                    Intent.ACTION_SCREEN_ON -> screenOff = false
                }
            }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            ContextCompat.registerReceiver(this, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            screenReceiver = r
        }
    }

    private fun unregisterScreenReceiver() {
        val r = screenReceiver ?: return
        screenReceiver = null
        runCatching { unregisterReceiver(r) }
    }

    private suspend fun start() {
        val runtime = container.adblockRuntime
        suspended = false
        runtime.update { it.copy(status = VpnStatus.STARTING, error = null, bankingModeUntil = 0L) }
        settings = container.adblockRepository.current()
        container.adblockRepository.setEnabled(true)
        val filter = container.adblockRepository.rebuild(settings)
        runtime.update { it.copy(blockedDomains = filter.blockedCount) }
        if (!establish(container.wireGuardStore.active())) {
            onEstablishFailed()
            return
        }
        failedStarts = 0
        runtime.reset()
        flushedBlocked = 0
        container.adblockLifetime.seedIfNeeded()
        runtime.restoreDay(loadDayStats())
        val stored = container.adblockStats.load(java.time.LocalDate.now())
        runtime.appStats.restore(stored)
        runtime.domainCounter.restore(stored)
        container.adblockRepository.ensureCategoryLists(settings)
        if (settings.neededCategories.isNotEmpty()) container.adblockRepository.rebuild(settings)
        refreshSchedules()
        runtime.update { it.copy(status = VpnStatus.ON, startedAt = System.currentTimeMillis()) }
        showNotification(initial = true)
        registerActiveNetworkCallback()
        registerScreenReceiver()
        runCatching { io.github.jack4b.shield.feature.widget.ShieldWidget.update(applicationContext) }
        watchSettings()
    }

    private fun establish(active: WireGuardStore.Active): Boolean {
        val runtime = container.adblockRuntime
        val wg = active as? WireGuardStore.Active.On
        // Klucza nie da się odczytać: nie udajemy ochrony i nie puszczamy ruchu zwykłym łączem — jak przy milczącym serwerze.
        val keyLost = active as? WireGuardStore.Active.Unreadable
        serverTakesAll = keyLost != null || wg?.config?.routesEverything == true
        dnsOnlyViaServer = keyLost != null || wg != null && serverDns(wg.config).isNotEmpty()
        refreshUnderlyingNetwork()
        val full = settings.fullFirewall
        val builder = Builder()
            .setSession(getString(R.string.vpn_session))
            .setMtu(wg?.let { it.config.mtu ?: WG_MTU } ?: 1400)
            .addDnsServer(V4_DNS)
            .setBlocking(true)
            .setConfigureIntent(openAppIntent(log = false))
        if (wg != null) {
            routeWireGuard(builder, wg, full)
        } else if (keyLost != null) {
            builder.addAddress(V4_CLIENT, 32).addRoute("0.0.0.0", 0).addAddress(V6_CLIENT, 128).addRoute("::", 0)
        } else if (full) {
            builder.addAddress(V4_CLIENT, 32).addRoute("0.0.0.0", 0)
            // Na Androidzie 13+ wykluczamy domową sieć LAN (router, Chromecast, Home Assistant, drukarki).
            if (Build.VERSION.SDK_INT >= 33) {
                runCatching {
                    builder.excludeRoute(android.net.IpPrefix(InetAddress.getByName("192.168.0.0"), 16))
                    builder.excludeRoute(android.net.IpPrefix(InetAddress.getByName("172.16.0.0"), 12))
                }
            }
            tunnelIpv6Routed = settings.ipv6 && hasGlobalIpv6
            if (settings.ipv6) {
                if (hasGlobalIpv6) {
                    runCatching { builder.addAddress(V6_CLIENT, 128).addRoute("::", 0).addDnsServer(V6_DNS) }
                } else {
                    // Sieć fizyczna (Wi-Fi / LTE) nie ma globalnego IPv6 — nie reklamujemy ::/0,
                    // żeby przeglądarka nie próbowała łączyć się po IPv6 i nie dostawała ERR_CONNECTION_RESET.
                    runCatching { builder.addAddress(V6_CLIENT, 128).addRoute(V6_DNS, 128).addDnsServer(V6_DNS) }
                }
            }
        } else {
            tunnelIpv6Routed = false
            builder.addAddress(V4_CLIENT, 32).addRoute(V4_DNS, 32)
            if (settings.ipv6) {
                runCatching { builder.addAddress(V6_CLIENT, 128).addRoute(V6_DNS, 128).addDnsServer(V6_DNS) }
            }
        }
        // Tarcza sama nie filtruje swoich zapytań (pobieranie list), wybrane aplikacje i profil bankowy/eID omijają VPN.
        (settings.effectiveExcluded(installedBanking = installedBankingPackages()) + packageName)
            .forEach { pkg -> runCatching { builder.addDisallowedApplication(pkg) } }
        builder.setMetered(false)
        val fd = try {
            builder.establish()
        } catch (e: Exception) {
            Log.w(TAG, "establish", e); null
        }
        if (fd == null) return false
        // Nowy tunel przejął ruch; stary zamykamy dopiero teraz, żeby nic nie wyszło w przerwie zwykłym łączem.
        tun = fd
        running.set(true)
        runtime.update {
            it.copy(
                fullFirewallActive = full && wg?.config?.routesEverything != true,
                wireGuard = wg?.let { w -> WgStatus(w.name, everything = w.config.routesEverything, dns = dnsOnlyViaServer) }
                    ?: keyLost?.let { k -> WgStatus(k.name, WgLink.KEY_LOST) },
                // Stan drogi do serwera DNS z Blokera nie ma znaczenia, gdy pyta za nas serwer WireGuard.
                dnsLink = if (dnsOnlyViaServer) io.github.jack4b.shield.engine.dns.DnsLink.AS_CONFIGURED else it.dnsLink,
            )
        }
        reader = Thread({ if (keyLost != null) drain(fd) else loop(fd, full, wg?.config) }, if (full) "tarcza-fw" else "tarcza-dns").also { it.start() }
        return true
    }

    /**
     * Trasy dla WireGuarda. Interfejs dostaje wyłącznie adresy z konfiguracji: serwer odrzuca pakiety z innych,
     * a system sam wybiera, którym się przedstawi.
     */
    private fun routeWireGuard(builder: Builder, wg: WireGuardStore.Active.On, full: Boolean) {
        val config = wg.config
        var ipv6 = false
        fun add(r: IpRange) = runCatching { builder.addRoute(InetAddress.getByAddress(r.address), r.prefix) }
        config.addresses.forEach { a -> runCatching { builder.addAddress(InetAddress.getByAddress(a.address), a.prefix) } }
        // Serwer tylko z IPv6: Tarcza i tak potrzebuje IPv4 dla swojego wirtualnego DNS.
        if (config.addresses.all { it.ipv6 }) builder.addAddress(V4_CLIENT, 32)
        builder.addRoute(V4_DNS, 32)
        config.allowedIps.forEach(::add)
        if (config.routesEverything) {
            // Pełny tunel bez IPv6: przyjmujemy ten ruch i odrzucamy, żeby nie wyciekł obok serwera.
            if (config.addresses.any { it.ipv6 }) runCatching { builder.addRoute("::", 0) }
        } else {
            if (!full) {
                runCatching { builder.allowFamily(OsConstants.AF_INET6) }
            } else {
                // Resztę ruchu dalej pilnuje pełna zapora, więc IPv6 też musi iść przez nią albo wcale.
                builder.addRoute("0.0.0.0", 0)
                if (settings.ipv6 && hasGlobalIpv6) {
                    if (config.addresses.none { it.ipv6 }) runCatching { builder.addAddress(V6_CLIENT, 128) }
                    runCatching { builder.addRoute("::", 0) }
                    ipv6 = true
                }
            }
        }
        tunnelIpv6Routed = ipv6
        if (wg.lanDirect && Build.VERSION.SDK_INT >= 33) {
            LAN.forEach { (ip, prefix) -> runCatching { builder.excludeRoute(android.net.IpPrefix(InetAddress.getByName(ip), prefix)) } }
        }
    }

    /** Pakiety bankowe, płatnicze i eID (mObywatel, mojeIKP, banki PL/UK/DE/DK/BE/EU) obecne na urządzeniu. */
    private fun installedBankingPackages(): Set<String> {
        val fromCatalog = container.appCatalog.apps.value?.map { it.packageName }
        val pkgs = fromCatalog ?: runCatching {
            @Suppress("DEPRECATION")
            packageManager.getInstalledPackages(0).map { it.packageName }
        }.getOrDefault(emptyList())
        return pkgs.filterTo(HashSet()) { io.github.jack4b.shield.engine.apps.BankingApps.isBankingOrEid(it) }
    }

    @Volatile private var lastNetworkKey: String? = null

    private fun refreshUnderlyingNetwork(allowTunnelRestart: Boolean = false) {
        val snap = io.github.jack4b.shield.data.security.WifiGuard.inspect(this, settings, V4_DNS)
        onCellular = snap.isCellular
        hasGlobalIpv6 = snap.hasGlobalIpv6
        upstreams = resolveUpstreams(settings.upstream, snap.dnsServers)
        val netKey = "${snap.isCellular}|${snap.wifiId.orEmpty()}|${snap.hasGlobalIpv6}"
        if (lastNetworkKey != null && lastNetworkKey != netKey) {
            // Zmiana sieci (np. 5G ↔ Wi-Fi): czyścimy cache DNS (inne IP/NAT64) oraz backoff DoH/DoT!
            dnsTransport.reset()
            cache.clear()
            wireGuard?.tunnel?.networkChanged()
        }
        lastNetworkKey = netKey
        val alert = if (settings.publicWifiGuard) snap.alert else null
        container.adblockRuntime.update {
            it.copy(
                privateDnsBypass = snap.strictPrivateDns,
                wifiAlert = alert,
                currentWifiId = snap.wifiId,
                onCellular = snap.isCellular,
            )
        }
        io.github.jack4b.shield.data.security.WifiGuard.maybeNotify(this, alert, settings.publicWifiGuard)
        // Przy przełączeniu sieci Wi-Fi (IPv4) ↔ LTE/5G (IPv6) dostosuj trasowanie ::/0 w Pełnej Zaporze.
        if (allowTunnelRestart && running.get() && !serverTakesAll && settings.fullFirewall && settings.ipv6 && snap.hasGlobalIpv6 != tunnelIpv6Routed) {
            scope.launch { restartTunnel() }
        }
    }

    /** Śledzi zmiany sieci pod spodem (Wi-Fi ↔ LTE/5G), aby DNS systemowy i stan Prywatnego DNS były zawsze aktualne. */
    private fun registerActiveNetworkCallback() {
        unregisterActiveNetworkCallback()
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refreshUnderlyingNetwork(allowTunnelRestart = true)
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = refreshUnderlyingNetwork(allowTunnelRestart = true)
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = refreshUnderlyingNetwork(allowTunnelRestart = true)
            override fun onLost(network: Network) = refreshUnderlyingNetwork(allowTunnelRestart = true)
        }
        runCatching {
            cm.registerNetworkCallback(req, cb)
            activeNetCallback = cb
        }
    }

    private fun unregisterActiveNetworkCallback() {
        val cb = activeNetCallback ?: return
        activeNetCallback = null
        runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) }
    }

    private fun unregisterStandbyCallback() {
        val cb = standbyVpnCallback ?: return
        standbyVpnCallback = null
        runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) }
    }

    /** Zmiany ustawień: reguły → przebudowa filtra; aplikacje / profil bankowy / tryb zapory / serwer DNS → ponowne zestawienie tunelu. */
    private fun watchSettings() {
        watchers?.cancel()
        watchers = scope.launch {
            launch {
                container.adblockRepository.settings
                    .map { listOf(it.lists, it.userBlocked, it.userAllowed, it.securityFeeds, it.blockBrowserDoh, it.customLists, it.neededCategories, it.httpsUserRules) }
                    .distinctUntilChanged().drop(1)
                    .collectLatest {
                        container.adblockRepository.ensureCategoryLists(container.adblockRepository.current())
                        val f = container.adblockRepository.rebuild()
                        refreshSchedules()
                        cache.clear()
                        container.adblockRuntime.update { s -> s.copy(blockedDomains = f.blockedCount) }
                        httpsProxy?.let { proxy ->
                            val wf = container.adblockRepository.buildWebFilter()
                            proxy.updateFilter(wf)
                            container.adblockRuntime.update { s ->
                                s.copy(
                                    httpsRulesCount = wf.networkRules + wf.cosmeticRules,
                                    httpsNetworkRules = wf.networkRules,
                                    httpsCosmeticRules = wf.cosmeticRules,
                                    httpsProceduralRules = wf.proceduralRules,
                                    httpsScriptletRules = wf.scriptletRules,
                                    httpsHtmlScriptRules = wf.htmlScriptRules,
                                )
                            }
                        }
                    }
            }
            launch {
                container.adblockRepository.settings.collect { next ->
                    val wifiGuardChanged = next.publicWifiGuard != settings.publicWifiGuard ||
                        next.dohUrl != settings.dohUrl ||
                        next.dotHost != settings.dotHost ||
                        next.trustedWifiNetworks != settings.trustedWifiNetworks
                    val lockdownChanged = next.lockdownMode != settings.lockdownMode
                    val transportChanged = next.dnsTransport != settings.dnsTransport || next.upstream != settings.upstream ||
                        next.dohUrl != settings.dohUrl || next.strictEncryptedDns != settings.strictEncryptedDns
                    val rulesChanged = next.appAllowed != settings.appAllowed ||
                        next.userAllowed != settings.userAllowed ||
                        next.userBlocked != settings.userBlocked ||
                        next.pausedUntil != settings.pausedUntil
                    settings = next
                    if (rulesChanged) {
                        cache.clear()
                    }
                    if (transportChanged) {
                        dnsTransport.reset()
                    }
                    if (wifiGuardChanged) refreshUnderlyingNetwork()
                    if (lockdownChanged) {
                        if (next.lockdownMode) {
                            packetFirewall?.killSessions { o -> o != null && !o.system && o.pkg != packageName }
                            wireGuard?.filter?.killFlows { o -> o != null && !o.system && o.pkg != packageName }
                        }
                        showNotification()
                    }
                }
            }
            launch {
                kotlinx.coroutines.flow.combine(
                    container.adblockRepository.settings,
                    container.appCatalog.apps.map { list ->
                        list?.asSequence()?.map { it.packageName }
                            ?.filter(io.github.jack4b.shield.engine.apps.BankingApps::isBankingOrEid)?.toSet()
                    },
                ) { s, catalogBanking ->
                    val banking = catalogBanking ?: installedBankingPackages()
                    listOf(s.effectiveExcluded(installedBanking = banking), s.upstream, s.ipv6, s.fullFirewall, s.httpsFiltering)
                }
                    .let { flow -> kotlinx.coroutines.flow.combine(flow, container.wireGuardStore.settings) { keys, wg -> keys + listOf(wg.on, wg.activeId.takeIf { wg.on }, wg.lanDirect && wg.on) } }
                    .distinctUntilChanged().drop(1)
                    .collect { restartTunnel() }
            }
            // Koniec tymczasowego odblokowania aplikacji → tunel zestawiany ponownie (aplikacja wraca pod filtr).
            launch {
                container.adblockRepository.settings.map { it.nextTempExpiry() }.distinctUntilChanged().collectLatest { until ->
                    if (until != null) {
                        delay((until - System.currentTimeMillis()).coerceAtLeast(0) + 500)
                        restartTunnel()
                    }
                }
            }
            launch {
                var tick = 0
                while (isActive) {
                    container.adblockRuntime.publishCounters()
                    container.adblockRuntime.publishDay()
                    publishWireGuard()
                    if (tick % 15 == 0) refreshSchedules()
                    if (tick % 5 == 0) container.adblockRuntime.publishApps()
                    if (tick % 10 == 0) showNotification()
                    if (tick % 30 == 0) io.github.jack4b.shield.feature.widget.ShieldWidget.update(applicationContext)
                    if (tick % 30 == 0) saveDayStats()
                    if (tick % 60 == 30) saveDayReport()
                    tick++
                    delay(1_000)
                }
            }
        }
    }

    /**
     * System nie dał tunelu: najczęściej połączenie przejął właśnie inny VPN, więc trzeba poczekać, a nie kończyć
     * pracy (po zatrzymaniu usługi nikt nie wznowiłby blokera). Inne przyczyny dostają trzy próby.
     */
    private suspend fun onEstablishFailed() {
        // Równoległe onRevoke() albo Tryb Bankowy już zdecydowały, co dalej.
        if (suspended || !kotlinx.coroutines.currentCoroutineContext().isActive) return
        failedStarts++
        if (settings.autoResumeAfterVpn && (hasOtherVpn(this) || failedStarts < 3)) {
            enterStandby()
        } else {
            shutdown()
            container.adblockRuntime.update {
                it.copy(status = VpnStatus.ERROR, fullFirewallActive = false, error = getString(R.string.vpn_err_denied))
            }
        }
    }

    private suspend fun restartTunnel() = tunnelMutex.withLock {
        if (suspended) return@withLock
        // Zawsze wczytujemy najświeższe ustawienia z DataStore przed zestawieniem tunelu,
        // żeby zmiana trybu aplikacji (np. „Omiń filtr” dla Proton Mail) nigdy nie przegrała wyścigu z innym kolektorem.
        settings = container.adblockRepository.current()
        val active = container.wireGuardStore.active()
        val old = tun.takeIf { running.get() }
        if (old == null || active is WireGuardStore.Active.Off && wireGuard == null) {
            closeTunnel()
        } else {
            // Z WireGuardem przerwa między tunelami odsłoniłaby prawdziwy adres IP: najpierw nowy tunel, potem zamknięcie starego.
            closeEngines()
        }
        cache.clear()
        ownerCache.clear()
        uidPackagesCache.clear()
        val ok = establish(active)
        if (old != null && old !== tun) runCatching { old.close() }
        if (ok && suspended) {
            // Tryb Bankowy albo inny VPN włączył się w trakcie zestawiania.
            closeTunnel()
        } else if (ok) {
            container.adblockRuntime.update { it.copy(status = VpnStatus.ON) }
        } else {
            running.set(false)
            // Osobno, bo gotowość zatrzymuje obserwatorów ustawień, a to jeden z nich mógł nas tu wywołać.
            scope.launch { onEstablishFailed() }
        }
    }

    /** Zapisanego klucza nie da się odczytać: ruch trafia donikąd, dopóki użytkownik nie doda konfiguracji albo nie wyłączy WireGuarda. */
    private fun drain(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val buf = ByteArray(32_767)
        while (running.get() && tun === fd) {
            try { input.read(buf) } catch (_: Exception) { break }
        }
    }

    /** Zapytania DNS zawsze trafiają do silnika Tarczy, także gdy ich adres jest poza zakresem serwera. */
    private fun isDnsPacket(b: ByteArray, n: Int): Boolean {
        if (n < 28) return false
        val v6 = b[0].toInt() and 0xF0 == 0x60
        if (v6 && n < 48 || b[if (v6) 6 else 9].toInt() != 17) return false
        val o = if (v6) 40 else (b[0].toInt() and 0x0F) * 4
        return n >= o + 4 && b[o + 2].toInt() == 0 && b[o + 3].toInt() == 53
    }

    private class WgLinkUp(
        val config: WgConfig,
        val tunnel: WgTunnel,
        val filter: TunnelFilter,
        /** Null, gdy serwer nie obsługuje DNS (tunel tylko do wybranych adresów) — wtedy zwykły serwer Tarczy. */
        val dns: TunnelDns?,
    )

    /** Serwery DNS dostępne przez tunel. Pusto = tunel do wybranych adresów bez własnego DNS. */
    private fun serverDns(config: WgConfig): List<ByteArray> =
        config.dns.ifEmpty { if (config.routesEverything) WG_DNS else emptyList() }
            .filter { config.covers(it) && config.sourceFor(it.size == 16) != null }

    private fun startWireGuard(config: WgConfig, output: FileOutputStream): WgLinkUp {
        lateinit var tunnel: WgTunnel
        val dns = serverDns(config).takeIf { it.isNotEmpty() }?.let { TunnelDns(config, it) { p -> tunnel.send(p) } }
        tunnel = WgTunnel(
            config = config,
            clock = android.os.SystemClock::elapsedRealtime,
            protect = { protect(it) },
            // Tarcza jest poza własnym VPN-em, więc to pytanie idzie zwykłym łączem (inaczej nie znałaby adresu serwera).
            resolve = { host -> InetAddress.getAllByName(host).let { all -> all.firstOrNull { it is Inet4Address } ?: all.firstOrNull() } },
            onPacket = { raw -> if (dns?.onTunnelPacket(raw) != true) write(output, raw) },
        )
        val filter = TunnelFilter(
            virtualDns = listOf(V4_DNS, V6_DNS).map { InetAddress.getByName(it).address },
            writeTun = { write(output, it) },
            toServer = tunnel::send,
            resolveOwner = ::firewallOwner,
            cutReasonFor = ::firewallCutReason,
            shouldBlockSni = ::sniBlockReason,
            isSniBlockingEnabled = { settings.sniBlocking && !settings.isPaused() },
            shouldBlockQuic = { o -> settings.blockQuic && !settings.isPaused() && !AdblockSettings.isProtonApp(o?.allPkgs.orEmpty()) },
            shouldBlockDohBypass = ::blocksDohBypass,
            onDnsPacket = { p -> DnsQuery.parse(p.payload)?.let { q -> handle(p, q, output) } },
            onBlockedEvent = ::onFirewallBlock,
        )
        tunnel.start()
        return WgLinkUp(config, tunnel, filter, dns)
    }

    /** Stan połączenia do ekranu i powiadomienia (raz na sekundę, razem z licznikami). */
    private fun publishWireGuard() {
        val up = wireGuard ?: return
        val s = up.tunnel.stats()
        container.adblockRuntime.update { state ->
            state.copy(
                wireGuard = state.wireGuard?.copy(link = WgLink.valueOf(s.state.name), received = s.received, sent = s.sent),
            )
        }
    }

    private fun firewallOwner(proto: Int, src: ByteArray, srcPort: Int, dst: ByteArray, dstPort: Int): PacketFirewall.FirewallOwner? =
        ownerAppFor(proto, src, srcPort, dst, dstPort)?.let { PacketFirewall.FirewallOwner(it.pkg, it.label, it.system, it.allPkgs) }

    private fun firewallCutReason(o: PacketFirewall.FirewallOwner?): String? =
        if (o == null) null else cutReasonFor(Owner(o.pkg, o.label, o.system, o.allPkgs), settings)

    private fun sniBlockReason(host: String, o: PacketFirewall.FirewallOwner?): String? {
        val d = decide(host, settings, o?.allPkgs.orEmpty())
        return if (d?.verdict == DnsVerdict.BLOCK) d.reason.ifBlank { host } else null
    }

    private fun blocksDohBypass(o: PacketFirewall.FirewallOwner?): Boolean {
        val s = settings
        val pkgs = o?.allPkgs.orEmpty()
        return s.blockBrowserDoh && !s.isPaused() && !AdblockSettings.isProtonApp(pkgs) && !s.hasAllowedDohInApp(pkgs)
    }

    private fun onFirewallBlock(target: String, reason: String, o: PacketFirewall.FirewallOwner?, isSni: Boolean, isQuic: Boolean) {
        val runtime = container.adblockRuntime
        val s = settings
        if (isSni) runtime.update { it.copy(sniBlocked = it.sniBlocked + 1) }
        if (isQuic) {
            runtime.update { it.copy(quicBlocked = it.quicBlocked + 1) }
            return
        }
        runtime.count(true)
        runtime.blocked.incrementAndGet()
        runtime.domainCounter.record(target)
        runtime.recordBlock(QueryLogEntry(System.currentTimeMillis(), target, true, reason, o?.label, o?.pkg), fullLog = s.logEnabled)
        if (s.statsEnabled && o != null) runtime.appStats.record(o.pkg, o.label, target)
    }

    private fun loop(fd: ParcelFileDescriptor, full: Boolean, wgConfig: WgConfig?) {
        // Pełny tunel WireGuard: połączenia kończy serwer, więc zapora tylko ogląda pakiety, a Tarcza HTTPS
        // (która sama łączy się ze stronami zwykłym łączem) musi być wyłączona.
        val fullFirewall = full && wgConfig?.routesEverything != true
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buf = ByteArray(32_767)
        val httpsMgr = container.httpsShieldManager
        val proxy = if (fullFirewall && settings.httpsFiltering && httpsMgr.ca.isReady && httpsMgr.isCaInstalledInSystem()) {
            runCatching {
                httpsMgr.refreshDetectedBrowsers()
                io.github.jack4b.shield.engine.web.LocalHttpsProxy(
                    ca = httpsMgr.ca,
                    protectSocket = { sock ->
                        val ok = protect(sock)
                        if (!ok) Log.w(TAG, "protect(httpsSocket) returned false — packageName already disallowed in VPN")
                        true
                    },
                    isClearUrlsEnabled = { settings.httpsClearUrls && !settings.isPaused() },
                    isPhishingGuardEnabled = { settings.httpsPhishingGuard && !settings.isPaused() },
                    isCosmeticEnabled = { settings.httpsCosmeticCss && !settings.isPaused() },
                    isDomainAllowed = { host, pageHost, pkg ->
                        val s = settings
                        s.isUserAllowed(host) ||
                            s.isUserAllowed(pageHost) ||
                            s.isAllowedInApp(pkg, host) ||
                            s.isAllowedInApp(pkg, pageHost)
                    },
                    onRequestBlocked = { host, path, rule, pkg ->
                        val runtime = container.adblockRuntime
                        val s = settings
                        val label = appLabelFor(pkg)
                        runtime.count(true)
                        runtime.blocked.incrementAndGet()
                        runtime.domainCounter.record(host)
                        runtime.update { it.copy(httpsBlocked = it.httpsBlocked + 1) }
                        if (s.statsEnabled && !pkg.isNullOrBlank()) {
                            runtime.appStats.record(pkg, label ?: pkg, host)
                        }
                        runtime.recordBlock(
                            QueryLogEntry(System.currentTimeMillis(), "$host${path.take(48)}", true, "HTTPS · $rule", label, pkg),
                            fullLog = s.logEnabled,
                        )
                    },
                    onPageCleaned = { host, pkg ->
                        val runtime = container.adblockRuntime
                        runtime.update { it.copy(httpsPagesCleaned = it.httpsPagesCleaned + 1) }
                        if (settings.logEnabled) {
                            val label = appLabelFor(pkg)
                            runtime.record(QueryLogEntry(System.currentTimeMillis(), host, false, "HTTPS · CSS + Extended CSS", label, pkg))
                        }
                    },
                    onParamsCleaned = { _, count, _ ->
                        container.adblockRuntime.update { it.copy(httpsParamsCleaned = it.httpsParamsCleaned + count) }
                    },
                    onPhishingBlocked = { host, finding, pkg ->
                        val runtime = container.adblockRuntime
                        val s = settings
                        val label = appLabelFor(pkg)
                        runtime.count(true)
                        runtime.blocked.incrementAndGet()
                        runtime.domainCounter.record(host)
                        runtime.update { it.copy(httpsPhishingBlocked = it.httpsPhishingBlocked + 1) }
                        if (s.statsEnabled && !pkg.isNullOrBlank()) {
                            runtime.appStats.record(pkg, label ?: pkg, host)
                        }
                        runtime.recordBlock(
                            QueryLogEntry(System.currentTimeMillis(), host, true, "Phishing HTML · ${finding.brand}", label, pkg),
                            fullLog = s.logEnabled,
                        )
                    },
                    onAutoBypassAdded = { _, _ ->
                        httpsProxy?.let { p ->
                            container.adblockRuntime.update { it.copy(httpsBypassedHosts = p.autoBypassedHosts(), httpsBypassedApps = p.autoBypassedApps()) }
                        }
                    },
                    onDiagnosticError = { stage, host, detail ->
                        val summary = "[$stage] $host: ${detail.take(180)}"
                        Log.w(TAG, "HTTPS Shield $summary")
                        container.adblockRuntime.update { it.copy(httpsLastError = summary) }
                    },
                ).also { p ->
                    p.start()
                    httpsProxy = p
                    activeHttpsProxy = p
                    container.adblockRuntime.update {
                        it.copy(
                            httpsActive = true, httpsBypassedHosts = p.autoBypassedHosts(),
                            httpsBypassedApps = p.autoBypassedApps(), httpsLastError = null,
                        )
                    }
                    scope.launch(Dispatchers.Default) {
                        val initialWf = container.adblockRepository.buildWebFilter()
                        p.updateFilter(initialWf)
                        container.adblockRuntime.update {
                            it.copy(
                                httpsRulesCount = initialWf.networkRules + initialWf.cosmeticRules,
                                httpsNetworkRules = initialWf.networkRules,
                                httpsCosmeticRules = initialWf.cosmeticRules,
                                httpsProceduralRules = initialWf.proceduralRules,
                                httpsScriptletRules = initialWf.scriptletRules,
                                httpsHtmlScriptRules = initialWf.htmlScriptRules,
                            )
                        }
                        // Jeśli włączone listy kosmetyczne nie zostały jeszcze pobrane na dysk, pobieramy je w tle i odświeżamy filtr!
                        val fetched = container.adblockRepository.ensureHttpsFilterLists(enableCorePack = false)
                        if (fetched > 0 && p.isRunning) {
                            val updatedWf = container.adblockRepository.buildWebFilter()
                            p.updateFilter(updatedWf)
                            container.adblockRuntime.update {
                                it.copy(
                                    httpsRulesCount = updatedWf.networkRules + updatedWf.cosmeticRules,
                                    httpsNetworkRules = updatedWf.networkRules,
                                    httpsCosmeticRules = updatedWf.cosmeticRules,
                                    httpsProceduralRules = updatedWf.proceduralRules,
                                    httpsScriptletRules = updatedWf.scriptletRules,
                                    httpsHtmlScriptRules = updatedWf.htmlScriptRules,
                                )
                            }
                        }
                    }
                }
            }.onFailure { err ->
                Log.w(TAG, "LocalHttpsProxy start failed", err)
                container.adblockRuntime.update {
                    it.copy(httpsActive = false, httpsLastError = "[start] ${err.javaClass.simpleName}: ${err.message.orEmpty().take(160)}")
                }
            }.getOrNull()
        } else {
            container.adblockRuntime.update { it.copy(httpsActive = false) }
            null
        }

        val fw = if (fullFirewall) {
            PacketFirewall(
                protectTcp = { protect(it) },
                protectUdp = { protect(it) },
                writeTun = { bytes -> write(output, bytes) },
                resolveOwner = ::firewallOwner,
                cutReasonFor = ::firewallCutReason,
                shouldBlockSni = ::sniBlockReason,
                isSniBlockingEnabled = { settings.sniBlocking && !settings.isPaused() },
                // Gdy działa Lokalna Tarcza HTTPS, blokujemy QUIC (UDP:443) przeglądarkom, żeby nie omijały filtra HTTP/1.1 po HTTP/3.
                // Dla aplikacji Proton (Mail/Drive/Pass) i gdy blockQuic=false dla zwykłych apek, nie wymuszamy blokady QUIC.
                isBlockQuicEnabled = { settings.blockQuic && !settings.isPaused() },
                isBlockBrowserDohEnabled = { settings.blockBrowserDoh && !settings.isPaused() },
                shouldBlockQuic = { o ->
                    val s = settings
                    if (s.isPaused()) {
                        false
                    } else {
                        val pkgs = o?.allPkgs.orEmpty()
                        when {
                            AdblockSettings.isProtonApp(pkgs) -> false
                            s.blockQuic -> true
                            s.httpsFiltering && proxy != null -> httpsMgr.isSupportedBrowser(o?.pkg, s.httpsExcludedBrowsers)
                            else -> false
                        }
                    }
                },
                shouldBlockDohBypass = ::blocksDohBypass,
                hasGlobalIpv6 = { hasGlobalIpv6 },
                httpsInterceptor = if (proxy != null) {
                    { sniHost, _, dstPort, owner ->
                        val s = settings
                        val pkg = owner?.pkg
                        if (dstPort == 443 &&
                            proxy.isRunning &&
                            s.httpsFiltering &&
                            !s.isPaused() &&
                            !s.isHttpsBypassedDomain(sniHost) &&
                            httpsMgr.isSupportedBrowser(pkg, s.httpsExcludedBrowsers) &&
                            httpsMgr.ca.covers(sniHost) &&
                            !proxy.isAutoBypassed(pkg, sniHost)
                        ) {
                            PacketFirewall.HttpsInterceptTarget(proxy.port, proxy.authToken)
                        } else {
                            null
                        }
                    }
                } else null,
                onDnsPacket = { udpPkt ->
                    DnsQuery.parse(udpPkt.payload)?.let { q -> handle(udpPkt, q, output) }
                },
                onBlockedEvent = ::onFirewallBlock,
            ).also {
                packetFirewall = it
                it.start()
            }
        } else null

        // Tunel mógł zostać już zastąpiony następnym — wtedy nie wolno nadpisać jego połączenia.
        val wg = wgConfig?.let { startWireGuard(it, output) }?.also { if (tun === fd) wireGuard = it }

        try {
            while (running.get() && tun === fd) {
                val n = try {
                    input.read(buf)
                } catch (_: Exception) {
                    break
                }
                if (n <= 0) continue
                if (wg != null && (wg.config.coversDestination(buf, n) || isDnsPacket(buf, n))) {
                    wg.filter.onTunPacket(buf, n)
                } else if (wg != null && fw == null) {
                    // Adres spoza zakresu serwera (np. IPv6 przy serwerze tylko z IPv4): od razu odmowa, bez czekania aplikacji.
                    io.github.jack4b.shield.engine.dns.IpTcpPacket.parse(buf, n)?.takeIf { it.isSyn }?.let { write(output, it.rstReply()) }
                } else if (fw != null) {
                    fw.onTunPacket(buf, n)
                } else {
                    val packet = IpUdpPacket.parse(buf, n) ?: continue
                    if (packet.destinationPort != 53) continue
                    val query = DnsQuery.parse(packet.payload) ?: continue
                    handle(packet, query, output)
                }
            }
        } finally {
            wg?.tunnel?.stop()
            if (wg != null && wireGuard === wg) wireGuard = null
            fw?.stop()
            if (packetFirewall === fw) packetFirewall = null
            proxy?.stop()
            val wasActiveProxy = proxy != null && httpsProxy === proxy
            if (wasActiveProxy) httpsProxy = null
            if (proxy != null && activeHttpsProxy === proxy) activeHttpsProxy = null
            if (wasActiveProxy || httpsProxy == null) {
                container.adblockRuntime.update { it.copy(httpsActive = false) }
            }
        }
    }

    private fun handle(packet: IpUdpPacket, query: DnsQuery, output: FileOutputStream) {
        val runtime = container.adblockRuntime
        val s = settings
        runtime.total.incrementAndGet()
        // Firefox: NXDOMAIN dla domeny kanarkowej wyłącza jego wbudowany DoH (który ominąłby filtr).
        if (s.blockBrowserDoh && !s.isPaused() && query.name == io.github.jack4b.shield.data.adblock.BrowserDoh.FIREFOX_CANARY) {
            write(output, packet.reply(query.blockedResponse(nxdomain = true)))
            return
        }
        // Właściciel zapytania — ustalany OD RAZU, zanim odpowiemy: po odpowiedzi systemowy resolver
        // zamyka gniazdo i Android nie zna już aplikacji.
        val blockedApps = s.effectiveBlockedApps()
        val cellularBlocked = if (onCellular) s.effectiveCellularBlockedApps() else emptySet()
        val screenOffBlocked = if (screenOff) s.screenOffBlockedApps else emptySet()
        val quiet = if (s.isPaused()) emptyList() else quietRules
        val owner = ownerApp(packet)
        // Aplikacja bez internetu (Tryb Paniki / Lockdown, na stałe, tylko Wi-Fi na danych LTE/5G, zgaszony ekran albo ciche godziny): NXDOMAIN.
        val cutReason = when {
            owner == null -> null
            s.lockdownMode && !owner.system && owner.pkg != packageName -> getString(R.string.vpn_reason_lockdown)
            owner.pkg in blockedApps -> getString(R.string.vpn_reason_no_internet)
            owner.pkg in cellularBlocked -> getString(R.string.vpn_reason_wifi_only)
            owner.pkg in screenOffBlocked -> getString(R.string.vpn_reason_screen_off)
            else -> quiet.firstOrNull { it.cuts(owner.pkg, owner.system) }?.let { getString(R.string.vpn_reason_quiet, it.name) }
        }
        if (owner != null && cutReason != null) {
            runtime.count(true)
            runtime.blocked.incrementAndGet()
            runtime.recordBlock(QueryLogEntry(System.currentTimeMillis(), query.name, true, cutReason, owner.label, owner.pkg), fullLog = s.logEnabled)
            if (s.statsEnabled) runtime.appStats.record(owner.pkg, owner.label, query.name)
            runtime.domainCounter.record(query.name)
            write(output, packet.reply(query.blockedResponse(nxdomain = true)))
            return
        }
        // Detektor anomalii DNS (DGA / malware): nagła lawina losowych domen z jednej aplikacji → alarm offline.
        if (s.anomalyGuard && !s.isPaused() && owner != null && !owner.system) {
            anomalyDetector.record(owner.pkg, owner.label, query.name)?.let { alert ->
                runtime.update { it.copy(anomalyAlert = alert) }
                showAnomalyNotification(alert)
            }
        }
        // Tryb rodzinny: bezpieczne wyszukiwanie — Google/Bing/YouTube dostają adres wersji z filtrem treści.
        if (s.family.enabled && s.family.safeSearch) {
            io.github.jack4b.shield.engine.dns.SafeSearch.target(query.name)?.let { t ->
                write(output, packet.reply(query.addressResponse(t.v4, t.v6)))
                return
            }
        }
        val ownerPkgs = owner?.allPkgs.orEmpty()
        val decision = decide(query.name, s, ownerPkgs)
        val blocked = decision?.verdict == DnsVerdict.BLOCK
        runtime.count(blocked)
        if (decision != null && blocked) {
            val d = decision
            val domainKey = d.reason.takeIf { it.isNotBlank() && ' ' !in it } ?: query.name
            runtime.domainCounter.record(domainKey)
            val wantStats = s.statsEnabled
            val wantLog = s.logEnabled
            pool.execute {
                runtime.recordBlock(QueryLogEntry(System.currentTimeMillis(), query.name, true, d.reason, owner?.label, owner?.pkg), fullLog = wantLog)
                if (wantStats) runtime.appStats.record(owner?.pkg ?: UNKNOWN_OWNER, owner?.label ?: getString(R.string.unknown_app), domainKey)
            }
            runtime.blocked.incrementAndGet()
            write(output, packet.reply(query.blockedResponse(nxdomain = s.nxdomain)))
            return
        }
        val appSpecificAllow = s.isAllowedInAnyApp(ownerPkgs, query.name)
        val canUseGlobalCache = !s.isPaused() && decision?.userAllowed != true && !appSpecificAllow && s.cacheSeconds > 0
        val cached = if (canUseGlobalCache) cache.get(query) else null
        if (cached != null) {
            // Trafienie z już zweryfikowanego cache DNS (CNAME + Rebinding sprawdzone przed zapisem) —
            // odpowiadamy natychmiast (~0,05 ms) bez kolejkowania za wolnymi zapytaniami DoH/UDP!
            write(output, packet.reply(cached))
            if (s.logEnabled) {
                val reason = decision?.reason.orEmpty()
                pool.execute { runtime.record(QueryLogEntry(System.currentTimeMillis(), query.name, false, reason, owner?.label, owner?.pkg)) }
            }
            return
        }
        pool.execute {
            val ttl = settings.cacheSeconds
            val answer = coalescedForward(query)
            if (answer == null) {
                // W trybie „tylko szyfrowany” odpowiadamy od razu błędem, żeby aplikacje nie czekały na limit czasu.
                if (dnsOnlyViaServer || settings.strictEncryptedDns && settings.isDnsEncryptedEffective) write(output, packet.reply(query.failureResponse()))
                return@execute
            }

            // Ochrona przed DNS Rebinding: publiczna domena wskazująca na lokalne IP (192.168.x.x, 10.x.x.x, 127.0.0.1, ::1) → blokada!
            val checkRebind = s.dnsRebindingGuard && !s.isPaused() && decision?.userAllowed != true && !appSpecificAllow
            val reboundIp = if (checkRebind) {
                // Tunel do domowej sieci: nazwa wskazująca na jej adres (np. nas.moja-domena.pl) jest zamierzona.
                val home = wireGuard?.config?.takeIf { !it.routesEverything }
                io.github.jack4b.shield.engine.dns.DnsRebindingGuard.findReboundAddress(query.name, answer)
                    ?.takeUnless { ip -> home != null && IpRange.parseIp(ip)?.let(home::covers) == true }
            } else {
                null
            }
            if (reboundIp != null) {
                runtime.blocked.incrementAndGet()
                runtime.markBlocked()
                runtime.update { it.copy(rebindingBlocked = it.rebindingBlocked + 1) }
                runtime.domainCounter.record(query.name)
                val reason = "DNS Rebinding → $reboundIp"
                runtime.recordBlock(QueryLogEntry(System.currentTimeMillis(), query.name, true, reason, owner?.label, owner?.pkg), fullLog = s.logEnabled)
                if (s.statsEnabled) runtime.appStats.record(owner?.pkg ?: UNKNOWN_OWNER, owner?.label ?: getString(R.string.unknown_app), query.name)
                write(output, packet.reply(query.blockedResponse(nxdomain = true)))
                return@execute
            }

            // Ochrona przed CNAME cloaking: jeśli odpowiedź przekierowuje na zablokowany tracker (np. eulerian.net), blokujemy.
            val uncloak = s.cnameUncloaking && !s.isPaused() && decision?.userAllowed != true && !appSpecificAllow
            val cloakedTarget = if (uncloak) {
                DnsResponse.extractCnames(answer).firstOrNull { cname ->
                    decide(cname, s, ownerPkgs)?.verdict == DnsVerdict.BLOCK
                }
            } else {
                null
            }
            if (cloakedTarget != null) {
                runtime.blocked.incrementAndGet()
                runtime.markBlocked()
                runtime.domainCounter.record(cloakedTarget)
                val reason = "CNAME → $cloakedTarget"
                runtime.recordBlock(QueryLogEntry(System.currentTimeMillis(), query.name, true, reason, owner?.label, owner?.pkg), fullLog = s.logEnabled)
                if (s.statsEnabled) runtime.appStats.record(owner?.pkg ?: UNKNOWN_OWNER, owner?.label ?: getString(R.string.unknown_app), cloakedTarget)
                write(output, packet.reply(query.blockedResponse(nxdomain = s.nxdomain)))
                return@execute
            }

            // Zapisujemy w globalnym cache tylko po weryfikacji CNAME i DNS Rebinding (i nigdy wyjątków per-aplikacja).
            if (canUseGlobalCache && ttl > 0) cache.put(query, answer, ttl)
            if (s.logEnabled) runtime.record(QueryLogEntry(System.currentTimeMillis(), query.name, false, decision?.reason.orEmpty(), owner?.label, owner?.pkg))
            write(output, packet.reply(answer))
        }
    }

    /** Deduplikacja równoległych zapytań o tę samą domenę i typ (A/AAAA/HTTPS): wiele kart/skryptów → 1 zapytanie DoH. */
    private fun coalescedForward(query: DnsQuery): ByteArray? {
        val key = "${query.type}|${query.name}"
        val own = java.util.concurrent.CompletableFuture<ByteArray?>()
        val existing = inFlightDns.putIfAbsent(key, own)
        if (existing != null) {
            val shared = runCatching { existing.get(5, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull() ?: return null
            return if (shared.size >= 12) {
                shared.copyOf().also {
                    it[0] = (query.id ushr 8).toByte()
                    it[1] = query.id.toByte()
                }
            } else {
                null
            }
        }
        return try {
            val res = forward(query.raw)
            own.complete(res)
            res
        } catch (_: Throwable) {
            own.complete(null)
            null
        } finally {
            inFlightDns.remove(key, own)
        }
    }

    /** Aktywne ciche godziny (reguły harmonogramu odcinające aplikacjom internet). */
    @Volatile private var quietRules: List<io.github.jack4b.shield.data.adblock.ScheduleRule> = emptyList()

    /** Aktywne reguły harmonogramu z gotowymi zbiorami domen (odświeżane co 15 s). */
    @Volatile private var activeRules: List<Pair<String, List<io.github.jack4b.shield.engine.dns.DomainSet>>> = emptyList()

    private fun refreshSchedules() {
        val sets = container.adblockRepository.categorySets
        val active = settings.schedules.filter { it.isActive() }
        quietRules = active.filter { it.cutsInternet }
        activeRules = active.map { rule ->
            rule.name to (rule.categories.mapNotNull { sets[it] } + io.github.jack4b.shield.engine.dns.DomainSet.Builder().addAll(rule.domains).build())
        }
        container.adblockRuntime.setActiveSchedules(active.map { it.name })
    }

    /**
     * Kolejność: tryb rodzinny (działa też przy wstrzymaniu) > wstrzymanie > Twoje „zezwól” (w aplikacji / globalnie) > harmonogram > listy.
     */
    private fun decide(name: String, s: AdblockSettings, pkgs: List<String> = emptyList()): DnsDecision? {
        if (s.family.enabled) {
            val sets = container.adblockRepository.categorySets
            s.family.categories.firstOrNull { sets[it]?.matches(name) == true }?.let {
                return DnsDecision(DnsVerdict.BLOCK, getString(R.string.vpn_family_reason, getString(it.label)))
            }
        }
        if (s.isPaused()) return null
        // Zezwolenie tylko w tej aplikacji (np. twimg.com dla X, domeny Proton Mail) — reszta telefonu dalej blokuje.
        if (s.isAllowedInAnyApp(pkgs, name)) return DnsDecision(DnsVerdict.ALLOW, getString(R.string.vpn_app_allowed), userAllowed = true)
        val d = container.adblockRepository.filter.decide(name)
        // Proton Mail / Proton suite korzysta z Alternative Routing (DoH): nie blokujemy im domen BrowserDoh.hosts.
        if (d.verdict == DnsVerdict.BLOCK && s.blockBrowserDoh && AdblockSettings.isProtonApp(pkgs) &&
            d.reason in io.github.jack4b.shield.data.adblock.BrowserDoh.hosts
        ) {
            return DnsDecision(DnsVerdict.ALLOW, "", userAllowed = true)
        }
        if (d.verdict == DnsVerdict.ALLOW && !d.userAllowed) {
            activeRules.firstOrNull { (_, sets) -> sets.any { it.matches(name) } }?.let { (ruleName, _) ->
                return DnsDecision(DnsVerdict.BLOCK, getString(R.string.vpn_reason_schedule, ruleName))
            }
        }
        return d
    }

    private fun fmtLong(n: Long): String = when {
        n >= 1_000_000 -> getString(R.string.num_millions, "%.1f".format(n / 1_000_000.0))
        n >= 10_000 -> getString(R.string.num_thousands, ((n + 500) / 1000).toInt())
        else -> "%,d".format(n).replace(',', '\u00A0')
    }

    private fun saveDayReport() {
        val today = container.adblockRuntime.today.value
        container.adblockStats.save(
            io.github.jack4b.shield.data.adblock.DayReport(
                java.time.LocalDate.now(), today.totalSum, today.blockedSum, container.adblockRuntime.appStats.snapshot(),
                container.adblockRuntime.domainCounter.snapshot(),
            ),
        )
    }

    /** Szyfrowany DNS (DoT / DoH) z zapasem UDP albo — w trybie „tylko szyfrowany” — bez niego. */
    private val dnsTransport = io.github.jack4b.shield.engine.dns.DnsTransportSelector(
        dot = io.github.jack4b.shield.data.adblock.DotClient::query,
        doh = DohClient::query,
        plain = ::udpForward,
        onLink = { link -> container.adblockRuntime.update { it.copy(dnsLink = link) } },
    )

    private fun forward(payload: ByteArray): ByteArray? {
        // Przy WireGuardzie pytamy przez serwer i nigdy nie wracamy na zwykłe łącze: to zdradziłoby odwiedzane strony.
        if (dnsOnlyViaServer) return wireGuard?.dns?.query(payload)
        val s = settings
        return dnsTransport.forward(payload, s.dotHost, s.dohUrl, s.strictEncryptedDns)
    }

    private fun udpForward(payload: ByteArray): ByteArray? {
        for (server in upstreams.ifEmpty { FALLBACK }) {
            try {
                DatagramSocket().use { socket ->
                    protect(socket)
                    socket.soTimeout = 4_000
                    socket.send(DatagramPacket(payload, payload.size, InetSocketAddress(server, 53)))
                    val buf = ByteArray(4_096)
                    val response = DatagramPacket(buf, buf.size)
                    socket.receive(response)
                    return buf.copyOf(response.length)
                }
            } catch (_: Exception) {
                // następny serwer
            }
        }
        return null
    }

    @Synchronized
    private fun write(output: FileOutputStream, bytes: ByteArray) {
        runCatching { output.write(bytes) }
    }

    private data class Owner(
        val pkg: String,
        val label: String,
        val system: Boolean,
        val allPkgs: List<String> = listOf(pkg),
    )

    private data class PolicySets(
        val source: AdblockSettings,
        val blocked: Set<String>,
        val cellularBlocked: Set<String>,
    )

    private val ownerCache = java.util.concurrent.ConcurrentHashMap<Int, Owner>()
    private val uidPackagesCache = java.util.concurrent.ConcurrentHashMap<Int, List<String>>()
    private val pkgLabelCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var cachedConnMgr: ConnectivityManager? = null
    @Volatile private var policySets: PolicySets? = null

    private fun appLabelFor(pkg: String?): String? {
        if (pkg.isNullOrBlank()) return null
        return pkgLabelCache.getOrPut(pkg) {
            if (pkgLabelCache.size > 256) pkgLabelCache.clear()
            runCatching {
                val info = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(info).toString()
            }.getOrDefault(pkg)
        }
    }

    private fun policySetsFor(s: AdblockSettings): PolicySets {
        val cur = policySets
        if (cur != null && cur.source === s) return cur
        return PolicySets(s, s.effectiveBlockedApps(), s.effectiveCellularBlockedApps()).also { policySets = it }
    }

    private fun cutReasonFor(owner: Owner?, s: AdblockSettings): String? {
        if (owner == null) return null
        val sets = policySetsFor(s)
        val quiet = if (s.isPaused()) emptyList() else quietRules
        return when {
            s.lockdownMode && !owner.system && owner.pkg != packageName -> getString(R.string.vpn_reason_lockdown)
            owner.pkg in sets.blocked -> getString(R.string.vpn_reason_no_internet)
            onCellular && owner.pkg in sets.cellularBlocked -> getString(R.string.vpn_reason_wifi_only)
            screenOff && owner.pkg in s.screenOffBlockedApps -> getString(R.string.vpn_reason_screen_off)
            else -> quiet.firstOrNull { it.cuts(owner.pkg, owner.system) }?.let { getString(R.string.vpn_reason_quiet, it.name) }
        }
    }

    /** Aplikacja, która zapytała — do blokady aplikacji, cichych godzin, dziennika i raportu. */
    private fun ownerApp(packet: IpUdpPacket): Owner? =
        ownerAppFor(OsConstants.IPPROTO_UDP, packet.source, packet.sourcePort, packet.destination, packet.destinationPort)

    private fun ownerAppFor(proto: Int, src: ByteArray, srcPort: Int, dst: ByteArray, dstPort: Int): Owner? = runCatching {
        val cm = cachedConnMgr ?: getSystemService(ConnectivityManager::class.java)?.also { cachedConnMgr = it } ?: return null
        val local = InetSocketAddress(InetAddress.getByAddress(src), srcPort)
        val remote = InetSocketAddress(InetAddress.getByAddress(dst), dstPort)
        val uid = cm.getConnectionOwnerUid(proto, local, remote)
        if (uid < 0) return null
        val pkgs = uidPackagesCache.getOrPut(uid) {
            if (uidPackagesCache.size > 512) uidPackagesCache.clear()
            packageManager.getPackagesForUid(uid)?.toList().orEmpty()
        }
        // Kilka pakietów z jednym UID: preferuj zablokowany (lub tylko Wi-Fi / zgaszony ekran), żeby blokada działała.
        if (pkgs.size > 1) {
            val s = settings
            val sets = policySetsFor(s)
            val preferred = pkgs.firstOrNull {
                it in sets.blocked || (onCellular && it in sets.cellularBlocked) || (screenOff && it in s.screenOffBlockedApps)
            }
            if (preferred != null) return describe(uid, preferred, pkgs)
        }
        ownerCache.getOrPut(uid) { pkgs.firstOrNull()?.let { describe(uid, it, pkgs) } ?: systemOwner(uid) }
    }.getOrNull()

    private fun describe(uid: Int, pkg: String, allPkgs: List<String>): Owner {
        val info = runCatching { packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
        val label = info?.let { packageManager.getApplicationLabel(it).toString() } ?: pkg
        val system = info != null && info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
        val pkgs = allPkgs.ifEmpty { listOf(pkg) }
        // Wspólny UID (np. system Androida = wiele pakietów) — jeden wpis „System Android”, ale zachowujemy allPkgs.
        return if (pkgs.size > 1 && uid % 100_000 < android.os.Process.FIRST_APPLICATION_UID) {
            Owner("uid:${uid % 100_000}", SYSTEM_UIDS[uid % 100_000]?.let(::getString) ?: getString(R.string.uid_android), true, pkgs)
        } else {
            Owner(pkg, label, system || uid % 100_000 < android.os.Process.FIRST_APPLICATION_UID, pkgs)
        }
    }

    /** UID bez pakietu (usługi systemowe: resolver DNS, stos sieciowy, root). */
    private fun systemOwner(uid: Int): Owner {
        val app = uid % 100_000
        val name = SYSTEM_UIDS[app]?.let(::getString) ?: packageManager.getNameForUid(uid)?.substringBefore(':')?.let { getString(R.string.vpn_sys_service, it) } ?: getString(R.string.vpn_sys_uid, app)
        return Owner("uid:$app", name, true)
    }

    /** DNS sieci pod spodem (nie VPN) + czy działa Prywatny DNS z nazwą serwera (omija filtr). */
    private fun underlyingNetworkInfo(): Pair<List<InetAddress>, Boolean> {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return emptyList<InetAddress>() to false
        @Suppress("DEPRECATION")
        val network = cm.allNetworks.firstOrNull { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@firstOrNull false
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } ?: return emptyList<InetAddress>() to false
        val lp = cm.getLinkProperties(network) ?: return emptyList<InetAddress>() to false
        val strictPrivateDns = lp.privateDnsServerName != null
        return lp.dnsServers.filter { it.hostAddress != V4_DNS } to strictPrivateDns
    }

    private fun resolveUpstreams(choice: DnsUpstream, system: List<InetAddress>): List<InetAddress> {
        val chosen = if (choice.servers.isEmpty()) system else choice.servers.map(InetAddress::getByName)
        // Najpierw IPv4 (pewniejsze w sieciach komórkowych), potem reszta, na końcu awaryjnie Quad9.
        return (chosen.sortedBy { if (it is Inet4Address) 0 else 1 } + FALLBACK).distinct()
    }

    private var lastNotificationText: String? = null

    /** Stałe powiadomienie z licznikiem na żywo (usługa pierwszoplanowa — system i Realme jej nie ubijają). */
    private fun showNotification(initial: Boolean = false) {
        val nm = getSystemService(NotificationManager::class.java)
        if (initial) {
            nm.deleteNotificationChannel(OLD_CHANNEL)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.ch_adblock), NotificationManager.IMPORTANCE_LOW).apply {
                    description = getString(R.string.ch_adblock_desc)
                    setShowBadge(false)
                },
            )
        }
        val s = settings
        val vpnState = container.adblockRuntime.state.value
        val status = vpnState.status
        val isBanking = vpnState.isBankingMode()
        val isStandby = status == VpnStatus.STANDBY && !isBanking
        val today = container.adblockRuntime.today.value
        val paused = !isStandby && !isBanking && s.isPaused()
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        val schedules = container.adblockRuntime.activeSchedules.value
        val title = when {
            isBanking -> getString(R.string.vpn_title_banking, time.format(java.util.Date(vpnState.bankingModeUntil)))
            isStandby -> getString(R.string.vpn_title_standby)
            s.lockdownMode -> getString(R.string.vpn_title_lockdown)
            paused -> getString(R.string.vpn_title_paused, time.format(java.util.Date(s.pausedUntil)))
            vpnState.serverDown -> getString(R.string.wg_notif_down)
            schedules.isNotEmpty() -> getString(R.string.vpn_title_on) + " · " + schedules.joinToString()
            s.family.enabled -> getString(R.string.vpn_title_on) + " · " + getString(R.string.vpn_title_family)
            else -> getString(R.string.vpn_title_on)
        }
        val lifetime = container.adblockLifetime.state.value.blocked
        val savedToday = DataSaved.formatBytes(
            DataSaved.estimateBytesForDomains(container.adblockRuntime.domainsToday.value, today.blockedSum.toLong()),
        )
        val text = when {
            isBanking -> getString(R.string.vpn_text_banking)
            isStandby -> getString(R.string.vpn_text_standby)
            s.lockdownMode -> getString(R.string.vpn_text_lockdown)
            vpnState.serverDown -> getString(R.string.wg_notif_down_text, vpnState.wireGuard?.name.orEmpty())
            else -> {
                (if (s.notificationStats) {
                    getString(R.string.vpn_text_stats_saved, fmt(today.blockedSum), savedToday, fmt(today.totalSum))
                } else {
                    getString(R.string.vpn_text_plain)
                }) +
                    (vpnState.wireGuard?.let { " · WireGuard" } ?: "") +
                    (if (s.notificationStats && lifetime > 0) " · " + getString(R.string.vpn_text_lifetime, fmtLong(lifetime)) else "") +
                    (s.tempExcluded.count { it.value > System.currentTimeMillis() }.takeIf { it > 0 }?.let { " · " + getString(R.string.vpn_text_temp, it) } ?: "")
            }
        }
        if (!initial && text + title == lastNotificationText) return
        lastNotificationText = text + title

        fun broadcast(action: String, code: Int) = PendingIntent.getBroadcast(
            this, code, Intent(this, AdblockActionReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent(log = false))
        if (isBanking) {
            builder.addAction(0, getString(R.string.vpn_resume_now), broadcast(AdblockActionReceiver.ACTION_RESUME_BANKING, 4))
        } else if (!isStandby) {
            // Tryb rodzinny z PIN-em: z powiadomienia nie da się wstrzymać ani wyłączyć.
            if (!s.family.locked) {
                if (paused) builder.addAction(0, getString(R.string.action_resume), broadcast(AdblockActionReceiver.ACTION_RESUME, 3))
                else builder.addAction(0, getString(R.string.ab_9), broadcast(AdblockActionReceiver.ACTION_PAUSE, 1))
            }
            builder.addAction(0, getString(R.string.net_tab_log), openAppIntent(log = true))
        }
        if (!s.family.locked) builder.addAction(0, getString(R.string.ab_10), broadcast(AdblockActionReceiver.ACTION_STOP, 2))
        val n = builder.build()
        if (initial) {
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(NOTIFICATION_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(NOTIFICATION_ID, n)
                }
                return
            } catch (e: Exception) {
                Log.w(TAG, "startForeground", e)
            }
        }
        @Suppress("MissingPermission")
        runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, n) }
    }

    /** Alarm offline o podejrzanej lawinie losowych zapytań DNS (DGA / malware) z jednej aplikacji. */
    private fun showAnomalyNotification(alert: io.github.jack4b.shield.engine.dns.DnsAnomalyAlert) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(ANOMALY_CHANNEL, getString(R.string.ch_dns_anomaly), NotificationManager.IMPORTANCE_HIGH).apply {
                description = getString(R.string.ch_dns_anomaly_desc)
            },
        )
        val n = NotificationCompat.Builder(this, ANOMALY_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(getString(R.string.dns_anomaly_title, alert.appLabel))
            .setContentText(getString(R.string.dns_anomaly_text, alert.uniqueSuspiciousCount, alert.sampleDomain))
            .setStyle(NotificationCompat.BigTextStyle().bigText(getString(R.string.dns_anomaly_text, alert.uniqueSuspiciousCount, alert.sampleDomain)))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent(log = true))
            .build()
        @Suppress("MissingPermission")
        runCatching { NotificationManagerCompat.from(this).notify(ANOMALY_NOTIFICATION_ID, n) }
    }

    /** Gdy inny VPN się rozłączył, a system wymaga 1-tap potwierdzenia zgody VPN — pokaż szybkie powiadomienie. */
    private fun showResumeNeededNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(RESUME_CHANNEL, getString(R.string.ch_adblock_resume), NotificationManager.IMPORTANCE_HIGH).apply {
                description = getString(R.string.ch_adblock_resume_desc)
            },
        )
        val resumePi = PendingIntent.getActivity(
            this, 9, VpnResumeActivity.intent(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, RESUME_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(getString(R.string.vpn_resume_notif_title))
            .setContentText(getString(R.string.vpn_resume_notif_text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(resumePi)
            .addAction(0, getString(R.string.vpn_resume_action), resumePi)
            .build()
        @Suppress("MissingPermission")
        runCatching { NotificationManagerCompat.from(this).notify(RESUME_NOTIFICATION_ID, n) }
    }

    private fun fmt(n: Int) = "%,d".format(n).replace(',', '\u00A0')

    private val statsPrefs by lazy { getSharedPreferences("adblock_stats", Context.MODE_PRIVATE) }

    /** Ile blokad z [AdblockRuntime.blocked] już doliczono do licznika „od początku”. */
    private var flushedBlocked = 0

    private fun saveDayStats() {
        val now = container.adblockRuntime.blocked.get()
        if (now < flushedBlocked) flushedBlocked = 0
        container.adblockLifetime.add(now - flushedBlocked)
        flushedBlocked = now
        val d = container.adblockRuntime.today.value
        statsPrefs.edit().putInt("day", d.day).putString("total", d.total.joinToString(",")).putString("blocked", d.blocked.joinToString(",")).apply()
    }

    private fun loadDayStats(): io.github.jack4b.shield.data.adblock.DayStats {
        val cal = java.util.Calendar.getInstance()
        val today = cal.get(java.util.Calendar.YEAR) * 1000 + cal.get(java.util.Calendar.DAY_OF_YEAR)
        if (statsPrefs.getInt("day", 0) != today) return io.github.jack4b.shield.data.adblock.DayStats()
        fun arr(key: String) = statsPrefs.getString(key, null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 24 }?.toIntArray() ?: IntArray(24)
        return io.github.jack4b.shield.data.adblock.DayStats(today, arr("total"), arr("blocked"))
    }

    private fun openAppIntent(log: Boolean = false): PendingIntent = PendingIntent.getActivity(
        this, if (log) 5 else 0,
        Intent(this, MainActivity::class.java)
            // Tapnięcie powiadomienia → Start (ekran główny); „Dziennik” → Sieć → Dziennik.
            .putExtra(if (log) MainActivity.EXTRA_OPEN_ADBLOCK_LOG else MainActivity.EXTRA_OPEN_HOME, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun closeTunnel() {
        running.set(false)
        closeEngines()
        runCatching { tun?.close() }
        tun = null
        reader?.interrupt()
        reader = null
        container.adblockRuntime.update { it.copy(wireGuard = null) }
    }

    private fun closeEngines() {
        wireGuard?.tunnel?.stop()
        wireGuard = null
        packetFirewall?.stop()
        packetFirewall = null
        httpsProxy?.let { p ->
            runCatching { p.stop() }
            if (activeHttpsProxy === p) activeHttpsProxy = null
        }
        httpsProxy = null
    }

    private fun shutdown() {
        suspended = true
        startJob?.cancel()
        watchers?.cancel()
        standbyJob?.cancel()
        bankingJob?.cancel()
        unregisterActiveNetworkCallback()
        unregisterStandbyCallback()
        unregisterScreenReceiver()
        saveDayStats()
        runCatching { saveDayReport() }
        closeTunnel()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        container.adblockRuntime.update { it.copy(status = VpnStatus.OFF, bankingModeUntil = 0L) }
        runCatching { io.github.jack4b.shield.feature.widget.ShieldWidget.update(applicationContext) }
        stopSelf()
    }

    /**
     * Inny VPN przejął tunel albo użytkownik odebrał zgodę w ustawieniach systemu.
     * Zamiast bezpowrotnie wyłączać bloker, sprawdzamy czy aktywny jest inny VPN — jeśli tak, usługa
     * przechodzi w lekki stan gotowości ([VpnStatus.STANDBY]) i wznawia blokowanie natychmiast po jego rozłączeniu.
     */
    override fun onRevoke() {
        suspended = true
        startJob?.cancel()
        if (!settings.autoResumeAfterVpn) {
            container.applicationScope.launch { container.adblockRepository.setEnabled(false) }
            container.adblockRuntime.update { it.copy(error = getString(R.string.vpn_err_revoked)) }
            shutdown()
            return
        }
        enterStandby()
    }

    /** Zamyka tunel i czeka, aż inny VPN się rozłączy. */
    private fun enterStandby() {
        suspended = true
        watchers?.cancel()
        bankingJob?.cancel()
        unregisterActiveNetworkCallback()
        unregisterScreenReceiver()
        saveDayStats()
        runCatching { saveDayReport() }
        closeTunnel()
        standbyJob?.cancel()
        standbyJob = scope.launch { standbyAndWatch() }
    }

    private suspend fun standbyAndWatch() {
        container.adblockRuntime.update { it.copy(status = VpnStatus.STANDBY, error = null, bankingModeUntil = 0L) }
        showNotification(initial = true)
        runCatching { io.github.jack4b.shield.feature.widget.ShieldWidget.update(applicationContext) }

        // Rozłączenie zgłasza system; odpytywanie co kilka sekund to zabezpieczenie na nakładki producentów.
        val lost = Channel<Unit>(Channel.CONFLATED)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                lost.trySend(Unit)
            }
        }
        unregisterStandbyCallback()
        runCatching {
            getSystemService(ConnectivityManager::class.java)?.registerNetworkCallback(
                NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build(),
                cb,
            )
            standbyVpnCallback = cb
        }
        try {
            VpnHandover(
                otherVpn = { hasOtherVpn(this) },
                sleep = { delay(it) },
                awaitChange = { withTimeoutOrNull(it) { lost.receive() } },
            ).awaitRelease()
        } finally {
            if (standbyVpnCallback === cb) unregisterStandbyCallback()
        }
        startJob = scope.launch { resumeByItself() }
    }

    /** Zgody na VPN już nie ma: bloker zostaje włączony w ustawieniach, a powiadomienie wznawia go jednym dotknięciem. */
    private fun stopAndAskToResume() {
        showResumeNeededNotification()
        shutdown()
    }

    override fun onDestroy() {
        unregisterActiveNetworkCallback()
        unregisterStandbyCallback()
        unregisterScreenReceiver()
        scope.cancel()
        closeTunnel()
        pool.shutdownNow()
        // Usługa kończy się także bez shutdown() (zamyka ją system): stan nie może wtedy udawać, że ochrona działa.
        container.adblockRuntime.update { if (it.status == VpnStatus.ERROR) it else it.copy(status = VpnStatus.OFF) }
        super.onDestroy()
    }

    companion object {
        const val UNKNOWN_OWNER = "?"
        private val SYSTEM_UIDS = mapOf(
            0 to R.string.uid_root, 1000 to R.string.uid_android, 1001 to R.string.uid_phone, 1051 to R.string.uid_dns,
            1052 to R.string.uid_netstack, 1073 to R.string.uid_netstack, 1013 to R.string.uid_media, 1041 to R.string.uid_audio, 1002 to R.string.uid_bt,
        )

        private const val TAG = "ShieldVpn"
        /** Domyślne MTU WireGuarda na Androidzie: mieści się w każdej sieci komórkowej. */
        private const val WG_MTU = 1280
        /** Quad9 przez tunel, gdy konfiguracja nie podaje własnego DNS. */
        private val WG_DNS = listOf(byteArrayOf(9, 9, 9, 9), byteArrayOf(149.toByte(), 112, 112, 112))
        private val LAN = listOf("192.168.0.0" to 16, "172.16.0.0" to 12, "10.0.0.0" to 8, "169.254.0.0" to 16, "224.0.0.0" to 4)
        const val V4_CLIENT = "10.111.222.2"
        const val V4_DNS = "10.111.222.1"
        const val V6_CLIENT = "fd00:7a72::2"
        const val V6_DNS = "fd00:7a72::1"
        const val ACTION_STOP = "io.github.jack4b.shield.adblock.STOP"
        /** Powrót bez udziału użytkownika (po zamknięciu procesu, restarcie telefonu); czeka, gdy działa inny VPN. */
        const val ACTION_RESUME = "io.github.jack4b.shield.adblock.RESUME"
        const val ACTION_BANKING_MODE = "io.github.jack4b.shield.adblock.BANKING_MODE"
        const val ACTION_RESUME_BANKING = "io.github.jack4b.shield.adblock.RESUME_BANKING"
        const val ACTION_RESTART_HTTPS = "io.github.jack4b.shield.adblock.RESTART_HTTPS"
        const val EXTRA_MINUTES = "minutes"
        private const val CHANNEL = "adblock_status"
        private const val OLD_CHANNEL = "adblock"
        private const val RESUME_CHANNEL = "adblock_resume"
        private const val ANOMALY_CHANNEL = "dns_anomaly"
        private const val NOTIFICATION_ID = 7_007
        const val RESUME_NOTIFICATION_ID = 7_008
        private const val ANOMALY_NOTIFICATION_ID = 7_009
        private val FALLBACK = listOf(InetAddress.getByAddress(byteArrayOf(9, 9, 9, 9)))

        /** Czy w systemie działa obecnie jakikolwiek aktywny interfejs VPN (inny niż zamknięty tunel Tarczy). */
        fun hasOtherVpn(context: Context): Boolean {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            @Suppress("DEPRECATION")
            return cm.allNetworks.any { n ->
                val caps = cm.getNetworkCapabilities(n)
                // Własny tunel znika z listy z małym opóźnieniem; system podaje właściciela tylko jemu samemu.
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true &&
                    !(Build.VERSION.SDK_INT >= 30 && caps.ownerUid == android.os.Process.myUid())
            }
        }

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ShieldVpnService::class.java))
        }

        fun resume(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ShieldVpnService::class.java).setAction(ACTION_RESUME))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ShieldVpnService::class.java).setAction(ACTION_STOP))
        }

        fun startBankingMode(context: Context, minutes: Int = 5) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ShieldVpnService::class.java)
                    .setAction(ACTION_BANKING_MODE)
                    .putExtra(EXTRA_MINUTES, minutes),
            )
        }

        @Volatile private var activeHttpsProxy: io.github.jack4b.shield.engine.web.LocalHttpsProxy? = null

        fun runHttpsSelfTest(host: String): Result<String> {
            val p = activeHttpsProxy ?: return Result.failure(IllegalStateException("Tarcza HTTPS nie jest jeszcze uruchomiona"))
            return p.selfTest(host)
        }

        fun clearHttpsAutoBypass(runtime: io.github.jack4b.shield.data.adblock.AdblockRuntime) {
            activeHttpsProxy?.clearAutoBypass()
            runtime.update { it.copy(httpsBypassedHosts = emptySet(), httpsBypassedApps = emptySet()) }
        }

        fun restartHttpsProxy(context: Context) {
            runCatching {
                context.startService(Intent(context, ShieldVpnService::class.java).setAction(ACTION_RESTART_HTTPS))
            }
        }

        suspend fun reloadHttpsWebFilter(
            repo: io.github.jack4b.shield.data.adblock.AdblockRepository,
            runtime: io.github.jack4b.shield.data.adblock.AdblockRuntime,
        ) {
            val wf = repo.buildWebFilter()
            activeHttpsProxy?.updateFilter(wf)
            runtime.update {
                it.copy(
                    httpsRulesCount = wf.networkRules + wf.cosmeticRules,
                    httpsNetworkRules = wf.networkRules,
                    httpsCosmeticRules = wf.cosmeticRules,
                    httpsProceduralRules = wf.proceduralRules,
                    httpsScriptletRules = wf.scriptletRules,
                    httpsHtmlScriptRules = wf.htmlScriptRules,
                )
            }
        }

        fun resumeBankingMode(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ShieldVpnService::class.java).setAction(ACTION_RESUME_BANKING),
            )
        }
    }
}

/** Mała pamięć podręczna odpowiedzi (60 s, 2000 wpisów); ID odpowiedzi podmieniane na ID zapytania. */
class DnsCache {
    private data class Entry(val bytes: ByteArray, val expires: Long)
    private val map = object : LinkedHashMap<String, Entry>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > 2_000
    }

    @Synchronized
    fun get(q: DnsQuery): ByteArray? {
        val e = map["${q.type}|${q.name}"] ?: return null
        if (e.expires < System.currentTimeMillis()) return null
        return e.bytes.copyOf().also { it[0] = (q.id ushr 8).toByte(); it[1] = q.id.toByte() }
    }

    @Synchronized
    fun put(q: DnsQuery, bytes: ByteArray, seconds: Int = 60) {
        if (bytes.size < 12 || (bytes[3].toInt() and 0x0F) != 0) return // błędów nie zapamiętujemy
        map["${q.type}|${q.name}"] = Entry(bytes, System.currentTimeMillis() + seconds * 1000L)
    }

    @Synchronized
    fun clear() = map.clear()
}
