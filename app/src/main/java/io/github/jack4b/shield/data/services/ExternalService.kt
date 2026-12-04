package io.github.jack4b.shield.data.services

import androidx.annotation.StringRes
import io.github.jack4b.shield.R

enum class KeyRequirement { REQUIRED, OPTIONAL, NONE }

enum class ServiceArea(@StringRes val label: Int) { LINKS(R.string.area_links), CALLS(R.string.area_calls), IP(R.string.area_ip), FILES(R.string.area_files) }

/** Sposób działania — decyduje o tym, gdzie serwis jest pokazany i co wysyła. */
enum class ServiceKind(@StringRes val label: Int, @StringRes val explanation: Int) {
    FEED(R.string.kind_feed, R.string.kind_feed_text),
    ONLINE(R.string.kind_online, R.string.kind_online_text),
    NUMBERS(R.string.kind_numbers, R.string.kind_numbers_text),
}

/** Krok kreatora zdobywania klucza. */
data class KeyStep(@StringRes val text: Int, val url: String? = null, @StringRes val linkLabel: Int? = null)

/**
 * Katalog opcjonalnych serwisów zewnętrznych. Każdy opisuje wprost, CO i DOKĄD wysyła —
 * te teksty są pokazywane użytkownikowi przed wyrażeniem zgody.
 */
enum class ExternalService(
    val id: String,
    val displayName: String,
    @StringRes val description: Int,
    val area: ServiceArea,
    val kind: ServiceKind,
    val keyRequirement: KeyRequirement,
    /** Host, do którego idą zapytania (pokazywany w UI). */
    val host: String,
    /** Co dokładnie opuszcza urządzenie. */
    @StringRes val dataSent: Int,
    /** Gdzie użytkownik zdobywa klucz (otwierane tylko po tapnięciu). */
    val keyUrl: String? = null,
    /** Walidacja formatu klucza (tylko podpowiedź, nie blokada). */
    val keyPattern: Regex? = null,
    @StringRes val keyHint: Int? = null,
    /** Czy integracja jest już zaimplementowana. */
    /** Kreator: jak zdobyć klucz, krok po kroku. */
    val keySteps: List<KeyStep> = emptyList(),
    /** Serwisy z tym samym [keyId] dzielą jeden klucz (np. URLhaus i ThreatFox — konto abuse.ch). */
    val keyId: String = id,
    /** Dodatkowa uwaga wyświetlana na ekranie serwisu. */
    @StringRes val note: Int? = null,
    /** Lista pobierana na telefon (bazy offline i lista numerów PhoneBlock). */
    val downloadable: Boolean = kind == ServiceKind.FEED,
) {
    CERT_POLSKA(
        id = "cert_polska",
        displayName = "CERT Polska",
        description = R.string.svc_cert_polska_description,
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.NONE,
        host = "hole.cert.pl",
        dataSent = R.string.svc_cert_polska_datasent,
        note = R.string.svc_cert_polska_note,
    ),
    KADHOSTS(
        id = "kadhosts",
        displayName = "KAD — Polskie Filtry",
        description = R.string.svc_kadhosts_description,
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.NONE,
        host = "raw.githubusercontent.com",
        dataSent = R.string.svc_kadhosts_datasent,
        note = R.string.svc_kadhosts_note,
    ),
    HAGEZI(
        id = "hagezi_tif",
        displayName = "HaGeZi Threat Intelligence",
        description = R.string.svc_hagezi_tif_description,
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.NONE,
        host = "raw.githubusercontent.com",
        dataSent = R.string.svc_hagezi_tif_datasent,
        note = R.string.svc_hagezi_tif_note,
    ),
    OPENPHISH(
        id = "openphish",
        displayName = "OpenPhish",
        description = R.string.svc_openphish_description,
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.NONE,
        host = "openphish.com",
        dataSent = R.string.svc_openphish_datasent,
    ),
    URLHAUS(
        id = "urlhaus",
        displayName = "URLhaus",
        description = R.string.svc_urlhaus_description,
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "urlhaus-api.abuse.ch",
        dataSent = R.string.svc_urlhaus_datasent,
        keyUrl = "https://auth.abuse.ch/",
        keyHint = R.string.svc_urlhaus_keyhint,
        keySteps = ABUSE_CH_STEPS,
        keyId = ABUSE_CH_KEY,
    ),
    THREATFOX(
        id = "threatfox",
        displayName = "ThreatFox",
        description = R.string.svc_threatfox_description,
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "threatfox-api.abuse.ch",
        dataSent = R.string.svc_threatfox_datasent,
        keyUrl = "https://auth.abuse.ch/",
        keyHint = R.string.svc_threatfox_keyhint,
        keySteps = ABUSE_CH_STEPS,
        keyId = ABUSE_CH_KEY,
        note = R.string.svc_threatfox_note,
    ),
    MALWAREBAZAAR(
        id = "malwarebazaar",
        displayName = "MalwareBazaar",
        description = R.string.svc_malwarebazaar_description,
        area = ServiceArea.FILES,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "mb-api.abuse.ch",
        dataSent = R.string.svc_malwarebazaar_datasent,
        keyUrl = "https://auth.abuse.ch/",
        keyHint = R.string.svc_malwarebazaar_keyhint,
        keySteps = ABUSE_CH_STEPS,
        keyId = ABUSE_CH_KEY,
        note = R.string.svc_malwarebazaar_note,
    ),
    VIRUSTOTAL(
        id = "virustotal",
        displayName = "VirusTotal",
        description = R.string.svc_virustotal_description,
        area = ServiceArea.LINKS,
        kind = ServiceKind.ONLINE,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "www.virustotal.com",
        dataSent = R.string.svc_virustotal_datasent,
        keyUrl = "https://www.virustotal.com/gui/my-apikey",
        keyPattern = Regex("^[0-9a-f]{64}$"),
        keyHint = R.string.svc_virustotal_keyhint,
        keySteps = listOf(
            KeyStep(R.string.svc_step_1, "https://www.virustotal.com/gui/join-us", R.string.svc_step_1_label),
            KeyStep(R.string.svc_step_2, "https://www.virustotal.com/gui/my-apikey", R.string.svc_step_2_label),
            KeyStep(R.string.svc_step_3),
        ),
    ),
    KASPERSKY_OPENTIP(
        id = "kaspersky_opentip",
        displayName = "Kaspersky OpenTIP",
        description = R.string.svc_opentip_description,
        area = ServiceArea.FILES,
        kind = ServiceKind.ONLINE,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "opentip.kaspersky.com",
        dataSent = R.string.svc_opentip_datasent,
        keyUrl = "https://opentip.kaspersky.com/token",
        keyHint = R.string.svc_opentip_keyhint,
        keySteps = listOf(
            KeyStep(R.string.svc_step_opentip_1, "https://opentip.kaspersky.com/", R.string.svc_step_opentip_1_label),
            KeyStep(R.string.svc_step_opentip_2, "https://opentip.kaspersky.com/token", R.string.svc_step_opentip_2_label),
            KeyStep(R.string.svc_step_opentip_3),
        ),
    ),
    KOODOUS(
        id = "koodous",
        displayName = "Koodous",
        description = R.string.svc_koodous_description,
        area = ServiceArea.FILES,
        kind = ServiceKind.ONLINE,
        keyRequirement = KeyRequirement.OPTIONAL,
        host = "developer.koodous.com",
        dataSent = R.string.svc_koodous_datasent,
        keyUrl = "https://koodous.com/settings/developers",
        keyHint = R.string.svc_koodous_keyhint,
        keySteps = listOf(
            KeyStep(R.string.svc_step_koodous_1, "https://koodous.com/", R.string.svc_step_koodous_1_label),
            KeyStep(R.string.svc_step_koodous_2, "https://koodous.com/settings/developers", R.string.svc_step_koodous_2_label),
        ),
        note = R.string.svc_koodous_note,
    ),
    CIRCL_HASHLOOKUP(
        id = "circl_hashlookup",
        displayName = "CIRCL hashlookup",
        description = R.string.svc_circl_description,
        area = ServiceArea.FILES,
        kind = ServiceKind.ONLINE,
        keyRequirement = KeyRequirement.NONE,
        host = "hashlookup.circl.lu",
        dataSent = R.string.svc_circl_datasent,
        note = R.string.svc_circl_note,
    ),
    GOOGLE_SAFE_BROWSING(
        id = "google_safe_browsing",
        displayName = "Google Safe Browsing",
        description = R.string.svc_google_safe_browsing_description,
        area = ServiceArea.LINKS,
        kind = ServiceKind.ONLINE,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "safebrowsing.googleapis.com",
        dataSent = R.string.svc_google_safe_browsing_datasent,
        keyUrl = "https://console.cloud.google.com/apis/credentials",
        keyPattern = Regex("^AIza[0-9A-Za-z_-]{35}$"),
        keyHint = R.string.svc_google_safe_browsing_keyhint,
        keySteps = listOf(
            KeyStep(R.string.svc_step_4, "https://console.cloud.google.com/projectcreate", R.string.svc_step_4_label),
            KeyStep(R.string.svc_step_5, "https://console.cloud.google.com/apis/library/safebrowsing.googleapis.com", R.string.svc_step_5_label),
            KeyStep(R.string.svc_step_6, "https://console.cloud.google.com/apis/credentials", R.string.svc_step_6_label),
            KeyStep(R.string.svc_step_7),
        ),
    ),
    ABUSEIPDB(
        id = "abuseipdb",
        displayName = "AbuseIPDB",
        description = R.string.svc_abuseipdb_description,
        area = ServiceArea.IP,
        kind = ServiceKind.ONLINE,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "api.abuseipdb.com",
        dataSent = R.string.svc_abuseipdb_datasent,
        keyUrl = "https://www.abuseipdb.com/account/api",
        keyPattern = Regex("^[0-9a-f]{80}$"),
        keyHint = R.string.svc_abuseipdb_keyhint,
        keySteps = listOf(
            KeyStep(R.string.svc_step_8, "https://www.abuseipdb.com/register", R.string.svc_step_8_label),
            KeyStep(R.string.svc_step_9, "https://www.abuseipdb.com/account/api", R.string.svc_step_9_label),
            KeyStep(R.string.svc_step_10),
        ),
    ),
    PHONEBLOCK(
        id = "phoneblock",
        displayName = "PhoneBlock",
        description = R.string.svc_phoneblock_description,
        area = ServiceArea.CALLS,
        kind = ServiceKind.NUMBERS,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "phoneblock.net",
        dataSent = R.string.svc_phoneblock_datasent,
        keyUrl = "https://phoneblock.net/phoneblock/settings",
        keyHint = R.string.svc_phoneblock_keyhint,
        keySteps = listOf(
            KeyStep(R.string.svc_step_11, "https://phoneblock.net/phoneblock/login", R.string.svc_step_11_label),
            KeyStep(R.string.svc_step_12, "https://phoneblock.net/phoneblock/settings", R.string.svc_step_12_label),
            KeyStep(R.string.svc_step_13),
        ),
        note = R.string.svc_phoneblock_note,
        downloadable = true,
    ),
    ODEBRAC_TELEFON(
        id = "odebractelefon",
        displayName = "OdebraćTelefon.pl",
        description = R.string.svc_odebrac_description,
        area = ServiceArea.CALLS,
        kind = ServiceKind.NUMBERS,
        keyRequirement = KeyRequirement.NONE,
        host = "odebractelefon.pl",
        dataSent = R.string.svc_call_online_datasent,
        note = R.string.svc_odebrac_note,
        downloadable = false,
    ),
    NIEZNANY_NUMER(
        id = "nieznany_numer",
        displayName = "Nieznany-Numer.pl",
        description = R.string.svc_nieznany_description,
        area = ServiceArea.CALLS,
        kind = ServiceKind.NUMBERS,
        keyRequirement = KeyRequirement.NONE,
        host = "nieznany-numer.pl",
        dataSent = R.string.svc_call_online_datasent,
        note = R.string.svc_nieznany_note,
        downloadable = false,
    ),
    TELLOWS(
        id = "tellows",
        displayName = "Tellows.pl",
        description = R.string.svc_tellows_description,
        area = ServiceArea.CALLS,
        kind = ServiceKind.NUMBERS,
        keyRequirement = KeyRequirement.OPTIONAL,
        host = "tellows.pl",
        dataSent = R.string.svc_call_online_datasent,
        keyUrl = "https://www.tellows.pl/",
        keyHint = R.string.svc_tellows_keyhint,
        note = R.string.svc_tellows_note,
        downloadable = false,
    ),
    ;

    val acceptsKey: Boolean get() = keyRequirement != KeyRequirement.NONE
    /** Czy serwis ma lokalną bazę do pobrania (sekcja "Baza lokalna"). */
    val feed: Boolean get() = downloadable
    /** Sprawdza linki („Sprawdź online” przy linku). */
    val checksLinks: Boolean get() = kind == ServiceKind.ONLINE && area != ServiceArea.FILES
    /** Sprawdza pliki po skrócie SHA-256 (Skaner). VirusTotal robi jedno i drugie. */
    val checksFiles: Boolean get() = kind == ServiceKind.ONLINE && (area == ServiceArea.FILES || this == VIRUSTOTAL)
    /** Sprawdza numery telefonów (polskie bazy opinii i PhoneBlock). */
    val checksCalls: Boolean get() = kind == ServiceKind.NUMBERS

    companion object {
        fun fromId(id: String): ExternalService? = entries.firstOrNull { it.id == id }
    }
}

private const val ABUSE_CH_KEY = "abuse_ch"

private val ABUSE_CH_STEPS = listOf(
    KeyStep(R.string.svc_step_14, "https://auth.abuse.ch/", R.string.svc_step_14_label),
    KeyStep(R.string.svc_step_15),
    KeyStep(R.string.svc_step_16),
)
