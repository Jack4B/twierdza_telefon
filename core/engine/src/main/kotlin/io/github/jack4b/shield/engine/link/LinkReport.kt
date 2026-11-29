package io.github.jack4b.shield.engine.link

/** Ogólny werdykt — wspólny język dla UI (kolor + ikona + słowo). */
enum class Verdict { SAFE, SUSPICIOUS, DANGEROUS, UNKNOWN }

enum class Severity { INFO, LOW, MEDIUM, HIGH, CRITICAL }

/** Kod znaleziska. Teksty dla użytkownika mapuje warstwa UI (lokalizacja). */
enum class FindingCode {
    /** Domena na liście blokad (feed lub reguła użytkownika). */
    BLOCKLISTED,

    /** Domena na liście zaufanych użytkownika. */
    ALLOWLISTED,

    /** Schemat `javascript:`, `data:` itp. */
    DANGEROUS_SCHEME,

    /** W jednej etykiecie domeny zmieszane alfabety (np. łaciński + cyrylica). */
    MIXED_SCRIPT,

    /** Domena w całości w nie-łacińskim alfabecie (możliwy homograf). */
    NON_LATIN_HOST,

    /** Domena z polskimi/narodowymi znakami (IDN) — zwykle OK, ale warto wiedzieć. */
    INTERNATIONAL_HOST,

    /** Host jest adresem IP. */
    IP_ADDRESS,

    /** Dane logowania w URL (`https://bank.pl@zly.host`). */
    USERINFO,

    /** Host zawiera nazwę znanej marki, ale nie należy do niej. */
    BRAND_IMPERSONATION,

    /** TLD często nadużywane w phishingu. */
    SUSPICIOUS_TLD,

    /** Skracacz linków — prawdziwy cel jest ukryty. */
    URL_SHORTENER,

    /** Brak HTTPS. */
    NOT_HTTPS,

    /** Niestandardowy port. */
    NON_STANDARD_PORT,

    /** Bardzo dużo subdomen (np. `allegro.pl.logowanie.weryfikacja.xyz`). */
    DEEP_SUBDOMAINS,

    /** Link prowadzi bezpośrednio do pliku wykonywalnego / APK. */
    EXECUTABLE_DOWNLOAD,

    /** Usunięto parametry śledzące. */
    TRACKERS_REMOVED,

    /** Link był przekierowaniem (np. google.com/url?q=) — oceniany jest prawdziwy cel. */
    REDIRECT_UNWRAPPED,
}

data class LinkFinding(
    val code: FindingCode,
    val severity: Severity,
    /** Dodatkowy kontekst do wstawienia w tekst (np. nazwa marki, TLD, źródło listy). */
    val detail: String? = null,
)

data class LinkReport(
    val input: String,
    val url: ParsedUrl,
    /** URL po usunięciu trackerów (i danych logowania). Do otwarcia "bezpiecznego" linku. */
    val cleanedUrl: String,
    val removedParams: List<String>,
    val registrableDomain: String,
    val findings: List<LinkFinding>,
    val verdict: Verdict,
    /** Hosty przekierowań, przez które prowadził link (rozpakowane offline). */
    val via: List<String> = emptyList(),
) {
    val originalUrl: String get() = url.toUrlString()

    /** Suma punktów znalezisk (LOW 1, MEDIUM 2, HIGH 4, CRITICAL 10) — pasek ryzyka w wyniku. */
    val score: Int get() = LinkAnalyzer.score(findings)

    /** Najważniejsze znalezisko (do jednozdaniowego "dlaczego"). */
    val primaryFinding: LinkFinding?
        get() = findings.filter { it.code != FindingCode.TRACKERS_REMOVED && it.code != FindingCode.REDIRECT_UNWRAPPED }
            .maxByOrNull { it.severity }
}
