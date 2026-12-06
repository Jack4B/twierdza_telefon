package io.github.jack4b.shield.engine.security

import io.github.jack4b.shield.engine.link.LinkExtractor

// ---------- 1. Ochrona przed złośliwymi kodami USSD / MMI (przekierowanie połączeń bankowych) ----------

enum class UssdRisk { CALL_FORWARDING, SERVICE_CODE }

data class UssdFinding(
    val code: String,
    val risk: UssdRisk,
    val forwardingTarget: String? = null,
)

/**
 * Wykrywa groźne kody USSD / MMI w linkach `tel:`, kodach QR i SMS-ach.
 * Oszuści podsyłają np. `tel:*21*+48500123456#` (bezwarunkowe przekierowanie rozmów z banku)
 * albo ukryte kody serwisowe `*#*#...#*#*`.
 */
object UssdGuard {
    private val CALL_FORWARD_RE = Regex("""(?:\*{1,2}|#)(?:21|61|62|67|002|004)\*([^#*]+)#""")
    private val FORWARD_TOGGLE_RE = Regex("""(?:\*{1,2}|#{1,2})(?:21|61|62|67|002|004)#""")
    private val SERVICE_MMI_RE = Regex("""\*#\*#[0-9*#]+#\*#\*|\*#(?:06|21|61|62|67|31|43)#|\*31#|#31#""")

    fun inspect(input: String): UssdFinding? {
        val raw = input.trim()
        if (raw.isEmpty()) return null
        val decoded = raw
            .removePrefix("tel:")
            .removePrefix("TEL:")
            .replace("%23", "#", ignoreCase = true)
            .replace("%2A", "*", ignoreCase = true)
            .replace(" ", "")

        CALL_FORWARD_RE.find(decoded)?.let { m ->
            return UssdFinding(
                code = m.value,
                risk = UssdRisk.CALL_FORWARDING,
                forwardingTarget = m.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() },
            )
        }
        FORWARD_TOGGLE_RE.find(decoded)?.let { m ->
            return UssdFinding(code = m.value, risk = UssdRisk.CALL_FORWARDING)
        }
        SERVICE_MMI_RE.find(decoded)?.let { m ->
            return UssdFinding(code = m.value, risk = UssdRisk.SERVICE_CODE)
        }
        return null
    }
}

// ---------- 2. Oficjalne infolinie banków PL i UK + numery alarmowe ----------

enum class HelplineRegion { PL, UK, EU }

data class OfficialHelpline(
    val institution: String,
    val numberDisplay: String,
    val digitsNormalized: String,
    val region: HelplineRegion,
    val emergency: Boolean = false,
    val note: String = "",
)

/**
 * Wbudowana, 100% offline baza oficjalnych infolinii bankowych i numerów alarmowych (PL + UK).
 * Pozwala zweryfikować, czy numer dzwoniący lub z SMS-a jest prawdziwą infolinią banku,
 * a w Trybie Paniki daje 1-tap dostęp do zastrzegania kart i zgłaszania oszustwa.
 */
object OfficialHelplines {
    val ALL: List<OfficialHelpline> = listOf(
        // Numery alarmowe (zastrzeganie kart / Stop Scams)
        OfficialHelpline("Zastrzegam.pl (Wszystkie banki PL)", "+48 828 828 828", "48828828828", HelplineRegion.PL, emergency = true, note = "Zastrzeganie kart 24/7"),
        OfficialHelpline("Stop Scams UK (159)", "159", "159", HelplineRegion.UK, emergency = true, note = "Bezpieczne połączenie z bankiem UK"),
        OfficialHelpline("CERT Polska (SMS oszustwa)", "8080", "8080", HelplineRegion.PL, emergency = true, note = "Przekazywanie podejrzanych SMS"),

        // Polskie banki
        OfficialHelpline("PKO Bank Polski", "+48 81 535 60 60", "48815356060", HelplineRegion.PL),
        OfficialHelpline("PKO Bank Polski (800)", "800 302 302", "48800302302", HelplineRegion.PL),
        OfficialHelpline("mBank", "+48 42 630 08 00", "48426300800", HelplineRegion.PL),
        OfficialHelpline("ING Bank Śląski", "+48 32 357 00 69", "48323570069", HelplineRegion.PL),
        OfficialHelpline("Santander Bank Polska", "+48 61 811 99 99", "48618119999", HelplineRegion.PL),
        OfficialHelpline("Bank Pekao S.A.", "+48 22 591 22 32", "48225912232", HelplineRegion.PL),
        OfficialHelpline("Bank Millennium", "+48 22 598 40 40", "48225984040", HelplineRegion.PL),
        OfficialHelpline("Alior Bank", "+48 12 370 70 00", "48123707000", HelplineRegion.PL),
        OfficialHelpline("BNP Paribas", "+48 22 134 00 00", "48221340000", HelplineRegion.PL),
        OfficialHelpline("Credit Agricole PL", "+48 71 354 90 09", "48713549009", HelplineRegion.PL),
        OfficialHelpline("VeloBank", "+48 664 919 797", "48664919797", HelplineRegion.PL),
        OfficialHelpline("Nest Bank", "+48 22 438 41 41", "48224384141", HelplineRegion.PL),

        // Brytyjskie banki (UK)
        OfficialHelpline("TSB Bank UK (Personal)", "+44 345 975 8758", "443459758758", HelplineRegion.UK),
        OfficialHelpline("TSB Bank UK (Fraud 24/7)", "+44 800 015 0030", "448000150030", HelplineRegion.UK),
        OfficialHelpline("Barclays UK", "+44 345 734 5345", "443457345345", HelplineRegion.UK),
        OfficialHelpline("HSBC UK", "+44 345 740 4404", "443457404404", HelplineRegion.UK),
        OfficialHelpline("Lloyds Bank UK", "+44 345 300 0000", "443453000000", HelplineRegion.UK),
        OfficialHelpline("Halifax UK", "+44 345 720 3040", "443457203040", HelplineRegion.UK),
        OfficialHelpline("NatWest UK", "+44 345 788 8444", "443457888444", HelplineRegion.UK),
        OfficialHelpline("Santander UK", "+44 330 912 3123", "443309123123", HelplineRegion.UK),
        OfficialHelpline("Nationwide UK", "+44 800 302 011", "44800302011", HelplineRegion.UK),
        OfficialHelpline("Monzo UK", "+44 800 802 1281", "448008021281", HelplineRegion.UK),
        OfficialHelpline("Starling Bank UK", "+44 20 7930 4450", "442079304450", HelplineRegion.UK),
    )

    /** Weryfikuje numer telefonu względem wbudowanej bazy oficjalnych infolinii PL/UK. */
    fun verify(rawInput: String): OfficialHelpline? {
        val digits = rawInput.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        val cleaned = when {
            digits.startsWith("00") -> digits.drop(2)
            else -> digits
        }
        return ALL.firstOrNull { h ->
            h.digitsNormalized == cleaned ||
                (h.digitsNormalized.startsWith("48") && h.digitsNormalized.drop(2) == cleaned) ||
                (h.digitsNormalized.startsWith("44") && "0" + h.digitsNormalized.drop(2) == cleaned)
        }
    }

    fun search(query: String): List<OfficialHelpline> {
        val q = query.trim()
        if (q.isEmpty()) return ALL
        val qDigits = q.filter { it.isDigit() }
        return ALL.filter {
            it.institution.contains(q, ignoreCase = true) ||
                it.note.contains(q, ignoreCase = true) ||
                (qDigits.isNotEmpty() && (it.digitsNormalized.contains(qDigits) || it.numberDisplay.filter(Char::isDigit).contains(qDigits)))
        }
    }
}

// ---------- 3. Audyt twardości telefonu (Device Hardening Score 0–100%) ----------

enum class HardeningSeverity { OK, WARNING, CRITICAL }

enum class HardeningCheckId {
    SCREEN_LOCK,
    USB_DEBUGGING,
    DEVELOPER_OPTIONS,
    WORK_PROFILE,
    UNKNOWN_INSTALLERS,
    SECURITY_PATCH,
    HTTP_PROXY,
    USER_CA_CERTS,
    PRIVATE_DNS_BYPASS,
    REMOTE_ACCESS_APPS,
    HIDDEN_APPS,
}

data class DeviceHardeningInput(
    val screenLockEnabled: Boolean = true,
    val adbEnabled: Boolean = false,
    val developerOptionsEnabled: Boolean = false,
    val workProfileCount: Int = 0,
    val sideloadedUnknownInstallers: List<String> = emptyList(),
    val securityPatchAgeDays: Int? = null,
    val httpProxyHost: String? = null,
    val userCaCount: Int = 0,
    val privateDnsBypass: Boolean = false,
    val remoteAccessApps: List<String> = emptyList(),
    val hiddenAppsCount: Int = 0,
)

data class HardeningCheck(
    val id: HardeningCheckId,
    val severity: HardeningSeverity,
    val penalty: Int,
    val detail: String = "",
)

data class HardeningReport(
    val score: Int,
    val checks: List<HardeningCheck>,
) {
    val criticalCount: Int get() = checks.count { it.severity == HardeningSeverity.CRITICAL }
    val warningCount: Int get() = checks.count { it.severity == HardeningSeverity.WARNING }
}

/**
 * 100% offline ocena twardości konfiguracji telefonu (Hardening Score 0–100%).
 * Wykrywa wektory systemowe pomijane przez zwykłe antywirusy: profil służbowy (atak Vwork),
 * debugowanie USB/ADB, droppery z prawem instalacji APK, obce proxy HTTP, obce certyfikaty CA,
 * brak blokady ekranu i przestarzałe poprawki bezpieczeństwa Androida.
 */
object DeviceHardening {
    fun evaluate(input: DeviceHardeningInput): HardeningReport {
        val checks = mutableListOf<HardeningCheck>()

        checks += if (input.screenLockEnabled) {
            HardeningCheck(HardeningCheckId.SCREEN_LOCK, HardeningSeverity.OK, 0)
        } else {
            HardeningCheck(HardeningCheckId.SCREEN_LOCK, HardeningSeverity.CRITICAL, 25)
        }

        checks += if (input.adbEnabled) {
            HardeningCheck(HardeningCheckId.USB_DEBUGGING, HardeningSeverity.CRITICAL, 15)
        } else {
            HardeningCheck(HardeningCheckId.USB_DEBUGGING, HardeningSeverity.OK, 0)
        }

        checks += if (input.developerOptionsEnabled) {
            HardeningCheck(HardeningCheckId.DEVELOPER_OPTIONS, HardeningSeverity.WARNING, 5)
        } else {
            HardeningCheck(HardeningCheckId.DEVELOPER_OPTIONS, HardeningSeverity.OK, 0)
        }

        checks += if (input.workProfileCount > 0) {
            HardeningCheck(HardeningCheckId.WORK_PROFILE, HardeningSeverity.WARNING, 10, input.workProfileCount.toString())
        } else {
            HardeningCheck(HardeningCheckId.WORK_PROFILE, HardeningSeverity.OK, 0)
        }

        checks += if (input.sideloadedUnknownInstallers.isNotEmpty()) {
            HardeningCheck(
                HardeningCheckId.UNKNOWN_INSTALLERS,
                HardeningSeverity.CRITICAL,
                15,
                input.sideloadedUnknownInstallers.take(3).joinToString(),
            )
        } else {
            HardeningCheck(HardeningCheckId.UNKNOWN_INSTALLERS, HardeningSeverity.OK, 0)
        }

        val patchAge = input.securityPatchAgeDays
        checks += when {
            patchAge != null && patchAge > 365 -> HardeningCheck(HardeningCheckId.SECURITY_PATCH, HardeningSeverity.CRITICAL, 15, "${patchAge / 30}m")
            patchAge != null && patchAge > 180 -> HardeningCheck(HardeningCheckId.SECURITY_PATCH, HardeningSeverity.WARNING, 8, "${patchAge / 30}m")
            else -> HardeningCheck(HardeningCheckId.SECURITY_PATCH, HardeningSeverity.OK, 0)
        }

        checks += if (!input.httpProxyHost.isNullOrBlank()) {
            HardeningCheck(HardeningCheckId.HTTP_PROXY, HardeningSeverity.CRITICAL, 15, input.httpProxyHost)
        } else {
            HardeningCheck(HardeningCheckId.HTTP_PROXY, HardeningSeverity.OK, 0)
        }

        checks += if (input.userCaCount > 0) {
            HardeningCheck(HardeningCheckId.USER_CA_CERTS, HardeningSeverity.CRITICAL, 20, input.userCaCount.toString())
        } else {
            HardeningCheck(HardeningCheckId.USER_CA_CERTS, HardeningSeverity.OK, 0)
        }

        checks += if (input.privateDnsBypass) {
            HardeningCheck(HardeningCheckId.PRIVATE_DNS_BYPASS, HardeningSeverity.WARNING, 5)
        } else {
            HardeningCheck(HardeningCheckId.PRIVATE_DNS_BYPASS, HardeningSeverity.OK, 0)
        }

        checks += if (input.remoteAccessApps.isNotEmpty()) {
            HardeningCheck(HardeningCheckId.REMOTE_ACCESS_APPS, HardeningSeverity.WARNING, 10, input.remoteAccessApps.take(3).joinToString())
        } else {
            HardeningCheck(HardeningCheckId.REMOTE_ACCESS_APPS, HardeningSeverity.OK, 0)
        }

        checks += if (input.hiddenAppsCount > 0) {
            HardeningCheck(HardeningCheckId.HIDDEN_APPS, HardeningSeverity.CRITICAL, 15, input.hiddenAppsCount.toString())
        } else {
            HardeningCheck(HardeningCheckId.HIDDEN_APPS, HardeningSeverity.OK, 0)
        }

        val totalPenalty = checks.sumOf { it.penalty }
        val score = (100 - totalPenalty).coerceIn(0, 100)
        return HardeningReport(score, checks.sortedByDescending { it.severity.ordinal })
    }
}

// ---------- 4. Skaner załączników (podwójne rozszerzenia, RLO) i nagłówków e-mail ----------

enum class AttachmentFindingCode {
    RLO_SPOOFING,
    DOUBLE_EXTENSION,
    DANGEROUS_EXTENSION,
    EMAIL_REPLY_MISMATCH,
    EMAIL_AUTH_FAIL,
    EMBEDDED_USSD,
}

data class AttachmentFinding(val code: AttachmentFindingCode, val detail: String)

data class AttachmentReport(
    val dangerous: Boolean,
    val findings: List<AttachmentFinding>,
    val extractedLinks: List<String>,
)

/**
 * Offline'owy analizator nazw plików/załączników oraz nagłówków e-mail.
 * Wykrywa:
 * - znak odwracania kierunku tekstu Unicode RLO (`\u202E`, np. `faktura_gpj.exe`),
 * - podwójne rozszerzenia (`faktura.pdf.apk`, `zamowienie.docx.exe`),
 * - niebezpieczne rozszerzenia wykonywalne/skryptowe,
 * - niezgodność domeny `From:` z `Reply-To:` / `Return-Path:` oraz błędy `SPF`/`DKIM`/`DMARC`.
 */
object AttachmentInspector {
    private val DANGEROUS_EXTS = setOf(
        "apk", "xapk", "apks", "exe", "scr", "bat", "cmd", "msi", "vbs", "js", "jse",
        "wsf", "ps1", "hta", "jar", "lnk", "iso", "img", "com", "pif", "dex",
    )
    private val DECOY_EXTS = setOf("pdf", "doc", "docx", "xls", "xlsx", "jpg", "jpeg", "png", "txt", "zip", "rar", "mp4")
    private val BIDI_OVERRIDES = setOf('\u202E', '\u202D', '\u202A', '\u202B', '\u2066', '\u2067', '\u2068')
    private val FILENAME_RE = Regex("""[^\s"'<>|:\\/]+\.[a-zA-Z0-9]{2,5}(?:\.[a-zA-Z0-9]{2,5})?""")
    private val EMAIL_DOMAIN_RE = Regex("""[a-zA-Z0-9._%+-]+@([a-zA-Z0-9.-]+\.[a-zA-Z]{2,})""")

    fun inspect(input: String): AttachmentReport {
        val findings = mutableListOf<AttachmentFinding>()

        if (input.any { it in BIDI_OVERRIDES }) {
            findings += AttachmentFinding(AttachmentFindingCode.RLO_SPOOFING, "U+202E")
        }

        // Analiza nazw plików w tekście (lub gdy wklejono samą nazwę pliku)
        val names = FILENAME_RE.findAll(input).map { it.value }.distinct().toList()
        for (name in names) {
            val parts = name.lowercase().split('.')
            if (parts.size >= 3) {
                val last = parts.last()
                val prev = parts[parts.size - 2]
                if (last in DANGEROUS_EXTS && prev in DECOY_EXTS) {
                    findings += AttachmentFinding(AttachmentFindingCode.DOUBLE_EXTENSION, name)
                    continue
                }
            }
            val ext = parts.lastOrNull().orEmpty()
            if (ext in DANGEROUS_EXTS && !name.startsWith("http", ignoreCase = true) && !name.contains('@')) {
                findings += AttachmentFinding(AttachmentFindingCode.DANGEROUS_EXTENSION, name)
            }
        }

        // Analiza nagłówków e-mail (From / Reply-To / Return-Path / Authentication-Results)
        val fromDomain = extractHeaderDomain(input, "From")
        val replyDomain = extractHeaderDomain(input, "Reply-To")
        val returnDomain = extractHeaderDomain(input, "Return-Path")
        if (fromDomain != null) {
            val mismatch = listOfNotNull(replyDomain, returnDomain).firstOrNull { !sameRootDomain(fromDomain, it) }
            if (mismatch != null) {
                findings += AttachmentFinding(AttachmentFindingCode.EMAIL_REPLY_MISMATCH, "$fromDomain ≠ $mismatch")
            }
        }

        val authRegex = Regex("""\b(spf|dkim|dmarc)\s*=\s*(fail|softfail|temperror|permerror)\b""", RegexOption.IGNORE_CASE)
        authRegex.findAll(input).map { "${it.groupValues[1].uppercase()}=${it.groupValues[2].lowercase()}" }
            .distinct()
            .forEach { findings += AttachmentFinding(AttachmentFindingCode.EMAIL_AUTH_FAIL, it) }

        UssdGuard.inspect(input)?.let {
            findings += AttachmentFinding(AttachmentFindingCode.EMBEDDED_USSD, it.code)
        }

        val links = LinkExtractor.extract(input)
        val distinct = findings.distinct()
        return AttachmentReport(
            dangerous = distinct.isNotEmpty(),
            findings = distinct,
            extractedLinks = links,
        )
    }

    private fun extractHeaderDomain(text: String, header: String): String? {
        val line = text.lineSequence().firstOrNull { it.trimStart().startsWith("$header:", ignoreCase = true) } ?: return null
        return EMAIL_DOMAIN_RE.find(line)?.groupValues?.getOrNull(1)?.lowercase()
    }

    private fun sameRootDomain(a: String, b: String): Boolean {
        val ra = a.split('.').takeLast(2).joinToString(".")
        val rb = b.split('.').takeLast(2).joinToString(".")
        return ra == rb
    }
}
