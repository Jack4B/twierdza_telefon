package io.github.jack4b.shield.data.scan

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.jack4b.shield.MainActivity
import io.github.jack4b.shield.R
import io.github.jack4b.shield.appContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

/**
 * Pilnowanie folderu (np. Pobrane): nowe i zmienione pliki są sprawdzane po skrócie SHA-256 (offline).
 * Folder wskazuje użytkownik raz przez SAF (bez uprawnień do całej pamięci). Wyzwalacze: zmiana w
 * MediaStore (nowe pobranie) przez JobScheduler + każde uruchomienie Tarczy, a od 0.28 także **na bieżąco**:
 * `ContentObserver` na MediaStore, gdy działa długożyjąca usługa Tarczy (nasłuch powiadomień) — sprawdzenie
 * ok. 1,5 s po zapisie pliku. Bez uprawnień do pamięci (FileObserver wymagałby dostępu do wszystkich plików).
 *
 * 1.0.1: Android 11+ nie pozwala wskazać w oknie SAF samego folderu Download („Aby chronić swoją prywatność,
 * wybierz inny folder”). Dlatego folder Pobrane jest pilnowany po ścieżce ([downloadsPath]) — tylko z opcjonalnym
 * „Dostępem do wszystkich plików”; pliki czytane bezpośrednio z dysku, bez SAF.
 */
class FolderWatcher(
    private val context: Context,
    private val scanner: MalwareScanner,
    private val reputation: FileReputationService? = null,
    private val settings: io.github.jack4b.shield.data.settings.SettingsRepository? = null,
    private val alerts: ScanAlertStore? = null,
) {
    private val prefs = context.getSharedPreferences("folder_watch", Context.MODE_PRIVATE)

    val folder: Uri? get() = prefs.getString("tree", null)?.let(Uri::parse)
    /** Folder pilnowany po ścieżce (Pobrane z pełnym dostępem do plików) zamiast przez SAF. */
    val path: java.io.File? get() = prefs.getString("path", null)?.let { java.io.File(it) }
    val isWatching: Boolean get() = folder != null || path != null
    val folderName: String?
        get() = path?.name ?: folder?.let { DocumentsContract.getTreeDocumentId(it).substringAfter(':').ifBlank { context.getString(R.string.fw_internal) } }
    /** Pilnowanie po ścieżce bez pełnego dostępu (cofnięty w ustawieniach) — nic nie widać, trzeba nadać ponownie. */
    val needsFullAccess: Boolean get() = path != null && !hasFullAccess
    val lastCheck: Long get() = prefs.getLong("last", 0)
    val lastFound: Int get() = prefs.getInt("found", 0)

    private val mutex = kotlinx.coroutines.sync.Mutex()
    private var observer: android.database.ContentObserver? = null
    private val fileObservers = mutableListOf<android.os.FileObserver>()

    enum class LiveMode { NONE, MEDIASTORE, FILES }

    /** Tryb pilnowania na bieżąco: FILES = FileObserver (pełny dostęp do plików), MEDIASTORE = ContentObserver. */
    @Volatile var liveMode: LiveMode = LiveMode.NONE
        private set

    /** „Dostęp do wszystkich plików” (Android 11+) — opcjonalny, włącza sprawdzanie w chwili zapisu. */
    val hasFullAccess: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && android.os.Environment.isExternalStorageManager()

    /** Ścieżka pilnowanego folderu na dysku (pamięć wewnętrzna albo karta SD) — potrzebna FileObserverowi. */
    private fun watchedDirectory(): java.io.File? {
        path?.let { return it.takeIf { d -> d.isDirectory && d.canRead() } }
        val tree = folder ?: return null
        val id = DocumentsContract.getTreeDocumentId(tree)
        val volume = id.substringBefore(':')
        val relative = id.substringAfter(':', "")
        val root = if (volume == "primary") android.os.Environment.getExternalStorageDirectory() else java.io.File("/storage/$volume")
        return java.io.File(root, relative).takeIf { it.isDirectory && it.canRead() }
    }

    private fun observe(dir: java.io.File, depth: Int, scope: kotlinx.coroutines.CoroutineScope) {
        val mask = android.os.FileObserver.CLOSE_WRITE or android.os.FileObserver.MOVED_TO or android.os.FileObserver.CREATE
        val o = object : android.os.FileObserver(dir, mask) {
            override fun onEvent(event: Int, path: String?) {
                val file = java.io.File(dir, path ?: return)
                if (event and CREATE != 0 && file.isDirectory) {
                    if (depth < 3) synchronized(this@FolderWatcher) { observe(file, depth + 1, scope) }
                    return
                }
                if (event and (CLOSE_WRITE or MOVED_TO) != 0) scope.launch { scanFile(file) }
            }
        }
        o.startWatching()
        fileObservers += o
        if (depth < 3) dir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.take(50)?.forEach { observe(it, depth + 1, scope) }
    }

    /** Jeden plik zaraz po zapisie (FileObserver). Pliki tymczasowe pobierania pomijamy — przyjdzie MOVED_TO z nazwą docelową. */
    private suspend fun scanFile(file: java.io.File) {
        val name = file.name.lowercase()
        if (!file.isFile || TEMP_SUFFIXES.any(name::endsWith) || name.startsWith(".")) return
        val size = file.length()
        if (size !in 1..MalwareScanner.MAX_FILE_BYTES) return
        val target = ScanTarget.Document(file.name, Uri.fromFile(file), size)
        val d = runCatching { scanner.scanSingle(target) }.getOrNull() ?: checkOnline(target)
        if (d != null) {
            notify(target, d)
            prefs.edit().putInt("found", lastFound + 1).apply()
        }
        prefs.edit().putLong("last", System.currentTimeMillis()).apply()
    }

    /** Po zmianie uprawnienia (powrót z ustawień systemu) — przełącz tryb bez restartu usługi. */
    @Synchronized
    fun refreshLive() {
        val scope = liveScope ?: return
        stopLive()
        startLive(scope)
    }
    private var liveScope: kotlinx.coroutines.CoroutineScope? = null
    private var pending: kotlinx.coroutines.Job? = null

    /** Sprawdzanie na bieżąco (wywołuje długożyjąca usługa); działa tylko, gdy jest wskazany folder. */
    @Synchronized
    fun startLive(scope: kotlinx.coroutines.CoroutineScope) {
        liveScope = scope
        if (!isWatching || liveMode != LiveMode.NONE) return
        if (hasFullAccess && watchedDirectory() != null) {
            runCatching { observe(watchedDirectory()!!, 0, scope) }
            if (fileObservers.isNotEmpty()) {
                liveMode = LiveMode.FILES
                return
            }
        }
        val o = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                // Pobieranie zapisuje plik porcjami — czekamy chwilę na koniec serii zmian.
                pending?.cancel()
                pending = scope.launch {
                    kotlinx.coroutines.delay(1_500)
                    runCatching { check() }
                }
            }
        }
        val resolver = context.contentResolver
        runCatching {
            resolver.registerContentObserver(MediaStore.Files.getContentUri("external"), true, o)
            resolver.registerContentObserver(MediaStore.Downloads.EXTERNAL_CONTENT_URI, true, o)
            observer = o
            liveMode = LiveMode.MEDIASTORE
        }
    }

    @Synchronized
    fun stopLive() {
        observer?.let { runCatching { context.contentResolver.unregisterContentObserver(it) } }
        observer = null
        fileObservers.forEach { runCatching { it.stopWatching() } }
        fileObservers.clear()
        liveMode = LiveMode.NONE
        pending?.cancel()
        liveScope = null
    }

    val isLive: Boolean get() = liveMode != LiveMode.NONE

    fun state() = io.github.jack4b.shield.feature.scan.WatchState(folderName, lastCheck, lastFound, liveMode, hasFullAccess, needsFullAccess)

    /** Pilnuj folderu Pobrane po ścieżce — wymaga „Dostępu do wszystkich plików” (inaczej false). */
    fun watchDownloads(): Boolean {
        if (!hasFullAccess) return false
        val dir = downloadsPath()
        if (!dir.isDirectory) return false
        folder?.let { old -> runCatching { context.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        prefs.edit().remove("tree").putString("path", dir.absolutePath).putLong("last", System.currentTimeMillis()).putInt("found", 0).apply()
        schedule(context)
        val scope = liveScope
        stopLive()
        scope?.let { startLive(it) }
        return true
    }

    fun setFolder(tree: Uri?) {
        if (tree == null) {
            folder?.let { old -> runCatching { context.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            prefs.edit().remove("tree").remove("path").remove("last").apply()
            cancel(context)
            val scope = liveScope
            stopLive()
            liveScope = scope
            return
        }
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Od teraz sprawdzamy pliki nowsze niż chwila wskazania (stare — przyciskiem „Skanuj folder”).
        prefs.edit().remove("path").putString("tree", tree.toString()).putLong("last", System.currentTimeMillis()).putInt("found", 0).apply()
        schedule(context)
        val scope = liveScope
        stopLive()
        scope?.let { startLive(it) }
    }

    /** Sprawdza pliki zmienione od ostatniego razu. Zwraca liczbę sprawdzonych. */
    suspend fun check(): Int = mutex.withLock { checkLocked() }

    private suspend fun checkLocked(): Int = withContext(Dispatchers.IO) {
        val since = lastCheck
        val started = System.currentTimeMillis()
        val dir = path
        val targets = when {
            dir != null -> if (hasFullAccess) changedFiles(dir, since) else return@withContext 0
            else -> changedFiles(folder ?: return@withContext 0, since)
        }
        var found = 0
        for (t in targets) {
            val d = runCatching { scanner.scanSingle(t) }.getOrNull() ?: checkOnline(t) ?: continue
            found++
            notify(t, d)
        }
        prefs.edit().putLong("last", started).putInt("found", lastFound + found).apply()
        targets.size
    }

    /** Pliki zmienione od [since] w folderze na dysku (głębokość 3, maks. 500; ukryte i tymczasowe pomijane). */
    private fun changedFiles(root: java.io.File, since: Long): List<ScanTarget.Document> {
        val out = mutableListOf<ScanTarget.Document>()
        val queue = ArrayDeque(listOf(root to 0))
        while (queue.isNotEmpty() && out.size < 500) {
            val (dir, depth) = queue.removeFirst()
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (f in children) {
                val name = f.name.lowercase()
                if (name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (depth < 3) queue.addLast(f to depth + 1)
                    continue
                }
                if (TEMP_SUFFIXES.any(name::endsWith)) continue
                val size = f.length()
                if (f.lastModified() >= since && size in 1..MalwareScanner.MAX_FILE_BYTES) {
                    out += ScanTarget.Document(f.name, Uri.fromFile(f), size)
                    if (out.size >= 500) break
                }
            }
        }
        return out
    }

    private fun changedFiles(tree: Uri, since: Long): List<ScanTarget.Document> {
        val resolver = context.contentResolver
        val out = mutableListOf<ScanTarget.Document>()
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val queue = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree) to 0))
        while (queue.isNotEmpty() && out.size < 500) {
            val (id, depth) = queue.removeFirst()
            runCatching {
                resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), cols, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val docId = c.getString(0)
                        val mime = c.getString(2)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < 3) queue.addLast(docId to depth + 1)
                            continue
                        }
                        val size = if (c.isNull(3)) 0L else c.getLong(3)
                        val modified = if (c.isNull(4)) 0L else c.getLong(4)
                        if (modified >= since && size in 1..MalwareScanner.MAX_FILE_BYTES) {
                            out += ScanTarget.Document(c.getString(1) ?: docId, DocumentsContract.buildDocumentUriUsingTree(tree, docId), size)
                        }
                    }
                }
            }
        }
        return out
    }

    /**
     * 1.1.0: plik nieznany lokalnej bazie → sprawdzenie online (tylko ryzykowne typy, gdy włączone i są gotowe serwisy).
     * Zwraca wykrycie z podsumowaniem źródeł albo `null`.
     */
    private suspend fun checkOnline(target: ScanTarget.Document): Detection? {
        val service = reputation ?: return null
        if (settings == null || !settings.settings.first().autoFileCheck) return null
        if (!io.github.jack4b.shield.engine.scan.OnlineCheckPolicy.worthChecking(target.label)) return null
        if (service.readyServices().isEmpty()) return null
        val sha = scanner.primarySha256(target) ?: return null
        val report = runCatching { service.check(sha, io.github.jack4b.shield.engine.scan.OnlineCheckPolicy.isAndroidPackage(target.label)) }.getOrNull() ?: return null
        val source = when (report.verdict) {
            io.github.jack4b.shield.engine.scan.FileVerdict.DANGEROUS -> ONLINE_DANGEROUS
            io.github.jack4b.shield.engine.scan.FileVerdict.SUSPICIOUS -> ONLINE_SUSPICIOUS
            else -> return null
        }
        return Detection(target, sha, source, ReputationTexts.summary(report.results))
    }

    private fun notify(target: ScanTarget.Document, d: Detection) {
        val location = ScanAlertStore.readablePath(target.uri, target.label)
        val test = d.source == MalwareScanner.TEST_SOURCE
        val summaryText = when {
            test -> context.getString(R.string.fw_test_text)
            d.source == ONLINE_DANGEROUS || d.source == ONLINE_SUSPICIOUS -> d.family ?: context.getString(R.string.fw_known_malware)
            else -> context.getString(R.string.fw_text, d.family ?: context.getString(R.string.fw_known_malware))
        }
        if (!test) {
            alerts?.record(
                ScanAlert(
                    isApp = false,
                    name = target.label,
                    location = location,
                    verdict = if (d.source == ONLINE_SUSPICIOUS) "SUSPICIOUS" else "DANGEROUS",
                    summary = summaryText,
                    sha256 = d.sha256,
                    uriString = target.uri.toString(),
                ),
            )
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(AppWatcher.CHANNEL, context.getString(R.string.ch_threats), NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            context, 31_000, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_SCANNER, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val expanded = "$summaryText\n$location"
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(
            31_000 + (target.label.hashCode() and 0xFFF),
            NotificationCompat.Builder(context, AppWatcher.CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_shield)
                .setContentTitle(
                    context.getString(
                        when {
                            test -> R.string.fw_test_title
                            d.source == ONLINE_DANGEROUS -> R.string.fw_online_title
                            d.source == ONLINE_SUSPICIOUS -> R.string.fw_online_title_sus
                            else -> R.string.fw_title
                        },
                        target.label,
                    ),
                )
                .setContentText("$location · $summaryText")
                .setStyle(NotificationCompat.BigTextStyle().bigText(expanded))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    companion object {
        private const val JOB_ID = 4_103
        @Suppress("DEPRECATION")
        fun downloadsPath(): java.io.File = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)

        const val ONLINE_DANGEROUS = "online"
        const val ONLINE_SUSPICIOUS = "online_suspicious"

        private val TEMP_SUFFIXES = listOf(".crdownload", ".part", ".partial", ".tmp", ".download", ".opdownload")

        /** Systemowe okno „Dostęp do wszystkich plików” dla Tarczy (Android 11+). */
        @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
        fun fullAccessIntent(context: Context): Intent =
            Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", context.packageName, null))

        /** Zadanie wyzwalane zmianą w MediaStore (nowy plik w Pobranych) — jednorazowe, planowane ponownie po każdym przebiegu. */
        fun schedule(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            js.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, FolderWatchJobService::class.java))
                    .addTriggerContentUri(JobInfo.TriggerContentUri(MediaStore.Files.getContentUri("external"), JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                    .addTriggerContentUri(JobInfo.TriggerContentUri(MediaStore.Downloads.EXTERNAL_CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                    .setTriggerContentUpdateDelay(1_000)
                    .setTriggerContentMaxDelay(10_000)
                    .build(),
            )
        }

        fun cancel(context: Context) { context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID) }
    }
}

class FolderWatchJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            runCatching { applicationContext.appContainer.folderWatcher.check() }
            FolderWatcher.schedule(applicationContext) // wyzwalacz treści działa raz — planujemy ponownie
            jobFinished(params, false)
        }
        return true
    }
    override fun onStopJob(params: JobParameters) = true
}
