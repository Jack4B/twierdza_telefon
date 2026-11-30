package io.github.jack4b.shield.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.runtime.getValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.util.Locale

/**
 * Katalog zainstalowanych aplikacji (0.35.2, zgłoszenie z telefonu: Sieć → Aplikacje „indeksowała” wszystko przy
 * każdym wejściu). Lista (pakiet, nazwa, czy systemowa) jest zapisana na dysku i pokazuje się od razu; w tle
 * odświeżane są tylko aplikacje z inną datą aktualizacji (nowe, zaktualizowane, usunięte). Ikony nie są tu
 * trzymane — ładuje je na żądanie [AppIcons], tylko dla widocznych wierszy.
 */
class AppCatalog(context: Context) {
    data class App(val packageName: String, val label: String, val system: Boolean, val updatedAt: Long)

    private val app = context.applicationContext
    private val file = File(app.filesDir, "apps_cache.tsv")
    private val mutex = Mutex()
    private val _apps = MutableStateFlow<List<App>?>(null)

    /** null = jeszcze nic nie wczytano (pierwsze uruchomienie, zanim skończy się pierwsze indeksowanie). */
    val apps: StateFlow<List<App>?> = _apps.asStateFlow()

    /** Wczytaj z dysku (natychmiast) i odśwież zmienione w tle. Wywołania równoległe czekają na jedno odświeżenie. */
    suspend fun refresh(): List<App> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cached = _apps.value ?: read().also { if (it.isNotEmpty()) _apps.value = it }
            val fresh = scan(cached)
            if (fresh != cached) {
                _apps.value = fresh
                write(fresh)
            }
            fresh
        }
    }

    private fun scan(cached: List<App>): List<App> {
        val pm = app.packageManager
        val locale = Locale.getDefault().toLanguageTag()
        // Zmiana języka telefonu → nazwy w nowym języku (pełne odświeżenie).
        val byPkg = if (localeOf() == locale) cached.associateBy { it.packageName } else emptyMap()
        val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName }.toSet()
        @Suppress("DEPRECATION")
        val installed = pm.getInstalledPackages(0)
        val result = installed.mapNotNull { info ->
            val ai = info.applicationInfo ?: return@mapNotNull null
            if (info.packageName == app.packageName) return@mapNotNull null
            val system = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0 && info.packageName !in launchable
            val old = byPkg[info.packageName]
            if (old != null && old.updatedAt == info.lastUpdateTime && old.system == system) {
                old
            } else {
                App(info.packageName, label(pm, ai), system, info.lastUpdateTime)
            }
        }.sortedBy { it.packageName }
        saveLocale(locale)
        return result
    }

    private fun label(pm: PackageManager, ai: ApplicationInfo): String =
        runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(ai.packageName)
            .replace('\t', ' ').replace('\n', ' ')

    private fun read(): List<App> = runCatching {
        if (!file.exists()) return emptyList()
        file.readLines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 4) null else App(p[0], p[3], p[2] == "1", p[1].toLongOrNull() ?: 0)
        }
    }.getOrDefault(emptyList())

    private fun write(apps: List<App>) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(apps.joinToString("\n") { "${it.packageName}\t${it.updatedAt}\t${if (it.system) 1 else 0}\t${it.label}" })
            tmp.renameTo(file)
        }
    }

    private val prefs get() = app.getSharedPreferences("apps_cache", Context.MODE_PRIVATE)
    private fun localeOf(): String? = prefs.getString("locale", null)
    private fun saveLocale(tag: String) { if (localeOf() != tag) prefs.edit().putString("locale", tag).apply() }
}

/** Ikony aplikacji na żądanie z pamięcią podręczną (LRU) — tylko dla wierszy, które są na ekranie. */
object AppIcons {
    private val cache = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(300)

    fun cached(pkg: String): androidx.compose.ui.graphics.ImageBitmap? = cache.get(pkg)

    fun load(context: Context, pkg: String, sizePx: Int = 96): androidx.compose.ui.graphics.ImageBitmap? {
        cache.get(pkg)?.let { return it }
        val bmp = runCatching {
            context.packageManager.getApplicationIcon(pkg).toBitmap(sizePx, sizePx).asImageBitmap()
        }.getOrNull() ?: return null
        cache.put(pkg, bmp)
        return bmp
    }
}

/** Ikona aplikacji ładowana w tle (z pamięci podręcznej od razu); brak ikony → neutralny kwadrat. */
@androidx.compose.runtime.Composable
fun AppIcon(pkg: String, size: androidx.compose.ui.unit.Dp) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val icon by androidx.compose.runtime.produceState(AppIcons.cached(pkg), pkg) {
        if (value == null) value = withContext(Dispatchers.IO) { AppIcons.load(context, pkg) }
    }
    val current = icon
    if (current != null) {
        androidx.compose.foundation.Image(current, null, androidx.compose.ui.Modifier.size(size))
    } else {
        io.github.jack4b.shield.ui.components.IconBubble(androidx.compose.material.icons.Icons.Rounded.Apps, size = size.value.toInt())
    }
}
