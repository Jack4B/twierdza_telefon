package io.github.jack4b.shield.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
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
    data class App(
        val packageName: String,
        val label: String,
        val system: Boolean,
        val updatedAt: Long,
        val androidCategory: Int = ApplicationInfo.CATEGORY_UNDEFINED,
    )

    private val app = context.applicationContext
    private val file = File(app.filesDir, "apps_cache.tsv")
    private val mutex = Mutex()
    private val _apps = MutableStateFlow<List<App>?>(null)

    /** null = jeszcze nic nie wczytano (pierwsze uruchomienie, zanim skończy się pierwsze indeksowanie). */
    val apps: StateFlow<List<App>?> = _apps.asStateFlow()

    /** Wczytaj z dysku (natychmiast) i odśwież zmienione w tle. [force] wymusza pełny odczyt z PackageManagera. */
    suspend fun refresh(force: Boolean = false): List<App> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cached = _apps.value ?: read().also { if (it.isNotEmpty()) _apps.value = it }
            val fresh = scan(if (force) emptyList() else cached)
            if (fresh != cached || _apps.value != fresh) {
                _apps.value = fresh
                write(fresh)
            }
            // Ikony aplikacji użytkownika gotowe na dysku zawczasu (systemowe — dopiero gdy pojawią się na ekranie).
            fresh.filter { !it.system }.forEach { AppIcons.prepare(app, it.packageName, it.updatedAt) }
            AppIcons.forget(app, fresh.map { it.packageName }.toSet())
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
            val cat = ai.category
            val old = byPkg[info.packageName]
            if (old != null && old.updatedAt == info.lastUpdateTime && old.system == system && old.androidCategory == cat) {
                old
            } else {
                App(info.packageName, label(pm, ai), system, info.lastUpdateTime, cat)
            }
        }.sortedBy { it.packageName }
        saveLocale(locale)
        return result
    }

    private fun label(pm: PackageManager, ai: ApplicationInfo): String =
        runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(ai.packageName)
            .map { if (it.isISOControl()) ' ' else it }.joinToString("")

    private fun read(): List<App> = runCatching {
        if (!file.exists()) return emptyList()
        file.readLines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 4) null
            else App(
                packageName = p[0],
                label = p[3],
                system = p[2] == "1",
                updatedAt = p[1].toLongOrNull() ?: 0,
                androidCategory = p.getOrNull(4)?.toIntOrNull() ?: ApplicationInfo.CATEGORY_UNDEFINED,
            )
        }
    }.getOrDefault(emptyList())

    private fun write(apps: List<App>) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(apps.joinToString("\n") { "${it.packageName}\t${it.updatedAt}\t${if (it.system) 1 else 0}\t${it.label}\t${it.androidCategory}" })
            tmp.renameTo(file)
        }
    }

    private val prefs get() = app.getSharedPreferences("apps_cache", Context.MODE_PRIVATE)
    private fun localeOf(): String? = prefs.getString("locale", null)
    private fun saveLocale(tag: String) { if (localeOf() != tag) prefs.edit().putString("locale", tag).apply() }
}

/**
 * Ikony aplikacji (0.35.3): pamięć (LRU) → plik PNG 96 px w `cacheDir/app_icons` → rysowanie z PackageManagera.
 * Plik jest ważny, dopóki aplikacja się nie zaktualizuje (data pliku ≥ `lastUpdateTime`); usunięte aplikacje
 * sprząta [AppCatalog.refresh]. Katalog cache system może wyczyścić — wtedy ikony powstają od nowa.
 */
object AppIcons {
    private const val SIZE = 96
    private val cache = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(300)

    /** Ikona z pamięci (tylko gdy znana data aktualizacji się zgadza — po aktualizacji aplikacji wczytujemy nową). */
    fun cached(pkg: String, updatedAt: Long? = null): androidx.compose.ui.graphics.ImageBitmap? =
        cache.get(key(pkg, updatedAt)) ?: if (updatedAt == null) cache.get(pkg) else null

    private fun key(pkg: String, updatedAt: Long?) = if (updatedAt == null) pkg else "$pkg@$updatedAt"

    /** Pakiety-pseudonimy z blokera („uid:1000”, „?”) nie mają ikon — od razu neutralny kwadrat, bez pytania systemu. */
    fun isRealPackage(pkg: String) = pkg != "?" && !pkg.startsWith("uid:")

    internal fun dir(context: Context) = File(context.cacheDir, "app_icons").apply { mkdirs() }
    private fun file(context: Context, pkg: String) = File(dir(context), "$pkg.png")

    /** [updatedAt] — data aktualizacji z katalogu; null = zapytaj PackageManager. */
    fun load(context: Context, pkg: String, updatedAt: Long? = null): androidx.compose.ui.graphics.ImageBitmap? {
        if (!isRealPackage(pkg)) return null
        val updated = updatedAt ?: runCatching { context.packageManager.getPackageInfo(pkg, 0).lastUpdateTime }.getOrNull() ?: return null
        val k = key(pkg, updated)
        cache.get(k)?.let { return it }
        val f = file(context, pkg)
        if (f.exists() && f.lastModified() >= updated) {
            android.graphics.BitmapFactory.decodeFile(f.path)?.asImageBitmap()?.let { cache.put(k, it); return it }
        }
        val bmp = render(context, pkg) ?: return null
        save(f, bmp)
        return bmp.asImageBitmap().also { cache.put(k, it) }
    }

    /** Przygotuj plik ikony w tle (indeksowanie) — bez trzymania w pamięci. */
    internal fun prepare(context: Context, pkg: String, updatedAt: Long) {
        val f = file(context, pkg)
        if (f.exists() && f.lastModified() >= updatedAt) return
        render(context, pkg)?.let { save(f, it) }
    }

    internal fun forget(context: Context, keep: Set<String>) {
        // Tylko gotowe pliki .png — trwające zapisy (*.tmp) zostawiamy w spokoju.
        dir(context).listFiles()?.forEach { if (it.name.endsWith(".png") && it.name.removeSuffix(".png") !in keep) it.delete() }
        cache.snapshot().keys.forEach { k ->
            if (k.substringBefore('@') !in keep) cache.remove(k)
        }
    }

    private fun render(context: Context, pkg: String): android.graphics.Bitmap? =
        runCatching {
            val pm = context.packageManager
            pm.getApplicationInfo(pkg, 0).loadIcon(pm).toBitmap(SIZE, SIZE)
        }.getOrNull()

    private fun save(f: File, bmp: android.graphics.Bitmap) {
        runCatching {
            // Każdy zapis ma własny plik tymczasowy — tło i ekran mogą zapisywać tę samą ikonę jednocześnie.
            val tmp = File.createTempFile(f.name, ".tmp", f.parentFile)
            tmp.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            if (!tmp.renameTo(f)) tmp.delete()
        }
    }
}

/** Ikona aplikacji ładowana w tle (z pamięci podręcznej od razu); brak ikony → neutralny kwadrat. */
@androidx.compose.runtime.Composable
fun AppIcon(pkg: String, size: androidx.compose.ui.unit.Dp) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Data aktualizacji z katalogu, jeśli jest (w podglądach / testach kontenera aplikacji nie ma).
    val catalog = androidx.compose.runtime.remember {
        (context.applicationContext as? io.github.jack4b.shield.ShieldApp)?.container?.appCatalog?.apps
            ?: kotlinx.coroutines.flow.MutableStateFlow<List<AppCatalog.App>?>(null)
    }
    val apps by catalog.collectAsState()
    val updated = apps?.firstOrNull { it.packageName == pkg }?.updatedAt
    // Stan zależny od pakietu (i jego aktualizacji): ten sam wiersz z inną aplikacją nie pokaże starej ikony.
    val icon by androidx.compose.runtime.produceState(AppIcons.cached(pkg, updated), pkg, updated) {
        value = AppIcons.cached(pkg, updated)
        if (value == null && AppIcons.isRealPackage(pkg)) value = withContext(Dispatchers.IO) { AppIcons.load(context, pkg, updated) }
    }
    val current = icon
    if (current != null) {
        androidx.compose.foundation.Image(current, null, androidx.compose.ui.Modifier.size(size))
    } else {
        io.github.jack4b.shield.ui.components.IconBubble(androidx.compose.material.icons.Icons.Rounded.Apps, size = size.value.toInt())
    }
}
