package io.github.jack4b.shield.data.privacy

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import io.github.jack4b.shield.engine.privacy.PrivacyGrade
import io.github.jack4b.shield.engine.privacy.TrackerRadar
import io.github.jack4b.shield.engine.privacy.TrackerReport
import io.github.jack4b.shield.engine.privacy.TrackerSignature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Zapisany w pamięci podręcznej wynik Tracker Radar dla jednej aplikacji. */
data class CachedTrackerResult(
    val packageName: String,
    val label: String,
    val lastUpdateTime: Long,
    val trackerIds: List<String>,
    val grade: PrivacyGrade,
    val dexCount: Int,
) {
    val trackers: List<TrackerSignature>
        get() = trackerIds.mapNotNull(SIGNATURES_BY_ID::get)

    fun toReport(): TrackerReport = TrackerReport(trackers, grade, dexCount)

    companion object {
        private val SIGNATURES_BY_ID = TrackerRadar.signatures.associateBy { it.id }
    }
}

data class TrackerScanProgress(
    val running: Boolean = false,
    val scanned: Int = 0,
    val total: Int = 0,
    val currentLabel: String = "",
)

/**
 * Repozytorium Tracker Radar — skanuje pliki DEX zainstalowanych aplikacji (100% offline)
 * i pamięta wyniki na dysku wg `lastUpdateTime` pakietu, aby zakładka Sieć → Aplikacje i Szczegóły
 * aplikacji wyświetlały indeks prywatności A–F natychmiast.
 */
class TrackerRadarRepository(context: Context) {

    private val app = context.applicationContext
    private val cacheFile = File(app.filesDir, "tracker_radar_cache.json")
    private val _results = MutableStateFlow<Map<String, CachedTrackerResult>>(loadCache())
    val results: StateFlow<Map<String, CachedTrackerResult>> = _results.asStateFlow()

    private val _progress = MutableStateFlow(TrackerScanProgress())
    val progress: StateFlow<TrackerScanProgress> = _progress.asStateFlow()

    /** Skanuje jedną aplikację (lub zwraca wynik z cache, jeśli wersja APK nie zmieniła się). */
    suspend fun scanPackage(packageName: String, force: Boolean = false): CachedTrackerResult? = withContext(Dispatchers.IO) {
        val pm = app.packageManager
        val pkgInfo = runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }.getOrNull() ?: return@withContext null
        val cached = _results.value[packageName]
        if (!force && cached != null && cached.lastUpdateTime == pkgInfo.lastUpdateTime) {
            return@withContext cached
        }
        val scanned = scanPkgInfo(pkgInfo) ?: return@withContext null
        val next = _results.value + (packageName to scanned)
        _results.value = next
        saveCache(next)
        scanned
    }

    /** Skanuje wszystkie zainstalowane aplikacje użytkownika (opcjonalnie również systemowe). */
    suspend fun scanAll(includeSystem: Boolean = false, force: Boolean = false): Map<String, CachedTrackerResult> = withContext(Dispatchers.IO) {
        val pm = app.packageManager
        @Suppress("DEPRECATION")
        val allInstalledPkgs = runCatching { pm.getInstalledPackages(0) }.getOrDefault(emptyList())
        val allInstalledNames = allInstalledPkgs.mapTo(HashSet()) { it.packageName }
        val pkgs = allInstalledPkgs
            .filter { it.packageName != app.packageName }
            .filter { p ->
                val ai = p.applicationInfo ?: return@filter false
                includeSystem || (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            }
        val map = LinkedHashMap(_results.value)
        _progress.value = TrackerScanProgress(running = true, scanned = 0, total = pkgs.size)
        try {
            for ((index, pkgInfo) in pkgs.withIndex()) {
                val ai = pkgInfo.applicationInfo ?: continue
                val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkgInfo.packageName)
                _progress.value = TrackerScanProgress(running = true, scanned = index, total = pkgs.size, currentLabel = label)
                val existing = map[pkgInfo.packageName]
                if (!force && existing != null && existing.lastUpdateTime == pkgInfo.lastUpdateTime) continue
                scanPkgInfo(pkgInfo, label)?.let { map[pkgInfo.packageName] = it }
            }
            // Usuń odinstalowane aplikacje z cache (niezależnie od flagi includeSystem)
            if (allInstalledNames.isNotEmpty()) map.keys.retainAll(allInstalledNames)
            _results.value = map.toMap()
            saveCache(_results.value)
            _results.value
        } finally {
            _progress.value = TrackerScanProgress(running = false, scanned = pkgs.size, total = pkgs.size)
        }
    }

    /** Usuwa z cache Tracker Radar wyniki dla pakietów, które zostały już odinstalowane. */
    suspend fun pruneUninstalled(installedPackages: Set<String>): Int = withContext(Dispatchers.IO) {
        if (installedPackages.isEmpty()) return@withContext 0
        val current = _results.value
        val kept = current.filterKeys { it in installedPackages }
        val removed = current.size - kept.size
        if (removed > 0) {
            _results.value = kept
            saveCache(kept)
        }
        removed
    }

    private fun scanPkgInfo(pkgInfo: PackageInfo, knownLabel: String? = null): CachedTrackerResult? {
        val ai = pkgInfo.applicationInfo ?: return null
        val files = buildList {
            ai.publicSourceDir?.let { add(File(it)) } ?: ai.sourceDir?.let { add(File(it)) }
            ai.splitPublicSourceDirs?.forEach { add(File(it)) } ?: ai.splitSourceDirs?.forEach { add(File(it)) }
        }.distinctBy { it.absolutePath }
        val report = TrackerRadar.scanApkFiles(files)
        val label = knownLabel ?: runCatching { app.packageManager.getApplicationLabel(ai).toString() }.getOrDefault(pkgInfo.packageName)
        return CachedTrackerResult(
            packageName = pkgInfo.packageName,
            label = label,
            lastUpdateTime = pkgInfo.lastUpdateTime,
            trackerIds = report.trackers.map { it.id },
            grade = report.grade,
            dexCount = report.dexCount,
        )
    }

    private fun loadCache(): Map<String, CachedTrackerResult> = runCatching {
        if (!cacheFile.exists()) return emptyMap()
        val root = JSONObject(cacheFile.readText())
        val out = LinkedHashMap<String, CachedTrackerResult>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val pkg = keys.next()
            val o = root.optJSONObject(pkg) ?: continue
            val ids = buildList {
                val arr = o.optJSONArray("ids") ?: JSONArray()
                for (i in 0 until arr.length()) add(arr.getString(i))
            }
            val grade = runCatching { PrivacyGrade.valueOf(o.optString("g", "A")) }.getOrDefault(PrivacyGrade.A)
            out[pkg] = CachedTrackerResult(
                packageName = pkg,
                label = o.optString("l", pkg),
                lastUpdateTime = o.optLong("t", 0L),
                trackerIds = ids,
                grade = grade,
                dexCount = o.optInt("d", 0),
            )
        }
        out
    }.getOrDefault(emptyMap())

    @Synchronized
    private fun saveCache(map: Map<String, CachedTrackerResult>) {
        runCatching {
            val root = JSONObject()
            for ((pkg, r) in map) {
                root.put(
                    pkg,
                    JSONObject().apply {
                        put("l", r.label)
                        put("t", r.lastUpdateTime)
                        put("g", r.grade.name)
                        put("d", r.dexCount)
                        put("ids", JSONArray(r.trackerIds))
                    },
                )
            }
            cacheFile.writeText(root.toString())
        }
    }
}
