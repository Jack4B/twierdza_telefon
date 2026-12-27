package io.github.jack4b.shield.data.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import io.github.jack4b.shield.BuildConfig
import io.github.jack4b.shield.shizuku.IShizukuShellService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/** Bieżący stan integracji z Shizuku (100% opcjonalne — brak Shizuku nie wpływa na działanie Tarczy). */
sealed interface ShizukuStatus {
    data object NotInstalled : ShizukuStatus
    data object NotRunning : ShizukuStatus
    data object NeedsPermission : ShizukuStatus
    data class Ready(val uid: Int, val isRoot: Boolean) : ShizukuStatus
}

/** Odczytane przez Shizuku rzeczywiste flagi AppOps dla wybranej aplikacji. */
data class ShizukuAppOps(
    val backgroundRestricted: Boolean = false,
    val clipboardBlocked: Boolean = false,
    val overlayBlocked: Boolean = false,
)

/**
 * Zarządca opcjonalnego Trybu Shizuku Pro (ADB shell UID 2000 / root UID 0):
 * - usypianie kategorii aplikacji w tle (`RUN_ANY_IN_BACKGROUND ignore` + `force-stop` — działa też bez VPN / obok innego VPN!),
 * - blokowanie dostępu aplikacji do schowka (`READ_CLIPBOARD ignore` — ochrona kodów BLIK / haseł / IBAN),
 * - natychmiastowe odbieranie nakładek (`SYSTEM_ALERT_WINDOW ignore`) i Atomic Panic Stop na narzędziach zdalnego pulpitu.
 */
class ShizukuManager(context: Context) {

    private val app = context.applicationContext
    private val _status = MutableStateFlow<ShizukuStatus>(ShizukuStatus.NotInstalled)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile private var service: IShizukuShellService? = null
    @Volatile private var pendingBind: CompletableDeferred<IShizukuShellService?>? = null

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refresh() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        service = null
        refresh()
    }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE) {
            if (grantResult != PackageManager.PERMISSION_GRANTED) service = null
            refresh()
        }
    }

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(app.packageName, ShizukuShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("shizuku")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
            .tag("shield-shizuku-shell")
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val s = if (binder != null && binder.pingBinder()) IShizukuShellService.Stub.asInterface(binder) else null
            service = s
            pendingBind?.complete(s)
            pendingBind = null
            refresh()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            pendingBind?.complete(null)
            pendingBind = null
        }
    }

    init {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        }
        refresh()
    }

    fun isInstalled(): Boolean = runCatching {
        app.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    }.getOrDefault(false)

    fun refresh() {
        val next = runCatching {
            when {
                !Shizuku.pingBinder() -> if (isInstalled()) ShizukuStatus.NotRunning else ShizukuStatus.NotInstalled
                Shizuku.isPreV11() -> ShizukuStatus.NotRunning
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> ShizukuStatus.NeedsPermission
                else -> {
                    val uid = runCatching { Shizuku.getUid() }.getOrDefault(2000)
                    ShizukuStatus.Ready(uid = uid, isRoot = uid == 0)
                }
            }
        }.getOrElse {
            if (isInstalled()) ShizukuStatus.NotRunning else ShizukuStatus.NotInstalled
        }
        _status.value = next
    }

    /** Wyświetla systemowe okno zgody Shizuku, jeśli usługa działa i brak uprawnienia. */
    fun requestPermission(): Boolean = runCatching {
        if (Shizuku.pingBinder() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            Shizuku.requestPermission(REQUEST_CODE)
            true
        } else {
            refresh()
            false
        }
    }.getOrDefault(false)

    /** Otwiera aplikację Shizuku, żeby użytkownik mógł uruchomić usługę przez Debugowanie bezprzewodowe. */
    fun openShizukuApp(): Boolean = runCatching {
        val launch = app.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE) ?: return false
        launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(launch)
        true
    }.getOrDefault(false)

    private suspend fun ensureService(): IShizukuShellService? = withContext(Dispatchers.IO) {
        refresh()
        if (_status.value !is ShizukuStatus.Ready) return@withContext null
        service?.takeIf { runCatching { it.asBinder().pingBinder() }.getOrDefault(false) }?.let { return@withContext it }
        val deferred = CompletableDeferred<IShizukuShellService?>()
        pendingBind = deferred
        val bound = runCatching {
            Shizuku.bindUserService(userServiceArgs, connection)
            true
        }.getOrDefault(false)
        if (!bound) {
            pendingBind = null
            return@withContext null
        }
        withTimeoutOrNull(4_000L) { deferred.await() }
    }

    /** Usypia wybrane aplikacje w tle (`RUN_ANY_IN_BACKGROUND ignore` + `force-stop`). Zwraca liczbę uśpionych. */
    suspend fun setBackgroundRestrictedBulk(packages: Collection<String>, restricted: Boolean): Int = withContext(Dispatchers.IO) {
        val s = ensureService() ?: return@withContext 0
        var count = 0
        for (pkg in packages) {
            if (pkg == app.packageName) continue
            if (runCatching { s.setBackgroundRestricted(pkg, restricted) }.getOrDefault(false)) count++
        }
        count
    }

    suspend fun setBackgroundRestricted(pkg: String, restricted: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (pkg == app.packageName) return@withContext false
        val s = ensureService() ?: return@withContext false
        runCatching { s.setBackgroundRestricted(pkg, restricted) }.getOrDefault(false)
    }

    suspend fun setClipboardBlocked(pkg: String, blocked: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (pkg == app.packageName) return@withContext false
        val s = ensureService() ?: return@withContext false
        runCatching { s.setClipboardBlocked(pkg, blocked) }.getOrDefault(false)
    }

    suspend fun setOverlayBlocked(pkg: String, blocked: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (pkg == app.packageName) return@withContext false
        val s = ensureService() ?: return@withContext false
        runCatching { s.setOverlayBlocked(pkg, blocked) }.getOrDefault(false)
    }

    suspend fun forceStop(pkg: String): Boolean = withContext(Dispatchers.IO) {
        if (pkg == app.packageName) return@withContext false
        val s = ensureService() ?: return@withContext false
        runCatching { s.forceStopPackage(pkg) }.getOrDefault(false)
    }

    /** Atomic Panic Stop: natychmiast zatrzymuje narzędzia zdalnego pulpitu (AnyDesk/TeamViewer…) i zabiera nakładki. */
    suspend fun atomicPanicStop(packages: Collection<String>): Int = withContext(Dispatchers.IO) {
        val s = ensureService() ?: return@withContext 0
        var stopped = 0
        for (pkg in packages) {
            if (pkg == app.packageName) continue
            runCatching { s.setOverlayBlocked(pkg, true) }
            runCatching { s.setBackgroundRestricted(pkg, true) }
            if (runCatching { s.forceStopPackage(pkg) }.getOrDefault(false)) stopped++
        }
        stopped
    }

    /** Odczytuje aktualne reguły AppOps (tło, schowek, nakładki) wybranej aplikacji. */
    suspend fun inspectAppOps(pkg: String): ShizukuAppOps? = withContext(Dispatchers.IO) {
        val s = ensureService() ?: return@withContext null
        val raw = runCatching { s.getAppOpsSummary(pkg) }.getOrDefault("")
        if (raw.isBlank()) return@withContext ShizukuAppOps()
        parseAppOps(raw)
    }

    /** Ustawia zgody i wyjątki samej Tarczy. Wynik trzeba potem odczytać z systemu, bo producent może coś cofnąć. */
    suspend fun applySelf(settings: Collection<SelfSetting>): Boolean = withContext(Dispatchers.IO) {
        val s = ensureService() ?: return@withContext false
        runCatching { s.applySelf(settings.map { it.name }.toTypedArray()) }.getOrDefault(false)
    }

    /** true = dozwolone, false = zabronione, null = nie da się odczytać. */
    suspend fun readSelfOp(op: Int): Boolean? = withContext(Dispatchers.IO) {
        val s = ensureService() ?: return@withContext null
        SelfSetting.parseOp(runCatching { s.readSelfOp(op) }.getOrDefault(""), op)
    }

    /** Instaluje zweryfikowany APK nowej wersji Tarczy bez okna systemu. Po sukcesie proces zwykle już nie żyje. */
    suspend fun installUpdate(apk: java.io.File): Boolean = withContext(Dispatchers.IO) {
        val s = ensureService() ?: return@withContext false
        runCatching {
            android.os.ParcelFileDescriptor.open(apk, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { s.installUpdate(it, apk.length(), currentInstaller()) }.contains("Success")
        }.getOrDefault(false)
    }

    /** Sklep, z którego jest Tarcza (np. Obtainium). Zostaje ten sam, żeby po aktualizacji nadal mógł jej pilnować. */
    private fun currentInstaller(): String = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            app.packageManager.getInstallSourceInfo(app.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            app.packageManager.getInstallerPackageName(app.packageName)
        }
    }.getOrNull().orEmpty()

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 7401

        internal fun parseAppOps(output: String): ShizukuAppOps {
            var bg = false
            var clip = false
            var overlay = false
            for (line in output.lineSequence()) {
                val u = line.trim().uppercase()
                if ((u.startsWith("RUN_ANY_IN_BACKGROUND:") || u.startsWith("RUN_IN_BACKGROUND:")) &&
                    ("IGNORE" in u || "DENY" in u)
                ) {
                    bg = true
                }
                if (u.startsWith("READ_CLIPBOARD:") && ("IGNORE" in u || "DENY" in u)) {
                    clip = true
                }
                if (u.startsWith("SYSTEM_ALERT_WINDOW:") && ("IGNORE" in u || "DENY" in u)) {
                    overlay = true
                }
            }
            return ShizukuAppOps(backgroundRestricted = bg, clipboardBlocked = clip, overlayBlocked = overlay)
        }
    }
}
