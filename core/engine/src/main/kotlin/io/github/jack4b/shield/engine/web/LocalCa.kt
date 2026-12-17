package io.github.jack4b.shield.engine.web

import org.bouncycastle.asn1.DEROctetString
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.GeneralSubtree
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.asn1.x509.NameConstraints
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.Date
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager

/**
 * Tryb zakresu lokalnego CA:
 * - [PORTALS] (domyślny, maksymalne bezpieczeństwo): krytyczne X.509 `Name Constraints` pozwalają podpisywać
 *   WYŁĄCZNIE domeny z listy portali (i ich subdomeny) — banki, eID i adresy IP są kryptograficznie wykluczone.
 * - [BROAD] (zaawansowany): wszystkie domeny przeglądarek z twardym `excludedSubtrees` dla banków, bram płatniczych,
 *   domen `gov.pl` oraz adresów IP.
 */
enum class CaMode { PORTALS, BROAD }

/**
 * 2-poziomowy lokalny urząd certyfikacji filtrowania HTTPS (EC P-256, powstaje na urządzeniu i nigdy go nie opuszcza).
 *
 * Architektura bezpieczeństwa (wspólna dla Androida 3.0 i Windows):
 * 1. Certyfikat główny (Root CA, `BasicConstraints(1)`) podpisuje **tylko jeden** certyfikat pośredni, po czym
 *    klucz prywatny Root CA jest natychmiast porzucany w RAM — nigdy nie trafia na dysk.
 * 2. Certyfikat pośredni (Intermediate CA, `BasicConstraints(0)`) ma krytyczne rozszerzenie **X.509 Name Constraints**
 *    egzekwowane przez każdą przeglądarkę (Chrome, Brave, Edge, Firefox, Android Conscrypt, JVM):
 *    - w trybie [CaMode.PORTALS] technicznie nie może wystawić ważnego certyfikatu dla żadnej domeny spoza listy;
 *    - w trybie [CaMode.BROAD] kryptograficznie odrzuca banki, płatności (BLIK/Przelewy24/PayU), `gov.pl` i adresy IP.
 * 3. Dodatkowa warstwa w kodzie ([covers]) zawsze wyklucza adresy IP, hosty lokalne i domeny wrażliwe.
 */
class LocalCa(private val dir: File) {
    private val certFile get() = File(dir, "tarcza-ca.cer")
    private val interFile get() = File(dir, "tarcza-ca-intermediate.cer")
    private val keyFile get() = File(dir, "tarcza-ca-intermediate.key")
    private val sitesFile get() = File(dir, "tarcza-ca.sites")
    private val modeFile get() = File(dir, "tarcza-ca.mode")

    /** Certyfikat główny (instalowany przez użytkownika w magazynie certyfikatów systemu). */
    @Volatile var cert: X509Certificate? = null
        private set

    /** Certyfikat pośredni z krytycznymi Name Constraints — podpisuje certyfikaty liściowe stron. */
    @Volatile var intermediate: X509Certificate? = null
        private set

    @Volatile private var key: PrivateKey? = null
    @Volatile private var currentMode: CaMode = CaMode.PORTALS
    @Volatile private var currentSites: Set<String> = emptySet()

    private val leafKey: KeyPair by lazy { ecKeyPair() }
    private val contexts: MutableMap<String, SSLContext> = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, SSLContext>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SSLContext>?): Boolean = size > 64
        },
    )

    init {
        load()
    }

    private fun load() {
        runCatching {
            val cf = CertificateFactory.getInstance("X.509")
            val loadedRoot = cf.generateCertificate(certFile.readBytes().inputStream()) as X509Certificate
            val loadedInter = cf.generateCertificate(interFile.readBytes().inputStream()) as X509Certificate
            val loadedKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            val loadedMode = runCatching { CaMode.valueOf(modeFile.readText().trim()) }.getOrDefault(CaMode.PORTALS)
            val loadedSites = runCatching {
                sitesFile.readLines().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
            }.getOrDefault(emptySet())
            cert = loadedRoot
            intermediate = loadedInter
            key = loadedKey
            currentMode = loadedMode
            currentSites = loadedSites
        }.onFailure {
            cert = null
            intermediate = null
            key = null
            currentSites = emptySet()
        }
    }

    val isReady: Boolean get() = cert != null && intermediate != null && key != null

    fun mode(): CaMode = currentMode

    fun sites(): Set<String> = currentSites

    fun derFile(): File = certFile

    fun rootCertDer(): ByteArray? = cert?.encoded

    fun rootCertPem(): String? = cert?.encoded?.let { der ->
        val b64 = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(der)
        "-----BEGIN CERTIFICATE-----\n$b64\n-----END CERTIFICATE-----\n"
    }

    /** Krótki odcisk SHA-256 (pierwsze 8 bajtów jak w PermissionAudit / AntiTrojanAudit: `AA:BB:CC:…`). */
    fun sha256Short(): String? = cert?.let { sha256ShortOf(it) }

    /** Pełny 256-bitowy odcisk SHA-256 (hex, 64 znaki) — niepodrabialna weryfikacja własnego CA. */
    fun sha256Full(): String? = cert?.let { sha256FullOf(it) }

    /** Odcisk SHA-1 (kompatybilny z Windows Thumbprint). */
    fun thumbprintSha1(): String? = cert?.let {
        MessageDigest.getInstance("SHA-1").digest(it.encoded).joinToString("") { b -> "%02X".format(b) }
    }

    fun expiresAtMillis(): Long? = intermediate?.notAfter?.time

    /** Czy certyfikat trzeba wygenerować (brak, wygasa < 30 dni, zmienił się tryb albo lista domen w trybie PORTALS). */
    fun needsNew(sites: Set<String>, mode: CaMode = CaMode.PORTALS): Boolean {
        val c = intermediate ?: return true
        if (cert == null || key == null) return true
        if (mode != currentMode) return true
        if (mode == CaMode.PORTALS && normalizeSites(sites) != currentSites) return true
        return c.notAfter.time - System.currentTimeMillis() < 30L * 24 * 3600 * 1000
    }

    /** Generuje nowy 2-poziomowy lokalny CA (klucz Root CA jest niszczony natychmiast po podpisaniu Intermediate). */
    @Synchronized
    fun generate(sites: Set<String> = DEFAULT_PORTAL_SITES, mode: CaMode = CaMode.PORTALS) {
        val cleanSites = normalizeSites(sites)
        if (mode == CaMode.PORTALS) {
            require(cleanSites.isNotEmpty()) { "Lista domen nie może być pusta w trybie Portale" }
        }
        dir.mkdirs()
        val now = System.currentTimeMillis()
        val until = Date(now + 2L * 365 * 86_400_000L)
        val id = java.util.UUID.randomUUID().toString().take(8)
        val ext = JcaX509ExtensionUtils()

        // 1. Root CA — klucz prywatny żyje WYŁĄCZNIE w tej funkcji i nigdy nie trafia na dysk.
        val rootKp = ecKeyPair()
        val rootName = X500Name("CN=Tarcza HTTPS Shield (lokalny CA),O=Tarcza,OU=$id")
        val rb = JcaX509v3CertificateBuilder(rootName, serial(), Date(now - 86_400_000L), until, rootName, rootKp.public)
        rb.addExtension(Extension.basicConstraints, true, BasicConstraints(1))
        rb.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.keyCertSign or KeyUsage.cRLSign))
        rb.addExtension(Extension.subjectKeyIdentifier, false, ext.createSubjectKeyIdentifier(rootKp.public))
        val root = JcaX509CertificateConverter()
            .getCertificate(rb.build(JcaContentSignerBuilder("SHA256withECDSA").build(rootKp.private)))

        // 2. Intermediate CA — krytyczne Name Constraints egzekwowane przez przeglądarki i Conscrypt.
        val interKp = ecKeyPair()
        val interCn = if (mode == CaMode.PORTALS) "Tarcza - filtrowane portale" else "Tarcza - filtrowanie HTTPS"
        val ib = JcaX509v3CertificateBuilder(
            root,
            serial(),
            Date(now - 86_400_000L),
            until,
            X500Name("CN=$interCn,O=Tarcza,OU=$id"),
            interKp.public,
        )
        ib.addExtension(Extension.basicConstraints, true, BasicConstraints(0))
        ib.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.keyCertSign or KeyUsage.cRLSign))
        ib.addExtension(Extension.subjectKeyIdentifier, false, ext.createSubjectKeyIdentifier(interKp.public))
        ib.addExtension(Extension.authorityKeyIdentifier, false, ext.createAuthorityKeyIdentifier(root))

        val ipExclusions = listOf(
            GeneralSubtree(GeneralName(GeneralName.iPAddress, DEROctetString(ByteArray(8)))),  // 0.0.0.0/0
            GeneralSubtree(GeneralName(GeneralName.iPAddress, DEROctetString(ByteArray(32)))), // ::/0
        )
        val constraints = when (mode) {
            CaMode.PORTALS -> {
                val permitted = cleanSites.sorted().map { GeneralSubtree(GeneralName(GeneralName.dNSName, it)) }.toTypedArray()
                // Poczta i konta portali (poczta.wp.pl, konto.onet.pl…) wykluczone kryptograficznie mimo „wp.pl” na liście.
                val mail = SensitiveHosts.constraintExclusions(cleanSites).map { GeneralSubtree(GeneralName(GeneralName.dNSName, it)) }
                NameConstraints(permitted, (ipExclusions + mail).toTypedArray())
            }
            CaMode.BROAD -> {
                val excluded = ipExclusions + (EXCLUDED_SENSITIVE_DOMAINS + SensitiveHosts.constraintExclusions(DEFAULT_PORTAL_SITES)).sorted().distinct().map {
                    GeneralSubtree(GeneralName(GeneralName.dNSName, it))
                }
                NameConstraints(null, excluded.toTypedArray())
            }
        }
        ib.addExtension(Extension.nameConstraints, true, constraints)
        val inter = JcaX509CertificateConverter()
            .getCertificate(ib.build(JcaContentSignerBuilder("SHA256withECDSA").build(rootKp.private)))

        writeAtomic(keyFile, interKp.private.encoded)
        writeAtomic(interFile, inter.encoded)
        writeAtomic(certFile, root.encoded)
        writeAtomic(sitesFile, cleanSites.sorted().joinToString("\n").toByteArray())
        writeAtomic(modeFile, mode.name.toByteArray())

        cert = root
        intermediate = inter
        key = interKp.private
        currentMode = mode
        currentSites = cleanSites
        contexts.clear()
    }

    @Synchronized
    fun delete() {
        listOf(keyFile, interFile, certFile, sitesFile, modeFile).forEach { it.delete() }
        cert = null
        intermediate = null
        key = null
        currentSites = emptySet()
        contexts.clear()
    }

    /** Kontekst TLS z certyfikatem liściowym dla [host] (EC P-256, 90 dni, z ograniczoną pamięcią podręczną LRU). */
    fun serverContext(host: String): SSLContext {
        val cleanHost = host.trim().lowercase().trimEnd('.')
        synchronized(contexts) {
            contexts[cleanHost]?.let { return it }
        }
        require(cert != null) { "Brak certyfikatu głównego CA" }
        val ca = intermediate ?: error("Brak certyfikatu pośredniego CA")
        val caKey = key ?: error("Brak klucza certyfikatu pośredniego")
        val now = System.currentTimeMillis()
        val b = JcaX509v3CertificateBuilder(
            ca,
            serial(),
            Date(now - 3_600_000L),
            Date(now + 90L * 86_400_000L),
            X500Name("CN=$cleanHost"),
            leafKey.public,
        )
        val ext = JcaX509ExtensionUtils()
        b.addExtension(Extension.basicConstraints, true, BasicConstraints(false))
        b.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.digitalSignature))
        b.addExtension(Extension.extendedKeyUsage, false, ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth))
        b.addExtension(Extension.subjectAlternativeName, false, GeneralNames(GeneralName(GeneralName.dNSName, cleanHost)))
        b.addExtension(Extension.authorityKeyIdentifier, false, ext.createAuthorityKeyIdentifier(ca))
        b.addExtension(Extension.subjectKeyIdentifier, false, ext.createSubjectKeyIdentifier(leafKey.public))
        val leaf = JcaX509CertificateConverter()
            .getCertificate(b.build(JcaContentSignerBuilder("SHA256withECDSA").build(caKey)))
        // Bezpośredni X509ExtendedKeyManager zamiast KeyStore("PKCS12") — zero problemów z hasłem/dostawcą
        // na Android Conscrypt (API 29–36), szybszy start i zgodny z RFC 8446 łańcuch [leaf, intermediate].
        val chain = arrayOf(leaf, ca)
        val km = object : X509ExtendedKeyManager() {
            private fun matchesEc(keyType: String?): Boolean =
                keyType == null || keyType.equals("EC", ignoreCase = true) || keyType.startsWith("EC_", ignoreCase = true)

            override fun getClientAliases(keyType: String?, issuers: Array<Principal>?): Array<String>? = null
            override fun chooseClientAlias(keyType: Array<String>?, issuers: Array<Principal>?, socket: Socket?): String? = null
            override fun getServerAliases(keyType: String?, issuers: Array<Principal>?): Array<String>? =
                if (matchesEc(keyType)) arrayOf("k") else null
            override fun chooseServerAlias(keyType: String?, issuers: Array<Principal>?, socket: Socket?): String? =
                if (matchesEc(keyType)) "k" else null
            override fun chooseEngineServerAlias(keyType: String?, issuers: Array<Principal>?, engine: SSLEngine?): String? =
                if (matchesEc(keyType)) "k" else null
            override fun getCertificateChain(alias: String?): Array<X509Certificate>? = if (alias == "k") chain else null
            override fun getPrivateKey(alias: String?): PrivateKey? = if (alias == "k") leafKey.private else null
        }
        val created = SSLContext.getInstance("TLS").apply { init(arrayOf(km), null, null) }
        synchronized(contexts) {
            contexts[cleanHost] = created
        }
        return created
    }

    /**
     * Czy lokalny CA obejmuje [host] (z twardym wykluczeniem IP, domen lokalnych i wrażliwych domen bankowych/eID).
     */
    fun covers(host: String): Boolean {
        if (!isReady) return false
        val h = host.trim().lowercase().trimEnd('.')
        if (h.isEmpty() || '.' !in h || isIpLiteral(h)) return false
        if (h == "localhost" || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".internal")) return false
        if (isSensitiveDomain(h)) return false
        // Poczta, logowanie i konta — nigdy (także poczta.wp.pl pod filtrowanym portalem).
        if (SensitiveHosts.isAccountOrMail(h)) return false
        return when (currentMode) {
            CaMode.PORTALS -> currentSites.any { h == it || h.endsWith(".$it") }
            CaMode.BROAD -> true
        }
    }

    private fun serial() = BigInteger(96, SecureRandom()).add(BigInteger.ONE)

    private fun writeAtomic(f: File, data: ByteArray) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeBytes(data)
        f.delete()
        tmp.renameTo(f)
    }

    companion object {
        fun ecKeyPair(): KeyPair =
            KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

        fun sha256ShortOf(cert: X509Certificate): String =
            MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                .take(8)
                .joinToString(":") { "%02X".format(it) }

        fun sha256FullOf(cert: X509Certificate): String =
            MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                .joinToString("") { "%02x".format(it) }

        fun normalizeSites(sites: Set<String>): Set<String> = sites.mapNotNull { raw ->
            val clean = raw.trim().lowercase()
                .removePrefix("https://").removePrefix("http://")
                .substringBefore('/').substringBefore(':').trimEnd('.')
            if (clean.length < 3 || '.' !in clean || isIpLiteral(clean) || isSensitiveDomain(clean)) null else clean
        }.toSet()

        fun isSensitiveDomain(host: String): Boolean {
            val h = host.trim().lowercase().trimEnd('.')
            return EXCLUDED_SENSITIVE_DOMAINS.any { h == it || h.endsWith(".$it") }
        }

        private fun isIpLiteral(h: String): Boolean =
            h.contains(':') || h.all { it.isDigit() || it == '.' }

        /** Domyślne polskie portale z reklamami first-party i nakładkami RODO (identycznie jak w Tarczy Windows). */
        val DEFAULT_PORTAL_SITES: Set<String> = setOf(
            "wp.pl", "wpimg.pl", "o2.pl", "money.pl", "pudelek.pl", "abczdrowie.pl", "dobreprogramy.pl",
            "fotoblogia.pl", "komorkomania.pl", "gadzetomania.pl", "autokult.pl", "parenting.pl",
            "kafeteria.pl", "benchmark.pl", "onet.pl", "interia.pl", "gazeta.pl", "plotek.pl",
            "sport.pl", "tvn24.pl", "fakt.pl", "se.pl", "natemat.pl", "wykop.pl", "donald.pl", "czyjtonumer.info.pl",
        )

        /**
         * Twarda lista wykluczeń kryptograficznych (Name Constraints `excludedSubtrees` w trybie BROAD
         * oraz blokada w [covers]): banki, bramki płatnicze, eID, administracja, hasła i poczta szyfrowana.
         */
        val EXCLUDED_SENSITIVE_DOMAINS: Set<String> = setOf(
            // Administracja i eID (PL / EU)
            "gov.pl", "epuap.gov.pl", "obywatel.gov.pl", "podatki.gov.pl", "pacjent.gov.pl", "zus.pl",
            // Banki PL
            "pkobp.pl", "ipko.pl", "mbank.pl", "ing.pl", "ingbank.pl", "pekao.com.pl", "pekao24.pl",
            "santander.pl", "bankmillennium.pl", "millennium.pl", "aliorbank.pl", "bnpparibas.pl",
            "velobank.pl", "nestbank.pl", "credit-agricole.pl", "citibank.pl", "citihandlowy.pl",
            "bosbank.pl", "bankpocztowy.pl", "pocztowy.pl", "bankbps.pl", "sgb.pl", "toyotabank.pl",
            "volkswagenbank.pl", "inbank.pl",
            // Płatności i fintech
            "blik.com", "przelewy24.pl", "payu.pl", "payu.com", "tpay.com", "dotpay.pl", "autopay.pl",
            "blue.pl", "stripe.com", "paypal.com", "revolut.com", "wise.com", "zen.com", "curve.com",
            "n26.com", "monzo.com", "starlingbank.com", "klarna.com",
            // Menedżery haseł i komunikatory E2EE / poczta prywatna
            "bitwarden.com", "1password.com", "keepassxc.org", "proton.me", "protonmail.com",
            "tuta.com", "tutanota.com", "signal.org",
            // Sklepy z cert pinning / auth Google i Apple
            "accounts.google.com", "play.google.com", "googleapis.com", "apple.com", "icloud.com",
        )
    }
}
