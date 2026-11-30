package io.github.jack4b.shield.engine.scan

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileReputationTest {
    private val sha = "f06a3ae04fe8ee64bcdfd9d1a547800ccf69c9352fb754a3c271767d61831338"

    @Test
    fun `VirusTotal - progi silnikow`() {
        fun vt(m: Int, s: Int, h: Int, u: Int) = """{"data":{"id":"$sha","type":"file","attributes":{
            "last_analysis_stats":{"malicious":$m,"suspicious":$s,"harmless":$h,"undetected":$u,"timeout":0},
            "popular_threat_classification":{"suggested_threat_label":"trojan.android/banker"}}}}"""
        val bad = FileReputation.parseVirusTotal(vt(12, 1, 0, 57), sha)
        assertEquals(SourceLevel.MALICIOUS, bad.level)
        assertEquals(13, bad.detections)
        assertEquals(70, bad.engines)
        assertEquals("trojan.android/banker", bad.detail)
        assertEquals("https://www.virustotal.com/gui/file/$sha", bad.reportUrl)
        assertEquals(SourceLevel.SUSPICIOUS, FileReputation.parseVirusTotal(vt(1, 0, 0, 69), sha).level)
        assertEquals(SourceLevel.CLEAN, FileReputation.parseVirusTotal(vt(0, 0, 5, 65), sha).level)
        assertEquals(SourceLevel.ERROR, FileReputation.parseVirusTotal("<html>", sha).level)
    }

    @Test
    fun `VirusTotal - wyslanie pliku i analiza`() {
        assertEquals("MjM0ZWY=", FileReputation.parseVirusTotalUpload("""{"data":{"type":"analysis","id":"MjM0ZWY="}}"""))
        assertEquals("https://www.virustotal.com/_ah/upload/x", FileReputation.parseVirusTotalUploadUrl("""{"data":"https://www.virustotal.com/_ah/upload/x"}"""))
        assertNull(FileReputation.parseVirusTotalAnalysis("""{"data":{"attributes":{"status":"queued","stats":{}}}}""", sha))
        val done = FileReputation.parseVirusTotalAnalysis(
            """{"data":{"attributes":{"status":"completed","stats":{"malicious":5,"suspicious":0,"harmless":0,"undetected":60}}}}""", sha,
        )!!
        assertEquals(SourceLevel.MALICIOUS, done.level)
        assertEquals(65, done.engines)
    }

    @Test
    fun `Kaspersky OpenTIP - strefy`() {
        val red = FileReputation.parseOpenTip(
            """{"Zone":"Red","FileGeneralInfo":{"FileStatus":"Malware","Sha256":"$sha","Size":30144320,"Type":"apk"},
               "DetectionsInfo":[{"LastDetectDate":"2026-11-30T00:00:00Z","Zone":"Red","DetectionName":"HEUR:Trojan-Banker.AndroidOS.Agent.gen"}]}""",
            sha,
        )
        assertEquals(SourceLevel.MALICIOUS, red.level)
        assertEquals("HEUR:Trojan-Banker.AndroidOS.Agent.gen", red.detail)
        assertEquals(SourceLevel.SUSPICIOUS, FileReputation.parseOpenTip("""{"Zone":"Yellow","FileGeneralInfo":{"FileStatus":"Adware and other"}}""", sha).level)
        val green = FileReputation.parseOpenTip("""{"Zone":"Green","FileGeneralInfo":{"FileStatus":"No threats detected"}}""", sha)
        assertEquals(SourceLevel.CLEAN, green.level)
        assertEquals("No threats detected", green.detail)
        assertEquals(SourceLevel.UNKNOWN, FileReputation.parseOpenTip("""{"Zone":"Grey","FileGeneralInfo":{"FileStatus":"Not categorized"}}""", sha).level)
    }

    @Test
    fun `Kaspersky OpenTIP - prawdziwa odpowiedz dla bankera`() {
        // Odpowiedź z opentip.kaspersky.com/api/v1/search/hash z 30.11.2026 (klucz autora, skrócona).
        val body = """{"Zone":"Red","FileGeneralInfo":{"FileStatus":"NotCategorized","Sha1":"B36E46503567400D958910CFF3CC24750866069E",
            "Md5":"8DE80DC5C5CE6BEA0462D07616770262","Sha256":"F06A3AE04FE8EE64BCDFD9D1A547800CCF69C9352FB754A3C271767D61831338","Signer":"np","Size":30144320},
            "DetectionsInfo":[{"LastDetectDate":"2026-11-30T01:15:53.853Z","DescriptionUrl":"https://threats.kaspersky.com/en/threat/Trojan-Dropper.AndroidOS.Banker",
            "Zone":"Red","DetectionName":"HEUR:Trojan-Dropper.AndroidOS.Banker.kd","DetectionMethod":"HEUR"}]}"""
        val r = FileReputation.parseOpenTip(body, sha)
        assertEquals(SourceLevel.MALICIOUS, r.level)
        assertEquals("HEUR:Trojan-Dropper.AndroidOS.Banker.kd", r.detail)
    }

    @Test
    fun `Koodous - prawdziwa odpowiedz dla bankera`() {
        // Odpowiedź z developer.koodous.com/apks/<sha256>/ z 30.11.2026 (skrócona).
        val body = """{"id":"4Dr7OK7LzbgZOgKv","sha256":"$sha","app":"","package_name":"","company":"np","size":30144320,
            "tags":["dropper","muldrop","origin","banker","rivls","zip","trojan"],"is_trusted":false,"is_installed":false,"rating":0,
            "is_detected":true,"is_corrupted":false,"last_scan":{"done_at":"2026-11-30T01:39:25.357146+01:00","results":[
            {"antivirus":"ClamAv","result":"undetected","signature":""},
            {"antivirus":"Ikarus","result":"malicious","signature":"Trojan-Dropper.AndroidOS.Agent"},
            {"antivirus":"KoodousAI","result":"failure","signature":""}]},"is_false_positive":false,"matches_count":41}"""
        val r = FileReputation.parseKoodous(body, sha)
        assertEquals(SourceLevel.MALICIOUS, r.level)
        assertEquals("Trojan-Dropper.AndroidOS.Agent", r.detail)
        val noSignature = FileReputation.parseKoodous(body.replace("\"malicious\"", "\"undetected\""), sha)
        assertEquals("dropper, banker, trojan", noSignature.detail)
        assertEquals(SourceLevel.UNKNOWN, FileReputation.parseKoodous(body.replace("\"is_detected\":true", "\"is_detected\":false"), sha).level)
        assertEquals(SourceLevel.UNKNOWN, FileReputation.parseKoodous(body.replace("\"is_false_positive\":false", "\"is_false_positive\":true"), sha).level)
    }

    @Test
    fun `CIRCL - znany plik, pusty plik pomijany`() {
        val known = """{"FileName":"./usr/lib/libc.so.6","FileSize":"2029592","SHA-256":"AB","ProductCode":{"ProductName":"Ubuntu 22.04"},"hashlookup:trust":95}"""
        val r = FileReputation.parseCircl(known)
        assertEquals(SourceLevel.KNOWN_GOOD, r.level)
        assertEquals("Ubuntu 22.04 · trust 95", r.detail)
        // Prawdziwa odpowiedź dla pustego pliku (e3b0c442…) — „znany”, ale nic nie mówi.
        assertEquals(SourceLevel.UNKNOWN, FileReputation.parseCircl("""{"CRC32":"00000000","FileName":"./x/requires.txt","FileSize":"0"}""").level)
    }

    @Test
    fun `laczny werdykt - najostrzejszy wygrywa`() {
        fun r(l: SourceLevel) = SourceResult(FileSource.VIRUSTOTAL, l)
        assertEquals(FileVerdict.DANGEROUS, FileReputation.combine(listOf(r(SourceLevel.KNOWN_GOOD), r(SourceLevel.CLEAN), r(SourceLevel.MALICIOUS))))
        assertEquals(FileVerdict.SUSPICIOUS, FileReputation.combine(listOf(r(SourceLevel.CLEAN), r(SourceLevel.SUSPICIOUS))))
        assertEquals(FileVerdict.KNOWN_GOOD, FileReputation.combine(listOf(r(SourceLevel.CLEAN), r(SourceLevel.KNOWN_GOOD))))
        assertEquals(FileVerdict.CLEAN, FileReputation.combine(listOf(r(SourceLevel.UNKNOWN), r(SourceLevel.CLEAN))))
        assertEquals(FileVerdict.UNKNOWN, FileReputation.combine(listOf(r(SourceLevel.UNKNOWN), r(SourceLevel.ERROR))))
        assertEquals(FileVerdict.UNKNOWN, FileReputation.combine(emptyList()))
    }
}
