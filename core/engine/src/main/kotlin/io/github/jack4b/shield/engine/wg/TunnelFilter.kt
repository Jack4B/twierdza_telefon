package io.github.jack4b.shield.engine.wg

import io.github.jack4b.shield.engine.dns.IpTcpPacket
import io.github.jack4b.shield.engine.dns.IpUdpPacket
import io.github.jack4b.shield.engine.dns.PacketFirewall.FirewallOwner
import io.github.jack4b.shield.engine.dns.TlsSniExtractor
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

/**
 * Filtr ruchu, który idzie do serwera WireGuard. W odróżnieniu od [io.github.jack4b.shield.engine.dns.PacketFirewall]
 * nie kończy połączeń na telefonie, tylko ogląda pakiety i przepuszcza je bez zmian albo zatrzymuje.
 * Zasady te same: DNS do silnika Tarczy, aplikacje bez internetu, omijanie DNS, QUIC i nazwy stron (SNI).
 */
class TunnelFilter(
    /** Wirtualne adresy DNS Tarczy: istnieją tylko na telefonie, serwer ich nie zna. */
    private val virtualDns: List<ByteArray>,
    private val writeTun: (ByteArray) -> Unit,
    private val toServer: (ByteArray, Int) -> Unit,
    private val resolveOwner: (proto: Int, src: ByteArray, srcPort: Int, dst: ByteArray, dstPort: Int) -> FirewallOwner?,
    private val cutReasonFor: (FirewallOwner?) -> String?,
    private val shouldBlockSni: (host: String, owner: FirewallOwner?) -> String?,
    private val isSniBlockingEnabled: () -> Boolean,
    private val shouldBlockQuic: (FirewallOwner?) -> Boolean,
    private val shouldBlockDohBypass: (FirewallOwner?) -> Boolean,
    private val onDnsPacket: (IpUdpPacket) -> Unit,
    private val onBlockedEvent: (target: String, reason: String, owner: FirewallOwner?, isSni: Boolean, isQuic: Boolean) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Key(private val bytes: ByteArray) {
        private val hash = bytes.contentHashCode()
        override fun hashCode() = hash
        override fun equals(other: Any?) = other is Key && bytes.contentEquals(other.bytes)
    }

    private class Flow(val owner: FirewallOwner?, @Volatile var lastActive: Long) {
        @Volatile var blocked = false
        /** Nazwa strony jest w pierwszych bajtach; do ich przeczytania zbieramy kopię, licząc numery sekwencji. */
        var inspecting = false
        var nextSeq = 0L
        var head: ByteArrayOutputStream? = null
    }

    private val flows = ConcurrentHashMap<Key, Flow>()

    fun onTunPacket(raw: ByteArray, length: Int) {
        if (length < 20) return
        val v6 = when (raw[0].toInt() and 0xF0) {
            0x40 -> false
            0x60 -> if (length >= 40) true else return
            else -> return
        }
        when (raw[if (v6) 6 else 9].toInt() and 0xFF) {
            17 -> IpUdpPacket.parse(raw, length)?.let { udp(it, raw, length) }
            IpTcpPacket.PROTO_TCP -> IpTcpPacket.parse(raw, length)?.let { tcp(it, raw, length) }
            // Ping i komunikaty sieci. System nie mówi, która aplikacja je wysłała.
            1, 58 -> if (cutReasonFor(null) == null) toServer(raw, length)
        }
    }

    /** Aplikacja straciła prawo do internetu (zgaszony ekran, blokada wszystkiego): następne pakiety już nie wyjdą. */
    fun killFlows(predicate: (FirewallOwner?) -> Boolean) {
        flows.values.removeIf { !it.blocked && predicate(it.owner) }
    }

    private fun udp(p: IpUdpPacket, raw: ByteArray, length: Int) {
        if (p.destinationPort == 53) {
            onDnsPacket(p)
            return
        }
        if (isVirtual(p.destination)) return
        val key = key(17, p.source, p.sourcePort, p.destination, p.destinationPort)
        val flow = flows[key] ?: newFlow(key, resolveOwner(17, p.source, p.sourcePort, p.destination, p.destinationPort))
        flow.lastActive = clock()
        val cut = cutReasonFor(flow.owner)
        if (cut != null) return block(flow, target(p.destination, p.destinationPort), cut)
        if (shouldBlockQuic(flow.owner) && TlsSniExtractor.isQuicPacket(p.destinationPort, p.payload.size)) {
            return block(flow, "QUIC:${target(p.destination, p.destinationPort)}", "QUIC (UDP 443)", quic = true)
        }
        flow.blocked = false
        toServer(raw, length)
    }

    private fun tcp(p: IpTcpPacket, raw: ByteArray, length: Int) {
        val key = key(IpTcpPacket.PROTO_TCP, p.source, p.sourcePort, p.destination, p.destinationPort)
        val opening = p.isSyn && !p.isAck
        val known = if (opening) null else flows[key]
        val flow = known ?: newFlow(key, resolveOwner(IpTcpPacket.PROTO_TCP, p.source, p.sourcePort, p.destination, p.destinationPort))
        flow.lastActive = clock()
        if (p.isRst) {
            flows.remove(key)
            if (!flow.blocked && cutReasonFor(flow.owner) == null) toServer(raw, length)
            return
        }
        if (flow.blocked) return writeTun(p.rstReply())
        val cut = cutReasonFor(flow.owner)
        if (cut != null) return refuse(p, flow, target(p.destination, p.destinationPort), cut)
        if (isVirtual(p.destination)) {
            flow.blocked = true
            return writeTun(p.rstReply())
        }
        if (opening) {
            val dohAddress = p.destinationPort == 853 || p.destinationPort == 443 && TlsSniExtractor.isKnownPublicDohIp(p.destination)
            if (dohAddress && shouldBlockDohBypass(flow.owner)) {
                return refuse(p, flow, target(p.destination, p.destinationPort), "DoH/DoT bypass", sni = true)
            }
            flow.inspecting = p.destinationPort in INSPECTED && isSniBlockingEnabled()
            flow.nextSeq = (p.seq + 1) and MASK
        } else if (flow.inspecting && p.payload.isNotEmpty()) {
            val blocked = inspect(flow, p)
            if (blocked != null) {
                // Serwer strony dostaje RST zamiast dokończenia powitania, aplikacja też.
                toServer(reset(p), reset(p).size)
                return refuse(p, flow, blocked.first, blocked.second, sni = true)
            }
        }
        toServer(raw, length)
    }

    /** Nazwa strony i powód blokady albo null (przepuść). */
    private fun inspect(flow: Flow, p: IpTcpPacket): Pair<String, String>? {
        // Powtórzony segment już widzieliśmy; telefon nie wysyła ich nie po kolei.
        if (p.seq != flow.nextSeq) return null
        flow.nextSeq = (p.seq + p.payload.size) and MASK
        val data = flow.head?.let { it.write(p.payload); it.toByteArray() } ?: p.payload
        if (data.size >= 5 && data[0].toInt() == 0x16 && data[1].toInt() == 0x03) {
            val record = 5 + (((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF))
            if (data.size < record && record <= MAX_HEAD) {
                if (flow.head == null) flow.head = ByteArrayOutputStream(record).apply { write(p.payload) }
                return null
            }
        }
        flow.head = null
        flow.inspecting = false
        val host = TlsSniExtractor.extractSni(data) ?: TlsSniExtractor.extractHttpHost(data) ?: return null
        return shouldBlockSni(host, flow.owner)?.let { host to it }
    }

    private fun refuse(p: IpTcpPacket, flow: Flow, target: String, reason: String, sni: Boolean = false) {
        writeTun(p.rstReply())
        block(flow, target, reason, sni = sni)
    }

    /** Jedno zdarzenie na połączenie, nie na każdy ponowiony pakiet. */
    private fun block(flow: Flow, target: String, reason: String, sni: Boolean = false, quic: Boolean = false) {
        if (flow.blocked) return
        flow.blocked = true
        flow.head = null
        onBlockedEvent(target, reason, flow.owner, sni, quic)
    }

    private fun reset(p: IpTcpPacket): ByteArray = IpTcpPacket.build(
        ipv6 = p.ipv6, src = p.source, dst = p.destination, srcPort = p.sourcePort, dstPort = p.destinationPort,
        seq = p.seq, ack = 0, flags = IpTcpPacket.FLAG_RST, window = 0,
    )

    private fun newFlow(key: Key, owner: FirewallOwner?): Flow {
        if (flows.size >= MAX_FLOWS) {
            val now = clock()
            flows.values.removeIf { now - it.lastActive > IDLE }
            if (flows.size >= MAX_FLOWS) {
                val edge = flows.values.map { it.lastActive }.sorted()[MAX_FLOWS / 8]
                flows.values.removeIf { it.lastActive <= edge }
            }
        }
        return Flow(owner, clock()).also { flows[key] = it }
    }

    private fun isVirtual(ip: ByteArray) = virtualDns.any { it.contentEquals(ip) }

    private fun key(proto: Int, src: ByteArray, srcPort: Int, dst: ByteArray, dstPort: Int): Key {
        val b = ByteArray(src.size + dst.size + 5)
        src.copyInto(b)
        dst.copyInto(b, src.size)
        val o = src.size + dst.size
        b[o] = (srcPort ushr 8).toByte(); b[o + 1] = srcPort.toByte()
        b[o + 2] = (dstPort ushr 8).toByte(); b[o + 3] = dstPort.toByte()
        b[o + 4] = proto.toByte()
        return Key(b)
    }

    private fun target(ip: ByteArray, port: Int) = "${InetAddress.getByAddress(ip).hostAddress}:$port"

    private companion object {
        const val MASK = 0xFFFF_FFFFL
        const val MAX_HEAD = 8_192
        const val MAX_FLOWS = 4_096
        const val IDLE = 300_000L
        val INSPECTED = setOf(80, 443, 8080, 8443)
    }
}
