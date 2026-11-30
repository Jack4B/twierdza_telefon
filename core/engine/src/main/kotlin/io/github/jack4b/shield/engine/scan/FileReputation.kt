package io.github.jack4b.shield.engine.scan

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** Źródło oceny pliku (po skrócie SHA-256 — sam plik nigdy nie jest wysyłany, poza jawnym „Wyślij do VirusTotal”). */
enum class FileSource { LOCAL, VIRUSTOTAL, OPENTIP, KOODOUS, CIRCL }

/** Co mówi jedno źródło. */
enum class SourceLevel {
    /** Złośliwy (baza lokalna, VirusTotal ≥ 3 silniki, Kaspersky „Red”, Koodous wykryty). */
    MALICIOUS,
    /** Podejrzany / niechciany (VirusTotal 1–2 silniki, Kaspersky „Yellow” — adware i inne). */
    SUSPICIOUS,
    /** Źródło zna plik i nic nie znalazło. */
    CLEAN,
    /** Znany, powszechny plik (CIRCL hashlookup — NSRL i inne zbiory znanych plików). */
    KNOWN_GOOD,
    /** Źródło nie zna tego skrótu. */
    UNKNOWN,
    ERROR,
}

data class SourceResult(
    val source: FileSource,
    val level: SourceLevel,
    /** Np. „12 / 70 silników”, „Trojan-Dropper.AndroidOS.Agent”, „banker, dropper”. */
    val detail: String? = null,
    val reportUrl: String? = null,
    /** Liczba silników, które oznaczyły plik (VirusTotal) — do podsumowania. */
    val detections: Int = 0,
    val engines: Int = 0,
)

/** Łączny werdykt dla pliku z kilku źródeł. */
enum class FileVerdict { DANGEROUS, SUSPICIOUS, KNOWN_GOOD, CLEAN, UNKNOWN }

object FileReputation {
    /** Od ilu silników VirusTotal plik uznajemy za złośliwy (1–2 bywa fałszywym alarmem pojedynczych silników). */
    const val VT_MALICIOUS_THRESHOLD = 3

    /**
     * Najostrzejszy werdykt wygrywa: jedno pewne źródło „złośliwy” wystarczy. „Znany plik” z CIRCL liczy się tylko,
     * gdy nikt nie zgłosił zagrożenia — lista znanych plików nie jest dowodem czystości, tylko podpowiedzią.
     */
    fun combine(results: List<SourceResult>): FileVerdict = when {
        results.any { it.level == SourceLevel.MALICIOUS } -> FileVerdict.DANGEROUS
        results.any { it.level == SourceLevel.SUSPICIOUS } -> FileVerdict.SUSPICIOUS
        results.any { it.level == SourceLevel.KNOWN_GOOD } -> FileVerdict.KNOWN_GOOD
        results.any { it.level == SourceLevel.CLEAN } -> FileVerdict.CLEAN
        else -> FileVerdict.UNKNOWN
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun obj(body: String): JsonObject? = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    private fun JsonObject.int(key: String): Int = (this[key] as? JsonPrimitive)?.intOrNull ?: 0
    private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull ?: false
    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray

    /** VirusTotal API v3 `GET /files/{sha256}` (200). */
    fun parseVirusTotal(body: String, sha256: String): SourceResult {
        val attrs = obj(body)?.get("data").asObj()?.get("attributes").asObj()
            ?: return SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR)
        val stats = attrs["last_analysis_stats"].asObj() ?: return SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR)
        val malicious = stats.int("malicious")
        val suspicious = stats.int("suspicious")
        val engines = malicious + suspicious + stats.int("harmless") + stats.int("undetected")
        val label = attrs["popular_threat_classification"].asObj()?.str("suggested_threat_label")
        val level = when {
            malicious >= VT_MALICIOUS_THRESHOLD -> SourceLevel.MALICIOUS
            malicious + suspicious > 0 -> SourceLevel.SUSPICIOUS
            engines > 0 -> SourceLevel.CLEAN
            else -> SourceLevel.UNKNOWN
        }
        return SourceResult(
            FileSource.VIRUSTOTAL, level, label, "https://www.virustotal.com/gui/file/$sha256",
            detections = malicious + suspicious, engines = engines,
        )
    }

    /** VirusTotal `GET /analyses/{id}` po wysłaniu pliku — `null`, dopóki analiza trwa. */
    fun parseVirusTotalAnalysis(body: String, sha256: String): SourceResult? {
        val attrs = obj(body)?.get("data").asObj()?.get("attributes").asObj() ?: return SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR)
        if (attrs.str("status") != "completed") return null
        val stats = attrs["stats"].asObj() ?: return SourceResult(FileSource.VIRUSTOTAL, SourceLevel.ERROR)
        val malicious = stats.int("malicious")
        val suspicious = stats.int("suspicious")
        val engines = malicious + suspicious + stats.int("harmless") + stats.int("undetected")
        val level = when {
            malicious >= VT_MALICIOUS_THRESHOLD -> SourceLevel.MALICIOUS
            malicious + suspicious > 0 -> SourceLevel.SUSPICIOUS
            else -> SourceLevel.CLEAN
        }
        return SourceResult(FileSource.VIRUSTOTAL, level, null, "https://www.virustotal.com/gui/file/$sha256", malicious + suspicious, engines)
    }

    /** Identyfikator analizy z odpowiedzi `POST /files` (`data.id`). */
    fun parseVirusTotalUpload(body: String): String? = obj(body)?.get("data").asObj()?.str("id")

    /** Adres do wysyłki dużego pliku z `GET /files/upload_url` (`data`). */
    fun parseVirusTotalUploadUrl(body: String): String? = (obj(body)?.get("data") as? JsonPrimitive)?.contentOrNull

    /** Kaspersky OpenTIP `GET /api/v1/search/hash?request=…` (200): strefa Red/Yellow/Green/Grey. */
    fun parseOpenTip(body: String, sha256: String): SourceResult {
        val root = obj(body) ?: return SourceResult(FileSource.OPENTIP, SourceLevel.ERROR)
        val detection = root["DetectionsInfo"].asArr()?.firstOrNull()?.asObj()?.str("DetectionName")
        val status = root["FileGeneralInfo"].asObj()?.str("FileStatus")
        val level = when (root.str("Zone")?.lowercase()) {
            "red" -> SourceLevel.MALICIOUS
            "yellow" -> SourceLevel.SUSPICIOUS
            "green" -> SourceLevel.CLEAN
            else -> SourceLevel.UNKNOWN
        }
        // Status z API jest po angielsku („Not categorized”) — przy braku danych nic nie dodaje, więc pomijamy.
        val detail = detection ?: status.takeIf { level != SourceLevel.UNKNOWN }
        return SourceResult(FileSource.OPENTIP, level, detail, "https://opentip.kaspersky.com/$sha256/results")
    }

    /**
     * Koodous `GET /apks/{sha256}/` (200): `is_detected` (reguły społeczności + silniki), tagi, wynik ostatniego skanu.
     * `is_false_positive` = społeczność uznała wykrycie za fałszywy alarm.
     */
    fun parseKoodous(body: String, sha256: String): SourceResult {
        val root = obj(body) ?: return SourceResult(FileSource.KOODOUS, SourceLevel.ERROR)
        val detected = root.bool("is_detected") && !root.bool("is_false_positive")
        val trusted = root.bool("is_trusted")
        val tags = root["tags"].asArr()?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?.filter { it in KOODOUS_THREAT_TAGS }.orEmpty()
        val signature = root["last_scan"].asObj()?.get("results").asArr()
            ?.mapNotNull { it.asObj() }?.firstOrNull { it.str("result") == "malicious" }?.str("signature")
        val level = when {
            detected -> SourceLevel.MALICIOUS
            trusted -> SourceLevel.CLEAN
            else -> SourceLevel.UNKNOWN
        }
        val detail = signature ?: tags.takeIf { it.isNotEmpty() }?.joinToString(", ")
        return SourceResult(FileSource.KOODOUS, level, detail, "https://koodous.com/apks/$sha256")
    }

    /** Tagi Koodous, które mówią o rodzaju zagrożenia (pomijamy techniczne: zip, testkey…). */
    private val KOODOUS_THREAT_TAGS = setOf(
        "banker", "dropper", "trojan", "spyware", "adware", "ransomware", "rat", "stalkerware", "sms", "fraud",
        "phishing", "miner", "backdoor", "rootkit", "clicker", "joker", "hydra", "cerberus", "anubis", "flubot",
    )

    /**
     * CIRCL hashlookup `GET /lookup/sha256/{sha256}` (200 = znany plik). `hashlookup:trust` > 50 = wiele źródeł.
     * Plik pusty (0 B) też jest „znany” — taki wynik nic nie mówi, więc go pomijamy.
     */
    fun parseCircl(body: String): SourceResult {
        val root = obj(body) ?: return SourceResult(FileSource.CIRCL, SourceLevel.ERROR)
        if (root.str("FileSize") == "0") return SourceResult(FileSource.CIRCL, SourceLevel.UNKNOWN)
        val product = root["ProductCode"].asObj()?.str("ProductName")
        val name = root.str("FileName")?.substringAfterLast('/')
        val trust = (root["hashlookup:trust"] as? JsonPrimitive)?.let { it.intOrNull ?: it.longOrNull?.toInt() }
        val detail = listOfNotNull(product ?: name, trust?.let { "trust $it" }).joinToString(" · ").ifBlank { null }
        return SourceResult(FileSource.CIRCL, SourceLevel.KNOWN_GOOD, detail)
    }
}
