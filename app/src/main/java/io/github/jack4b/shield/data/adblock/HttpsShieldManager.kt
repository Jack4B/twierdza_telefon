package io.github.jack4b.shield.data.adblock

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.security.KeyChain
import io.github.jack4b.shield.engine.apps.BankingApps
import io.github.jack4b.shield.engine.web.CaMode
import io.github.jack4b.shield.engine.web.LocalCa
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate

data class HttpsCaStatus(
    val generated: Boolean = false,
    val installedInSystem: Boolean = false,
    val mode: CaMode = CaMode.PORTALS,
    val sitesCount: Int = 0,
    val sha256Short: String? = null,
    val expiresAtMillis: Long? = null,
    val needsRegeneration: Boolean = false,
    val detectedBrowsers: List<String> = emptyList(),
    val detectedBrowserEntries: List<Pair<String, String>> = emptyList(),
)

/**
 * Zarządca lokalnego certyfikatu CA Tarczy 3.0 na Androidzie:
 * - przechowuje klucz pośredni wyłącznie w prywatnym katalogu aplikacji (`filesDir/https_ca`),
 * - sprawdza po pełnym 256-bitowym odcisku SHA-256 czy certyfikat główny Tarczy jest zainstalowany w `AndroidCAStore`,
 * - pozwala [PermissionAudit] bezpiecznie rozpoznać własny CA Tarczy (bez wyłączania wykrywania obcych CA MITM!),
 * - ogranicza filtrowanie HTTPS wyłącznie do zainstalowanych przeglądarek ([isSupportedBrowser]), nigdy aplikacji natywnych.
 */
class HttpsShieldManager(context: Context) {
    private val app = context.applicationContext
    val ca = LocalCa(File(app.filesDir, "https_ca"))

    @Volatile private var dynamicBrowserPackages: Set<String> = emptySet()
    @Volatile private var dynamicBrowserLabels: List<String> = emptyList()
    @Volatile private var dynamicBrowserEntries: List<Pair<String, String>> = emptyList()

    private val _status = MutableStateFlow(HttpsCaStatus())
    val status: StateFlow<HttpsCaStatus> = _status.asStateFlow()

    /**
     * Wykrywa wszystkie zainstalowane przeglądarki obsługujące `https://` (`CATEGORY_BROWSABLE`),
     * dzięki czemu działają automatycznie m.in. IronFox, Fennec, Cromite, Waterfox, Chrome, Brave i Firefox —
     * z twardym wykluczeniem aplikacji bankowych, eID, Tor Browser i samej Tarczy.
     */
    fun refreshDetectedBrowsers(): Set<String> {
        val pm = app.packageManager
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val resolved = runCatching {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }.getOrDefault(emptyList())
        val byPkg = LinkedHashMap<String, String>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == app.packageName || pkg.startsWith("io.github.jack4b.shield")) continue
            if (pkg in EXCLUDED_BROWSER_PACKAGES || BankingApps.isBankingOrEid(pkg)) continue
            if (pkg in byPkg) continue
            val label = runCatching {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(appInfo).toString()
            }.getOrDefault(pkg)
            byPkg[pkg] = label
        }
        val sortedEntries = byPkg.entries
            .sortedBy { it.value.lowercase() }
            .map { it.key to it.value }
        dynamicBrowserPackages = byPkg.keys.toSet()
        dynamicBrowserEntries = sortedEntries
        dynamicBrowserLabels = sortedEntries.map { it.second }
        return dynamicBrowserPackages
    }

    /** Czy [packageName] to znana lub wykryta w systemie przeglądarka (nigdy bank / eID / Tor / wykluczona przez użytkownika). */
    fun isSupportedBrowser(packageName: String?, excludedBrowsers: Set<String> = emptySet()): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (packageName == app.packageName ||
            packageName in excludedBrowsers ||
            packageName in EXCLUDED_BROWSER_PACKAGES ||
            BankingApps.isBankingOrEid(packageName)
        ) {
            return false
        }
        if (packageName in KNOWN_BROWSER_PACKAGES) return true
        val dyn = dynamicBrowserPackages.ifEmpty { refreshDetectedBrowsers() }
        return packageName in dyn
    }

    fun refresh(sites: Set<String> = ca.sites().ifEmpty { LocalCa.DEFAULT_PORTAL_SITES }, mode: CaMode = ca.mode()): HttpsCaStatus {
        refreshDetectedBrowsers()
        val st = computeStatus(sites, mode)
        _status.value = st
        return st
    }

    fun generate(sites: Set<String>, mode: CaMode): HttpsCaStatus {
        ca.generate(sites, mode)
        return refresh(sites, mode)
    }

    fun delete(): HttpsCaStatus {
        ca.delete()
        return refresh(LocalCa.DEFAULT_PORTAL_SITES, CaMode.PORTALS)
    }

    /**
     * Zapisuje certyfikat główny CA (`tarcza-ca.crt`, format PEM) do publicznego folderu `Pobrane` (`Downloads`)
     * przez `MediaStore.Downloads` (Android 10–16, bez żadnych uprawnień do pamięci!).
     * Wymagane na Androidzie 11+ (Realme UI, ColorOS, Pixel, Samsung), gdzie system wymaga instalacji CA
     * ręcznie w Ustawieniach zamiast przez `KeyChain.createInstallIntent()`.
     */
    fun exportToDownloads(): Result<String> = runCatching {
        val pem = ca.rootCertPem()?.toByteArray(Charsets.US_ASCII) ?: error("Najpierw wygeneruj lokalny CA")
        val resolver = app.contentResolver
        val collection = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        // Usuń poprzedni nasz plik o tej nazwie (żeby nie tworzyło tarcza-ca (1).crt, (2).crt...).
        runCatching {
            resolver.delete(
                collection,
                "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(EXPORT_FILE_NAME),
            )
        }
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, EXPORT_FILE_NAME)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/x-x509-ca-cert")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: error("Nie udało się utworzyć pliku w Pobrane")
        try {
            resolver.openOutputStream(uri)?.use { it.write(pem) } ?: error("Brak dostępu do strumienia zapisu")
            values.clear()
            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        "Downloads/$EXPORT_FILE_NAME"
    }

    /** Zapisuje certyfikat CA do dowolnego pliku wybranego przez użytkownika (SAF). */
    fun exportToUri(uri: android.net.Uri): Result<Unit> = runCatching {
        val pem = ca.rootCertPem()?.toByteArray(Charsets.US_ASCII) ?: error("Brak certyfikatu CA")
        app.contentResolver.openOutputStream(uri)?.use { it.write(pem) } ?: error("Nie udało się zapisać pliku")
    }

    /** Otwiera ekran Ustawień bezpieczeństwa Androida (do instalacji certyfikatu CA na Androidzie 11–16). */
    fun openSecuritySettingsIntent(): Intent =
        Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Starszy intencja KeyChain (działa jeszcze na Androidzie 10; na 11+ system odsyła do Ustawień). */
    fun createInstallIntent(): Intent? {
        val der = ca.rootCertDer() ?: return null
        return KeyChain.createInstallIntent().apply {
            putExtra(KeyChain.EXTRA_CERTIFICATE, der)
            putExtra(KeyChain.EXTRA_NAME, "Tarcza HTTPS Shield")
        }
    }

    /** Czy podany certyfikat z `AndroidCAStore` to DOKŁADNIE nasz lokalny CA (porównanie pełnego SHA-256). */
    fun isOwnCaCertificate(cert: X509Certificate): Boolean {
        val expected = ca.sha256Full() ?: return false
        return runCatching { LocalCa.sha256FullOf(cert) == expected }.getOrDefault(false)
    }

    /** Czy nasz lokalny CA jest faktycznie zainstalowany i aktywny w magazynie użytkownika (`AndroidCAStore`). */
    fun isCaInstalledInSystem(): Boolean {
        val expected = ca.sha256Full() ?: return false
        return runCatching {
            val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                if (!alias.startsWith("user:")) continue
                val cert = ks.getCertificate(alias) as? X509Certificate ?: continue
                if (LocalCa.sha256FullOf(cert) == expected) return@runCatching true
            }
            false
        }.getOrDefault(false)
    }

    private fun computeStatus(desiredSites: Set<String>, desiredMode: CaMode): HttpsCaStatus {
        val ready = ca.isReady
        return HttpsCaStatus(
            generated = ready,
            installedInSystem = ready && isCaInstalledInSystem(),
            mode = ca.mode(),
            sitesCount = ca.sites().size,
            sha256Short = ca.sha256Short(),
            expiresAtMillis = ca.expiresAtMillis(),
            needsRegeneration = ready && ca.needsNew(desiredSites, desiredMode),
            detectedBrowsers = dynamicBrowserLabels,
            detectedBrowserEntries = dynamicBrowserEntries,
        )
    }

    companion object {
        const val EXPORT_FILE_NAME = "tarcza-ca.crt"

        /**
         * Przeglądarki wspierające certyfikaty CA użytkownika na Androidzie 10–16.
         * Uzupełniane dynamicznie przez [refreshDetectedBrowsers] dla dowolnej przeglądarki zainstalowanej w systemie.
         * Aplikacje natywne (banki, komunikatory, sklepy, media społecznościowe) NIGDY nie są przechwytywane —
         * ich ruch TLS zawsze idzie czystym Passthrough (zero ryzyka zepsucia Certificate Pinning).
         */
        val KNOWN_BROWSER_PACKAGES: Set<String> = setOf(
            "com.android.chrome",
            "com.chrome.beta",
            "com.chrome.dev",
            "com.chrome.canary",
            "com.brave.browser",
            "com.brave.browser_beta",
            "com.brave.browser_nightly",
            "com.microsoft.emmx",
            "com.microsoft.emmx.beta",
            "com.sec.android.app.sbrowser",
            "com.sec.android.app.sbrowser.beta",
            "com.opera.browser",
            "com.opera.browser.beta",
            "com.opera.mini.native",
            "com.opera.gx",
            "com.opera.touch",
            "com.vivaldi.browser",
            "com.kiwibrowser.browser",
            "org.cromite.cromite",
            "org.bromite.bromite",
            "app.vanadium.browser",
            "us.spotco.mulch",
            "com.duckduckgo.mobile.android",
            "org.mozilla.firefox",
            "org.mozilla.fenix",
            "org.mozilla.firefox_beta",
            "org.mozilla.fennec_fdroid",
            "org.ironfoxoss.ironfox",
            "org.ironfoxoss.ironfox.nightly",
            "us.spotco.fennec_dos",
            "io.github.forkmaintainers.iceraven",
            "net.waterfox.android.release",
            "net.waterfox.android.beta",
            "com.ecosia.android",
            "com.mi.globalbrowser",
            "com.android.browser",
            "com.heytap.browser",
            "com.coloros.browser",
            "com.oppo.browser",
            "com.huawei.browser",
            "com.yandex.browser",
            "com.qwant.liberty",
            "com.kagi.orion",
            "mark.via.gp",
            "com.mycompany.app.soulbrowser",
            "org.adblockplus.browser",
        )

        /**
         * Przeglądarki sieci Tor — nigdy nie powinny być przechwytywane przez MITM (zachowanie anonimowości obwodu Tor).
         * Wszystkie pozostałe przeglądarki (w tym IronFox/Firefox z opcją certyfikatów innych firm) można włączać i wyłączać
         * 1 kliknięciem na ekranie Tarczy HTTPS, a wyłącznik awaryjny i tak chroni je przed brakiem zaufania do CA.
         */
        val EXCLUDED_BROWSER_PACKAGES: Set<String> = setOf(
            "org.torproject.torbrowser",
            "org.torproject.torbrowser_alpha",
            "ch.protonmail.android",
            "ch.protonmail.android.beta",
            "me.proton.android.mail",
            "me.proton.android.calendar",
            "me.proton.android.drive",
            "proton.android.pass",
            "ch.protonvpn.android",
            "org.thoughtcrime.securesms",
            "com.whatsapp",
            "org.telegram.messenger",
        )

        fun isSupportedBrowser(packageName: String?, excludedBrowsers: Set<String> = emptySet()): Boolean =
            packageName != null &&
                packageName !in excludedBrowsers &&
                packageName !in EXCLUDED_BROWSER_PACKAGES &&
                packageName in KNOWN_BROWSER_PACKAGES
    }
}
