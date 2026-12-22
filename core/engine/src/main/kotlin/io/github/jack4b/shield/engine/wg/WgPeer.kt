package io.github.jack4b.shield.engine.wg

import java.security.SecureRandom
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong

/**
 * Jedna strona protokołu WireGuard (Noise_IKpsk2), bez gniazd i wątków: dostaje pakiety i czas, oddaje datagramy.
 *
 * Telefon zawsze sam nawiązuje połączenie. Obcych prób uzgadniania kluczy nie przyjmujemy: serwer nie musi dzwonić
 * do telefonu, a mniej kodu wystawionego do sieci to mniejsze ryzyko.
 */
class WgPeer(
    private val config: WgConfig,
    /** Milisekundy, które płyną także w uśpieniu (Android: `elapsedRealtime`). Inaczej stary klucz wyglądałby na świeży. */
    private val clock: () -> Long,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
    /** Zaczęło się uzgadnianie kluczy: zegar musi zajrzeć za kilka sekund, a nie dopiero przy następnym terminie. */
    private val onHandshake: () -> Unit = {},
    private val transmit: (ByteArray) -> Unit,
) {
    private class Keys(val local: Int, val remote: Int, send: ByteArray, receive: ByteArray, val born: Long) {
        val send = WgCrypto.Aead(send)
        val receive = WgCrypto.Aead(receive)
        val counter = AtomicLong(0)
        val window = ReplayWindow()
    }

    private class Handshake(val local: Int, val ephemeral: ByteArray, val chain: ByteArray, val hash: ByteArray, val mac1: ByteArray)

    private val lock = Any()
    private val privateKey = config.privateKey
    private val publicKey = config.publicKey
    private val peerKey = config.peerPublicKey
    private val psk = config.presharedKey ?: ByteArray(WgCrypto.KEY)
    private val mac1Key = WgCrypto.hash(LABEL_MAC1, peerKey)
    private val cookieKey = WgCrypto.hash(LABEL_COOKIE, peerKey)

    @Volatile private var current: Keys? = null
    @Volatile private var previous: Keys? = null
    private var pending: Handshake? = null
    private var cookie: ByteArray? = null
    private var cookieAt = 0L
    private var lastStamp = ByteArray(12)

    /** Początek serii prób; 0 = nie uzgadniamy kluczy. */
    private var attemptsSince = 0L
    private var lastInitiation = NEVER
    private var retryDelay = REKEY_TIMEOUT

    @Volatile private var lastSent = NEVER
    /** Kiedy przyszły dane, na które jeszcze nic nie odesłaliśmy; [NEVER] = nic nie zalega. */
    @Volatile private var owesReplySince = NEVER
    /** Kiedy wysłaliśmy dane, po których nic jeszcze nie przyszło. */
    @Volatile private var awaitingSince = NEVER

    private val queue = ArrayDeque<ByteArray>()

    val sentBytes = AtomicLong()
    val receivedBytes = AtomicLong()

    /** Chwila ostatniego udanego uzgodnienia kluczy (wg [clock]) albo null. */
    @Volatile var lastHandshake: Long? = null
        private set

    /** Serwer nie odpowiada: od [NO_ANSWER_AFTER] ms ponawiamy bez skutku, a stary klucz też już nie pomaga. */
    fun noAnswer(): Boolean = synchronized(lock) {
        val now = clock()
        val stuck = usable(now) == null || awaitingSince != NEVER && now - awaitingSince >= KEEPALIVE_TIMEOUT + REKEY_TIMEOUT
        gaveUp || stuck && attemptsSince != 0L && now - attemptsSince >= NO_ANSWER_AFTER
    }

    @Volatile private var gaveUp = false

    /** Wysyła pakiet IP tunelem. Bez ważnego klucza pakiet czeka w kolejce; nigdy nie wychodzi bez szyfrowania. */
    fun send(packet: ByteArray, length: Int = packet.size) {
        val now = clock()
        val k = usable(now)
        if (k == null) {
            synchronized(lock) {
                if (usable(now) == null) {
                    while (queue.size >= MAX_QUEUE) queue.pollFirst()
                    queue.addLast(packet.copyOf(length))
                    if (attemptsSince == 0L) startAttempts(now)
                    return
                }
            }
            return send(packet, length)
        }
        encrypt(k, packet, length, now)
        if (now - k.born >= REKEY_AFTER_TIME || k.counter.get() >= REKEY_AFTER_MESSAGES) rekey(now)
    }

    /** Rozpakowuje datagram z sieci. Zwraca pakiet IP dla telefonu albo null (uzgadnianie, podtrzymanie, śmieci). */
    fun receive(data: ByteArray, length: Int = data.size): ByteArray? {
        if (length < 32 || data[1] != ZERO || data[2] != ZERO || data[3] != ZERO) return null
        when (data[0].toInt()) {
            TYPE_RESPONSE -> if (length == RESPONSE_SIZE) onResponse(data)
            TYPE_COOKIE -> if (length == COOKIE_SIZE) onCookie(data)
            TYPE_DATA -> return onData(data, length)
        }
        return null
    }

    /** Wykonuje zaległe czynności i mówi, za ile ms zajrzeć znowu; [Long.MAX_VALUE] = dopiero po następnym pakiecie. */
    fun tick(): Long = synchronized(lock) {
        val now = clock()
        var next = Long.MAX_VALUE
        fun at(deadline: Long, action: () -> Unit) {
            if (now >= deadline) action() else next = minOf(next, deadline - now)
        }

        if (attemptsSince != 0L) {
            if (now - attemptsSince >= REKEY_ATTEMPT_TIME && config.persistentKeepalive == 0) {
                // Serwer milczy od 90 s. Czekamy na następny pakiet z telefonu zamiast budzić radio bez końca.
                attemptsSince = 0L
                pending = null
                queue.clear()
                gaveUp = true
            } else {
                at(lastInitiation + retryDelay) { initiate(now); next = minOf(next, retryDelay) }
            }
        }
        val k = usable(now)
        if (k != null) {
            if (owesReplySince != NEVER) at(owesReplySince + KEEPALIVE_TIMEOUT) { encrypt(k, EMPTY, 0, now) }
            if (awaitingSince != NEVER && attemptsSince == 0L) {
                at(awaitingSince + KEEPALIVE_TIMEOUT + REKEY_TIMEOUT) { startAttempts(now); next = minOf(next, retryDelay) }
            }
        }
        if (config.persistentKeepalive > 0) {
            val every = config.persistentKeepalive * 1000L
            at(lastSent + every) {
                if (k != null) {
                    encrypt(k, EMPTY, 0, now)
                    if (now - k.born >= REKEY_AFTER_TIME) rekey(now)
                } else if (attemptsSince == 0L) startAttempts(now)
                next = minOf(next, every)
            }
        }
        val c = current
        if (c != null) at(c.born + 3 * REJECT_AFTER_TIME) { dropKeys() }
        next
    }

    /** Po zmianie sieci serwer zna stary adres telefonu: odezwij się od razu, a przy starym kluczu uzgodnij nowy. */
    fun networkChanged() = synchronized(lock) {
        val now = clock()
        gaveUp = false
        val k = usable(now)
        if (k != null) encrypt(k, EMPTY, 0, now)
        startAttempts(now)
    }

    fun connect() = synchronized(lock) { if (usable(clock()) == null && attemptsSince == 0L) startAttempts(clock()) }

    fun close() = synchronized(lock) {
        dropKeys()
        pending = null
        attemptsSince = 0L
        queue.clear()
    }

    private fun usable(now: Long): Keys? =
        current?.takeIf { now - it.born < REJECT_AFTER_TIME && it.counter.get() < REJECT_AFTER_MESSAGES }

    private fun rekey(now: Long) = synchronized(lock) { if (attemptsSince == 0L) startAttempts(now) }

    private fun startAttempts(now: Long) {
        attemptsSince = now.coerceAtLeast(1)
        gaveUp = false
        // Serwer ignoruje uzgodnienia częstsze niż co 20 ms; zgubione kosztowałoby 5 s czekania na powtórkę.
        if (lastInitiation != NEVER && now - lastInitiation < MIN_GAP) retryDelay = MIN_GAP else initiate(now)
        onHandshake()
    }

    private fun encrypt(k: Keys, packet: ByteArray, length: Int, now: Long) {
        val n = k.counter.getAndIncrement()
        if (n >= REJECT_AFTER_MESSAGES) return
        // Dopełnienie do 16 bajtów ukrywa dokładną długość pakietu.
        val padded = (length + 15) and 15.inv()
        val plain = if (length == padded && packet.size == padded) packet else packet.copyOf(length).copyOf(padded)
        val out = ByteArray(DATA_HEADER + padded + WgCrypto.TAG)
        out[0] = TYPE_DATA.toByte()
        WgCrypto.putLe32(out, 4, k.remote)
        WgCrypto.putLe64(out, 8, n)
        k.send.seal(n, plain, 0, padded, out, DATA_HEADER)
        lastSent = now
        owesReplySince = NEVER
        if (length > 0) {
            if (awaitingSince == NEVER) awaitingSince = now
        }
        sentBytes.addAndGet(out.size.toLong())
        transmit(out)
    }

    private fun onData(data: ByteArray, length: Int): ByteArray? {
        val index = WgCrypto.le32(data, 4)
        val k = current?.takeIf { it.local == index } ?: previous?.takeIf { it.local == index } ?: return null
        val now = clock()
        if (now - k.born >= REJECT_AFTER_TIME) return null
        val n = WgCrypto.le64(data, 8)
        if (n < 0 || n >= REJECT_AFTER_MESSAGES) return null
        val plain = k.receive.open(n, data, DATA_HEADER, length - DATA_HEADER) ?: return null
        // Okno powtórek dopiero po sprawdzeniu podpisu: fałszywy pakiet nie może go przesunąć.
        if (!k.window.accept(n)) return null
        receivedBytes.addAndGet(length.toLong())
        awaitingSince = NEVER
        if (now - k.born >= REJECT_AFTER_TIME - KEEPALIVE_TIMEOUT - REKEY_TIMEOUT) rekey(now)
        if (plain.isEmpty()) return null
        if (owesReplySince == NEVER) owesReplySince = now
        return unpad(plain)
    }

    /** Ucina dopełnienie i sprawdza, czy nadawca należy do zakresu, za który ręczy ten klucz. */
    private fun unpad(p: ByteArray): ByteArray? {
        val v = p[0].toInt() and 0xF0 shr 4
        val total: Int
        val source: Int
        val size: Int
        if (v == 4 && p.size >= 20) {
            total = ((p[2].toInt() and 0xFF) shl 8) or (p[3].toInt() and 0xFF); source = 12; size = 4
            if (total < 20) return null
        } else if (v == 6 && p.size >= 40) {
            total = 40 + (((p[4].toInt() and 0xFF) shl 8) or (p[5].toInt() and 0xFF)); source = 8; size = 16
        } else {
            return null
        }
        if (total > p.size) return null
        if (config.allowedIps.none { it.contains(p, source, size) }) return null
        return if (total == p.size) p else p.copyOf(total)
    }

    // ---------- uzgadnianie kluczy ----------

    private fun initiate(now: Long) {
        lastInitiation = now
        retryDelay = REKEY_TIMEOUT + random.nextInt(334)
        val local = random.nextInt()
        val ephemeral = WgCrypto.newPrivateKey(random)
        val ephemeralPub = WgCrypto.publicKey(ephemeral)
        val msg = ByteArray(INITIATION_SIZE)
        msg[0] = TYPE_INITIATION.toByte()
        WgCrypto.putLe32(msg, 4, local)

        var hash = WgCrypto.hash(INITIAL_HASH, peerKey)
        var chain = WgCrypto.kdf(1, INITIAL_CHAIN, ephemeralPub)[0]
        ephemeralPub.copyInto(msg, 8)
        hash = WgCrypto.hash(hash, ephemeralPub)

        val es = WgCrypto.dh(ephemeral, peerKey) ?: return
        var keys = WgCrypto.kdf(2, chain, es)
        chain = keys[0]
        val sealedStatic = WgCrypto.seal(keys[1], 0, publicKey, hash)
        sealedStatic.copyInto(msg, 40)
        hash = WgCrypto.hash(hash, sealedStatic)

        val ss = WgCrypto.dh(privateKey, peerKey) ?: return
        keys = WgCrypto.kdf(2, chain, ss)
        chain = keys[0]
        val sealedTime = WgCrypto.seal(keys[1], 0, timestamp(), hash)
        sealedTime.copyInto(msg, 88)
        hash = WgCrypto.hash(hash, sealedTime)

        val mac1 = WgCrypto.mac(mac1Key, msg, 116)
        mac1.copyInto(msg, 116)
        cookie?.takeIf { now - cookieAt < COOKIE_LIFETIME }?.let { WgCrypto.mac(it, msg, 132).copyInto(msg, 132) }

        pending = Handshake(local, ephemeral, chain, hash, mac1)
        lastSent = now
        sentBytes.addAndGet(msg.size.toLong())
        transmit(msg)
    }

    private fun onResponse(msg: ByteArray) {
        val mac1 = WgCrypto.mac(WgCrypto.hash(LABEL_MAC1, publicKey), msg, 60)
        if (!WgCrypto.constantTimeEquals(mac1, msg.copyOfRange(60, 76))) return
        synchronized(lock) {
            val hs = pending ?: return
            if (WgCrypto.le32(msg, 8) != hs.local) return
            val remoteEphemeral = msg.copyOfRange(12, 44)
            var hash = WgCrypto.hash(hs.hash, remoteEphemeral)
            var chain = WgCrypto.kdf(1, hs.chain, remoteEphemeral)[0]
            chain = WgCrypto.kdf(1, chain, WgCrypto.dh(hs.ephemeral, remoteEphemeral) ?: return)[0]
            chain = WgCrypto.kdf(1, chain, WgCrypto.dh(privateKey, remoteEphemeral) ?: return)[0]
            val (c, tau, key) = WgCrypto.kdf(3, chain, psk)
            hash = WgCrypto.hash(hash, tau)
            WgCrypto.open(key, 0, msg, 44, 16, hash) ?: return

            val (send, receive) = WgCrypto.kdf(2, c, EMPTY)
            val now = clock()
            val fresh = Keys(hs.local, WgCrypto.le32(msg, 4), send, receive, now)
            hs.ephemeral.fill(0)
            pending = null
            attemptsSince = 0L
            gaveUp = false
            previous = current
            current = fresh
            lastHandshake = now
            awaitingSince = NEVER
            receivedBytes.addAndGet(msg.size.toLong())
            // Serwer zacznie używać nowego klucza dopiero po pierwszym pakiecie od nas.
            if (queue.isEmpty()) encrypt(fresh, EMPTY, 0, now)
            while (true) {
                val waiting = queue.pollFirst() ?: break
                encrypt(fresh, waiting, waiting.size, now)
            }
        }
    }

    private fun onCookie(msg: ByteArray) {
        synchronized(lock) {
            val hs = pending ?: return
            if (WgCrypto.le32(msg, 4) != hs.local) return
            cookie = WgCrypto.openX(cookieKey, msg.copyOfRange(8, 32), msg.copyOfRange(32, 64), hs.mac1) ?: return
            cookieAt = clock()
        }
    }

    /** TAI64N. Serwer odrzuca czas nie nowszy od poprzedniego, więc po cofnięciu zegara idziemy o krok w przód. */
    private fun timestamp(): ByteArray {
        val ms = wallClock()
        val out = ByteArray(12)
        val seconds = 0x4000_0000_0000_000AL + Math.floorDiv(ms, 1000L)
        for (i in 0 until 8) out[i] = (seconds ushr (56 - 8 * i)).toByte()
        val nanos = Math.floorMod(ms, 1000L).toInt() * 1_000_000
        for (i in 0 until 4) out[8 + i] = (nanos ushr (24 - 8 * i)).toByte()
        if (compare(out, lastStamp) <= 0) {
            lastStamp.copyInto(out)
            var i = 11
            while (i >= 0 && ++out[i] == ZERO) i--
        }
        lastStamp = out
        return out.copyOf()
    }

    private fun compare(a: ByteArray, b: ByteArray): Int {
        for (i in a.indices) if (a[i] != b[i]) return (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
        return 0
    }

    private fun dropKeys() {
        current = null; previous = null
    }

    companion object {
        private const val NEVER = -1L shl 40
        private const val ZERO: Byte = 0
        private val EMPTY = ByteArray(0)

        const val TYPE_INITIATION = 1
        const val TYPE_RESPONSE = 2
        const val TYPE_COOKIE = 3
        const val TYPE_DATA = 4
        const val INITIATION_SIZE = 148
        const val RESPONSE_SIZE = 92
        const val COOKIE_SIZE = 64
        const val DATA_HEADER = 16

        const val REKEY_AFTER_MESSAGES = 1L shl 60
        const val REJECT_AFTER_MESSAGES = Long.MAX_VALUE - (1 shl 13)
        const val REKEY_AFTER_TIME = 120_000L
        const val REJECT_AFTER_TIME = 180_000L
        const val REKEY_ATTEMPT_TIME = 90_000L
        const val REKEY_TIMEOUT = 5_000L
        /** Najmniejszy odstęp między uzgodnieniami. */
        const val MIN_GAP = 100L
        const val KEEPALIVE_TIMEOUT = 10_000L
        const val COOKIE_LIFETIME = 120_000L
        const val NO_ANSWER_AFTER = 11_000L
        private const val MAX_QUEUE = 256

        internal val LABEL_MAC1 = "mac1----".toByteArray()
        internal val LABEL_COOKIE = "cookie--".toByteArray()
        internal val INITIAL_CHAIN = WgCrypto.hash("Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s".toByteArray())
        internal val INITIAL_HASH = WgCrypto.hash(INITIAL_CHAIN, "WireGuard v1 zx2c4 Jason@zx2c4.com".toByteArray())
    }
}

/** Okno przesuwne: każdy licznik przyjmowany raz, starsze niż [SIZE] odrzucane (RFC 6479). */
internal class ReplayWindow {
    private val bits = LongArray(WORDS)
    private var top = -1L

    @Synchronized
    fun accept(n: Long): Boolean {
        val word = n ushr 6
        if (n > top) {
            val topWord = if (top < 0) -1 else top ushr 6
            for (i in 1..minOf(word - topWord, WORDS.toLong())) bits[((topWord + i) % WORDS).toInt()] = 0
            top = n
        } else if (top - n >= SIZE) {
            return false
        }
        val slot = (word % WORDS).toInt()
        val bit = 1L shl (n and 63).toInt()
        if (bits[slot] and bit != 0L) return false
        bits[slot] = bits[slot] or bit
        return true
    }

    companion object {
        private const val WORDS = 128
        const val SIZE = (WORDS - 1) * 64
    }
}
