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
            else -> if (!running.get()) scope.launch { start() }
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
        runtime.update { it.copy(status = VpnStatus.ON, startedAt = System.currentTimeMillis()) }
        showNotification()
        watchSettings()
    }

    private fun establish(): Boolean {
        val runtime = container.adblockRuntime
        val underlying = underlyingNetworkInfo()
        upstreams = resolveUpstreams(settings.upstream, underlying.first)
        runtime.update { it.copy(privateDnsBypass = underlying.second) }
        val builder = Builder()
            .setSession("Tarcza — bloker reklam")
            .setMtu(1500)
            .addAddress(V4_CLIENT, 32)
            .addRoute(V4_DNS, 32)
            .addDnsServer(V4_DNS)
            .setBlocking(true)
            .setConfigureIntent(openAppIntent())
        runCatching { builder.addAddress(V6_CLIENT, 128).addRoute(V6_DNS, 128).addDnsServer(V6_DNS) }
        // Tarcza sama nie filtruje swoich zapytań (pobieranie list), wybrane aplikacje omijają VPN.
        (settings.excludedApps + packageName).forEach { pkg -> runCatching { builder.addDisallowedApplication(pkg) } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)
        val fd = try {
            builder.establish()
        } catch (e: Exception) {
            Log.w(TAG, "establish", e); null
        }
        if (fd == null) {
            runtime.update { it.copy(status = VpnStatus.ERROR, error = "System nie pozwolił uruchomić VPN — włącz moduł ponownie w Tarczy.") }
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
                    .map { Triple(it.lists, it.userBlocked to it.userAllowed, it.securityFeeds) }
                    .distinctUntilChanged().drop(1)
                    .collect {
                        val f = container.adblockRepository.rebuild()
                        cache.clear()
                        container.adblockRuntime.update { s -> s.copy(blockedDomains = f.blockedCount) }
                    }
            }
            launch {
                container.adblockRepository.settings.collect { settings = it }
            }
            launch {
                container.adblockRepository.settings
                    .map { it.excludedApps to it.upstream }
                    .distinctUntilChanged().drop(1)
                    .collect { restartTunnel() }
            }
            launch { container.adblockRuntime.stopRequests.collect { shutdown() } }
            launch {
                while (isActive) {
                    container.adblockRuntime.publishCounters()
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
        val decision = if (s.isPaused()) null else container.adblockRepository.filter.decide(query.name)
        val blocked = decision?.verdict == DnsVerdict.BLOCK
        if (s.logEnabled) {
            pool.execute {
                runtime.record(QueryLogEntry(System.currentTimeMillis(), query.name, blocked, decision?.reason.orEmpty(), ownerApp(packet)))
            }
        }
        if (blocked) {
            runtime.blocked.incrementAndGet()
            write(output, packet.reply(query.blockedResponse(nxdomain = s.nxdomain)))
            return
        }
        pool.execute {
            val answer = cache.get(query) ?: forward(query.raw)?.also { cache.put(query, it) }
            if (answer != null) write(output, packet.reply(answer))
        }
    }

    private fun forward(payload: ByteArray): ByteArray? {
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

    /** Aplikacja, która zapytała (tylko do dziennika, gdy jest włączony). */
    private fun ownerApp(packet: IpUdpPacket): String? = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val cm = getSystemService(ConnectivityManager::class.java)
        val local = InetSocketAddress(InetAddress.getByAddress(packet.source), packet.sourcePort)
        val remote = InetSocketAddress(InetAddress.getByAddress(packet.destination), packet.destinationPort)
        val uid = cm.getConnectionOwnerUid(OsConstants.IPPROTO_UDP, local, remote)
        if (uid < 0) null else packageManager.getPackagesForUid(uid)?.firstOrNull()?.let { pkg ->
            runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
        }
    }.getOrNull()

    /** DNS sieci pod spodem (nie VPN) + czy działa Prywatny DNS z nazwą serwera (omija filtr). */
    private fun underlyingNetworkInfo(): Pair<List<InetAddress>, Boolean> {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return emptyList<InetAddress>() to false
        @Suppress("DEPRECATION")
        val network = cm.allNetworks.firstOrNull { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@firstOrNull false
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } ?: return emptyList<InetAddress>() to false
        val lp = cm.getLinkProperties(network) ?: return emptyList<InetAddress>() to false
        val strictPrivateDns = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && lp.privateDnsServerName != null
        return lp.dnsServers.filter { it.hostAddress != V4_DNS } to strictPrivateDns
    }

    private fun resolveUpstreams(choice: DnsUpstream, system: List<InetAddress>): List<InetAddress> {
        val chosen = if (choice == DnsUpstream.SYSTEM) system else choice.servers.map(InetAddress::getByName)
        // Najpierw IPv4 (pewniejsze w sieciach komórkowych), potem reszta, na końcu awaryjnie Quad9.
        return (chosen.sortedBy { if (it is Inet4Address) 0 else 1 } + FALLBACK).distinct()
    }

    private fun showNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Bloker reklam", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Stałe powiadomienie, gdy Tarcza filtruje DNS."
            },
        )
        val pause = PendingIntent.getBroadcast(
            this, 1, Intent(this, AdblockActionReceiver::class.java).setAction(AdblockActionReceiver.ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getBroadcast(
            this, 2, Intent(this, AdblockActionReceiver::class.java).setAction(AdblockActionReceiver.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle("Bloker reklam działa")
            .setContentText("Reklamy i trackery są blokowane w aplikacjach i przeglądarkach")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .addAction(0, "Wstrzymaj 5 min", pause)
            .addAction(0, "Wyłącz", stop)
            .build()
        @Suppress("MissingPermission")
        runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, n) }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_ADBLOCK, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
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
        closeTunnel()
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        container.adblockRuntime.update { it.copy(status = VpnStatus.OFF) }
        stopSelf()
    }

    /** Inny VPN przejął tunel albo użytkownik odebrał zgodę w ustawieniach systemu. */
    override fun onRevoke() {
        scope.launch { container.adblockRepository.setEnabled(false) }
        container.adblockRuntime.update { it.copy(error = "Inny VPN przejął połączenie albo odebrano zgodę.") }
        shutdown()
    }

    override fun onDestroy() {
        closeTunnel()
        pool.shutdownNow()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ShieldVpn"
        const val V4_CLIENT = "10.111.222.2"
        const val V4_DNS = "10.111.222.1"
        const val V6_CLIENT = "fd00:7a72::2"
        const val V6_DNS = "fd00:7a72::1"
        const val ACTION_STOP = "io.github.jack4b.shield.adblock.STOP"
        private const val CHANNEL = "adblock"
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
    fun put(q: DnsQuery, bytes: ByteArray) {
        if (bytes.size < 12 || (bytes[3].toInt() and 0x0F) != 0) return // błędów nie zapamiętujemy
        map["${q.type}|${q.name}"] = Entry(bytes, System.currentTimeMillis() + 60_000)
    }

    @Synchronized
    fun clear() = map.clear()
}
