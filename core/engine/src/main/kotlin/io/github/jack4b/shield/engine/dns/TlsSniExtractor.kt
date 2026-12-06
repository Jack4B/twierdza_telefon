package io.github.jack4b.shield.engine.dns

/**
 * Bezpieczny, pasywny inspektor nagłówków sieciowych (ZERO MITM, bez certyfikatu CA):
 * - wyciąga nazwę hosta z rozszerzenia TLS Server Name Indication (SNI, TLS 1.0–1.3) w pakiecie ClientHello,
 * - wyciąga nagłówek `Host:` z nieszyfrowanych żądań HTTP/1.x,
 * - wykrywa ruch QUIC (UDP:443) oraz znane adresy IP publicznych serwerów DoH/DoT (omijanie blokera DNS).
 */
object TlsSniExtractor {

    /** Wyciąga nazwę hosta z pakietu TLS ClientHello (extension 0x0000 SNI); null jeśli to nie ClientHello lub brak SNI. */
    fun extractSni(data: ByteArray, length: Int = data.size): String? {
        if (length < 43) return null
        // TLS Record Header: ContentType = Handshake (0x16), LegacyVersion = 0x03 0x00..0x04
        if ((data[0].toInt() and 0xFF) != 0x16) return null
        if ((data[1].toInt() and 0xFF) != 0x03) return null
        val recordLen = u16(data, 3)
        val recordEnd = (5 + recordLen).coerceAtMost(length)
        if (recordEnd < 43) return null

        // Handshake Header: MsgType = ClientHello (0x01)
        if ((data[5].toInt() and 0xFF) != 0x01) return null
        val hsLen = ((data[6].toInt() and 0xFF) shl 16) or u16(data, 7)
        val hsEnd = (9 + hsLen).coerceAtMost(recordEnd)

        // ClientVersion (2) + Random (32)
        var pos = 9 + 2 + 32
        if (pos + 1 > hsEnd) return null

        // Session ID
        val sessionIdLen = data[pos].toInt() and 0xFF
        pos += 1 + sessionIdLen
        if (pos + 2 > hsEnd) return null

        // Cipher Suites
        val cipherLen = u16(data, pos)
        pos += 2 + cipherLen
        if (pos + 1 > hsEnd) return null

        // Compression Methods
        val compLen = data[pos].toInt() and 0xFF
        pos += 1 + compLen
        if (pos + 2 > hsEnd) return null

        // Extensions
        val extTotalLen = u16(data, pos)
        pos += 2
        val extEnd = (pos + extTotalLen).coerceAtMost(hsEnd)

        while (pos + 4 <= extEnd) {
            val extType = u16(data, pos)
            val extLen = u16(data, pos + 2)
            pos += 4
            if (pos + extLen > extEnd) return null
            if (extType == 0x0000) {
                // ServerNameList: length (2), then entries: name_type (1) + name_len (2) + bytes
                var p = pos
                if (p + 2 > pos + extLen) return null
                val listLen = u16(data, p)
                p += 2
                val listEnd = (p + listLen).coerceAtMost(pos + extLen)
                while (p + 3 <= listEnd) {
                    val nameType = data[p].toInt() and 0xFF
                    val nameLen = u16(data, p + 1)
                    p += 3
                    if (p + nameLen > listEnd) return null
                    if (nameType == 0x00 && nameLen in 1..253) {
                        val host = String(data, p, nameLen, Charsets.US_ASCII)
                            .trim().trimEnd('.').lowercase()
                        if (isValidHost(host)) return host
                    }
                    p += nameLen
                }
                return null
            }
            pos += extLen
        }
        return null
    }

    /** Wyciąga nagłówek `Host:` z nieszyfrowanego żądania HTTP/1.x; null jeśli to nie HTTP. */
    fun extractHttpHost(data: ByteArray, length: Int = data.size): String? {
        if (length < 16) return null
        val sample = String(data, 0, length.coerceAtMost(2048), Charsets.ISO_8859_1)
        val firstLineEnd = sample.indexOf('\n')
        if (firstLineEnd <= 0) return null
        val firstLine = sample.substring(0, firstLineEnd)
        if (!HTTP_METHODS.any { firstLine.startsWith(it) }) return null
        for (line in sample.substring(firstLineEnd + 1).lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) break
            if (trimmed.startsWith("Host:", ignoreCase = true)) {
                val raw = trimmed.substring(5).trim()
                val host = raw.substringBefore(':').trimEnd('.').lowercase()
                return host.takeIf(::isValidHost)
            }
        }
        return null
    }

    /** Czy pakiet UDP wygląda na QUIC / HTTP3 (port docelowy 443 i minimalny rozmiar nagłówka QUIC). */
    fun isQuicPacket(destinationPort: Int, payloadLength: Int): Boolean =
        destinationPort == 443 && payloadLength >= 16

    /**
     * Znane publiczne adresy IP serwerów DNS-over-HTTPS / DNS-over-TLS, przez które przeglądarki
     * i SDK potrafią omijać lokalny filtr DNS Tarczy nawet po zablokowaniu domen DoH.
     */
    fun isKnownPublicDohIp(addr: ByteArray): Boolean {
        if (addr.size == 4) {
            val ip = "${addr[0].toInt() and 0xFF}.${addr[1].toInt() and 0xFF}.${addr[2].toInt() and 0xFF}.${addr[3].toInt() and 0xFF}"
            return ip in PUBLIC_DOH_V4
        }
        return false
    }

    private fun isValidHost(host: String): Boolean {
        if (host.isEmpty() || host.length > 253 || '.' !in host) return false
        return host.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' }
    }

    private fun u16(b: ByteArray, off: Int) = ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    private val HTTP_METHODS = listOf("GET ", "POST ", "HEAD ", "PUT ", "DELETE ", "OPTIONS ", "PATCH ")

    private val PUBLIC_DOH_V4 = setOf(
        "1.1.1.1", "1.0.0.1",             // Cloudflare
        "8.8.8.8", "8.8.4.4",             // Google
        "9.9.9.9", "149.112.112.112",     // Quad9
        "94.140.14.14", "94.140.15.15",   // AdGuard
        "94.140.14.140", "94.140.14.141", // AdGuard Unfiltered
        "208.67.222.222", "208.67.220.220", // OpenDNS
        "45.90.28.0", "45.90.30.0",       // NextDNS
    )
}
