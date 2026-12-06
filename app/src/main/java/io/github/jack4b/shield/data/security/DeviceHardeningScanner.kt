package io.github.jack4b.shield.data.security

import android.app.KeyguardManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.scan.PermissionAudit
import io.github.jack4b.shield.engine.security.DeviceHardening
import io.github.jack4b.shield.engine.security.DeviceHardeningInput
import io.github.jack4b.shield.engine.security.HardeningReport
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Zbiera lokalne sygnały konfiguracji systemu (100% offline, bez żadnych zapytań sieciowych)
 * i wylicza wynik twardości telefonu ([HardeningReport], 0–100%).
 */
class DeviceHardeningScanner(private val context: Context) {

    fun scan(): HardeningReport {
        val kg = context.getSystemService(KeyguardManager::class.java)
        val screenLock = kg?.isDeviceSecure ?: true

        val adb = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)

        val devOpts = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)

        val workProfiles = runCatching {
            val um = context.getSystemService(UserManager::class.java)
            ((um?.userProfiles?.size ?: 1) - 1).coerceAtLeast(0)
        }.getOrDefault(0)

        val auditor = PermissionAudit(context)
        val audits = runCatching { auditor.audit() }.getOrDefault(emptyList())
        val userCas = runCatching { auditor.userCaCertificates() }.getOrDefault(emptyList())
        val remoteTools = audits.filter { it.remoteTool != null }.map { it.remoteTool?.displayName ?: it.label }
        val hiddenCount = audits.count { !it.hasLauncherIcon }

        // Aplikacje spoza sklepu z uprawnieniem instalowania pakietów (wektor dropperów Anatsa / Brokewell)
        val unknownInstallers = audits
            .filter { it.sideloaded && io.github.jack4b.shield.engine.scan.ApkCapability.INSTALL_PACKAGES in it.risk.capabilities }
            .map { it.label }

        val patchAgeDays = runCatching {
            val patch = LocalDate.parse(Build.VERSION.SECURITY_PATCH)
            ChronoUnit.DAYS.between(patch, LocalDate.now()).toInt().coerceAtLeast(0)
        }.getOrNull()

        val proxyHost = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            cm?.defaultProxy?.host?.takeIf { it.isNotBlank() }
                ?: System.getProperty("http.proxyHost")?.takeIf { it.isNotBlank() }
        }.getOrNull()

        val privateDnsBypass = runCatching {
            context.appContainer.adblockRuntime.state.value.privateDnsBypass
        }.getOrDefault(false)

        return DeviceHardening.evaluate(
            DeviceHardeningInput(
                screenLockEnabled = screenLock,
                adbEnabled = adb,
                developerOptionsEnabled = devOpts,
                workProfileCount = workProfiles,
                sideloadedUnknownInstallers = unknownInstallers,
                securityPatchAgeDays = patchAgeDays,
                httpProxyHost = proxyHost,
                userCaCount = userCas.size,
                privateDnsBypass = privateDnsBypass,
                remoteAccessApps = remoteTools,
                hiddenAppsCount = hiddenCount,
            ),
        )
    }
}
