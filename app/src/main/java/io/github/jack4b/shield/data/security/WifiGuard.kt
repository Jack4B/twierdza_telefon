package io.github.jack4b.shield.data.security

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.adblock.AdblockSettings
import io.github.jack4b.shield.data.adblock.WifiAlertKind
import io.github.jack4b.shield.data.adblock.WifiSecurityAlert
import io.github.jack4b.shield.feature.adblock.AdblockActionReceiver
import java.net.InetAddress

/**
 * Public Hotspot Guard — wykrywa otwarte/niezabezpieczone sieci Wi-Fi (OPEN/WEP/Captive Portal)
 * oraz podejrzany/podmieniony serwer DNS w sieci Wi-Fi. Działa lokalnie bez uprawnień lokalizacji.
 */
object WifiGuard {

    private const val CHANNEL = "wifi_guard"
    private const val NOTIF_ID = 41_200

    @Volatile private var lastAlertSignature: String? = null

    data class NetworkSnapshot(
        val isWifi: Boolean,
        val isCellular: Boolean,
        val alert: WifiSecurityAlert?,
        val dnsServers: List<InetAddress>,
        val strictPrivateDns: Boolean,
        val hasGlobalIpv6: Boolean = false,
        val wifiId: String? = null,
    )

    fun inspect(context: Context, settings: AdblockSettings, virtualV4Dns: String): NetworkSnapshot {
        val cm = context.getSystemService(ConnectivityManager::class.java)
            ?: return NetworkSnapshot(false, false, null, emptyList(), false, false, null)
        @Suppress("DEPRECATION")
        val candidates = cm.allNetworks.mapNotNull { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@mapNotNull null
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@mapNotNull null
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return@mapNotNull null
            n to caps
        }
        if (candidates.isEmpty()) return NetworkSnapshot(false, false, null, emptyList(), false, false, null)

        // Na wielu telefonach (np. z „Dane mobilne zawsze aktywne”) Wi-Fi i LTE/5G istnieją jednocześnie —
        // wybieramy rzeczywistą sieć główną (Wi-Fi / Ethernet ma priorytet nad LTE/5G), aby zapora „Tylko Wi-Fi”
        // nigdy nie zablokowała aplikacji podczas połączenia z Wi-Fi.
        val (underlying, caps) = candidates.maxBy { (_, c) ->
            val validated = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val portal = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
            when {
                c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && (validated || portal) -> 50
                c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) && validated -> 45
                c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 40
                c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 35
                c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && validated -> 20
                c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 10
                else -> 5
            }
        }

        val lp = cm.getLinkProperties(underlying)
        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val isCellular = !isWifi && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) &&
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val dnsServers = lp?.dnsServers?.filter { it.hostAddress != virtualV4Dns }.orEmpty()
        val strictPrivateDns = lp?.privateDnsServerName != null
        val hasIpv6Addr = lp?.linkAddresses?.any { isGlobalUnicastIpv6(it.address) } == true
        val hasIpv6DefaultRoute = lp?.routes?.any { r ->
            r.isDefaultRoute && r.destination.address is java.net.Inet6Address
        } == true
        val hasGlobalIpv6 = hasIpv6Addr && hasIpv6DefaultRoute

        val wifiId = if (isWifi) identifyWifi(caps, lp, dnsServers) else null
        val alert = if (isWifi) {
            detectWifiAlert(caps, dnsServers, settings, wifiId)
        } else {
            null
        }
        return NetworkSnapshot(isWifi, isCellular, alert, dnsServers, strictPrivateDns, hasGlobalIpv6, wifiId)
    }

    /**
     * Prawdziwy publiczny adres IPv6 (Global Unicast `2000::/3`).
     * Odrzuca adresy lokalne ULA (`fc00::/7`, np. `fd00::...` z domowych routerów OpenWrt/ASUS/FRITZ!Box bez
     * internetu IPv6), link-local (`fe80::/10`), loopback i multicast.
     */
    internal fun isGlobalUnicastIpv6(a: InetAddress): Boolean {
        if (a !is java.net.Inet6Address) return false
        if (a.isLinkLocalAddress || a.isLoopbackAddress || a.isSiteLocalAddress || a.isAnyLocalAddress || a.isMulticastAddress) {
            return false
        }
        val b = a.address
        return b.size == 16 && (b[0].toInt() and 0xE0) == 0x20
    }

    /**
     * Tworzy czytelny identyfikator sieci Wi-Fi bez uprawnienia lokalizacji:
     * - SSID, jeśli system go udostępnia (i nie jest `<unknown ssid>`),
     * - w przeciwnym razie podpis bramy domyślnej lub lokalnego DNS (np. `Wi-Fi 192.168.1.1`).
     */
    internal fun identifyWifi(
        caps: NetworkCapabilities,
        lp: android.net.LinkProperties?,
        dnsServers: List<InetAddress>,
    ): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val rawSsid = (caps.transportInfo as? WifiInfo)?.ssid?.trim()?.removeSurrounding("\"")
            if (!rawSsid.isNullOrBlank() && !rawSsid.equals("<unknown ssid>", ignoreCase = true) && rawSsid != "0x") {
                return rawSsid
            }
        }
        val gw = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway != null }?.gateway?.hostAddress
        if (!gw.isNullOrBlank() && gw != "0.0.0.0" && gw != "::") {
            return "Wi-Fi $gw"
        }
        val firstDns = dnsServers.firstOrNull()?.hostAddress
        if (!firstDns.isNullOrBlank()) return "Wi-Fi $firstDns"
        return null
    }

    internal fun detectWifiAlert(
        caps: NetworkCapabilities,
        dnsServers: List<InetAddress>,
        settings: AdblockSettings,
        wifiId: String? = null,
    ): WifiSecurityAlert? {
        if (wifiId != null && wifiId in settings.trustedWifiNetworks) return null
        val netId = wifiId.orEmpty()
        // 1. Otwarte lub przestarzałe (WEP) Wi-Fi na Android 12+ bez uprawnienia lokalizacji.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val wifiInfo = caps.transportInfo as? WifiInfo
            val sec = wifiInfo?.currentSecurityType
            if (sec == WifiInfo.SECURITY_TYPE_OPEN || sec == WifiInfo.SECURITY_TYPE_WEP) {
                val label = if (sec == WifiInfo.SECURITY_TYPE_WEP) "WEP" else "OPEN"
                return WifiSecurityAlert(WifiAlertKind.OPEN_WIFI, label, netId)
            }
        }
        // 2. Publiczny hotspot z portalem logowania (captive portal — lotniska, hotele, kawiarnie).
        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
            return WifiSecurityAlert(WifiAlertKind.CAPTIVE_PORTAL, "Captive Portal", netId)
        }
        // 3. Podejrzany / nieszyfrowany DNS: gdy DoH jest wyłączone i sieć podaje zewnętrzny nieznany DNS (poza routerem i zaufanymi resolverami).
        if (settings.dohUrl == null) {
            val suspect = dnsServers.firstOrNull { addr ->
                val ip = addr.hostAddress.orEmpty()
                !addr.isSiteLocalAddress && !addr.isLoopbackAddress && !addr.isLinkLocalAddress && ip !in TRUSTED_PUBLIC_DNS
            }
            if (suspect != null) {
                return WifiSecurityAlert(WifiAlertKind.SUSPICIOUS_DNS, suspect.hostAddress.orEmpty(), netId)
            }
        }
        return null
    }

    fun maybeNotify(context: Context, alert: WifiSecurityAlert?, enabled: Boolean) {
        if (!enabled || alert == null) {
            lastAlertSignature = null
            return
        }
        val sig = "${alert.kind}:${alert.detail}"
        if (sig == lastAlertSignature) return
        lastAlertSignature = sig

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.ch_wifi_guard), NotificationManager.IMPORTANCE_HIGH).apply {
                description = context.getString(R.string.ch_wifi_guard_desc)
            },
        )
        val title = when (alert.kind) {
            WifiAlertKind.OPEN_WIFI -> context.getString(R.string.wg_alert_open_title)
            WifiAlertKind.CAPTIVE_PORTAL -> context.getString(R.string.wg_alert_portal_title)
            WifiAlertKind.SUSPICIOUS_DNS -> context.getString(R.string.wg_alert_dns_title)
        }
        val text = when (alert.kind) {
            WifiAlertKind.OPEN_WIFI -> context.getString(R.string.wg_alert_open_text)
            WifiAlertKind.CAPTIVE_PORTAL -> context.getString(R.string.wg_alert_portal_text)
            WifiAlertKind.SUSPICIOUS_DNS -> context.getString(R.string.wg_alert_dns_text, alert.detail)
        }
        val open = PendingIntent.getActivity(
            context, NOTIF_ID,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_ADBLOCK, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val travel = PendingIntent.getBroadcast(
            context, NOTIF_ID + 1,
            Intent(context, AdblockActionReceiver::class.java)
                .setAction(AdblockActionReceiver.ACTION_ENABLE_TRAVEL_PROFILE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(
            NOTIF_ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_shield)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .addAction(0, context.getString(R.string.prof_travel), travel)
                .setAutoCancel(true)
                .build(),
        )
    }

    private val TRUSTED_PUBLIC_DNS = setOf(
        "9.9.9.9", "149.112.112.112", "9.9.9.10", "9.9.9.11",
        "1.1.1.1", "1.0.0.1", "1.1.1.2", "1.1.1.3",
        "8.8.8.8", "8.8.4.4",
        "94.140.14.14", "94.140.15.15", "94.140.14.140", "94.140.14.141",
        "208.67.222.222", "208.67.220.220",
        "194.242.2.2", "194.242.2.3",
    )
}
