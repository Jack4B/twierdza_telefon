package io.github.jack4b.shield.engine.security

import io.github.jack4b.shield.engine.scan.ApkCapability
import io.github.jack4b.shield.engine.scan.ApkRiskLevel
import io.github.jack4b.shield.engine.scan.ApkRiskReport

/** Narzędzie zdalnego pulpitu / zdalnego wsparcia — kluczowy wektor oszustw „na pracownika banku” (vishing). */
data class RemoteAccessTool(
    val packageName: String,
    val displayName: String,
    val family: String,
)

/**
 * Katalog narzędzi zdalnego pulpitu (AnyDesk, TeamViewer QuickSupport, RustDesk, AirDroid itd.)
 * najczęściej używanych w atakach vishingowych na klientów polskich i europejskich banków.
 */
object RemoteAccessCatalog {
    private val KNOWN: Map<String, RemoteAccessTool> = listOf(
        RemoteAccessTool("com.anydesk.anydeskandroid", "AnyDesk", "AnyDesk"),
        RemoteAccessTool("com.anydesk.adcontrol.ad1", "AnyDesk Control Plugin", "AnyDesk"),
        RemoteAccessTool("com.anydesk.adcontrol.ad2", "AnyDesk Control Plugin", "AnyDesk"),
        RemoteAccessTool("com.teamviewer.quicksupport.market", "TeamViewer QuickSupport", "TeamViewer"),
        RemoteAccessTool("com.teamviewer.host.market", "TeamViewer Host", "TeamViewer"),
        RemoteAccessTool("com.teamviewer.teamviewer.market.mobile", "TeamViewer Remote Control", "TeamViewer"),
        RemoteAccessTool("com.teamviewer.quicksupport.addon.universal", "TeamViewer Universal Add-On", "TeamViewer"),
        RemoteAccessTool("com.carriez.flutter_hbb", "RustDesk", "RustDesk"),
        RemoteAccessTool("com.sand.airdroid", "AirDroid", "AirDroid"),
        RemoteAccessTool("com.sand.airmirror", "AirMirror", "AirDroid"),
        RemoteAccessTool("com.sand.airdroidkidp", "AirDroid Kids", "AirDroid"),
        RemoteAccessTool("com.sand.airdroidbizc", "AirDroid Business", "AirDroid"),
        RemoteAccessTool("com.splashtop.sos", "Splashtop SOS", "Splashtop"),
        RemoteAccessTool("com.splashtop.streamer.csrs", "Splashtop Streamer", "Splashtop"),
        RemoteAccessTool("com.nanosystems.supremo", "SupRemo", "SupRemo"),
        RemoteAccessTool("com.hoptodesk.app", "HopToDesk", "HopToDesk"),
        RemoteAccessTool("com.zoho.assist", "Zoho Assist", "Zoho Assist"),
        RemoteAccessTool("com.zoho.assist.customer", "Zoho Assist Customer", "Zoho Assist"),
        RemoteAccessTool("com.google.chromeremotedesktop", "Chrome Remote Desktop", "Chrome Remote Desktop"),
        RemoteAccessTool("com.realvnc.viewer.android", "VNC Viewer", "VNC"),
        RemoteAccessTool("com.logmein.rescuemobile", "LogMeIn Rescue", "LogMeIn"),
        RemoteAccessTool("com.awesun.control.service", "AweSun Remote Desktop", "AweSun"),
        RemoteAccessTool("com.todesk.mobile", "ToDesk", "ToDesk"),
    ).associateBy { it.packageName }

    private val HEURISTIC_PREFIXES = listOf(
        "com.anydesk." to "AnyDesk",
        "com.teamviewer.quicksupport." to "TeamViewer",
        "com.teamviewer.host." to "TeamViewer",
        "com.sand.airdroid" to "AirDroid",
        "com.splashtop.sos" to "Splashtop",
    )

    fun match(packageName: String): RemoteAccessTool? {
        val pkg = packageName.trim().lowercase()
        if (pkg.isEmpty()) return null
        KNOWN[pkg]?.let { return it }
        HEURISTIC_PREFIXES.firstOrNull { (prefix, _) -> pkg.startsWith(prefix) }?.let { (_, family) ->
            return RemoteAccessTool(pkg, family, family)
        }
        return null
    }

    fun isRemoteAccess(packageName: String): Boolean = match(packageName) != null
}

/** Konkretny wektor ataku wykryty przez audyt trojanów bankowych i stalkerware. */
enum class TrojanVector {
    /** Aktywna obca usługa ułatwień dostępu (Anatsa, Cerberus, SharkBot, Octo). */
    ACTIVE_ACCESSIBILITY,

    /** Kombinacja trojana bankowego: ułatwienia dostępu + nakładki / SMS / powiadomienia / admin. */
    BANKING_TROJAN_COMBO,

    /** Aplikacja spoza zaufanego sklepu z nakładkami, SMS, dostępem do powiadomień lub adminem. */
    SIDELOADED_SENSITIVE,

    /** Ukryta aplikacja użytkownika bez ikony w launcherze (wzorzec stalkerware). */
    HIDDEN_NO_LAUNCHER_ICON,

    /** Zainstalowane narzędzie zdalnego pulpitu (wektor vishingu „na pracownika banku”). */
    REMOTE_ACCESS_TOOL,

    /** Obcy certyfikat CA dodany przez użytkownika (ryzyko podsłuchu HTTPS / MITM). */
    USER_CA_CERTIFICATE,
}

enum class TrojanThreatLevel { SAFE, WARNING, CRITICAL }

/** Obcy certyfikat CA w magazynie użytkownika (AndroidCAStore alias `user:*`). */
data class UserCaCertificate(
    val alias: String,
    val subject: String,
    val issuer: String,
    val sha256Short: String = "",
)

/** Migawka stanu bezpieczeństwa pojedynczej aplikacji do czystej analizy offline. */
data class AppSecuritySnapshot(
    val packageName: String,
    val label: String,
    val risk: ApkRiskReport,
    /** Uprawnienia/usługi faktycznie WŁĄCZONE (Accessibility, NotificationListener, DeviceAdmin). */
    val activeCapabilities: Set<ApkCapability>,
    /** Czy aplikacja ma przyznane uprawnienie nakładania okien (Settings.canDrawOverlays / AppOps). */
    val overlayGranted: Boolean = false,
    /** Zainstalowana spoza zaufanego sklepu (sideloading). */
    val sideloaded: Boolean = false,
    /** Czy aplikacja użytkownika ma ikonę w launcherze (false = potencjalny stalkerware / ukryty agent). */
    val hasLauncherIcon: Boolean = true,
    /** Czy jest to aplikacja systemowa. */
    val isSystem: Boolean = false,
)

/** Wynik analizy pojedynczej aplikacji w audycie Anti-Trojan / Stalkerware. */
data class TrojanAppFinding(
    val snapshot: AppSecuritySnapshot,
    val vectors: Set<TrojanVector>,
    val remoteTool: RemoteAccessTool? = null,
    val matchedPatterns: List<String> = emptyList(),
    val threatLevel: TrojanThreatLevel,
    val score: Int,
)

/** Pełny raport audytu Anti-Trojan Bankowy, Stalkerware i Anti-Vishing (100% offline). */
data class AntiTrojanReport(
    val level: TrojanThreatLevel,
    val scannedApps: Int,
    val findings: List<TrojanAppFinding>,
    val remoteAccessTools: List<TrojanAppFinding>,
    val hiddenApps: List<TrojanAppFinding>,
    val userCaCertificates: List<UserCaCertificate>,
) {
    val activeAccessibilityCount: Int get() = findings.count { TrojanVector.ACTIVE_ACCESSIBILITY in it.vectors }
    val criticalCount: Int get() = findings.count { it.threatLevel == TrojanThreatLevel.CRITICAL } + userCaCertificates.size
}

/**
 * Silnik audytu trojanów bankowych (Anatsa, Cerberus, SharkBot, Octo), stalkerware i vishingu.
 * W 100% offline, bez heurystyk sieciowych — analizuje wyłącznie realne wektory ataków na Androidzie.
 */
object AntiTrojanAnalyzer {
    private val SENSITIVE_SIDELOAD_CAPS = setOf(
        ApkCapability.OVERLAY,
        ApkCapability.READ_SMS,
        ApkCapability.SEND_SMS,
        ApkCapability.NOTIFICATION_LISTENER,
        ApkCapability.DEVICE_ADMIN,
        ApkCapability.ACCESSIBILITY,
    )

    /**
     * Wykluczenia znanych komponentów bez ikony launchera, które są legalnymi wtyczkami/usługami (np. motywy, słowniki, wtyczki klawiatur).
     * Nie wykluczamy, jeśli mają jednocześnie aktywne usługi lub wrażliwe uprawnienia.
     */
    private val BENIGN_NO_LAUNCHER_HINTS = listOf(".theme.", ".iconpack", ".font.", ".dictionary", ".keyboard.pack")

    fun analyze(
        apps: List<AppSecuritySnapshot>,
        userCaCerts: List<UserCaCertificate>,
    ): AntiTrojanReport {
        val findings = mutableListOf<TrojanAppFinding>()

        for (app in apps) {
            val vectors = linkedSetOf<TrojanVector>()
            val patterns = mutableListOf<String>()
            var score = app.risk.score

            val hasActiveAcc = ApkCapability.ACCESSIBILITY in app.activeCapabilities
            val hasOverlay = app.overlayGranted || ApkCapability.OVERLAY in app.risk.capabilities
            val hasSms = ApkCapability.READ_SMS in app.risk.capabilities || ApkCapability.SEND_SMS in app.risk.capabilities
            val hasNotif = ApkCapability.NOTIFICATION_LISTENER in app.activeCapabilities ||
                ApkCapability.NOTIFICATION_LISTENER in app.risk.capabilities
            val hasAdmin = ApkCapability.DEVICE_ADMIN in app.activeCapabilities ||
                ApkCapability.DEVICE_ADMIN in app.risk.capabilities
            val remoteTool = RemoteAccessCatalog.match(app.packageName)

            if (hasActiveAcc) {
                vectors += TrojanVector.ACTIVE_ACCESSIBILITY
                score += 12
            }

            // Dokładny wektor polskich/europejskich trojanów bankowych (Anatsa/TeaBot, Cerberus, SharkBot, Octo):
            // aktywne ułatwienia dostępu + nakładki / SMS / powiadomienia / admin, szczególnie spoza sklepu.
            val hasBankerCombo = hasActiveAcc && (hasOverlay || hasSms || hasNotif || hasAdmin)
            if (hasBankerCombo) {
                vectors += TrojanVector.BANKING_TROJAN_COMBO
                score += if (app.sideloaded) 20 else 10
                if (hasOverlay) patterns += "Anatsa / Octo"
                if (hasSms || hasNotif) patterns += "Cerberus / SharkBot"
            }

            if (app.sideloaded && (app.overlayGranted || app.risk.capabilities.any { it in SENSITIVE_SIDELOAD_CAPS } || app.activeCapabilities.isNotEmpty())) {
                vectors += TrojanVector.SIDELOADED_SENSITIVE
                score += 8
            }

            val suspiciousHidden = !app.isSystem && !app.hasLauncherIcon && (
                app.sideloaded ||
                    app.activeCapabilities.isNotEmpty() ||
                    app.risk.score >= 3 ||
                    BENIGN_NO_LAUNCHER_HINTS.none { app.packageName.contains(it, ignoreCase = true) }
                )
            if (suspiciousHidden && (app.risk.score >= 2 || app.activeCapabilities.isNotEmpty() || app.sideloaded)) {
                vectors += TrojanVector.HIDDEN_NO_LAUNCHER_ICON
                score += 10
                patterns += "Stalkerware"
            }

            if (remoteTool != null) {
                vectors += TrojanVector.REMOTE_ACCESS_TOOL
                score += 7
                patterns += "Vishing (${remoteTool.family})"
            }

            val level = when {
                TrojanVector.BANKING_TROJAN_COMBO in vectors && app.sideloaded -> TrojanThreatLevel.CRITICAL
                TrojanVector.ACTIVE_ACCESSIBILITY in vectors && app.sideloaded -> TrojanThreatLevel.CRITICAL
                TrojanVector.HIDDEN_NO_LAUNCHER_ICON in vectors && (hasActiveAcc || hasAdmin || hasSms || hasNotif) -> TrojanThreatLevel.CRITICAL
                TrojanVector.BANKING_TROJAN_COMBO in vectors -> TrojanThreatLevel.CRITICAL
                vectors.isNotEmpty() || app.risk.level == ApkRiskLevel.HIGH -> TrojanThreatLevel.WARNING
                else -> TrojanThreatLevel.SAFE
            }

            if (vectors.isNotEmpty() || app.risk.level != ApkRiskLevel.LOW) {
                findings += TrojanAppFinding(
                    snapshot = app,
                    vectors = vectors,
                    remoteTool = remoteTool,
                    matchedPatterns = patterns.distinct(),
                    threatLevel = level,
                    score = score + app.activeCapabilities.sumOf { it.points } * 2,
                )
            }
        }

        val sorted = findings.sortedWith(
            compareByDescending<TrojanAppFinding> { it.threatLevel.ordinal }
                .thenByDescending { it.score },
        )
        val remoteTools = sorted.filter { TrojanVector.REMOTE_ACCESS_TOOL in it.vectors }
        val hiddenApps = sorted.filter { TrojanVector.HIDDEN_NO_LAUNCHER_ICON in it.vectors }

        val overall = when {
            sorted.any { it.threatLevel == TrojanThreatLevel.CRITICAL } || userCaCerts.isNotEmpty() -> TrojanThreatLevel.CRITICAL
            sorted.isNotEmpty() -> TrojanThreatLevel.WARNING
            else -> TrojanThreatLevel.SAFE
        }

        return AntiTrojanReport(
            level = overall,
            scannedApps = apps.size,
            findings = sorted,
            remoteAccessTools = remoteTools,
            hiddenApps = hiddenApps,
            userCaCertificates = userCaCerts,
        )
    }
}
