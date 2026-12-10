package io.github.jack4b.shield.engine.dns

/**
 * Pakiet IP (v4/v6) + TCP z tunelu VPN dla trybu Pełnej Zapory (2.3.0).
 * Zapewnia lekkie parsowanie nagłówków, budowanie odpowiedzi SYN-ACK / ACK / DATA / FIN / RST
 * oraz poprawne sumy kontrolne IPv4 i TCP (RFC 793 / RFC 2460) — 100% czysty Kotlin, bez natywnych zależności.
 */
class IpTcpPacket private constructor(
    val ipv6: Boolean,
    val source: ByteArray,
    val destination: ByteArray,
    val sourcePort: Int,
    val destinationPort: Int,
    val seq: Long,
    val ack: Long,
    val flags: Int,
    val window: Int,
    val payload: ByteArray,
) {
    val isSyn: Boolean get() = (flags and FLAG_SYN) != 0
    val isAck: Boolean get() = (flags and FLAG_ACK) != 0
    val isFin: Boolean get() = (flags and FLAG_FIN) != 0
    val isRst: Boolean get() = (flags and FLAG_RST) != 0
    val isPsh: Boolean get() = (flags and FLAG_PSH) != 0

    /** Natychmiastowe zerwanie połączenia (TCP RST) w stronę nadawcy pakietu. */
    fun rstReply(): ByteArray {
        val ackNum = (seq + payload.size + (if (isSyn) 1 else 0) + (if (isFin) 1 else 0)) and 0xFFFF_FFFFL
        val rstSeq = if (isAck) ack else 0L
        val rstFlags = if (isAck) FLAG_RST else (FLAG_RST or FLAG_ACK)
        return build(
            ipv6 = ipv6,
            src = destination,
            dst = source,
            srcPort = destinationPort,
            dstPort = sourcePort,
            seq = rstSeq,
            ack = if (isAck) 0L else ackNum,
            flags = rstFlags,
            window = 0,
            payload = EMPTY,
        )
    }

    /** Odpowiedź SYN-ACK przyjmująca połączenie z opcją MSS dopasowaną do MTU 1400 (IPv4/IPv6/PPPoE). */
    fun synAckReply(serverSeq: Long, windowSize: Int = 65535, mss: Int = 1320): ByteArray {
        val options = byteArrayOf(
            2, 4, (mss ushr 8).toByte(), (mss and 0xFF).toByte(),
        )
        return build(
            ipv6 = ipv6,
            src = destination,
            dst = source,
            srcPort = destinationPort,
            dstPort = sourcePort,
            seq = serverSeq,
            ack = (seq + 1L) and 0xFFFF_FFFFL,
            flags = FLAG_SYN or FLAG_ACK,
            window = windowSize,
            payload = EMPTY,
            options = options,
        )
    }

    companion object {
        const val PROTO_TCP = 6
        const val FLAG_FIN = 0x01
        const val FLAG_SYN = 0x02
        const val FLAG_RST = 0x04
        const val FLAG_PSH = 0x08
        const val FLAG_ACK = 0x10
        private val EMPTY = ByteArray(0)

        fun parse(packet: ByteArray, length: Int = packet.size): IpTcpPacket? {
            if (length < 1) return null
            return when (packet[0].toInt() ushr 4) {
                4 -> parse4(packet, length)
                6 -> parse6(packet, length)
                else -> null
            }
        }

        private fun parse4(p: ByteArray, len: Int): IpTcpPacket? {
            if (len < 40) return null
            val ihl = (p[0].toInt() and 0x0F) * 4
            if (ihl < 20 || len < ihl + 20) return null
            if ((p[9].toInt() and 0xFF) != PROTO_TCP) return null
            val total = u16(p, 2).coerceAtMost(len)
            if (total < ihl + 20) return null
            val dataOffset = ((p[ihl + 12].toInt() and 0xF0) ushr 4) * 4
            if (dataOffset < 20 || ihl + dataOffset > total) return null
            val payload = if (ihl + dataOffset < total) p.copyOfRange(ihl + dataOffset, total) else EMPTY
            return IpTcpPacket(
                ipv6 = false,
                source = p.copyOfRange(12, 16),
                destination = p.copyOfRange(16, 20),
                sourcePort = u16(p, ihl),
                destinationPort = u16(p, ihl + 2),
                seq = u32(p, ihl + 4),
                ack = u32(p, ihl + 8),
                flags = p[ihl + 13].toInt() and 0x3F,
                window = u16(p, ihl + 14),
                payload = payload,
            )
        }

        private fun parse6(p: ByteArray, len: Int): IpTcpPacket? {
            if (len < 60) return null
            if ((p[6].toInt() and 0xFF) != PROTO_TCP) return null
            val payloadLen = u16(p, 4)
            val total = (40 + payloadLen).coerceAtMost(len)
            if (total < 60) return null
            val dataOffset = ((p[52].toInt() and 0xF0) ushr 4) * 4
            if (dataOffset < 20 || 40 + dataOffset > total) return null
            val payload = if (40 + dataOffset < total) p.copyOfRange(40 + dataOffset, total) else EMPTY
            return IpTcpPacket(
                ipv6 = true,
                source = p.copyOfRange(8, 24),
                destination = p.copyOfRange(24, 40),
                sourcePort = u16(p, 40),
                destinationPort = u16(p, 42),
                seq = u32(p, 44),
                ack = u32(p, 48),
                flags = p[53].toInt() and 0x3F,
                window = u16(p, 54),
                payload = payload,
            )
        }

        fun build(
            ipv6: Boolean,
            src: ByteArray,
            dst: ByteArray,
            srcPort: Int,
            dstPort: Int,
            seq: Long,
            ack: Long,
            flags: Int,
            window: Int = 65535,
            payload: ByteArray = EMPTY,
            options: ByteArray = EMPTY,
        ): ByteArray {
            val optPad = (options.size + 3) and 3.inv()
            val tcpHeaderLen = 20 + optPad
            val tcpLen = tcpHeaderLen + payload.size
            val ipHeaderLen = if (ipv6) 40 else 20
            val out = ByteArray(ipHeaderLen + tcpLen)

            if (!ipv6) {
                out[0] = 0x45
                put16(out, 2, out.size)
                out[6] = 0x40 // DF
                out[8] = 64 // TTL
                out[9] = PROTO_TCP.toByte()
                src.copyInto(out, 12)
                dst.copyInto(out, 16)
                put16(out, 10, checksum(out, 0, 20, 0L))
            } else {
                out[0] = 0x60
                put16(out, 4, tcpLen)
                out[6] = PROTO_TCP.toByte()
                out[7] = 64
                src.copyInto(out, 8)
                dst.copyInto(out, 24)
            }

            val t = ipHeaderLen
            put16(out, t, srcPort)
            put16(out, t + 2, dstPort)
            put32(out, t + 4, seq)
            put32(out, t + 8, ack)
            out[t + 12] = ((tcpHeaderLen / 4) shl 4).toByte()
            out[t + 13] = (flags and 0x3F).toByte()
            put16(out, t + 14, window.coerceIn(0, 65535))
            if (options.isNotEmpty()) options.copyInto(out, t + 20)
            if (payload.isNotEmpty()) payload.copyInto(out, t + tcpHeaderLen)

            // Pseudonagłówek TCP (obowiązkowy w IPv4 i IPv6)
            var sum = 0L
            sum = if (!ipv6) add(sum, out, 12, 8) else add(sum, out, 8, 32)
            sum += PROTO_TCP.toLong() + tcpLen.toLong()
            put16(out, t + 16, checksum(out, t, tcpLen, sum))
            return out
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

        internal fun u32(b: ByteArray, off: Int): Long =
            ((b[off].toLong() and 0xFF) shl 24) or
                ((b[off + 1].toLong() and 0xFF) shl 16) or
                ((b[off + 2].toLong() and 0xFF) shl 8) or
                (b[off + 3].toLong() and 0xFF)

        private fun put16(b: ByteArray, off: Int, v: Int) {
            b[off] = (v ushr 8).toByte()
            b[off + 1] = v.toByte()
        }

        private fun put32(b: ByteArray, off: Int, v: Long) {
            b[off] = (v ushr 24).toByte()
            b[off + 1] = (v ushr 16).toByte()
            b[off + 2] = (v ushr 8).toByte()
            b[off + 3] = v.toByte()
        }
    }
}
