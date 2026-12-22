package io.github.jack4b.shield.engine.wg

import java.net.InetAddress
import java.util.Base64

/** Zakres adresów IP, np. `10.0.0.0/8`. */
class IpRange(val address: ByteArray, val prefix: Int) {
    val ipv6: Boolean get() = address.size == 16
    val isDefault: Boolean get() = prefix == 0

    operator fun contains(ip: ByteArray): Boolean = contains(ip, 0, ip.size)

    fun contains(packet: ByteArray, off: Int, size: Int): Boolean {
        if (size != address.size) return false
        val full = prefix / 8
        for (i in 0 until full) if (packet[off + i] != address[i]) return false
        val rest = prefix % 8
        if (rest == 0) return true
        val mask = 0xFF shl (8 - rest)
        return (packet[off + full].toInt() xor address[full].toInt()) and mask and 0xFF == 0
    }

    /** Adres sieci (bity poza prefiksem wyzerowane) — Android odrzuca trasy z ustawionymi bitami hosta. */
    fun network(): IpRange {
        val a = address.copyOf()
        for (bit in prefix until a.size * 8) a[bit / 8] = (a[bit / 8].toInt() and (0x80 shr (bit % 8)).inv()).toByte()
        return IpRange(a, prefix)
    }

    override fun toString() = "${InetAddress.getByAddress(address).hostAddress}/$prefix"
    override fun equals(other: Any?) = other is IpRange && prefix == other.prefix && address.contentEquals(other.address)
    override fun hashCode() = address.contentHashCode() * 31 + prefix

    companion object {
        fun parse(text: String): IpRange? {
            val t = text.trim()
            val ip = parseIp(t.substringBefore('/')) ?: return null
            val max = ip.size * 8
            val prefix = if ('/' in t) t.substringAfter('/').trim().toIntOrNull() ?: return null else max
            return if (prefix in 0..max) IpRange(ip, prefix) else null
        }

        /** Tylko zapis liczbowy — nigdy zapytanie DNS. */
        fun parseIp(text: String): ByteArray? {
            val t = text.trim().removeSurrounding("[", "]")
            if (':' in t) {
                if (!t.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) return null
                return runCatching { InetAddress.getByName(t).address }.getOrNull()?.takeIf { it.size == 16 }
            }
            val parts = t.split('.')
            if (parts.size != 4) return null
            return ByteArray(4) { i ->
                val p = parts[i]
                if (p.isEmpty() || p.length > 3 || !p.all(Char::isDigit)) return null
                val v = p.toInt()
                if (v > 255) return null
                v.toByte()
            }
        }
    }
}

enum class WgConfigError {
    EMPTY, NO_INTERFACE, NO_PEER, MANY_PEERS, PRIVATE_KEY, PUBLIC_KEY, PRESHARED_KEY, ADDRESS, ALLOWED_IPS, ENDPOINT,

    /** Odmiana protokołu ukrywająca WireGuarda (AmneziaWG) — zwykły klient się z nią nie połączy. */
    AMNEZIA,
}

class WgConfigException(val error: WgConfigError, val value: String? = null) : Exception(error.name)

/** Konfiguracja tunelu z pliku `.conf` (format wg-quick). Nie wypisuje kluczy w `toString()`. */
class WgConfig(
    val privateKey: ByteArray,
    val addresses: List<IpRange>,
    val dns: List<ByteArray>,
    val mtu: Int?,
    val peerPublicKey: ByteArray,
    val presharedKey: ByteArray?,
    val allowedIps: List<IpRange>,
    val endpointHost: String,
    val endpointPort: Int,
    val persistentKeepalive: Int,
) {
    val publicKey: ByteArray by lazy { WgCrypto.publicKey(privateKey) }
    val endpoint: String get() = if (':' in endpointHost) "[$endpointHost]:$endpointPort" else "$endpointHost:$endpointPort"

    /** Cały internet idzie przez tunel (0.0.0.0/0, także zapisane jako dwie połówki). */
    val routesEverything: Boolean
        get() = allowedIps.any { !it.ipv6 && it.isDefault } ||
            (allowedIps.any { it == LOW_HALF } && allowedIps.any { it == HIGH_HALF })

    fun covers(ip: ByteArray): Boolean = allowedIps.any { ip in it }

    /** Czy pakiet IP jest zaadresowany do sieci za serwerem. */
    fun coversDestination(packet: ByteArray, length: Int): Boolean = when (packet[0].toInt() and 0xF0) {
        0x40 -> length >= 20 && allowedIps.any { it.contains(packet, 16, 4) }
        0x60 -> length >= 40 && allowedIps.any { it.contains(packet, 24, 16) }
        else -> false
    }

    /** Adres nadawcy dla pakietów, które Tarcza sama wysyła tunelem (zapytania DNS). */
    fun sourceFor(ipv6: Boolean): ByteArray? = addresses.firstOrNull { it.ipv6 == ipv6 }?.address

    override fun toString() = "WgConfig($endpoint, $allowedIps)"

    companion object {
        private val LOW_HALF = IpRange(ByteArray(4), 1)
        private val HIGH_HALF = IpRange(byteArrayOf(0x80.toByte(), 0, 0, 0), 1)
        private val AMNEZIA_KEYS = setOf("jc", "jmin", "jmax", "s1", "s2", "h1", "h2", "h3", "h4")

        fun parse(text: String): WgConfig {
            if (text.isBlank()) throw WgConfigException(WgConfigError.EMPTY)
            val iface = HashMap<String, MutableList<String>>()
            val peers = ArrayList<HashMap<String, MutableList<String>>>()
            var section: HashMap<String, MutableList<String>>? = null
            var hasInterface = false
            for (raw in text.removePrefix("\uFEFF").lineSequence()) {
                val line = raw.substringBefore('#').trim()
                if (line.isEmpty() || line.startsWith(';')) continue
                when (line.lowercase()) {
                    "[interface]" -> { section = iface; hasInterface = true; continue }
                    "[peer]" -> { section = HashMap<String, MutableList<String>>().also(peers::add); continue }
                }
                if (line.startsWith("[")) { section = null; continue }
                val key = line.substringBefore('=', "").trim().lowercase()
                if (key.isEmpty()) continue
                section?.getOrPut(key) { ArrayList() }?.add(line.substringAfter('=').trim())
            }
            if (!hasInterface) throw WgConfigException(WgConfigError.NO_INTERFACE)
            if (iface.keys.any { it in AMNEZIA_KEYS }) throw WgConfigException(WgConfigError.AMNEZIA)
            if (peers.isEmpty()) throw WgConfigException(WgConfigError.NO_PEER)
            if (peers.size > 1) throw WgConfigException(WgConfigError.MANY_PEERS)
            val peer = peers.single()

            fun items(m: Map<String, List<String>>, k: String) =
                m[k].orEmpty().flatMap { it.split(',') }.map(String::trim).filter(String::isNotEmpty)

            fun ranges(m: Map<String, List<String>>, k: String, err: WgConfigError) =
                items(m, k).map { IpRange.parse(it) ?: throw WgConfigException(err, it) }
                    .ifEmpty { throw WgConfigException(err) }

            val endpoint = peer["endpoint"]?.lastOrNull().orEmpty()
            val host = endpoint.substringBeforeLast(':').removeSurrounding("[", "]")
            val port = endpoint.substringAfterLast(':', "").toIntOrNull()
            val hostOk = host.isNotEmpty() && host.none { it.isWhitespace() || it == '/' || it == '@' }
            if (!hostOk || port == null || port !in 1..65535) throw WgConfigException(WgConfigError.ENDPOINT, endpoint)

            return WgConfig(
                privateKey = key(iface["privatekey"]?.lastOrNull(), WgConfigError.PRIVATE_KEY),
                addresses = ranges(iface, "address", WgConfigError.ADDRESS),
                // Nazwy w DNS to domeny wyszukiwania, nie serwery.
                dns = items(iface, "dns").mapNotNull(IpRange::parseIp),
                mtu = iface["mtu"]?.lastOrNull()?.toIntOrNull()?.takeIf { it in 576..1500 },
                peerPublicKey = key(peer["publickey"]?.lastOrNull(), WgConfigError.PUBLIC_KEY),
                presharedKey = peer["presharedkey"]?.lastOrNull()?.let { key(it, WgConfigError.PRESHARED_KEY) },
                allowedIps = ranges(peer, "allowedips", WgConfigError.ALLOWED_IPS).map(IpRange::network),
                endpointHost = host,
                endpointPort = port,
                persistentKeepalive = peer["persistentkeepalive"]?.lastOrNull()?.toIntOrNull()?.takeIf { it in 1..65535 } ?: 0,
            )
        }

        private fun key(text: String?, error: WgConfigError): ByteArray =
            text?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
                ?.takeIf { it.size == WgCrypto.KEY && it.any { b -> b != 0.toByte() } }
                ?: throw WgConfigException(error)
    }
}
