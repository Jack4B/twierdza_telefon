package io.github.jack4b.shield.engine.link

/**
 * Offline'owy analizator linków. Czysta funkcja: ten sam URL + te same listy → ten sam wynik.
 * Nie wykonuje żadnych zapytań sieciowych.
 */
class LinkAnalyzer(
    private val reputation: DomainReputation = DomainReputation.NONE,
) {

    /** Analizuje pojedynczy URL. Zwraca `null`, jeśli tekst nie wygląda na link. */
    fun analyze(input: String): LinkReport? = analyze(input, depth = 0)

    private fun analyze(input: String, depth: Int): LinkReport? {
        val url = ParsedUrl.parse(input) ?: return null

        // Przekierowanie z celem w parametrze → oceniamy prawdziwy cel (offline, maks. 3 poziomy).
        if (depth < MAX_UNWRAP_DEPTH) {
            RedirectUnwrapper.unwrap(url)?.let { target ->
                val inner = analyze(target, depth + 1)
                if (inner != null) {
                    val findings = inner.findings + LinkFinding(FindingCode.REDIRECT_UNWRAPPED, Severity.INFO, url.unicodeHost)
                    return inner.copy(input = input, findings = findings, via = listOf(url.unicodeHost) + inner.via)
                }
            }
        }
        val findings = mutableListOf<LinkFinding>()

        if (url.scheme in ParsedUrl.OPAQUE_SCHEMES) {
            val severity = if (url.scheme in setOf("javascript", "data", "vbscript")) Severity.CRITICAL else Severity.HIGH
            findings += LinkFinding(FindingCode.DANGEROUS_SCHEME, severity, url.scheme)
            return LinkReport(input, url, url.toUrlString(), emptyList(), "", findings, verdictFor(findings))
        }

        val host = url.hostKey
        val registrable = Domains.registrableDomain(host)

        when (val hit = reputation.lookup(host, url.path)) {
            is ReputationHit.Blocked -> findings += LinkFinding(FindingCode.BLOCKLISTED, Severity.CRITICAL, hit.source)
            is ReputationHit.Trusted -> findings += LinkFinding(FindingCode.ALLOWLISTED, Severity.INFO, hit.source)
            null -> Unit
        }

        if (url.scheme == "http") findings += LinkFinding(FindingCode.NOT_HTTPS, Severity.LOW)
        url.userInfo?.let { findings += LinkFinding(FindingCode.USERINFO, Severity.HIGH, it) }
        url.port?.let { port ->
            val standard = (url.scheme == "https" && port == 443) || (url.scheme == "http" && port == 80)
            if (!standard) findings += LinkFinding(FindingCode.NON_STANDARD_PORT, Severity.MEDIUM, port.toString())
        }

        if (Domains.isIpAddress(host)) {
            findings += LinkFinding(FindingCode.IP_ADDRESS, Severity.HIGH, host)
        } else {
            findings += scriptFindings(url)
            brandImpersonation(Confusables.skeleton(url.unicodeHost), host)?.let { findings += it }

            val tld = Domains.tld(host)
            if (tld in KnownLists.SUSPICIOUS_TLDS) findings += LinkFinding(FindingCode.SUSPICIOUS_TLD, Severity.MEDIUM, ".$tld")
            if (registrable in KnownLists.SHORTENERS) findings += LinkFinding(FindingCode.URL_SHORTENER, Severity.LOW, registrable)
            if (Domains.subdomainDepth(host) >= 4) {
                findings += LinkFinding(FindingCode.DEEP_SUBDOMAINS, Severity.MEDIUM, Domains.subdomainDepth(host).toString())
            }
        }

        val extension = url.path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        if (extension in KnownLists.EXECUTABLE_EXTENSIONS) {
            findings += LinkFinding(FindingCode.EXECUTABLE_DOWNLOAD, Severity.HIGH, ".$extension")
        }

        val cleaned = UrlCleaner.cleanQuery(url)
        if (cleaned.removed.isNotEmpty()) {
            findings += LinkFinding(FindingCode.TRACKERS_REMOVED, Severity.INFO, cleaned.removed.joinToString(", "))
        }

        return LinkReport(
            input = input,
            url = url,
            cleanedUrl = url.toUrlString(query = cleaned.query, includeUserInfo = false),
            removedParams = cleaned.removed,
            registrableDomain = registrable,
            findings = findings.sortedByDescending { it.severity },
            verdict = verdictFor(findings),
        )
    }

    /** Wyciąga wszystkie linki z tekstu (SMS, udostępniony tekst) i analizuje je; najgroźniejsze pierwsze. */
    fun analyzeText(text: String): List<LinkReport> =
        LinkExtractor.extract(text)
            .mapNotNull { analyze(it) }
            .distinctBy { it.cleanedUrl }
            .sortedByDescending { it.verdict.rank() }

    private fun scriptFindings(url: ParsedUrl): List<LinkFinding> {
        val unicode = url.unicodeHost
        if (unicode.all { it.code < 128 }) return emptyList()

        val labels = unicode.split('.')
        val mixed = labels.firstOrNull { scriptsOf(it).size > 1 }
        if (mixed != null) return listOf(LinkFinding(FindingCode.MIXED_SCRIPT, Severity.CRITICAL, mixed))

        val scripts = labels.flatMap { scriptsOf(it) }.toSet()
        return if (scripts.any { it != Character.UnicodeScript.LATIN }) {
            listOf(LinkFinding(FindingCode.NON_LATIN_HOST, Severity.MEDIUM, unicode))
        } else {
            listOf(LinkFinding(FindingCode.INTERNATIONAL_HOST, Severity.INFO, unicode))
        }
    }

    private fun scriptsOf(label: String): Set<Character.UnicodeScript> =
        label.codePoints().toArray()
            .map { Character.UnicodeScript.of(it) }
            .filter { it != Character.UnicodeScript.COMMON && it != Character.UnicodeScript.INHERITED }
            .toSet()

    private fun brandImpersonation(unicodeHost: String, asciiHost: String): LinkFinding? {
        val tokens = unicodeHost.split('.', '-').filter { it.isNotEmpty() }
        // Kandydaci: pojedyncze tokeny oraz złączenia 2–3 sąsiednich (np. "in-post" → "inpost").
        val candidates = buildList {
            addAll(tokens)
            for (size in 2..3) tokens.windowed(size).forEach { add(it.joinToString("")) }
        }
        for ((keyword, official) in KnownLists.BRANDS) {
            val mentions = candidates.any { it == keyword || it.startsWith(keyword) }
            if (!mentions) continue
            val isOfficial = official.any { Domains.isSameOrSubdomain(asciiHost, it) }
            if (!isOfficial) return LinkFinding(FindingCode.BRAND_IMPERSONATION, Severity.HIGH, keyword)
        }
        return null
    }

    companion object {
        private const val MAX_UNWRAP_DEPTH = 3

        /** Czy domena to znany skracacz linków (rozwijanie online pyta tylko takie hosty). */
        fun isShortener(registrableDomain: String): Boolean = registrableDomain in KnownLists.SHORTENERS

        /** Punkty znaleziska (te same, z których liczony jest werdykt). */
        fun weight(severity: Severity) = when (severity) {
            Severity.INFO -> 0
            Severity.LOW -> 1
            Severity.MEDIUM -> 2
            Severity.HIGH -> 4
            Severity.CRITICAL -> 10
        }

        fun score(findings: List<LinkFinding>): Int = findings.sumOf { weight(it.severity) }

        /** Punkty: ≥ 6 → niebezpieczne, ≥ 2 → podejrzane. Zaufana domena użytkownika → bezpieczne. */
        fun verdictFor(findings: List<LinkFinding>): Verdict {
            if (findings.any { it.code == FindingCode.ALLOWLISTED } &&
                findings.none { it.code == FindingCode.DANGEROUS_SCHEME }
            ) {
                return Verdict.SAFE
            }
            val score = score(findings)
            return when {
                score >= 6 -> Verdict.DANGEROUS
                score >= 2 -> Verdict.SUSPICIOUS
                else -> Verdict.SAFE
            }
        }
    }
}

fun Verdict.rank(): Int = when (this) {
    Verdict.SAFE -> 0
    Verdict.UNKNOWN -> 1
    Verdict.SUSPICIOUS -> 2
    Verdict.DANGEROUS -> 3
}
