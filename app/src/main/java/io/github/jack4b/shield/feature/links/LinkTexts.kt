package io.github.jack4b.shield.feature.links

import io.github.jack4b.shield.engine.link.FindingCode
import io.github.jack4b.shield.engine.link.LinkFinding
import io.github.jack4b.shield.engine.link.LinkReport
import io.github.jack4b.shield.engine.link.Verdict

/** Ludzkie teksty dla znalezisk silnika. Krótko, konkretnie, bez żargonu. */
object LinkTexts {

    fun headline(verdict: Verdict): String = when (verdict) {
        Verdict.SAFE -> "Nie wykryto zagrożeń"
        Verdict.SUSPICIOUS -> "Podejrzany link"
        Verdict.DANGEROUS -> "Niebezpieczny link"
        Verdict.UNKNOWN -> "Nie udało się ocenić"
    }

    fun summary(report: LinkReport): String {
        val primary = report.primaryFinding
        return when {
            report.verdict == Verdict.SAFE && primary?.code == FindingCode.ALLOWLISTED -> "Domena jest na Twojej liście zaufanych."
            report.verdict == Verdict.SAFE -> "Sprawdzenie offline nie wykazało sygnałów ryzyka."
            primary != null -> title(primary)
            else -> "Sprawdzenie offline."
        }
    }

    fun title(f: LinkFinding): String = when (f.code) {
        FindingCode.BLOCKLISTED -> "Na liście niebezpiecznych stron"
        FindingCode.ALLOWLISTED -> "Zaufana domena"
        FindingCode.DANGEROUS_SCHEME -> "Niebezpieczny typ linku"
        FindingCode.MIXED_SCRIPT -> "Podrobione litery w adresie"
        FindingCode.NON_LATIN_HOST -> "Adres w innym alfabecie"
        FindingCode.INTERNATIONAL_HOST -> "Znaki narodowe w adresie"
        FindingCode.IP_ADDRESS -> "Adres IP zamiast nazwy"
        FindingCode.USERINFO -> "Ukryty prawdziwy adres"
        FindingCode.BRAND_IMPERSONATION -> "Podszywanie się pod markę"
        FindingCode.SUSPICIOUS_TLD -> "Podejrzana końcówka domeny"
        FindingCode.URL_SHORTENER -> "Skrócony link"
        FindingCode.NOT_HTTPS -> "Brak szyfrowania"
        FindingCode.NON_STANDARD_PORT -> "Nietypowy port"
        FindingCode.DEEP_SUBDOMAINS -> "Bardzo długi adres"
        FindingCode.EXECUTABLE_DOWNLOAD -> "Pobieranie aplikacji lub programu"
        FindingCode.TRACKERS_REMOVED -> "Usunięto trackery"
        FindingCode.REDIRECT_UNWRAPPED -> "Rozpakowano przekierowanie"
    }

    fun description(f: LinkFinding): String {
        val d = f.detail.orEmpty()
        return when (f.code) {
            FindingCode.BLOCKLISTED -> "Domena jest na liście: $d."
            FindingCode.ALLOWLISTED -> "Domena jest na Twojej liście zaufanych ($d)."
            FindingCode.DANGEROUS_SCHEME -> "Link typu „$d:” może uruchomić kod lub otworzyć lokalne dane. Nie otwieraj go."
            FindingCode.MIXED_SCRIPT -> "„$d” miesza alfabety (np. łaciński i cyrylicę). To klasyczna sztuczka podszywania się."
            FindingCode.NON_LATIN_HOST -> "„$d” używa znaków spoza alfabetu łacińskiego — może udawać znaną stronę."
            FindingCode.INTERNATIONAL_HOST -> "Adres zawiera znaki spoza ASCII: „$d”. Zwykle to nic złego."
            FindingCode.IP_ADDRESS -> "Prawdziwe firmy prawie nigdy nie wysyłają linków do gołego adresu IP ($d)."
            FindingCode.USERINFO -> "Część przed „@” („$d”) to przynęta — otworzy się strona zapisana po „@”."
            FindingCode.BRAND_IMPERSONATION -> "Adres zawiera „$d”, ale nie należy do oficjalnej domeny tej marki."
            FindingCode.SUSPICIOUS_TLD -> "Domeny $d są często używane w oszustwach."
            FindingCode.URL_SHORTENER -> "Skracacz ($d) ukrywa docelowy adres. Otwieraj ostrożnie."
            FindingCode.NOT_HTTPS -> "Połączenie nie jest szyfrowane (http). Nie wpisuj tu haseł ani danych karty."
            FindingCode.NON_STANDARD_PORT -> "Link używa portu $d — rzadko spotykane na zwykłych stronach."
            FindingCode.DEEP_SUBDOMAINS -> "Adres ma $d poziomy subdomen — tak często ukrywa się prawdziwą domenę."
            FindingCode.EXECUTABLE_DOWNLOAD -> "Link prowadzi do pliku $d. Instalowanie aplikacji z linków w wiadomościach to częsty sposób infekcji."
            FindingCode.TRACKERS_REMOVED -> "Parametry śledzące: $d. „Otwórz” użyje oczyszczonego adresu."
            FindingCode.REDIRECT_UNWRAPPED -> "Link prowadził przez $d — oceniamy prawdziwy cel, bez otwierania czegokolwiek."
        }
    }
}
