package io.github.jack4b.shield.data.scan

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import io.github.jack4b.shield.engine.scan.ApkCapability
import io.github.jack4b.shield.engine.scan.ApkRisk
import io.github.jack4b.shield.engine.scan.ApkRiskLevel
import io.github.jack4b.shield.engine.scan.ApkRiskReport
import io.github.jack4b.shield.engine.security.AntiTrojanAnalyzer
import io.github.jack4b.shield.engine.security.AntiTrojanReport
import io.github.jack4b.shield.engine.security.AppSecuritySnapshot
import io.github.jack4b.shield.engine.security.RemoteAccessCatalog
import io.github.jack4b.shield.engine.security.RemoteAccessTool
import io.github.jack4b.shield.engine.security.UserCaCertificate
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate

/** Wynik audytu jednej aplikacji (zachowany dla kompatybilności + rozszerzony o wektory trojanów bankowych). */
data class AppAudit(
    val packageName: String,
    val label: String,
    val risk: ApkRiskReport,
    /** Zdolności faktycznie WŁĄCZONE (nie tylko zadeklarowane): ułatwienia dostępu, dostęp do powiadomień, administrator. */
    val active: Set<ApkCapability>,
    /** Zainstalowana spoza sklepu (plik APK, przeglądarka, komunikator). */
    val sideloaded: Boolean,
    /** Czy aplikacja ma przyznaną zgodę na wyświetlanie nakładek nad innymi aplikacjami. */
    val overlayGranted: Boolean = false,
    /** Czy aplikacja użytkownika posiada ikonę w launcherze (false = potencjalny stalkerware). */
    val hasLauncherIcon: Boolean = true,
    /** Wykryte narzędzie zdalnego pulpitu (AnyDesk, TeamViewer, RustDesk, AirDroid…). */
    val remoteTool: RemoteAccessTool? = null,
) {
    /** Poziom do sortowania: włączone ułatwienia dostępu spoza sklepu = najwyżej. */
    val score: Int
        get() = risk.score +
            active.sumOf { it.points } * 2 +
            (if (sideloaded) 3 else 0) +
            (if (overlayGranted) 4 else 0) +
            (if (!hasLauncherIcon) 8 else 0) +
            (if (remoteTool != null) 6 else 0)

    val level: ApkRiskLevel
        get() = when {
            ApkCapability.ACCESSIBILITY in active && sideloaded -> ApkRiskLevel.HIGH
            ApkCapability.ACCESSIBILITY in active && (overlayGranted || ApkCapability.OVERLAY in risk.capabilities) -> ApkRiskLevel.HIGH
            !hasLauncherIcon && (sideloaded || active.isNotEmpty() || risk.score >= 4) -> ApkRiskLevel.HIGH
            remoteTool != null && risk.level == ApkRiskLevel.LOW -> ApkRiskLevel.ELEVATED
            else -> risk.level
        }
}

/**
 * Audyt uprawnień, trojanów bankowych (Anatsa, Cerberus, SharkBot, Octo), stalkerware i vishingu — 100% offline.
 * Sprawdza:
 * - obce aktywne Usługi ułatwień dostępu, dostęp do powiadomień i Administratora urządzenia,
 * - aplikacje spoza zaufanego sklepu z nakładkami (SYSTEM_ALERT_WINDOW), SMS, powiadomieniami lub adminem,
 * - ukryte aplikacje użytkownika bez ikony w launcherze (stalkerware),
 * - narzędzia zdalnego pulpitu (AnyDesk, TeamViewer QuickSupport, RustDesk, AirDroid),
 * - obce certyfikaty CA użytkownika w magazynie AndroidCAStore (wykrywanie podsłuchu HTTPS/MITM).
 */
class PermissionAudit(private val context: Context) {

    private val trustedInstallers = setOf(
        "com.android.vending", "org.fdroid.fdroid", "org.fdroid.basic", "com.aurora.store", "dev.imranr.obtainium",
        "com.huawei.appmarket", "com.sec.android.app.samsungapps", "com.heytap.market", "com.oppo.market", "com.xiaomi.market",
        "com.google.android.packageinstaller.cts", "com.amazon.venezia", "com.looker.droidify", "com.machiav3lli.fdroid", "in.sunilpaulmathew.izzyondroid",
    )

    fun audit(includeSystem: Boolean = false): List<AppAudit> {
        val pm = context.packageManager
        val accessibility = enabledComponents(Settings.Secure.getString(context.contentResolver, "enabled_accessibility_services"))
        val listeners = enabledComponents(Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners"))
        val admins = runCatching {
            context.getSystemService(DevicePolicyManager::class.java)?.activeAdmins?.map { it.packageName }?.toSet()
        }.getOrNull().orEmpty()
        val appOps = runCatching { context.getSystemService(AppOpsManager::class.java) }.getOrNull()
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS
        @Suppress("DEPRECATION")
        val packages = runCatching { pm.getInstalledPackages(flags) }.getOrElse { pm.getInstalledPackages(PackageManager.GET_PERMISSIONS) }
        return packages.asSequence()
            .filter { it.packageName != context.packageName }
            .filter { p ->
                val ai = p.applicationInfo ?: return@filter false
                includeSystem || ai.flags and ApplicationInfo.FLAG_SYSTEM == 0 || ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
            }
            .map { p ->
                val ai = p.applicationInfo!!
                val componentPerms = p.services.orEmpty().mapNotNull { it.permission } + p.receivers.orEmpty().mapNotNull { it.permission }
                val risk = ApkRisk.analyze(p.requestedPermissions.orEmpty().toList(), componentPerms)
                val active = buildSet {
                    if (p.packageName in accessibility) add(ApkCapability.ACCESSIBILITY)
                    if (p.packageName in listeners) add(ApkCapability.NOTIFICATION_LISTENER)
                    if (p.packageName in admins) add(ApkCapability.DEVICE_ADMIN)
                }
                val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                val overlayGranted = hasOverlayPermission(appOps, ai.uid, p.packageName, risk)
                val hasLauncher = isSystem || pm.getLaunchIntentForPackage(p.packageName) != null
                AppAudit(
                    packageName = p.packageName,
                    label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(p.packageName),
                    risk = risk,
                    active = active,
                    sideloaded = sideloaded(p.packageName),
                    overlayGranted = overlayGranted,
                    hasLauncherIcon = hasLauncher,
                    remoteTool = RemoteAccessCatalog.match(p.packageName),
                )
            }
            .sortedByDescending { it.score }
            .toList()
    }

    /** Pełny raport Anti-Trojan Bankowy / Stalkerware / Anti-Vishing / Certyfikaty CA użytkownika. */
    fun fullSecurityAudit(includeSystem: Boolean = false): AntiTrojanReport {
        val audits = audit(includeSystem)
        val snapshots = audits.map { a ->
            AppSecuritySnapshot(
                packageName = a.packageName,
                label = a.label,
                risk = a.risk,
                activeCapabilities = a.active,
                overlayGranted = a.overlayGranted,
                sideloaded = a.sideloaded,
                hasLauncherIcon = a.hasLauncherIcon,
                isSystem = false,
            )
        }
        return AntiTrojanAnalyzer.analyze(snapshots, userCaCertificates())
    }

    /** Szybkie sprawdzenie zainstalowanych narzędzi zdalnego pulpitu (dla tarczy Anti-Vishing przy połączeniu). */
    fun installedRemoteAccessTools(): List<RemoteAccessTool> = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getInstalledPackages(0)
            .mapNotNull { RemoteAccessCatalog.match(it.packageName) }
            .distinctBy { it.family }
    }.getOrDefault(emptyList())

    /** Odczytuje obce certyfikaty CA dodane przez użytkownika (`AndroidCAStore`, aliasy `user:*` — ryzyko MITM). */
    fun userCaCertificates(): List<UserCaCertificate> = runCatching {
        val ownCa = runCatching {
            (context.applicationContext as? io.github.jack4b.shield.ShieldApp)?.container?.httpsShieldManager
        }.getOrNull()
        val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        val list = mutableListOf<UserCaCertificate>()
        val aliases = ks.aliases()
        while (aliases.hasMoreElements()) {
            val alias = aliases.nextElement()
            if (!alias.startsWith("user:")) continue
            val cert = ks.getCertificate(alias) as? X509Certificate ?: continue
            // Własny lokalny CA Tarczy (porównanie pełnego 256-bitowego SHA-256!) — nie zgłaszamy fałszywego alarmu na siebie;
            // KAŻDY inny certyfikat użytkownika nadal wywołuje krytyczny alarm Anty-Trojan!
            if (ownCa != null && ownCa.isOwnCaCertificate(cert)) continue
            val sha = runCatching {
                MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                    .take(8)
                    .joinToString(":") { "%02X".format(it) }
            }.getOrDefault("")
            list += UserCaCertificate(
                alias = alias,
                subject = cert.subjectX500Principal?.name ?: alias,
                issuer = cert.issuerX500Principal?.name ?: "",
                sha256Short = sha,
            )
        }
        list
    }.getOrDefault(emptyList())

    private fun hasOverlayPermission(appOps: AppOpsManager?, uid: Int, pkg: String, risk: ApkRiskReport): Boolean {
        if (ApkCapability.OVERLAY !in risk.capabilities) return false
        return runCatching {
            val mode = appOps?.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, pkg)
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    private fun sideloaded(pkg: String): Boolean = runCatching {
        val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(pkg).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(pkg)
        }
        installer == null || installer !in trustedInstallers
    }.getOrDefault(false)

    private fun enabledComponents(raw: String?): Set<String> =
        raw.orEmpty().split(':').mapNotNull { ComponentName.unflattenFromString(it)?.packageName }.toSet()
}
