package io.github.jack4b.shield.data.services

enum class KeyRequirement { REQUIRED, OPTIONAL, NONE }

enum class ServiceArea(val label: String) { LINKS("Linki"), CALLS("Połączenia"), IP("Adresy IP"), FILES("Pliki i aplikacje") }

/** Sposób działania — decyduje o tym, gdzie serwis jest pokazany i co wysyła. */
enum class ServiceKind(val label: String, val explanation: String) {
    FEED(
        "Bazy offline",
        "Pobierasz listę raz, sprawdzanie linków odbywa się na telefonie — nic o Tobie nie jest wysyłane.",
    ),
    ONLINE(
        "Sprawdzanie online",
        "Wysyła sprawdzany link do serwisu — tylko gdy dotkniesz „Sprawdź online” przy linku.",
    ),
    NUMBERS("Numery telefonów", "Bazy numerów spamowych."),
}

/** Krok kreatora zdobywania klucza. */
data class KeyStep(val text: String, val url: String? = null, val linkLabel: String? = null)

/**
 * Katalog opcjonalnych serwisów zewnętrznych. Każdy opisuje wprost, CO i DOKĄD wysyła —
 * te teksty są pokazywane użytkownikowi przed wyrażeniem zgody.
 */
enum class ExternalService(
    val id: String,
    val displayName: String,
    val description: String,
    val area: ServiceArea,
    val kind: ServiceKind,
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
    /** Kreator: jak zdobyć klucz, krok po kroku. */
    val keySteps: List<KeyStep> = emptyList(),
    /** Serwisy z tym samym [keyId] dzielą jeden klucz (np. URLhaus i ThreatFox — konto abuse.ch). */
    val keyId: String = id,
    /** Dodatkowa uwaga wyświetlana na ekranie serwisu. */
    val note: String? = null,
    /** Lista pobierana na telefon (bazy offline i lista numerów PhoneBlock). */
    val downloadable: Boolean = kind == ServiceKind.FEED,
) {
    CERT_POLSKA(
        id = "cert_polska",
        displayName = "CERT Polska",
        description = "Lista ostrzeżeń CERT Polska (NASK): ok. 130 tys. domen wyłudzających dane, wymierzonych w użytkowników w Polsce.",
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.NONE,
        host = "hole.cert.pl",
        dataSent = "Nic o Tobie — pobierana jest publiczna lista (ok. 2,7 MB), sprawdzanie odbywa się lokalnie.",
        implemented = true,
        note = "Zalecane dla Polski. Nowe strony phishingowe trafiają na listę codziennie — odświeżaj co kilka dni.",
    ),
    KADHOSTS(
        id = "kadhosts",
        displayName = "KAD — Polskie Filtry",
        description = "Polska społeczna lista przekrętów (FiltersHeroes): fałszywe sklepy, subskrypcje SMS, ostrzeżenia KNF, " +
            "nielegalny hazard. Ok. 25 tys. domen, w tym ok. 3 tys. spoza listy CERT (ponad 1100 w domenie .pl).",
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.NONE,
        host = "raw.githubusercontent.com",
        dataSent = "Nic o Tobie — pobierana jest publiczna lista (ok. 1,6 MB, licencja CC BY-SA 4.0), sprawdzanie odbywa się lokalnie.",
        implemented = true,
        note = "Zalecane razem z CERT Polska. Lista obejmuje też strony z pirackimi filmami i nielegalne kasyna — " +
            "jeśli Tarcza ostrzeże przed stroną, której ufasz, dodaj ją do zaufanych.",
    ),
    HAGEZI(
        id = "hagezi_tif",
        displayName = "HaGeZi Threat Intelligence",
        description = "Światowa lista phishingu, malware i oszustw, aktualizowana codziennie. Wersja mini: ok. 170 tys. domen (3 MB), " +
            "z czego ponad 110 tys. nie ma na listach CERT i KAD.",
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.NONE,
        host = "raw.githubusercontent.com",
        dataSent = "Nic o Tobie — pobierana jest publiczna lista (licencja GPL-3.0), sprawdzanie odbywa się lokalnie.",
        implemented = true,
        note = "Uzupełnia CERT Polska o zagrożenia z całego świata. Odświeżaj co kilka dni.",
    ),
    OPENPHISH(
        id = "openphish",
        displayName = "OpenPhish",
        description = "Darmowy feed aktywnych stron phishingowych z całego świata (ok. 300 najnowszych adresów).",
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.NONE,
        host = "openphish.com",
        dataSent = "Nic o Tobie — pobierana jest publiczna lista, sprawdzanie odbywa się lokalnie.",
        implemented = true,
    ),
    URLHAUS(
        id = "urlhaus",
        displayName = "URLhaus",
        description = "1000 najnowszych adresów rozsyłających złośliwe oprogramowanie (abuse.ch).",
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "urlhaus-api.abuse.ch",
        dataSent = "Tylko Twój Auth-Key (w nagłówku zapytania). Pobierana jest lista złośliwych adresów, sprawdzanie odbywa się lokalnie.",
        keyUrl = "https://auth.abuse.ch/",
        keyHint = "Auth-Key z auth.abuse.ch",
        implemented = true,
        keySteps = ABUSE_CH_STEPS,
        keyId = ABUSE_CH_KEY,
    ),
    THREATFOX(
        id = "threatfox",
        displayName = "ThreatFox",
        description = "Wskaźniki zagrożeń z ostatniej doby: serwery sterujące botnetami, domeny i adresy złośliwego oprogramowania (abuse.ch).",
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "threatfox-api.abuse.ch",
        dataSent = "Tylko Twój Auth-Key (w nagłówku zapytania). Pobierana jest lista wskaźników, sprawdzanie odbywa się lokalnie.",
        keyUrl = "https://auth.abuse.ch/",
        keyHint = "Auth-Key z auth.abuse.ch",
        implemented = true,
        keySteps = ABUSE_CH_STEPS,
        keyId = ABUSE_CH_KEY,
        note = "Ten sam klucz co URLhaus — wystarczy wpisać go raz.",
    ),
    MALWAREBAZAAR(
        id = "malwarebazaar",
        displayName = "MalwareBazaar",
        description = "Skróty (SHA-256) złośliwych aplikacji Android z abuse.ch: najnowsze APK + 20 znanych rodzin (SpyNote, Hydra, Joker, Cerberus…). Baza dla skanera.",
        area = ServiceArea.FILES,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "mb-api.abuse.ch",
        dataSent = "Tylko Twój Auth-Key (w nagłówku). Pobierana jest lista skrótów; Twoje pliki i aplikacje NIGDY nie opuszczają telefonu.",
        keyUrl = "https://auth.abuse.ch/",
        keyHint = "Auth-Key z auth.abuse.ch",
        implemented = true,
        keySteps = ABUSE_CH_STEPS,
        keyId = ABUSE_CH_KEY,
        note = "Ten sam klucz co URLhaus i ThreatFox. Skróty z ThreatFox też trafiają do skanera.",
    ),
    VIRUSTOTAL(
        id = "virustotal",
        displayName = "VirusTotal",
        description = "Sprawdzenie linku w ~70 silnikach antywirusowych i bazach phishingu.",
        area = ServiceArea.LINKS,
        kind = ServiceKind.ONLINE,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "www.virustotal.com",
        dataSent = "Adres sprawdzanego linku (już bez trackerów) — wyłącznie po dotknięciu „Sprawdź online”.",
        keyUrl = "https://www.virustotal.com/gui/my-apikey",
        keyPattern = Regex("^[0-9a-f]{64}$"),
        keyHint = "64 znaki: cyfry i litery a–f",
        implemented = true,
        keySteps = listOf(
            KeyStep("Załóż darmowe konto VirusTotal (wystarczy e-mail).", "https://www.virustotal.com/gui/join-us", "Załóż konto"),
            KeyStep("Po zalogowaniu otwórz stronę klucza API i skopiuj go.", "https://www.virustotal.com/gui/my-apikey", "Pokaż mój klucz"),
            KeyStep("Wróć tutaj i wklej klucz. Darmowy limit: 4 sprawdzenia na minutę, 500 dziennie."),
        ),
    ),
    GOOGLE_SAFE_BROWSING(
        id = "google_safe_browsing",
        displayName = "Google Safe Browsing",
        description = "Baza niebezpiecznych stron Google — ta sama, która ostrzega w Chrome (Lookup API v4).",
        area = ServiceArea.LINKS,
        kind = ServiceKind.ONLINE,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "safebrowsing.googleapis.com",
        dataSent = "Adres sprawdzanego linku (bez trackerów) — wyłącznie po dotknięciu „Sprawdź online”.",
        keyUrl = "https://console.cloud.google.com/apis/credentials",
        keyPattern = Regex("^AIza[0-9A-Za-z_-]{35}$"),
        keyHint = "Zaczyna się od „AIza”, 39 znaków",
        implemented = true,
        keySteps = listOf(
            KeyStep("Utwórz projekt w Google Cloud (darmowy, bez karty).", "https://console.cloud.google.com/projectcreate", "Nowy projekt"),
            KeyStep("Włącz w nim „Safe Browsing API”.", "https://console.cloud.google.com/apis/library/safebrowsing.googleapis.com", "Włącz API"),
            KeyStep("Utwórz klucz: Dane logowania → Utwórz → Klucz interfejsu API. Najlepiej ogranicz go do Safe Browsing API.", "https://console.cloud.google.com/apis/credentials", "Dane logowania"),
            KeyStep("Skopiuj klucz (zaczyna się od „AIza”) i wklej tutaj."),
        ),
    ),
    ABUSEIPDB(
        id = "abuseipdb",
        displayName = "AbuseIPDB",
        description = "Reputacja adresów IP — dla linków, które prowadzą na goły adres IP zamiast nazwy.",
        area = ServiceArea.IP,
        kind = ServiceKind.ONLINE,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "api.abuseipdb.com",
        dataSent = "Adres IP z linku — wyłącznie po dotknięciu „Sprawdź online” przy linku z adresem IP.",
        keyUrl = "https://www.abuseipdb.com/account/api",
        keyPattern = Regex("^[0-9a-f]{80}$"),
        keyHint = "80 znaków: cyfry i litery a–f",
        implemented = true,
        keySteps = listOf(
            KeyStep("Załóż darmowe konto AbuseIPDB.", "https://www.abuseipdb.com/register", "Załóż konto"),
            KeyStep("W ustawieniach konta utwórz klucz API (Create Key).", "https://www.abuseipdb.com/account/api", "Klucze API"),
            KeyStep("Wklej klucz tutaj. Darmowy limit: 1000 sprawdzeń dziennie."),
        ),
    ),
    PHISHTANK(
        id = "phishtank",
        displayName = "PhishTank",
        description = "Społecznościowa baza zweryfikowanych stron phishingowych.",
        area = ServiceArea.LINKS,
        kind = ServiceKind.FEED,
        keyRequirement = KeyRequirement.OPTIONAL,
        host = "data.phishtank.com",
        dataSent = "Nic o Tobie — pobierana jest publiczna lista, sprawdzanie odbywa się lokalnie.",
        keyUrl = "https://phishtank.org/api_register.php",
        note = "PhishTank od dawna nie wydaje nowych kluczy — podobne dane dają CERT Polska i OpenPhish.",
    ),
    PHONEBLOCK(
        id = "phoneblock",
        displayName = "PhoneBlock",
        description = "Społecznościowa baza numerów spamowych (FOSS). Lista trafia na telefon — przy połączeniu nic nie jest wysyłane.",
        area = ServiceArea.CALLS,
        kind = ServiceKind.NUMBERS,
        keyRequirement = KeyRequirement.REQUIRED,
        host = "phoneblock.net",
        dataSent = "Tylko Twój token (w nagłówku), przy pobieraniu listy. Numery dzwoniących NIGDY nie są wysyłane — sprawdzanie odbywa się na telefonie.",
        keyUrl = "https://phoneblock.net/phoneblock/settings",
        keyHint = "Klucz API z ustawień konta PhoneBlock",
        implemented = true,
        keySteps = listOf(
            KeyStep("Załóż darmowe konto PhoneBlock (e-mail lub konto Google).", "https://phoneblock.net/phoneblock/login", "Zaloguj / załóż konto"),
            KeyStep("W ustawieniach konta ustaw kraj na Polskę i utwórz klucz API („Utwórz klucz”). Skopiuj go — pokazuje się tylko raz.", "https://phoneblock.net/phoneblock/settings", "Ustawienia konta"),
            KeyStep("Wklej klucz tutaj, potem „Pobierz teraz”. Lista odświeża się przyrostowo; pełne pobranie najwyżej raz w miesiącu."),
        ),
        note = "Pobierana jest lista numerów zgłoszonych przez społeczność. Połączenie jest sprawdzane lokalnie (od 4 głosów).",
        downloadable = true,
    ),
    ;

    val acceptsKey: Boolean get() = keyRequirement != KeyRequirement.NONE
    /** Czy serwis ma lokalną bazę do pobrania (sekcja "Baza lokalna"). */
    val feed: Boolean get() = downloadable

    companion object {
        fun fromId(id: String): ExternalService? = entries.firstOrNull { it.id == id }
    }
}

private const val ABUSE_CH_KEY = "abuse_ch"

private val ABUSE_CH_STEPS = listOf(
    KeyStep("Zaloguj się w abuse.ch (konto Google, GitHub, X lub LinkedIn — bez nowego hasła).", "https://auth.abuse.ch/", "auth.abuse.ch"),
    KeyStep("Na stronie konta wygeneruj Auth-Key (sekcja „Optional” → „Generate Key”) i skopiuj go."),
    KeyStep("Wklej klucz tutaj. Ten sam klucz działa dla URLhaus, ThreatFox i MalwareBazaar."),
)
