package io.github.jack4b.shield.data.scan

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

/** Wynik audytu jednej aplikacji. */
data class AppAudit(
    val packageName: String,
    val label: String,
    val risk: ApkRiskReport,
    /** Zdolności faktycznie WŁĄCZONE (nie tylko zadeklarowane): ułatwienia dostępu, dostęp do powiadomień, administrator. */
    val active: Set<ApkCapability>,
    /** Zainstalowana spoza sklepu (plik APK, przeglądarka, komunikator). */
    val sideloaded: Boolean,
) {
    /** Poziom do sortowania: włączone ułatwienia dostępu spoza sklepu = najwyżej. */
    val score: Int get() = risk.score + active.sumOf { it.points } * 2 + (if (sideloaded) 3 else 0)
    val level: ApkRiskLevel
        get() = when {
            ApkCapability.ACCESSIBILITY in active && sideloaded -> ApkRiskLevel.HIGH
            else -> risk.level
        }
}

/**
 * Audyt uprawnień zainstalowanych aplikacji — offline, na podstawie manifestów i ustawień systemu.
 * Najczęstszy wektor polskich oszustw: „aplikacja kuriera/banku” z ułatwieniami dostępu i SMS-ami.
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
                val componentPerms = p.services.orEmpty().mapNotNull { it.permission } + p.receivers.orEmpty().mapNotNull { it.permission }
                val risk = ApkRisk.analyze(p.requestedPermissions.orEmpty().toList(), componentPerms)
                val active = buildSet {
                    if (p.packageName in accessibility) add(ApkCapability.ACCESSIBILITY)
                    if (p.packageName in listeners) add(ApkCapability.NOTIFICATION_LISTENER)
                    if (p.packageName in admins) add(ApkCapability.DEVICE_ADMIN)
                }
                AppAudit(
                    p.packageName,
                    runCatching { pm.getApplicationLabel(p.applicationInfo!!).toString() }.getOrDefault(p.packageName),
                    risk, active, sideloaded(p.packageName),
                )
            }
            .sortedByDescending { it.score }
            .toList()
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
