package io.github.jack4b.shield.data.scan

import io.github.jack4b.shield.R
import io.github.jack4b.shield.data.AppText
import io.github.jack4b.shield.engine.scan.FileSource
import io.github.jack4b.shield.engine.scan.SourceLevel
import io.github.jack4b.shield.engine.scan.SourceResult

/** Teksty wyników z wielu źródeł — wspólne dla Skanera, arkusza „Skanuj w Tarczy” i powiadomień. */
object ReputationTexts {
    fun sourceName(source: FileSource): String = when (source) {
        FileSource.LOCAL -> AppText.get(R.string.rep_src_local)
        FileSource.VIRUSTOTAL -> "VirusTotal"
        FileSource.OPENTIP -> "Kaspersky"
        FileSource.KOODOUS -> "Koodous"
        FileSource.CIRCL -> "CIRCL"
    }

    /** Krótko, co mówi źródło: „12 / 70 silników”, „złośliwy”, „czysty”, „nie zna pliku”… */
    fun levelText(r: SourceResult): String = when {
        r.source == FileSource.VIRUSTOTAL && r.engines > 0 -> AppText.get(R.string.rep_vt_engines, r.detections, r.engines)
        else -> when (r.level) {
            SourceLevel.MALICIOUS -> AppText.get(R.string.rep_lvl_malicious)
            SourceLevel.SUSPICIOUS -> AppText.get(R.string.rep_lvl_suspicious)
            SourceLevel.CLEAN -> AppText.get(R.string.rep_lvl_clean)
            SourceLevel.KNOWN_GOOD -> AppText.get(R.string.rep_lvl_known)
            SourceLevel.UNKNOWN -> AppText.get(R.string.rep_lvl_unknown)
            SourceLevel.ERROR -> AppText.get(R.string.rep_lvl_error)
        }
    }

    /** Do powiadomienia: tylko źródła, które coś znalazły — „VirusTotal 12 / 70 silników · Kaspersky: HEUR:Trojan…”. */
    fun summary(results: List<SourceResult>): String = results
        .filter { it.level == SourceLevel.MALICIOUS || it.level == SourceLevel.SUSPICIOUS }
        .joinToString(" · ") { r ->
            val what = if (r.source == FileSource.VIRUSTOTAL && r.engines > 0) levelText(r) else r.detail ?: levelText(r)
            "${sourceName(r.source)}: $what"
        }
}
