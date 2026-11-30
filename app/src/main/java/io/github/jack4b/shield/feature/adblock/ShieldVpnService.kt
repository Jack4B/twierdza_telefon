package io.github.jack4b.shield.feature.adblock

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.DnsUpstream
import io.github.jack4b.shield.data.adblock.DohClient
import io.github.jack4b.shield.data.adblock.QueryLogEntry
import io.github.jack4b.shield.data.adblock.VpnStatus
import io.github.jack4b.shield.engine.dns.DnsQuery
import io.github.jack4b.shield.engine.dns.DnsVerdict
import io.github.jack4b.shield.engine.dns.IpUdpPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Bloker reklam: VPN „tylko DNS”. Do tunelu trafiają wyłącznie zapytania do wirtualnego serwera DNS
 * Tarczy — reszta ruchu omija VPN (bez wpływu na prędkość i baterię, bez podsłuchu HTTPS).
 * Zablokowane domeny dostają 0.0.0.0 / :: (albo NXDOMAIN), dozwolone idą do wybranego serwera DNS.
 */
class ShieldVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tun: ParcelFileDescriptor? = null
    private var reader: Thread? = null
    private val running = AtomicBoolean(false)
    private val pool = Executors.newFixedThreadPool(12)
    private val cache = DnsCache()
    @Volatile private var settings = AdblockSettings()
    @Volatile private var upstreams: List<InetAddress> = emptyList()
    private var watchers: Job? = null

    private val container get() = applicationContext.appContainer

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                scope.launch { container.adblockRepository.setEnabled(false) }
                shutdown()
                return START_NOT_STICKY
            }
            else -> if (!running.get()) {
                // Od razu powiadomienie pierwszoplanowe (start z widżetu/kafelka przez startForegroundService).
                runCatching { showNotification(initial = true) }
                scope.launch { start() }
            }
        }
        return START_STICKY
    }

    private suspend fun start() {
        val runtime = container.adblockRuntime
        runtime.update { it.copy(status = VpnStatus.STARTING, error = null) }
        settings = container.adblockRepository.current()
        container.adblockRepository.setEnabled(true)
        val filter = container.adblockRepository.rebuild(settings)
        runtime.update { it.copy(blockedDomains = filter.blockedCount) }
        if (!establish()) return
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
        runCatching { io.github.jack4b.shield.feature.widget.ShieldWidget.update(applicationContext) }
        watchSettings()
    }

    private fun establish(): Boolean {
        val runtime = container.adblockRuntime
        val underlying = underlyingNetworkInfo()
        upstreams = resolveUpstreams(settings.upstream, underlying.first)
        runtime.update { it.copy(privateDnsBypass = underlying.second) }
        val builder = Builder()
            .setSession(getString(R.string.vpn_session))
            .setMtu(1500)
            .addAddress(V4_CLIENT, 32)
            .addRoute(V4_DNS, 32)
            .addDnsServer(V4_DNS)
            .setBlocking(true)
            .setConfigureIntent(openAppIntent(log = false))
        if (settings.ipv6) runCatching { builder.addAddress(V6_CLIENT, 128).addRoute(V6_DNS, 128).addDnsServer(V6_DNS) }
        // Tarcza sama nie filtruje swoich zapytań (pobieranie list), wybrane aplikacje omijają VPN.
        (settings.effectiveExcluded() + packageName).forEach { pkg -> runCatching { builder.addDisallowedApplication(pkg) } }
        builder.setMetered(false)
        val fd = try {
            builder.establish()
        } catch (e: Exception) {
            Log.w(TAG, "establish", e); null
        }
        if (fd == null) {
            runtime.update { it.copy(status = VpnStatus.ERROR, error = getString(R.string.vpn_err_denied)) }
            stopSelf()
            return false
        }
        tun = fd
        running.set(true)
        reader = Thread({ loop(fd) }, "tarcza-dns").also { it.start() }
        return true
    }

    /** Zmiany ustawień: reguły → przebudowa filtra; aplikacje / serwer DNS → ponowne zestawienie tunelu. */
    private fun watchSettings() {
        watchers?.cancel()
        watchers = scope.launch {
            launch {
                container.adblockRepository.settings
                    .map { listOf(it.lists, it.userBlocked, it.userAllowed, it.securityFeeds, it.blockBrowserDoh, it.customLists, it.neededCategories) }
                    .distinctUntilChanged().drop(1)
                    .collect {
                        container.adblockRepository.ensureCategoryLists(container.adblockRepository.current())
                        val f = container.adblockRepository.rebuild()
                        refreshSchedules()
                        cache.clear()
                        container.adblockRuntime.update { s -> s.copy(blockedDomains = f.blockedCount) }
                    }
            }
            launch {
                container.adblockRepository.settings.collect { settings = it }
            }
            launch {
                container.adblockRepository.settings
                    .map { Triple(it.effectiveExcluded(), it.upstream, it.ipv6) }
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
            launch { container.adblockRuntime.stopRequests.collect { shutdown() } }
            launch {
                var tick = 0
                while (isActive) {
                    container.adblockRuntime.publishCounters()
                    container.adblockRuntime.publishDay()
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

    private fun restartTunnel() {
        closeTunnel()
        cache.clear()
        settings = settings.copy() // bieżące
        if (establish()) container.adblockRuntime.update { it.copy(status = VpnStatus.ON) }
    }

    private fun loop(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buf = ByteArray(32_767)
        while (running.get()) {
            val n = try {
                input.read(buf)
            } catch (_: Exception) {
                break
            }
            if (n <= 0) continue
            val packet = IpUdpPacket.parse(buf, n) ?: continue
            if (packet.destinationPort != 53) continue
            val query = DnsQuery.parse(packet.payload) ?: continue
            handle(packet, query, output)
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
        // zamyka gniazdo i Android nie zna już aplikacji (wcześniej dlatego było dużo „Nieznanej aplikacji”).
        val blockedApps = s.effectiveBlockedApps()
        val quiet = if (s.isPaused()) emptyList() else quietRules
        val needOwner = blockedApps.isNotEmpty() || quiet.isNotEmpty() || s.logEnabled || s.statsEnabled || s.appAllowed.isNotEmpty()
        val owner = if (needOwner) ownerApp(packet) else null
        // Aplikacja bez internetu (na stałe albo w cichych godzinach): każde zapytanie → „domena nie istnieje”.
        val cutReason = when {
            owner == null -> null
            owner.pkg in blockedApps -> getString(R.string.vpn_reason_no_internet)
            else -> quiet.firstOrNull { it.cuts(owner.pkg, owner.system) }?.let { getString(R.string.vpn_reason_quiet, it.name) }
        }
        if (owner != null && cutReason != null) {
            runtime.count(true)
            runtime.blocked.incrementAndGet()
            if (s.logEnabled) runtime.record(QueryLogEntry(System.currentTimeMillis(), query.name, true, cutReason, owner.label, owner.pkg))
            if (s.statsEnabled) runtime.appStats.record(owner.pkg, owner.label, query.name)
            runtime.domainCounter.record(query.name)
            write(output, packet.reply(query.blockedResponse(nxdomain = true)))
            return
        }
        // Tryb rodzinny: bezpieczne wyszukiwanie — Google/Bing/YouTube dostają adres wersji z filtrem treści.
        if (s.family.enabled && s.family.safeSearch) {
            io.github.jack4b.shield.engine.dns.SafeSearch.target(query.name)?.let { t ->
                write(output, packet.reply(query.addressResponse(t.v4, t.v6)))
                return
            }
        }
        val decision = decide(query.name, s, owner?.pkg)
        val blocked = decision?.verdict == DnsVerdict.BLOCK
        runtime.count(blocked)
        if (blocked) runtime.domainCounter.record(decision?.reason?.takeIf { it.isNotBlank() && ' ' !in it } ?: query.name)
        val wantStats = blocked && s.statsEnabled
        if (s.logEnabled || wantStats) {
            pool.execute {
                if (s.logEnabled) runtime.record(QueryLogEntry(System.currentTimeMillis(), query.name, blocked, decision?.reason.orEmpty(), owner?.label, owner?.pkg))
                if (wantStats) runtime.appStats.record(owner?.pkg ?: UNKNOWN_OWNER, owner?.label ?: getString(R.string.unknown_app), decision?.reason?.takeIf { it.isNotBlank() && ' ' !in it } ?: query.name)
            }
        }
        if (blocked) {
            runtime.blocked.incrementAndGet()
            write(output, packet.reply(query.blockedResponse(nxdomain = s.nxdomain)))
            return
        }
        pool.execute {
            val ttl = settings.cacheSeconds
            val answer = (if (ttl > 0) cache.get(query) else null) ?: forward(query.raw)?.also { if (ttl > 0) cache.put(query, it, ttl) }
            if (answer != null) write(output, packet.reply(answer))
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
     * Kolejność: tryb rodzinny (działa też przy wstrzymaniu) > wstrzymanie > Twoje „zezwól” > harmonogram > listy.
     */
    private fun decide(name: String, s: AdblockSettings, pkg: String? = null): io.github.jack4b.shield.engine.dns.DnsDecision? {
        if (s.family.enabled) {
            val sets = container.adblockRepository.categorySets
            s.family.categories.firstOrNull { sets[it]?.matches(name) == true }?.let {
                return io.github.jack4b.shield.engine.dns.DnsDecision(DnsVerdict.BLOCK, getString(R.string.vpn_family_reason, getString(it.label)))
            }
        }
        if (s.isPaused()) return null
        // Zezwolenie tylko w tej aplikacji (np. twimg.com dla X) — reszta telefonu dalej blokuje.
        if (s.isAllowedInApp(pkg, name)) return io.github.jack4b.shield.engine.dns.DnsDecision(DnsVerdict.ALLOW, getString(R.string.vpn_app_allowed))
        val d = container.adblockRepository.filter.decide(name)
        if (d.verdict == DnsVerdict.ALLOW && !d.reason.startsWith("Twoja lista dozwolonych")) {
            activeRules.firstOrNull { (_, sets) -> sets.any { it.matches(name) } }?.let { (ruleName, _) ->
                return io.github.jack4b.shield.engine.dns.DnsDecision(DnsVerdict.BLOCK, "Harmonogram: $ruleName")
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

    private fun forward(payload: ByteArray): ByteArray? {
        // DNS przez HTTPS (RFC 8484), jeśli wybrano serwer z DoH; przy błędzie — zwykły UDP.
        val s = settings
        val doh = s.dohUrl
        if (doh != null && System.currentTimeMillis() > dohBackoffUntil) {
            DohClient.query(doh, payload)?.let { return it }
            // DoH nie działa (sieć firmowa, portal Wi-Fi) — przez 5 min od razu zwykły DNS, bez czekania na limit czasu.
            dohBackoffUntil = System.currentTimeMillis() + 5 * 60_000
        }
        return udpForward(payload)
    }

    @Volatile private var dohBackoffUntil = 0L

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

    private data class Owner(val pkg: String, val label: String, val system: Boolean)

    private val ownerCache = java.util.concurrent.ConcurrentHashMap<Int, Owner>()

    /** Aplikacja, która zapytała — do blokady aplikacji, cichych godzin, dziennika i raportu. */
    private fun ownerApp(packet: IpUdpPacket): Owner? = runCatching {
        val cm = getSystemService(ConnectivityManager::class.java)
        val local = InetSocketAddress(InetAddress.getByAddress(packet.source), packet.sourcePort)
        val remote = InetSocketAddress(InetAddress.getByAddress(packet.destination), packet.destinationPort)
        val uid = cm.getConnectionOwnerUid(OsConstants.IPPROTO_UDP, local, remote)
        if (uid < 0) return null
        val pkgs = packageManager.getPackagesForUid(uid).orEmpty()
        // Kilka pakietów z jednym UID: preferuj zablokowany, żeby blokada działała.
        val preferred = pkgs.firstOrNull { it in settings.blockedApps }
        if (preferred != null) return describe(uid, preferred, pkgs.size)
        ownerCache.getOrPut(uid) { pkgs.firstOrNull()?.let { describe(uid, it, pkgs.size) } ?: systemOwner(uid) }
    }.getOrNull()

    private fun describe(uid: Int, pkg: String, shared: Int): Owner {
        val info = runCatching { packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
        val label = info?.let { packageManager.getApplicationLabel(it).toString() } ?: pkg
        val system = info != null && info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
        // Wspólny UID (np. system Androida = wiele pakietów) — jeden wpis „System Android”.
        return if (shared > 1 && uid % 100_000 < android.os.Process.FIRST_APPLICATION_UID) {
            Owner("uid:${uid % 100_000}", SYSTEM_UIDS[uid % 100_000]?.let(::getString) ?: getString(R.string.uid_android), true)
        } else {
            Owner(pkg, label, system || uid % 100_000 < android.os.Process.FIRST_APPLICATION_UID)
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
        val today = container.adblockRuntime.today.value
        val paused = s.isPaused()
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        val schedules = container.adblockRuntime.activeSchedules.value
        val title = when {
            paused -> getString(R.string.vpn_title_paused, time.format(java.util.Date(s.pausedUntil)))
            schedules.isNotEmpty() -> getString(R.string.vpn_title_on) + " · " + schedules.joinToString()
            s.family.enabled -> getString(R.string.vpn_title_on) + " · " + getString(R.string.vpn_title_family)
            else -> getString(R.string.vpn_title_on)
        }
        val lifetime = container.adblockLifetime.state.value.blocked
        val text = (if (s.notificationStats) getString(R.string.vpn_text_stats, fmt(today.blockedSum), fmt(today.totalSum)) else getString(R.string.vpn_text_plain)) +
            (if (s.notificationStats && lifetime > 0) " · " + getString(R.string.vpn_text_lifetime, fmtLong(lifetime)) else "") +
            (s.tempExcluded.count { it.value > System.currentTimeMillis() }.takeIf { it > 0 }?.let { " · " + getString(R.string.vpn_text_temp, it) } ?: "")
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
        // Tryb rodzinny z PIN-em: z powiadomienia nie da się wstrzymać ani wyłączyć.
        if (!s.family.locked) {
            if (paused) builder.addAction(0, getString(R.string.action_resume), broadcast(AdblockActionReceiver.ACTION_RESUME, 3))
            else builder.addAction(0, getString(R.string.ab_9), broadcast(AdblockActionReceiver.ACTION_PAUSE, 1))
        }
        builder.addAction(0, getString(R.string.net_tab_log), openAppIntent(log = true))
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
        runCatching { tun?.close() }
        tun = null
        reader?.interrupt()
        reader = null
    }

    private fun shutdown() {
        watchers?.cancel()
        saveDayStats()
        runCatching { saveDayReport() }
        closeTunnel()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        container.adblockRuntime.update { it.copy(status = VpnStatus.OFF) }
        runCatching { io.github.jack4b.shield.feature.widget.ShieldWidget.update(applicationContext) }
        stopSelf()
    }

    /** Inny VPN przejął tunel albo użytkownik odebrał zgodę w ustawieniach systemu. */
    override fun onRevoke() {
        scope.launch { container.adblockRepository.setEnabled(false) }
        container.adblockRuntime.update { it.copy(error = getString(R.string.vpn_err_revoked)) }
        shutdown()
    }

    override fun onDestroy() {
        closeTunnel()
        pool.shutdownNow()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val UNKNOWN_OWNER = "?"
        private val SYSTEM_UIDS = mapOf(
            0 to R.string.uid_root, 1000 to R.string.uid_android, 1001 to R.string.uid_phone, 1051 to R.string.uid_dns,
            1052 to R.string.uid_netstack, 1073 to R.string.uid_netstack, 1013 to R.string.uid_media, 1041 to R.string.uid_audio, 1002 to R.string.uid_bt,
        )

        private const val TAG = "ShieldVpn"
        const val V4_CLIENT = "10.111.222.2"
        const val V4_DNS = "10.111.222.1"
        const val V6_CLIENT = "fd00:7a72::2"
        const val V6_DNS = "fd00:7a72::1"
        const val ACTION_STOP = "io.github.jack4b.shield.adblock.STOP"
        private const val CHANNEL = "adblock_status"
        private const val OLD_CHANNEL = "adblock"
        private const val NOTIFICATION_ID = 7_007
        private val FALLBACK = listOf(InetAddress.getByAddress(byteArrayOf(9, 9, 9, 9)))

        fun start(context: Context) {
            context.startService(Intent(context, ShieldVpnService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ShieldVpnService::class.java).setAction(ACTION_STOP))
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
