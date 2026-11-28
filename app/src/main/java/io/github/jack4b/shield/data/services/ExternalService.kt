package io.github.jack4b.shield.data.services

enum class KeyRequirement { REQUIRED, OPTIONAL, NONE }

enum class ServiceArea(val label: String) { LINKS("Linki"), CALLS("Połączenia"), IP("Adresy IP") }

/**
 * Katalog opcjonalnych serwisów zewnętrznych. Każdy opisuje wprost, CO i DOKĄD wysyła —
 * te teksty są pokazywane użytkownikowi przed wyrażeniem zgody.
 */
enum class ExternalService(
    val id: String,
    val displayName: String,
    val description: String,
    val area: ServiceArea,
    val keyRequirement: KeyRequirement,
    /** Host, do którego idą zapytania (pokazywany w UI). */
    val host: String,
    /** Co dokładnie opuszcza urządzenie. */
    val dataSent: String,
    /** Gdzie użytkownik zdobywa klucz (otwierane tylko po tapnięciu). */
    val keyUrl: String? = null,
    /** Walidacja formatu klucza (tylko podpowiedź, nie blokada). */
    val keyPattern: Regex? = null,
    val keyHint: String? = null,
    /** Czy integracja jest już zaimplementowana. */
    val implemented: Boolean = false,
    /** Feed pobierany do lokalnej bazy (zamiast zapytań o pojedyncze linki). */
    val feed: Boolean = false,
) {
    VIRUSTOTAL(
        id = "virustotal",
        displayName = "VirusTotal",
        description = "Sprawdzenie linku w ~70 silnikach antywirusowych i bazach phishingu.",
        area = ServiceArea.LINKS,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "www.virustotal.com",
        dataSent = "Adres sprawdzanego linku (już bez trackerów) — wyłącznie po tapnięciu przycisku „VirusTotal” przy linku.",
        keyUrl = "https://www.virustotal.com/gui/my-apikey",
        keyPattern = Regex("^[0-9a-f]{64}$"),
        keyHint = "64 znaki: cyfry i litery a–f",
        implemented = true,
    ),
    GOOGLE_SAFE_BROWSING(
        id = "google_safe_browsing",
        displayName = "Google Safe Browsing",
        description = "Baza niebezpiecznych stron Google (Lookup API v4).",
        area = ServiceArea.LINKS,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "safebrowsing.googleapis.com",
        dataSent = "Adres sprawdzanego linku — tylko na żądanie.",
        keyUrl = "https://developers.google.com/safe-browsing/v4/get-started",
        keyPattern = Regex("^AIza[0-9A-Za-z_-]{35}$"),
        keyHint = "Zaczyna się od „AIza”, 39 znaków",
    ),
    PHISHTANK(
        id = "phishtank",
        displayName = "PhishTank",
        description = "Społecznościowa baza zweryfikowanych stron phishingowych.",
        area = ServiceArea.LINKS,
        keyRequirement = KeyRequirement.OPTIONAL,
        host = "data.phishtank.com",
        dataSent = "Nic o Tobie — pobierana jest publiczna lista, sprawdzanie odbywa się lokalnie.",
        keyUrl = "https://phishtank.org/api_register.php",
    ),
    OPENPHISH(
        id = "openphish",
        displayName = "OpenPhish",
        description = "Darmowy feed aktywnych stron phishingowych (ok. 300 najnowszych adresów, odświeżany co kilka godzin).",
        area = ServiceArea.LINKS,
        keyRequirement = KeyRequirement.NONE,
        host = "openphish.com",
        dataSent = "Nic o Tobie — pobierana jest publiczna lista, sprawdzanie odbywa się lokalnie.",
        implemented = true,
        feed = true,
    ),
    URLHAUS(
        id = "urlhaus",
        displayName = "URLhaus",
        description = "1000 najnowszych adresów rozsyłających złośliwe oprogramowanie (abuse.ch). Od 10.2026 wymaga darmowego klucza Auth-Key.",
        area = ServiceArea.LINKS,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "urlhaus-api.abuse.ch",
        dataSent = "Tylko Twój Auth-Key (w nagłówku zapytania). Pobierana jest lista złośliwych adresów, sprawdzanie odbywa się lokalnie.",
        keyUrl = "https://auth.abuse.ch/",
        keyHint = "Auth-Key z auth.abuse.ch",
        implemented = true,
        feed = true,
    ),
    PHONEBLOCK(
        id = "phoneblock",
        displayName = "PhoneBlock",
        description = "Społecznościowa baza numerów spamowych.",
        area = ServiceArea.CALLS,
        keyRequirement = KeyRequirement.NONE,
        host = "phoneblock.net",
        dataSent = "Skrót (hash) numeru dzwoniącego zamiast samego numeru.",
    ),
    ABUSEIPDB(
        id = "abuseipdb",
        displayName = "AbuseIPDB",
        description = "Reputacja adresów IP (dla linków prowadzących na goły adres IP).",
        area = ServiceArea.IP,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "api.abuseipdb.com",
        dataSent = "Adres IP z linku — tylko na żądanie.",
        keyUrl = "https://www.abuseipdb.com/account/api",
        keyPattern = Regex("^[0-9a-f]{80}$"),
        keyHint = "80 znaków: cyfry i litery a–f",
    ),
    ;

    val acceptsKey: Boolean get() = keyRequirement != KeyRequirement.NONE

    companion object {
        fun fromId(id: String): ExternalService? = entries.firstOrNull { it.id == id }
    }
}
