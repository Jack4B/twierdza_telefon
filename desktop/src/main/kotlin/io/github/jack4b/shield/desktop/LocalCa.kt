package io.github.jack4b.shield.desktop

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
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * Lokalny urząd certyfikacji filtrowania HTTPS (EC P-256, powstaje na tym komputerze i nigdy go nie opuszcza).
 *
 * Dwa poziomy, bo ograniczenia nazw w certyfikacie **głównym** nie są obowiązkowe (RFC 5280; np. Java ich nie
 * stosuje — wykrył to test), a w **pośrednim** egzekwują je wszyscy (Windows, Chrome, Firefox, Java):
 * - certyfikat główny (instalowany w Windows) podpisuje tylko jeden certyfikat pośredni, a jego klucz jest
 *   **niszczony od razu** — nigdy nie trafia na dysk, więc nikt nie wystawi innego pośredniego;
 * - certyfikat pośredni ma krytyczne **Name Constraints**: wyłącznie domeny z listy filtrowanych stron (z
 *   subdomenami), adresy IP wykluczone. Nawet wykradziony klucz z dysku nie pozwoli podszyć się pod bank.
 * Zmiana listy stron = nowy komplet (Windows pyta ponownie o zaufanie).
 */
class LocalCa(private val dir: File) {
    private val certFile get() = File(dir, "tarcza-ca.cer")
    private val interFile get() = File(dir, "tarcza-ca-intermediate.cer")
    private val keyFile get() = File(dir, "tarcza-ca-intermediate.key")
    private val sitesFile get() = File(dir, "tarcza-ca.sites")

    /** Certyfikat główny (ten instaluje Windows). */
    @Volatile var cert: X509Certificate? = null
        private set
    /** Certyfikat pośredni z ograniczeniem nazw — on podpisuje certyfikaty stron. */
    @Volatile var intermediate: X509Certificate? = null
        private set
    @Volatile private var key: PrivateKey? = null
    private val leafKey: KeyPair by lazy { ecKeyPair() }
    private val contexts = ConcurrentHashMap<String, SSLContext>()

    init {
        load()
    }

    private fun load() {
        runCatching {
            val cf = CertificateFactory.getInstance("X.509")
            cert = cf.generateCertificate(certFile.readBytes().inputStream()) as X509Certificate
            intermediate = cf.generateCertificate(interFile.readBytes().inputStream()) as X509Certificate
            key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
        }.onFailure { cert = null; intermediate = null; key = null }
    }

    /** Domeny, dla których obecny certyfikat może podpisywać. */
    fun sites(): Set<String> = runCatching { sitesFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet() }.getOrDefault(emptySet())

    /** Odcisk SHA-1 (jak „Thumbprint” w Windows). */
    fun thumbprint(): String? = cert?.let { MessageDigest.getInstance("SHA-1").digest(it.encoded).joinToString("") { b -> "%02X".format(b) } }

    fun derFile(): File = certFile

    /** Czy certyfikat trzeba wygenerować (brak, wygasa w ciągu 30 dni albo inna lista stron). */
    fun needsNew(sites: Set<String>): Boolean {
        val c = intermediate ?: return true
        return cert == null || sites != sites() || c.notAfter.time - System.currentTimeMillis() < 30L * 24 * 3600 * 1000
    }

    /** Nowy certyfikat dla [sites]; poprzedni klucz jest nadpisywany (stary certyfikat trzeba usunąć z Windows). */
    @Synchronized
    fun generate(sites: Set<String>) {
        require(sites.isNotEmpty()) { "Lista stron jest pusta" }
        dir.mkdirs()
        val now = System.currentTimeMillis()
        val until = Date(now + 2L * 365 * 86_400_000L)
        val id = java.util.UUID.randomUUID().toString().take(8)
        val ext = JcaX509ExtensionUtils()

        // Główny: klucz tylko w pamięci, porzucany po podpisaniu pośredniego.
        val rootKp = ecKeyPair()
        val rootName = X500Name("CN=Tarcza - filtrowanie stron (lokalny),O=Tarcza,OU=$id")
        val rb = JcaX509v3CertificateBuilder(rootName, serial(), Date(now - 86_400_000L), until, rootName, rootKp.public)
        rb.addExtension(Extension.basicConstraints, true, BasicConstraints(1))
        rb.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.keyCertSign or KeyUsage.cRLSign))
        rb.addExtension(Extension.subjectKeyIdentifier, false, ext.createSubjectKeyIdentifier(rootKp.public))
        val root = JcaX509CertificateConverter().getCertificate(rb.build(JcaContentSignerBuilder("SHA256withECDSA").build(rootKp.private)))

        // Pośredni: ograniczenie nazw do listy stron, bez adresów IP.
        val interKp = ecKeyPair()
        val ib = JcaX509v3CertificateBuilder(root, serial(), Date(now - 86_400_000L), until, X500Name("CN=Tarcza - filtrowane strony,O=Tarcza,OU=$id"), interKp.public)
        ib.addExtension(Extension.basicConstraints, true, BasicConstraints(0))
        ib.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.keyCertSign or KeyUsage.cRLSign))
        ib.addExtension(Extension.subjectKeyIdentifier, false, ext.createSubjectKeyIdentifier(interKp.public))
        ib.addExtension(Extension.authorityKeyIdentifier, false, ext.createAuthorityKeyIdentifier(root))
        val permitted = sites.sorted().map { GeneralSubtree(GeneralName(GeneralName.dNSName, it)) }.toTypedArray()
        val excluded = arrayOf(
            GeneralSubtree(GeneralName(GeneralName.iPAddress, DEROctetString(ByteArray(8)))),
            GeneralSubtree(GeneralName(GeneralName.iPAddress, DEROctetString(ByteArray(32)))),
        ) + io.github.jack4b.shield.engine.web.SensitiveHosts.constraintExclusions(sites)
            .map { GeneralSubtree(GeneralName(GeneralName.dNSName, it)) }
        ib.addExtension(Extension.nameConstraints, true, NameConstraints(permitted, excluded))
        val inter = JcaX509CertificateConverter().getCertificate(ib.build(JcaContentSignerBuilder("SHA256withECDSA").build(rootKp.private)))

        writeAtomic(keyFile, interKp.private.encoded)
        writeAtomic(interFile, inter.encoded)
        writeAtomic(certFile, root.encoded)
        writeAtomic(sitesFile, sites.sorted().joinToString("\n").toByteArray())
        cert = root
        intermediate = inter
        key = interKp.private
        contexts.clear()
    }

    /** Usuwa certyfikat i klucz z dysku (z Windows usuwa [WinWeb.removeCert]). */
    @Synchronized
    fun delete() {
        listOf(keyFile, interFile, certFile, sitesFile).forEach { it.delete() }
        cert = null
        intermediate = null
        key = null
        contexts.clear()
    }

    /** Kontekst TLS z certyfikatem dla [host] (podpisanym przez lokalny urząd), z pamięcią podręczną. */
    fun serverContext(host: String): SSLContext = contexts.getOrPut(host) {
        val root = cert ?: error("Brak certyfikatu")
        val ca = intermediate ?: error("Brak certyfikatu pośredniego")
        val caKey = key ?: error("Brak klucza")
        val now = System.currentTimeMillis()
        val b = JcaX509v3CertificateBuilder(ca, serial(), Date(now - 3_600_000L), Date(now + 90L * 86_400_000L), X500Name("CN=$host"), leafKey.public)
        val ext = JcaX509ExtensionUtils()
        b.addExtension(Extension.basicConstraints, true, BasicConstraints(false))
        b.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.digitalSignature))
        b.addExtension(Extension.extendedKeyUsage, false, ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth))
        b.addExtension(Extension.subjectAlternativeName, false, GeneralNames(GeneralName(GeneralName.dNSName, host)))
        b.addExtension(Extension.authorityKeyIdentifier, false, ext.createAuthorityKeyIdentifier(ca))
        b.addExtension(Extension.subjectKeyIdentifier, false, ext.createSubjectKeyIdentifier(leafKey.public))
        val leaf = JcaX509CertificateConverter().getCertificate(b.build(JcaContentSignerBuilder("SHA256withECDSA").build(caKey)))
        val pwd = CharArray(0)
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("k", leafKey.private, pwd, arrayOf(leaf, ca, root))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, pwd) }
        SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, null, null) }
    }

    /** Czy certyfikat może podpisać [host] (host = domena z listy albo jej subdomena). */
    fun covers(host: String): Boolean = sites().any { host == it || host.endsWith(".$it") }

    private fun serial() = BigInteger(96, SecureRandom()).add(BigInteger.ONE)

    private fun writeAtomic(f: File, data: ByteArray) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeBytes(data)
        f.delete()
        tmp.renameTo(f)
    }

    companion object {
        fun ecKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    }
}
