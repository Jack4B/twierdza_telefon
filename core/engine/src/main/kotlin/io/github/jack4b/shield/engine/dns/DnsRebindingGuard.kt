package io.github.jack4b.shield.engine.dns

/**
 * Ochrona przed atakami DNS Rebinding: wykrywa odpowiedzi DNS dla publicznych domen, które wskazują
 * na adresy sieci lokalnej (192.168.x.x, 10.x.x.x, 172.16-31.x.x, 127.x.x.x, 169.254.x.x, ::1, fc00::/7, fe80::/10).
 * Chroni domowy router i urządzenia IoT przed przejęciem ze złośliwych stron WWW.
 *
 * Celowo NIE blokuje:
 * - domen lokalnych/intranetowych (.local, .lan, .home, .home.arpa, .arpa, .internal, fritz.box, jednoczłonowych nazw),
 * - adresów 0.0.0.0 i :: (standardowa odpowiedź sinkhole zwracana przez serwery DNS z własnym filtrem, np. Quad9).
 */
object DnsRebindingGuard {

    private val LOCAL_SUFFIXES = listOf(
        ".local",
        ".lan",
        ".home",
        ".home.arpa",
        ".arpa",
        ".internal",
        ".intranet",
        ".corp",
        ".localdomain",
        ".private",
        ".fritz.box",
        ".router",
        ".routerlogin.net",
        ".routerlogin.com",
        ".tplinkwifi.net",
        ".tplinkrepeater.net",
        ".asusrouter.com",
        ".myfritz.net",
        ".dlinkrouter.local",
        ".miwifi.com",
    )

    /**
     * Nazwy, które celowo wskazują na adres prywatny. Windows sprawdza nią połączenie z internetem i oczekuje
     * fd3e:4f5a:5b81::1 — zablokowana sprawia, że system pokazuje „Brak internetu” w sieci IPv6.
     */
    private val EXPECTED_PRIVATE = setOf("dns.msftncsi.com")

    /** Czy nazwa hosta jest publiczną domeną internetową (a nie nazwą sieci lokalnej/routera). */
    fun isPublicDomain(host: String): Boolean {
        val h = host.trim().trimEnd('.').lowercase()
        if (h.isEmpty() || '.' !in h) return false
        if (h in EXPECTED_PRIVATE) return false
        if (h == "localhost" || h.endsWith(".localhost")) return false
        return LOCAL_SUFFIXES.none { h.endsWith(it) || h == it.removePrefix(".") }
    }

    /**
     * Sprawdza, czy surowy adres IPv4 (4 bajty) lub IPv6 (16 bajtów) jest prywatny, pętli zwrotnej
     * albo link-local. Zwraca false dla 0.0.0.0 i :: (sinkhole blokera).
     */
    fun isPrivateOrLoopback(ip: ByteArray): Boolean = when (ip.size) {
        4 -> isPrivateV4(ip)
        16 -> isPrivateV6(ip)
        else -> false
    }

    private fun isPrivateV4(b: ByteArray): Boolean {
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        val b2 = b[2].toInt() and 0xFF
        val b3 = b[3].toInt() and 0xFF
        if (b0 == 0 && b1 == 0 && b2 == 0 && b3 == 0) return false // sinkhole 0.0.0.0
        return when {
            b0 == 127 -> true // 127.0.0.0/8 loopback
            b0 == 10 -> true // 10.0.0.0/8 RFC 1918
            b0 == 172 && b1 in 16..31 -> true // 172.16.0.0/12 RFC 1918
            b0 == 192 && b1 == 168 -> true // 192.168.0.0/16 RFC 1918
            b0 == 169 && b1 == 254 -> true // 169.254.0.0/16 link-local / cloud metadata
            b0 == 0 -> true // 0.0.0.0/8 (poza 0.0.0.0)
            else -> false
        }
    }

    private fun isPrivateV6(b: ByteArray): Boolean {
        // :: (all zeros) = sinkhole → nie jest rebindingiem.
        if (b.all { it == 0.toByte() }) return false
        // ::1 loopback
        if ((0..14).all { b[it] == 0.toByte() } && b[15] == 1.toByte()) return true
        // IPv4-mapped IPv6 ::ffff:a.b.c.d
        if ((0..9).all { b[it] == 0.toByte() } && b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()) {
            return isPrivateV4(b.copyOfRange(12, 16))
        }
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        // fc00::/7 Unique Local Address (fc00..fdff)
        if ((b0 and 0xFE) == 0xFC) return true
        // fe80::/10 Link-Local (fe80..febf)
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true
        return false
    }

    /**
     * Sprawdza odpowiedź DNS dla [host]. Jeśli [host] jest domeną publiczną, a którykolwiek rekord A/AAAA
     * wskazuje na adres lokalny/prywatny — zwraca sformatowany adres IP (np. "192.168.1.1"), inaczej null.
     */
    fun findReboundAddress(host: String, dnsAnswer: ByteArray): String? {
        if (!isPublicDomain(host)) return null
        val bad = DnsResponse.extractAddresses(dnsAnswer).firstOrNull(::isPrivateOrLoopback) ?: return null
        return formatIp(bad)
    }

    fun formatIp(ip: ByteArray): String = when (ip.size) {
        4 -> "${ip[0].toInt() and 0xFF}.${ip[1].toInt() and 0xFF}.${ip[2].toInt() and 0xFF}.${ip[3].toInt() and 0xFF}"
        16 -> {
            if ((0..14).all { ip[it] == 0.toByte() } && ip[15] == 1.toByte()) return "::1"
            (0 until 16 step 2).joinToString(":") { i ->
                val v = ((ip[i].toInt() and 0xFF) shl 8) or (ip[i + 1].toInt() and 0xFF)
                v.toString(16)
            }
        }
        else -> ""
    }
}
