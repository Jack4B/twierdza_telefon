package io.github.jack4b.shield.engine.privacy

import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/** Kategoria wbudowanego SDK śledzącego / reklamowego (jak w Exodus Privacy). */
enum class TrackerCategory {
    ANALYTICS,
    ADVERTISING,
    PROFILING,
    IDENTIFICATION,
    CRASH_REPORTING,
    LOCATION,
}

/** Sygnatura SDK śledzącego wykrywana statycznie w plikach DEX zainstalowanego APK. */
data class TrackerSignature(
    val id: String,
    val name: String,
    val category: TrackerCategory,
    val prefixes: List<String>,
)

/** Indeks prywatności aplikacji (A = brak trackerów, F = bardzo duża liczba trackerów/reklam). */
enum class PrivacyGrade(val letter: String) {
    A("A"),
    B("B"),
    C("C"),
    D("D"),
    E("E"),
    F("F"),
}

/** Wynik statycznego skanu Tracker Radar (100% offline). */
data class TrackerReport(
    val trackers: List<TrackerSignature>,
    val grade: PrivacyGrade,
    val dexCount: Int,
) {
    val count: Int get() = trackers.size
}

/**
 * Tracker Radar — statyczny skaner klas DEX w plikach APK pod kątem wbudowanych SDK śledzących i reklamowych
 * (wzorowany na Exodus Privacy, ale w 100% offline na telefonie).
 */
object TrackerRadar {

    val signatures: List<TrackerSignature> = listOf(
        TrackerSignature("appsflyer", "AppsFlyer", TrackerCategory.ANALYTICS, listOf("com.appsflyer.")),
        TrackerSignature("adjust", "Adjust", TrackerCategory.ANALYTICS, listOf("com.adjust.sdk.")),
        TrackerSignature("meta_analytics", "Meta / Facebook Analytics", TrackerCategory.ANALYTICS, listOf("com.facebook.appevents.", "com.facebook.analytics.")),
        TrackerSignature("meta_ads", "Meta Audience Network", TrackerCategory.ADVERTISING, listOf("com.facebook.ads.")),
        TrackerSignature("meta_login", "Meta / Facebook Login & SDK", TrackerCategory.IDENTIFICATION, listOf("com.facebook.login.", "com.facebook.share.")),
        TrackerSignature("firebase_analytics", "Google Firebase Analytics", TrackerCategory.ANALYTICS, listOf("com.google.firebase.analytics.", "com.google.android.gms.measurement.")),
        TrackerSignature("firebase_crashlytics", "Firebase Crashlytics", TrackerCategory.CRASH_REPORTING, listOf("com.google.firebase.crashlytics.", "com.crashlytics.android.")),
        TrackerSignature("google_admob", "Google AdMob / Ads", TrackerCategory.ADVERTISING, listOf("com.google.android.gms.ads.", "com.google.ads.")),
        TrackerSignature("google_tag_manager", "Google Tag Manager", TrackerCategory.ANALYTICS, listOf("com.google.android.gms.tagmanager.")),
        TrackerSignature("bytedance_pangle", "ByteDance / Pangle / TikTok SDK", TrackerCategory.ADVERTISING, listOf("com.bytedance.sdk.", "com.pgl.ssdk.", "com.tiktok.appevents.", "com.bytedance.applog.")),
        TrackerSignature("yandex_metrica", "Yandex AppMetrica", TrackerCategory.ANALYTICS, listOf("com.yandex.metrica.", "io.appmetrica.analytics.")),
        TrackerSignature("yandex_ads", "Yandex Mobile Ads", TrackerCategory.ADVERTISING, listOf("com.yandex.mobile.ads.")),
        TrackerSignature("braze", "Braze (Appboy)", TrackerCategory.PROFILING, listOf("com.braze.", "com.appboy.")),
        TrackerSignature("unity_ads", "Unity Ads", TrackerCategory.ADVERTISING, listOf("com.unity3d.ads.", "com.unity3d.services.")),
        TrackerSignature("onesignal", "OneSignal", TrackerCategory.PROFILING, listOf("com.onesignal.")),
        TrackerSignature("branch", "Branch.io", TrackerCategory.ANALYTICS, listOf("io.branch.")),
        TrackerSignature("amplitude", "Amplitude", TrackerCategory.ANALYTICS, listOf("com.amplitude.")),
        TrackerSignature("mixpanel", "Mixpanel", TrackerCategory.ANALYTICS, listOf("com.mixpanel.")),
        TrackerSignature("segment", "Segment Analytics", TrackerCategory.ANALYTICS, listOf("com.segment.analytics.")),
        TrackerSignature("flurry", "Flurry (Yahoo)", TrackerCategory.ANALYTICS, listOf("com.flurry.")),
        TrackerSignature("ironsource", "ironSource", TrackerCategory.ADVERTISING, listOf("com.ironsource.")),
        TrackerSignature("applovin", "AppLovin", TrackerCategory.ADVERTISING, listOf("com.applovin.")),
        TrackerSignature("vungle", "Liftoff / Vungle", TrackerCategory.ADVERTISING, listOf("com.vungle.")),
        TrackerSignature("mintegral", "Mintegral (Mobvista)", TrackerCategory.ADVERTISING, listOf("com.mbridge.", "com.mintegral.")),
        TrackerSignature("chartboost", "Chartboost", TrackerCategory.ADVERTISING, listOf("com.chartboost.")),
        TrackerSignature("inmobi", "InMobi", TrackerCategory.ADVERTISING, listOf("com.inmobi.")),
        TrackerSignature("moengage", "MoEngage", TrackerCategory.PROFILING, listOf("com.moengage.")),
        TrackerSignature("clevertap", "CleverTap", TrackerCategory.PROFILING, listOf("com.clevertap.")),
        TrackerSignature("sentry", "Sentry", TrackerCategory.CRASH_REPORTING, listOf("io.sentry.")),
        TrackerSignature("bugsnag", "Bugsnag", TrackerCategory.CRASH_REPORTING, listOf("com.bugsnag.")),
        TrackerSignature("kochava", "Kochava", TrackerCategory.ANALYTICS, listOf("com.kochava.")),
        TrackerSignature("singular", "Singular", TrackerCategory.ANALYTICS, listOf("com.singular.sdk.")),
        TrackerSignature("tenjin", "Tenjin", TrackerCategory.ANALYTICS, listOf("com.tenjin.")),
        TrackerSignature("criteo", "Criteo", TrackerCategory.ADVERTISING, listOf("com.criteo.")),
        TrackerSignature("taboola", "Taboola", TrackerCategory.ADVERTISING, listOf("com.taboola.")),
        TrackerSignature("outbrain", "Outbrain", TrackerCategory.ADVERTISING, listOf("com.outbrain.")),
        TrackerSignature("huawei_hms_analytics", "Huawei HMS Analytics", TrackerCategory.ANALYTICS, listOf("com.huawei.hms.analytics.")),
        TrackerSignature("huawei_hms_ads", "Huawei HMS Ads", TrackerCategory.ADVERTISING, listOf("com.huawei.hms.ads.")),
        TrackerSignature("airship", "Airship (Urban Airship)", TrackerCategory.PROFILING, listOf("com.urbanairship.")),
        TrackerSignature("leanplum", "Leanplum", TrackerCategory.PROFILING, listOf("com.leanplum.")),
        TrackerSignature("matomo", "Matomo", TrackerCategory.ANALYTICS, listOf("org.matomo.")),
        TrackerSignature("countly", "Countly", TrackerCategory.ANALYTICS, listOf("ly.count.android.")),
        TrackerSignature("startapp", "Start.io (StartApp)", TrackerCategory.ADVERTISING, listOf("com.startapp.")),
        TrackerSignature("fyber", "Digital Turbine / Fyber", TrackerCategory.ADVERTISING, listOf("com.fyber.", "com.digitalturbine.")),
        TrackerSignature("smaato", "Smaato", TrackerCategory.ADVERTISING, listOf("com.smaato.")),
        TrackerSignature("amazon_ads", "Amazon Mobile Ads", TrackerCategory.ADVERTISING, listOf("com.amazon.device.ads.", "com.amazon.aps.")),
        TrackerSignature("mytracker", "VK / MyTracker", TrackerCategory.ANALYTICS, listOf("com.my.tracker.", "com.my.target.")),
        TrackerSignature("datadog", "Datadog", TrackerCategory.CRASH_REPORTING, listOf("com.datadog.android.")),
        TrackerSignature("newrelic", "New Relic", TrackerCategory.CRASH_REPORTING, listOf("com.newrelic.agent.")),
        TrackerSignature("appcenter", "Microsoft AppCenter", TrackerCategory.ANALYTICS, listOf("com.microsoft.appcenter.")),
        TrackerSignature("exponea", "Bloomreach / Exponea", TrackerCategory.PROFILING, listOf("com.exponea.")),
        TrackerSignature("foursquare", "Foursquare / Pilgrim", TrackerCategory.LOCATION, listOf("com.foursquare.pilgrim.", "com.foursquare.movement.")),
        TrackerSignature("radar_io", "Radar.io Location", TrackerCategory.LOCATION, listOf("io.radar.sdk.")),
    )

    // Indeks po pierwszych 2 segmentach pakietu (np. "com.appsflyer") dla szybkiego dopasowania w locie.
    private val prefixIndex: Map<String, List<Pair<String, TrackerSignature>>> = buildMap<String, MutableList<Pair<String, TrackerSignature>>> {
        for (sig in signatures) {
            for (p in sig.prefixes) {
                val key = twoSegments(p)
                getOrPut(key) { mutableListOf() } += (p to sig)
            }
        }
    }

    private fun twoSegments(pkg: String): String {
        val d1 = pkg.indexOf('.')
        if (d1 < 0) return pkg
        val d2 = pkg.indexOf('.', d1 + 1)
        return if (d2 < 0) pkg else pkg.substring(0, d2)
    }

    /** Wylicza indeks prywatności A–F na podstawie wykrytych trackerów. */
    fun grade(trackers: Collection<TrackerSignature>): PrivacyGrade {
        val count = trackers.size
        if (count == 0) return PrivacyGrade.A
        val adOrProfiling = trackers.count {
            it.category == TrackerCategory.ADVERTISING ||
                it.category == TrackerCategory.PROFILING ||
                it.category == TrackerCategory.LOCATION
        }
        return when {
            count >= 11 || adOrProfiling >= 6 -> PrivacyGrade.F
            count >= 8 || adOrProfiling >= 4 -> PrivacyGrade.E
            count >= 5 -> PrivacyGrade.D
            count >= 3 -> PrivacyGrade.C
            else -> PrivacyGrade.B
        }
    }

    /** Dopasowuje zbiór nazw klas (np. `com.appsflyer.AppsFlyerLib`) do bazy sygnatur. */
    fun matchClassNames(classNames: Iterable<String>, dexCount: Int = 1): TrackerReport {
        val found = LinkedHashMap<String, TrackerSignature>()
        for (cls in classNames) {
            matchSingle(cls, found)
        }
        val list = found.values.sortedWith(compareBy<TrackerSignature> { it.category.ordinal }.thenBy { it.name })
        return TrackerReport(list, grade(list), dexCount)
    }

    private fun matchSingle(className: String, out: MutableMap<String, TrackerSignature>) {
        val key = twoSegments(className)
        val candidates = prefixIndex[key] ?: return
        for ((prefix, sig) in candidates) {
            if (sig.id !in out && className.startsWith(prefix)) {
                out[sig.id] = sig
            }
        }
    }

    /** Skanuje pliki APK (bazowy + ewentualne split APK) bez rozpakowywania na dysk. */
    fun scanApkFiles(apkFiles: List<File>): TrackerReport {
        val found = LinkedHashMap<String, TrackerSignature>()
        var dexCount = 0
        for (file in apkFiles) {
            if (!file.isFile || !file.canRead()) continue
            runCatching {
                ZipFile(file).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (!entry.isDirectory && entry.name.endsWith(".dex") && !entry.name.contains('/')) {
                            // Ograniczenie bezpieczeństwa na uszkodzone archiwa (maks. 48 MB na jeden plik DEX).
                            if (entry.size > 48L * 1024 * 1024) continue
                            val bytes = zip.getInputStream(entry).use { it.readBytes() }
                            dexCount++
                            scanDexBytes(bytes, found)
                        }
                    }
                }
            }
        }
        val list = found.values.sortedWith(compareBy<TrackerSignature> { it.category.ordinal }.thenBy { it.name })
        return TrackerReport(list, grade(list), dexCount)
    }

    /** Skanuje pojedynczy strumień APK (np. z ContentResolver w `ScanFileActivity`). */
    fun scanApkStream(stream: InputStream): TrackerReport {
        val found = LinkedHashMap<String, TrackerSignature>()
        var dexCount = 0
        runCatching {
            ZipInputStream(stream).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory && entry.name.endsWith(".dex") && !entry.name.contains('/')) {
                        val bytes = zis.readBytes()
                        if (bytes.size <= 48 * 1024 * 1024) {
                            dexCount++
                            scanDexBytes(bytes, found)
                        }
                    }
                    zis.closeEntry()
                }
            }
        }
        val list = found.values.sortedWith(compareBy<TrackerSignature> { it.category.ordinal }.thenBy { it.name })
        return TrackerReport(list, grade(list), dexCount)
    }

    /**
     * Skanuje bezpośrednio tabelę `type_ids` binarnego pliku DEX (Dalvik Executable).
     * Zamiast dekodować wszystkie łańcuchy, czyta wyłącznie deskryptory typów (`Lpkg/Class;`),
     * co jest bardzo szybkie i odporne na błędy formatowania.
     */
    fun scanDexBytes(dex: ByteArray, out: MutableMap<String, TrackerSignature> = LinkedHashMap()): List<TrackerSignature> {
        if (dex.size < 112) return out.values.toList()
        // Magic: "dex\n03x\0" (lub 04x)
        if (dex[0] != 'd'.code.toByte() || dex[1] != 'e'.code.toByte() || dex[2] != 'x'.code.toByte() || dex[3] != '\n'.code.toByte()) {
            return out.values.toList()
        }
        val stringIdsSize = u32le(dex, 56)
        val stringIdsOff = u32le(dex, 60)
        val typeIdsSize = u32le(dex, 64)
        val typeIdsOff = u32le(dex, 68)
        if (stringIdsSize <= 0 || typeIdsSize <= 0) return out.values.toList()
        if (stringIdsOff < 0 || stringIdsOff.toLong() + stringIdsSize.toLong() * 4 > dex.size) return out.values.toList()
        if (typeIdsOff < 0 || typeIdsOff.toLong() + typeIdsSize.toLong() * 4 > dex.size) return out.values.toList()

        for (i in 0 until typeIdsSize) {
            val descriptorIdx = u32le(dex, typeIdsOff + i * 4)
            if (descriptorIdx < 0 || descriptorIdx >= stringIdsSize) continue
            val stringDataOff = u32le(dex, stringIdsOff + descriptorIdx * 4)
            val descriptor = readMutf8Class(dex, stringDataOff) ?: continue
            matchSingle(descriptor, out)
        }
        return out.values.toList()
    }

    /**
     * Odczytuje deskryptor klasy z `string_data_item` (ULEB128 + MUTF-8 zakończony 0x00).
     * Zwraca nazwę w formacie kropkowym (`com.appsflyer.AppsFlyerLib`) wyłącznie dla klas (`L...;`),
     * z limitem 128 znaków (wystarcza dla dowolnego prefiksu SDK).
     */
    private fun readMutf8Class(dex: ByteArray, offset: Int): String? {
        if (offset < 0 || offset >= dex.size) return null
        var p = offset
        // Pomiń długość UTF-16 w ULEB128 (maks. 5 bajtów)
        var shift = 0
        while (p < dex.size && shift < 5) {
            val b = dex[p++].toInt() and 0xFF
            if ((b and 0x80) == 0) break
            shift++
        }
        if (p >= dex.size || dex[p] != 'L'.code.toByte()) return null
        p++ // pomiń 'L'
        val sb = StringBuilder(48)
        val limit = minOf(dex.size, p + 128)
        while (p < limit) {
            val c = dex[p++].toInt() and 0xFF
            if (c == 0 || c == ';'.code) break
            sb.append(if (c == '/'.code) '.' else c.toChar())
        }
        return if (sb.isEmpty()) null else sb.toString()
    }

    private fun u32le(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
}
