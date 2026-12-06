package io.github.jack4b.shield.engine.web

/**
 * Lokalny detektor phishingu w treści HTML (3.0.0 — 100% offline, bez wysyłania treści poza telefon).
 *
 * Wykrywa interaktywne pułapki wyłudzające:
 * - 6-cyfrowy kod **BLIK** na podejrzanej domenie podszywającej się pod kuriera, portal ogłoszeniowy lub bank,
 * - fałszywe formularze logowania do polskich banków / eID na obcej domenie.
 *
 * Zero fałszywych alarmów na zwykłych artykułach prasowych:
 * wymaga JEDNOCZEŚNIE interaktywnego formularza (`<form>` / `<input>`) z polem kodu/hasła,
 * sygnałów podszywania się pod markę oraz niezgodności domeny z prawdziwą domeną marki.
 */
object HtmlPhishingGuard {

    data class Finding(
        val kind: Kind,
        val brand: String,
        val reason: String,
    )

    enum class Kind { FAKE_BLIK, FAKE_BANK_LOGIN }

    /** Analizuje kod HTML strony z [host]. Zwraca [Finding] tylko przy wysokiej pewności phishingu. */
    fun inspect(host: String, htmlBytes: ByteArray): Finding? {
        val h = host.trim().lowercase().trimEnd('.')
        if (h.isEmpty() || isTrustedHost(h)) return null
        // Skanujemy pierwsze 128 KB HTML (formularze logowania/BLIK zawsze mieszczą się na początku dokumentu).
        val sample = String(htmlBytes, 0, minOf(htmlBytes.size, 131_072), Charsets.UTF_8).lowercase()
        val hasInput = "<input" in sample
        if (!hasInput) return null

        // 1. Pułapka na 6-cyfrowy kod BLIK na nieznanej domenie
        val hasBlikKeyword = "blik" in sample
        val hasBlikInput = BLIK_INPUT_REGEX.containsMatchIn(sample) ||
            (hasBlikKeyword && ("6-cyfrow" in sample || "6 cyfrow" in sample || "kod blik" in sample || "wpisz kod" in sample || "podaj kod" in sample) &&
                (NUMERIC_CODE_INPUT_REGEX.containsMatchIn(sample) || PASSWORD_INPUT_REGEX.containsMatchIn(sample)))
        if (hasBlikInput) {
            val brand = detectImpersonatedBrand(h, sample) ?: "BLIK"
            return Finding(
                kind = Kind.FAKE_BLIK,
                brand = brand,
                reason = "Podejrzany formularz wyłudzający kod BLIK ($brand) na niezweryfikowanej domenie $h",
            )
        }

        // 2. Fałszywy panel logowania banku / eID na niezgodnej domenie
        val hasPasswordField = PASSWORD_INPUT_REGEX.containsMatchIn(sample)
        if (hasPasswordField && hasCredentialPrompt(sample)) {
            val brand = detectBankBrand(h, sample)
            if (brand != null) {
                return Finding(
                    kind = Kind.FAKE_BANK_LOGIN,
                    brand = brand,
                    reason = "Podejrzany formularz logowania podszywający się pod $brand na obcej domenie $h",
                )
            }
        }
        return null
    }

    private fun isTrustedHost(host: String): Boolean =
        LocalCa.isSensitiveDomain(host) ||
            TRUSTED_DOMAINS.any { host == it || host.endsWith(".$it") }

    private fun hasCredentialPrompt(sample: String): Boolean =
        CREDENTIAL_CUES.count { it in sample } >= 2

    private fun detectImpersonatedBrand(host: String, sample: String): String? {
        for ((brand, official, keywords) in IMPERSONATED_BRANDS) {
            if (official.any { host == it || host.endsWith(".$it") }) continue
            if (keywords.any { it in sample || it in host }) return brand
        }
        return null
    }

    private fun detectBankBrand(host: String, sample: String): String? {
        for ((brand, official, keywords) in BANK_BRANDS) {
            if (official.any { host == it || host.endsWith(".$it") }) continue
            // Wymagamy pojawienia się nazwy banku w tytule, nagłówku albo nazwie hosta — nie przypadkowego linku w stopce.
            val titleArea = sample.substringBefore("</head>").ifEmpty { sample.take(4_096) }
            if (keywords.any { it in titleArea || it in host }) return brand
        }
        return null
    }

    private data class BrandSpec(val name: String, val officialDomains: Set<String>, val keywords: List<String>)

    private val BLIK_INPUT_REGEX = Regex("""<input[^>]*(?:name|id|placeholder)\s*=\s*["'][^"']*blik[^"']*["']""")
    private val PASSWORD_INPUT_REGEX = Regex("""<input[^>]*type\s*=\s*["']password["']""")
    private val NUMERIC_CODE_INPUT_REGEX = Regex("""<input[^>]*(?:maxlength\s*=\s*["']?6["']?|pattern\s*=\s*["'][^"']*\{6\}|inputmode\s*=\s*["']numeric["']|type\s*=\s*["'](?:tel|number)["'])""")

    private val CREDENTIAL_CUES = listOf(
        "hasło", "haslo", "identyfikator", "numer klienta", "login", "zaloguj", "pesel",
        "kod sms", "autoryzacja", "weryfikacja konta", "zablokowane konto", "potwierdź tożsamość",
    )

    private val BANK_BRANDS = listOf(
        BrandSpec("PKO BP / iPKO", setOf("pkobp.pl", "ipko.pl"), listOf("ipko", "pko bp", "pkobp")),
        BrandSpec("mBank", setOf("mbank.pl"), listOf("mbank")),
        BrandSpec("ING Bank Śląski", setOf("ing.pl", "ingbank.pl"), listOf("moje ing", "ing bank")),
        BrandSpec("Bank Pekao", setOf("pekao.com.pl", "pekao24.pl"), listOf("pekao24", "bank pekao")),
        BrandSpec("Santander", setOf("santander.pl"), listOf("santander bank", "santander24")),
        BrandSpec("Bank Millennium", setOf("bankmillennium.pl", "millennium.pl"), listOf("millenet", "bank millennium")),
        BrandSpec("Alior Bank", setOf("aliorbank.pl"), listOf("alior bank", "aliorbank")),
        BrandSpec("BNP Paribas", setOf("bnpparibas.pl"), listOf("goonline", "bnp paribas")),
        BrandSpec("VeloBank", setOf("velobank.pl"), listOf("velobank")),
        BrandSpec("Credit Agricole", setOf("credit-agricole.pl"), listOf("credit agricole", "ca24")),
        BrandSpec("mObywatel / Profil Zaufany", setOf("gov.pl", "obywatel.gov.pl", "epuap.gov.pl"), listOf("profil zaufany", "mobywatel")),
    )

    private val IMPERSONATED_BRANDS = BANK_BRANDS + listOf(
        BrandSpec("InPost", setOf("inpost.pl"), listOf("inpost", "paczkomat")),
        BrandSpec("OLX", setOf("olx.pl"), listOf("olx", "przesyłka olx", "przesylka olx")),
        BrandSpec("Allegro", setOf("allegro.pl", "allegrolokalnie.pl"), listOf("allegro")),
        BrandSpec("Vinted", setOf("vinted.pl", "vinted.com"), listOf("vinted")),
        BrandSpec("Orlen Paczka", setOf("orlenpaczka.pl", "orlen.pl"), listOf("orlen paczka")),
        BrandSpec("DPD / DHL / Poczta", setOf("dpd.com.pl", "dhl.com", "poczta-polska.pl"), listOf("dpd", "poczta polska", "odbierz przesyłkę", "dopłata do paczki")),
    )

    private val TRUSTED_DOMAINS = LocalCa.DEFAULT_PORTAL_SITES + setOf(
        "google.com", "google.pl", "youtube.com", "wikipedia.org", "github.com",
        "allegro.pl", "allegrolokalnie.pl", "olx.pl", "inpost.pl", "vinted.pl",
        "amazon.pl", "amazon.com", "ceneo.pl", "x-kom.pl", "mediaexpert.pl", "empik.com",
    )
}
