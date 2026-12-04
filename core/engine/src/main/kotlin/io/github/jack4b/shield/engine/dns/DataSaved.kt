package io.github.jack4b.shield.engine.dns

import java.util.Locale

/**
 * Szacowanie oszczędzonego transferu danych i czasu ładowania dzięki blokadzie DNS.
 * Ponieważ VPN filtruje wyłącznie DNS (nie widzi treści HTTPS), wartości są konserwatywnym szacunkiem
 * na podstawie średnich rozmiarów zablokowanych zasobów reklamowych (wideo, banery, skrypty, telemetria).
 */
object DataSaved {
    /** Średni zaoszczędzony transfer na 1 zablokowane zapytanie (gdy nie znamy konkretnej domeny): ~44 KB. */
    const val DEFAULT_BYTES_PER_BLOCK: Long = 44L * 1024L

    /** Szacowany zaoszczędzony czas ładowania/oczekiwania na 1 zablokowane zapytanie: ~110 ms. */
    const val MS_PER_BLOCK: Long = 110L

    private val VIDEO_AD_HINTS = listOf("vast", "ima", "video", "vpaid", "innovid", "teads", "spotx", "jwpltx", "fwmrm", "springserve")
    private val BANNER_AD_HINTS = listOf(
        "doubleclick", "googlesyndication", "adservice", "adnxs", "adsrvr", "criteo", "taboola", "outbrain",
        "pubmatic", "rubiconproject", "openx", "casalemedia", "amazon-adsystem", "applovin", "unity3d",
        "vungle", "ironsrc", "chartboost", "inmobi", "mopub", "adcolony", "smartadserver", "gemius",
        "adform", "adroll", "mgid", "revcontent", "onet", "wp.pl", "ads.", "ad.", "banner",
    )
    private val TRACKER_HINTS = listOf(
        "analytics", "pixel", "track", "telemetry", "metrics", "beacon", "collect", "stats",
        "segment", "mixpanel", "amplitude", "appsflyer", "adjust", "branch.io", "kochava",
        "crashlytics", "firebase", "flurry", "hotjar", "clarity", "scorecardresearch", "quantserve",
        "facebook.com", "fbcdn", "tiktok", "bytedance", "snapchat",
    )

    /** Szacowany rozmiar zasobów (w bajtach) zatrzymanych przy jednym zapytaniu do danej domeny. */
    fun estimateBytes(domain: String): Long {
        val d = domain.lowercase(Locale.ROOT)
        return when {
            VIDEO_AD_HINTS.any { it in d } -> 260L * 1024L
            BANNER_AD_HINTS.any { it in d } -> 72L * 1024L
            TRACKER_HINTS.any { it in d } -> 24L * 1024L
            else -> DEFAULT_BYTES_PER_BLOCK
        }
    }

    /** Szacowany zaoszczędzony transfer z samej liczby zablokowanych zapytań. */
    fun estimateBytesForCount(blockedCount: Long): Long =
        blockedCount.coerceAtLeast(0L) * DEFAULT_BYTES_PER_BLOCK

    /**
     * Dokładniejszy szacunek wykorzystujący rozkład zablokowanych domen + średnią dla pozostałych blokad
     * (gdy licznik domen nie objął wszystkich zapytań).
     */
    fun estimateBytesForDomains(domains: Map<String, Int>, totalBlocked: Long): Long {
        var counted = 0L
        var sum = 0L
        domains.forEach { (domain, count) ->
            if (count > 0 && !domain.startsWith("(")) {
                counted += count
                sum += estimateBytes(domain) * count
            }
        }
        val remaining = (totalBlocked - counted).coerceAtLeast(0L)
        return sum + remaining * DEFAULT_BYTES_PER_BLOCK
    }

    /** Szacowany zaoszczędzony czas (ms). */
    fun estimateTimeSavedMs(blockedCount: Long): Long =
        blockedCount.coerceAtLeast(0L) * MS_PER_BLOCK

    /** Zwięzłe formatowanie rozmiaru: „0 KB”, „420 KB”, „14,2 MB”, „1,38 GB”. */
    fun formatBytes(bytes: Long, locale: Locale = Locale.getDefault()): String {
        val b = bytes.coerceAtLeast(0L)
        val kb = b / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            b == 0L -> "0 KB"
            mb < 1.0 -> String.format(locale, "%.0f KB", kb.coerceAtLeast(1.0))
            mb < 100.0 -> String.format(locale, "%.1f MB", mb)
            gb < 1.0 -> String.format(locale, "%.0f MB", mb)
            gb < 10.0 -> String.format(locale, "%.2f GB", gb)
            else -> String.format(locale, "%.1f GB", gb)
        }
    }

    /** Zwięzłe formatowanie zaoszczędzonego czasu („< 1 min”, „4 min”, „1 godz. 12 min” / „1h 12m”). */
    fun formatDuration(ms: Long, polish: Boolean = Locale.getDefault().language == "pl"): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        if (totalSec == 0L) return if (polish) "0 s" else "0s"
        if (totalSec < 60L) return if (polish) "$totalSec s" else "${totalSec}s"
        val totalMin = totalSec / 60L
        if (totalMin < 60L) return "$totalMin min"
        val hours = totalMin / 60L
        val mins = totalMin % 60L
        return if (polish) {
            if (mins == 0L) "$hours godz." else "$hours godz. $mins min"
        } else {
            if (mins == 0L) "${hours}h" else "${hours}h ${mins}m"
        }
    }
}
