package io.github.jack4b.shield.engine.wg

/** Strona serwera w testach: odpowiada na uzgadnianie kluczy tak, jak każe specyfikacja (osobna implementacja lustrzana). */
internal class TestServer(val private: ByteArray, private val clientPublic: ByteArray, private val psk: ByteArray = ByteArray(32)) {
    val public = WgCrypto.publicKey(private)
    private val random = java.security.SecureRandom()
    private var lastStamp = ByteArray(12)
    lateinit var send: WgCrypto.Aead
    lateinit var receive: WgCrypto.Aead
    var clientIndex = 0
    var index = 0
    var counter = 0L
    val stamps = ArrayList<ByteArray>()

    /** Odpowiedź na inicjację albo null, gdy cokolwiek się nie zgadza. */
    fun handshake(msg: ByteArray): ByteArray? {
        if (msg.size != 148 || msg[0].toInt() != 1) return null
        val mac1 = WgCrypto.mac(WgCrypto.hash("mac1----".toByteArray(), public), msg, 116)
        if (!mac1.contentEquals(msg.copyOfRange(116, 132))) return null
        val eph = msg.copyOfRange(8, 40)
        var h = WgCrypto.hash(WgCrypto.hash(WgPeer.INITIAL_HASH, public), eph)
        var c = WgCrypto.kdf(1, WgPeer.INITIAL_CHAIN, eph)[0]
        var ks = WgCrypto.kdf(2, c, WgCrypto.dh(private, eph)!!); c = ks[0]
        val static = WgCrypto.open(ks[1], 0, msg, 40, 48, h) ?: return null
        if (!static.contentEquals(clientPublic)) return null
        h = WgCrypto.hash(h, msg.copyOfRange(40, 88))
        ks = WgCrypto.kdf(2, c, WgCrypto.dh(private, static)!!); c = ks[0]
        val stamp = WgCrypto.open(ks[1], 0, msg, 88, 28, h) ?: return null
        if (java.util.Arrays.compareUnsigned(stamp, lastStamp) <= 0) return null
        lastStamp = stamp; stamps += stamp
        h = WgCrypto.hash(h, msg.copyOfRange(88, 116))
        clientIndex = WgCrypto.le32(msg, 4)

        val e = WgCrypto.newPrivateKey(random)
        val ePub = WgCrypto.publicKey(e)
        index = random.nextInt()
        val out = ByteArray(92)
        out[0] = 2
        WgCrypto.putLe32(out, 4, index); WgCrypto.putLe32(out, 8, clientIndex)
        ePub.copyInto(out, 12)
        h = WgCrypto.hash(h, ePub)
        c = WgCrypto.kdf(1, c, ePub)[0]
        c = WgCrypto.kdf(1, c, WgCrypto.dh(e, eph)!!)[0]
        c = WgCrypto.kdf(1, c, WgCrypto.dh(e, static)!!)[0]
        val (c2, tau, k) = WgCrypto.kdf(3, c, psk)
        h = WgCrypto.hash(h, tau)
        WgCrypto.seal(k, 0, ByteArray(0), h).copyInto(out, 44)
        WgCrypto.mac(WgCrypto.hash("mac1----".toByteArray(), static), out, 60).copyInto(out, 60)
        val (a, b) = WgCrypto.kdf(2, c2, ByteArray(0))
        receive = WgCrypto.Aead(a); send = WgCrypto.Aead(b); counter = 0
        return out
    }

    fun data(packet: ByteArray, n: Long = counter++): ByteArray {
        val padded = packet.copyOf((packet.size + 15) and 15.inv())
        val out = ByteArray(16 + padded.size + 16)
        out[0] = 4
        WgCrypto.putLe32(out, 4, clientIndex); WgCrypto.putLe64(out, 8, n)
        send.seal(n, padded, 0, padded.size, out, 16)
        return out
    }

    fun open(msg: ByteArray): ByteArray? =
        if (msg[0].toInt() != 4 || WgCrypto.le32(msg, 4) != index) null else receive.open(WgCrypto.le64(msg, 8), msg, 16, msg.size - 16)
}
