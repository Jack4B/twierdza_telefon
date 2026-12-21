package io.github.jack4b.shield.engine.dns

/**
 * Pakiet IP (v4/v6) + UDP z tunelu VPN. Obsługujemy tylko to, co potrzebne do DNS:
 * IPv4 bez opcji poza IHL, IPv6 bez nagłówków rozszerzeń, UDP.
 */
class IpUdpPacket private constructor(
    val ipv6: Boolean,
    val source: ByteArray,
    val destination: ByteArray,
    val sourcePort: Int,
    val destinationPort: Int,
    val payload: ByteArray,
) {
    /** Odpowiedź do nadawcy: zamienione adresy i porty, nowy ładunek. */
    fun reply(payload: ByteArray): ByteArray = build(ipv6, destination, source, destinationPort, sourcePort, payload)

    companion object {
        private const val UDP = 17

        fun parse(packet: ByteArray, length: Int = packet.size): IpUdpPacket? {
            if (length < 1) return null
            return when (packet[0].toInt() ushr 4) {
                4 -> parse4(packet, length)
                6 -> parse6(packet, length)
                else -> null
            }
        }

        private fun parse4(p: ByteArray, len: Int): IpUdpPacket? {
            if (len < 28) return null
            val ihl = (p[0].toInt() and 0x0F) * 4
            if (ihl < 20 || len < ihl + 8) return null
            if (p[9].toInt() and 0xFF != UDP) return null
            val total = u16(p, 2).coerceAtMost(len)
            val udpLen = u16(p, ihl + 4)
            val payloadEnd = (ihl + udpLen).coerceAtMost(total)
            if (payloadEnd < ihl + 8) return null
            return IpUdpPacket(
                false, p.copyOfRange(12, 16), p.copyOfRange(16, 20),
                u16(p, ihl), u16(p, ihl + 2), p.copyOfRange(ihl + 8, payloadEnd),
            )
        }

        private fun parse6(p: ByteArray, len: Int): IpUdpPacket? {
            if (len < 48) return null
            if (p[6].toInt() and 0xFF != UDP) return null
            val udpLen = u16(p, 44)
            val payloadEnd = (40 + udpLen).coerceAtMost(len)
            if (payloadEnd < 48) return null
            return IpUdpPacket(
                true, p.copyOfRange(8, 24), p.copyOfRange(24, 40),
                u16(p, 40), u16(p, 42), p.copyOfRange(48, payloadEnd),
            )
        }

        fun build(ipv6: Boolean, src: ByteArray, dst: ByteArray, srcPort: Int, dstPort: Int, payload: ByteArray): ByteArray {
            val udpLen = 8 + payload.size
            return if (!ipv6) {
                val out = ByteArray(20 + udpLen)
                out[0] = 0x45
                put16(out, 2, out.size)
                out[8] = 64 // TTL
                out[9] = UDP.toByte()
                src.copyInto(out, 12); dst.copyInto(out, 16)
                put16(out, 10, checksum(out, 0, 20, 0))
                put16(out, 20, srcPort); put16(out, 22, dstPort); put16(out, 24, udpLen)
                payload.copyInto(out, 28)
                // Suma UDP w IPv4 jest opcjonalna — 0 = brak.
                out
            } else {
                val out = ByteArray(40 + udpLen)
                out[0] = 0x60
                put16(out, 4, udpLen)
                out[6] = UDP.toByte()
                out[7] = 64
                src.copyInto(out, 8); dst.copyInto(out, 24)
                put16(out, 40, srcPort); put16(out, 42, dstPort); put16(out, 44, udpLen)
                payload.copyInto(out, 48)
                // W IPv6 suma UDP jest obowiązkowa (pseudonagłówek: adresy, długość, protokół).
                var sum = 0L
                sum = add(sum, out, 8, 32)
                sum += udpLen.toLong() + UDP
                val c = checksum(out, 40, udpLen, sum)
                put16(out, 46, if (c == 0) 0xFFFF else c)
                out
            }
        }

        private fun add(start: Long, b: ByteArray, off: Int, len: Int): Long {
            var sum = start
            var i = off
            while (i < off + len - 1) {
                sum += ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
                i += 2
            }
            if ((len and 1) == 1) sum += (b[off + len - 1].toInt() and 0xFF) shl 8
            return sum
        }

        private fun checksum(b: ByteArray, off: Int, len: Int, initial: Long): Int {
            var sum = add(initial, b, off, len)
            while (sum ushr 16 != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
            return (sum.inv() and 0xFFFF).toInt()
        }

        internal fun u16(b: ByteArray, off: Int) = ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

        internal fun put16(b: ByteArray, off: Int, v: Int) {
            b[off] = (v ushr 8).toByte(); b[off + 1] = v.toByte()
        }
    }
}

/** Zapytanie DNS (pierwsze pytanie) — wystarcza do decyzji i odpowiedzi. */
class DnsQuery private constructor(val raw: ByteArray, val id: Int, val name: String, val type: Int, private val questionEnd: Int) {

    /**
     * Odpowiedź „zablokowane”: A → 0.0.0.0, AAAA → ::, inne typy → brak rekordów (NODATA);
     * albo NXDOMAIN, gdy [nxdomain]. Krótki TTL (2 s) zapobiega zaleganiu `0.0.0.0` w cache
     * systemowego resolvera `netd` po dodaniu wyjątku dla aplikacji lub domeny.
     */
    fun blockedResponse(nxdomain: Boolean = false, ttl: Int = 2): ByteArray {
        val question = raw.copyOfRange(12, questionEnd)
        val answerLen = when {
            nxdomain -> 0
            type == TYPE_A -> 4
            type == TYPE_AAAA -> 16
            else -> -1
        }
        val withAnswer = answerLen > 0
        val out = ByteArray(12 + question.size + if (withAnswer) 12 + answerLen else 0)
        IpUdpPacket.put16(out, 0, id)
        val rd = raw[2].toInt() and 0x01
        out[2] = (0x80 or rd).toByte() // QR=1, RD kopiowane
        out[3] = (0x80 or if (nxdomain) 3 else 0).toByte() // RA=1, RCODE
        IpUdpPacket.put16(out, 4, 1)
        IpUdpPacket.put16(out, 6, if (withAnswer) 1 else 0)
        question.copyInto(out, 12)
        if (withAnswer) {
            var o = 12 + question.size
            IpUdpPacket.put16(out, o, 0xC00C); o += 2 // wskaźnik na nazwę z pytania
            IpUdpPacket.put16(out, o, type); o += 2
            IpUdpPacket.put16(out, o, 1); o += 2 // IN
            out[o] = (ttl ushr 24).toByte(); out[o + 1] = (ttl ushr 16).toByte(); out[o + 2] = (ttl ushr 8).toByte(); out[o + 3] = ttl.toByte(); o += 4
            IpUdpPacket.put16(out, o, answerLen) // dane: same zera
        }
        return out
    }

    /** SERVFAIL — „nie udało się teraz ustalić”; aplikacja dostaje odpowiedź od razu zamiast czekać na limit czasu. */
    fun failureResponse(): ByteArray {
        val question = raw.copyOfRange(12, questionEnd)
        val out = ByteArray(12 + question.size)
        IpUdpPacket.put16(out, 0, id)
        out[2] = (0x80 or (raw[2].toInt() and 0x01)).toByte()
        out[3] = (0x80 or 2).toByte()
        IpUdpPacket.put16(out, 4, 1)
        question.copyInto(out, 12)
        return out
    }

    /** Odpowiedź z podanym adresem (np. SafeSearch): A → [v4], AAAA → [v6], inne typy → NODATA. */
    fun addressResponse(v4: ByteArray?, v6: ByteArray?, ttl: Int = 300): ByteArray {
        val question = raw.copyOfRange(12, questionEnd)
        val data = when (type) {
            TYPE_A -> v4
            TYPE_AAAA -> v6
            else -> null
        }
        val out = ByteArray(12 + question.size + if (data != null) 12 + data.size else 0)
        IpUdpPacket.put16(out, 0, id)
        out[2] = (0x80 or (raw[2].toInt() and 0x01)).toByte()
        out[3] = 0x80.toByte()
        IpUdpPacket.put16(out, 4, 1)
        IpUdpPacket.put16(out, 6, if (data != null) 1 else 0)
        question.copyInto(out, 12)
        if (data != null) {
            var o = 12 + question.size
            IpUdpPacket.put16(out, o, 0xC00C); o += 2
            IpUdpPacket.put16(out, o, type); o += 2
            IpUdpPacket.put16(out, o, 1); o += 2
            out[o] = (ttl ushr 24).toByte(); out[o + 1] = (ttl ushr 16).toByte(); out[o + 2] = (ttl ushr 8).toByte(); out[o + 3] = ttl.toByte(); o += 4
            IpUdpPacket.put16(out, o, data.size); o += 2
            data.copyInto(out, o)
        }
        return out
    }

    companion object {
        const val TYPE_A = 1
        const val TYPE_CNAME = 5
        const val TYPE_AAAA = 28
        const val TYPE_HTTPS = 65

        fun parse(data: ByteArray): DnsQuery? {
            if (data.size < 17) return null
            val flags = IpUdpPacket.u16(data, 2)
            if (flags and 0x8000 != 0) return null // to odpowiedź
            if (flags and 0x7800 != 0) return null // tylko zwykłe zapytania (OPCODE 0)
            if (IpUdpPacket.u16(data, 4) < 1) return null
            val sb = StringBuilder()
            var i = 12
            while (true) {
                if (i >= data.size) return null
                val len = data[i].toInt() and 0xFF
                if (len == 0) { i++; break }
                if (len and 0xC0 != 0 || i + 1 + len > data.size || sb.length > 253) return null
                if (sb.isNotEmpty()) sb.append('.')
                for (k in 1..len) sb.append((data[i + k].toInt() and 0xFF).toChar().lowercaseChar())
                i += 1 + len
            }
            if (i + 4 > data.size) return null
            val type = IpUdpPacket.u16(data, i)
            return DnsQuery(data, IpUdpPacket.u16(data, 0), sb.toString(), type, i + 4)
        }
    }
}

/**
 * Parser sekcji odpowiedzi DNS na potrzeby ochrony przed CNAME cloaking (maskowaniem trackerów pod subdomeną
 * odwiedzanej strony, np. metrics.strona.pl → CNAME → tracker.adtech.net). Obsługuje kompresję nazw (RFC 1035).
 */
object DnsResponse {
    /** Wyciąga wszystkie docelowe nazwy z rekordów CNAME w sekcji odpowiedzi pakietu DNS. */
    fun extractCnames(data: ByteArray): List<String> {
        if (data.size < 12) return emptyList()
        val flags = IpUdpPacket.u16(data, 2)
        if (flags and 0x8000 == 0) return emptyList() // nie odpowiedź
        val qdCount = IpUdpPacket.u16(data, 4)
        val anCount = IpUdpPacket.u16(data, 6)
        if (anCount == 0 || anCount > 128) return emptyList()

        var pos = 12
        repeat(qdCount) {
            pos = skipName(data, pos)
            if (pos < 0 || pos + 4 > data.size) return emptyList()
            pos += 4 // QTYPE + QCLASS
        }

        val cnames = mutableListOf<String>()
        repeat(anCount) {
            pos = skipName(data, pos)
            if (pos < 0 || pos + 10 > data.size) return cnames
            val type = IpUdpPacket.u16(data, pos)
            val rdLen = IpUdpPacket.u16(data, pos + 8)
            val rdataStart = pos + 10
            val rdataEnd = rdataStart + rdLen
            if (rdataEnd > data.size) return cnames
            if (type == DnsQuery.TYPE_CNAME) {
                readName(data, rdataStart)?.takeIf { it.isNotEmpty() }?.let { cnames += it }
            }
            pos = rdataEnd
        }
        return cnames
    }

    /** Wyciąga surowe adresy IP z rekordów A (4 bajty) oraz AAAA (16 bajtów) w sekcji odpowiedzi pakietu DNS. */
    fun extractAddresses(data: ByteArray): List<ByteArray> {
        if (data.size < 12) return emptyList()
        val flags = IpUdpPacket.u16(data, 2)
        if (flags and 0x8000 == 0) return emptyList()
        val qdCount = IpUdpPacket.u16(data, 4)
        val anCount = IpUdpPacket.u16(data, 6)
        if (anCount == 0 || anCount > 128) return emptyList()

        var pos = 12
        repeat(qdCount) {
            pos = skipName(data, pos)
            if (pos < 0 || pos + 4 > data.size) return emptyList()
            pos += 4
        }

        val addrs = mutableListOf<ByteArray>()
        repeat(anCount) {
            pos = skipName(data, pos)
            if (pos < 0 || pos + 10 > data.size) return addrs
            val type = IpUdpPacket.u16(data, pos)
            val rdLen = IpUdpPacket.u16(data, pos + 8)
            val rdataStart = pos + 10
            val rdataEnd = rdataStart + rdLen
            if (rdataEnd > data.size) return addrs
            if ((type == DnsQuery.TYPE_A && rdLen == 4) || (type == DnsQuery.TYPE_AAAA && rdLen == 16)) {
                addrs += data.copyOfRange(rdataStart, rdataEnd)
            }
            pos = rdataEnd
        }
        return addrs
    }

    private fun skipName(data: ByteArray, start: Int): Int {
        var i = start
        var steps = 0
        while (i < data.size && steps++ < 128) {
            val len = data[i].toInt() and 0xFF
            if (len == 0) return i + 1
            if (len and 0xC0 == 0xC0) return if (i + 2 <= data.size) i + 2 else -1
            if (len and 0xC0 != 0) return -1
            i += 1 + len
        }
        return -1
    }

    private fun readName(data: ByteArray, start: Int): String? {
        val sb = StringBuilder()
        var i = start
        var jumps = 0
        var labels = 0
        while (i < data.size && labels++ < 128) {
            val len = data[i].toInt() and 0xFF
            when {
                len == 0 -> return sb.toString()
                len and 0xC0 == 0xC0 -> {
                    if (i + 1 >= data.size || ++jumps > 16) return null
                    val ptr = ((len and 0x3F) shl 8) or (data[i + 1].toInt() and 0xFF)
                    if (ptr >= data.size) return null
                    i = ptr
                }
                len and 0xC0 != 0 -> return null
                else -> {
                    if (i + 1 + len > data.size || sb.length + len > 253) return null
                    if (sb.isNotEmpty()) sb.append('.')
                    for (k in 1..len) sb.append((data[i + k].toInt() and 0xFF).toChar().lowercaseChar())
                    i += 1 + len
                }
            }
        }
        return null
    }
}

