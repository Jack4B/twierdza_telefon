package io.github.jack4b.shield.engine.scan

/** Ryzykowna zdolność aplikacji (uprawnienie lub usługa systemowa), z wagą. */
enum class ApkCapability(val points: Int) {
    /** Usługa ułatwień dostępu — czyta ekran i klika za użytkownika (trojany bankowe: SpyNote, Hook, Ermac…). */
    ACCESSIBILITY(6),

    /** Administrator urządzenia — utrudnia odinstalowanie, może zablokować telefon. */
    DEVICE_ADMIN(4),

    /** Czyta wszystkie powiadomienia (w tym kody z SMS-ów i komunikatorów). */
    NOTIFICATION_LISTENER(3),
    READ_SMS(4),
    SEND_SMS(4),

    /** Okna nad innymi aplikacjami — fałszywe ekrany logowania banku. */
    OVERLAY(3),
    INSTALL_PACKAGES(2),
    VPN(2),
    CALL_LOG(2),
    CALL_PHONE(1),
    CONTACTS(1),
    MICROPHONE(1),
    CAMERA(1),
    LOCATION(1),
    ALL_APPS(1),
}

enum class ApkRiskLevel { LOW, ELEVATED, HIGH }

data class ApkRiskReport(val capabilities: List<ApkCapability>, val score: Int, val level: ApkRiskLevel)

/**
 * Heurystyka uprawnień APK (offline). To NIE jest wykrywanie malware — tylko podpowiedź,
 * czy aplikacja z nieznanego źródła prosi o zdolności typowe dla trojanów bankowych.
 */
object ApkRisk {

    private val PERMISSIONS = mapOf(
        "android.permission.RECEIVE_SMS" to ApkCapability.READ_SMS,
        "android.permission.READ_SMS" to ApkCapability.READ_SMS,
        "android.permission.SEND_SMS" to ApkCapability.SEND_SMS,
        "android.permission.SYSTEM_ALERT_WINDOW" to ApkCapability.OVERLAY,
        "android.permission.REQUEST_INSTALL_PACKAGES" to ApkCapability.INSTALL_PACKAGES,
        "android.permission.READ_CALL_LOG" to ApkCapability.CALL_LOG,
        "android.permission.PROCESS_OUTGOING_CALLS" to ApkCapability.CALL_LOG,
        "android.permission.CALL_PHONE" to ApkCapability.CALL_PHONE,
        "android.permission.READ_CONTACTS" to ApkCapability.CONTACTS,
        "android.permission.RECORD_AUDIO" to ApkCapability.MICROPHONE,
        "android.permission.CAMERA" to ApkCapability.CAMERA,
        "android.permission.ACCESS_FINE_LOCATION" to ApkCapability.LOCATION,
        "android.permission.ACCESS_BACKGROUND_LOCATION" to ApkCapability.LOCATION,
        "android.permission.QUERY_ALL_PACKAGES" to ApkCapability.ALL_APPS,
    )

    private val SERVICE_PERMISSIONS = mapOf(
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to ApkCapability.ACCESSIBILITY,
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" to ApkCapability.NOTIFICATION_LISTENER,
        "android.permission.BIND_DEVICE_ADMIN" to ApkCapability.DEVICE_ADMIN,
        "android.permission.BIND_VPN_SERVICE" to ApkCapability.VPN,
    )

    /**
     * @param permissions uprawnienia, o które prosi aplikacja (`requestedPermissions`)
     * @param componentPermissions uprawnienia chroniące jej usługi/odbiorniki (np. BIND_ACCESSIBILITY_SERVICE)
     */
    fun analyze(permissions: Collection<String>, componentPermissions: Collection<String>): ApkRiskReport {
        val caps = (permissions.mapNotNull { PERMISSIONS[it] } + componentPermissions.mapNotNull { SERVICE_PERMISSIONS[it] })
            .distinct()
            .sortedByDescending { it.points }
        val score = caps.sumOf { it.points }
        val bankerCombo = ApkCapability.ACCESSIBILITY in caps &&
            caps.any { it == ApkCapability.READ_SMS || it == ApkCapability.OVERLAY || it == ApkCapability.DEVICE_ADMIN }
        val level = when {
            bankerCombo || score >= 12 -> ApkRiskLevel.HIGH
            score >= 4 -> ApkRiskLevel.ELEVATED
            else -> ApkRiskLevel.LOW
        }
        return ApkRiskReport(caps, score, level)
    }
}
