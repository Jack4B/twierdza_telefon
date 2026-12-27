package io.github.jack4b.shield.feature.setup

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import androidx.core.content.IntentCompat
import io.github.jack4b.shield.appContainer
import io.github.jack4b.shield.data.shizuku.SelfSetting
import io.github.jack4b.shield.data.shizuku.ShizukuManager
import io.github.jack4b.shield.data.shizuku.ShizukuStatus
import io.github.jack4b.shield.feature.diagnostics.SystemChecks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Ustawienia telefonu, od których zależy, czy Tarcza przeżyje w tle. [ok] = null: telefon nie pozwala sprawdzić. */
data class KeepItem(val setting: SelfSetting, val ok: Boolean?)

/** Ile razy telefon zamknął działającą Tarczę w ostatnich 7 dniach (Android 11+). */
data class KillHistory(val count: Int = 0, val last: Long? = null)

data class KeepState(
    val items: List<KeepItem> = emptyList(),
    val kills: KillHistory? = null,
    val maker: PhoneMaker = PhoneMaker.OTHER,
) {
    val missing: List<KeepItem> get() = items.filter { it.ok == false }
    val unknown: List<KeepItem> get() = items.filter { it.ok == null }
}

/** Zakończenie procesu w postaci, którą da się przetestować bez telefonu. */
data class ProcessExit(val reason: Int, val importance: Int, val time: Long, val description: String?)

object KeepAlive {
    private const val WEEK_MS = 7L * 24 * 3600 * 1000
    private const val PREFS = "keep_alive"
    private const val REAPPLY = "reapply"

    /** [popups] = czy potrzebne jest otwieranie okien z tła (Strażnik rozmowy). */
    suspend fun read(context: Context, shizuku: ShizukuManager, popups: Boolean, maker: PhoneMaker = PhoneMaker.current()): KeepState =
        withContext(Dispatchers.IO) {
            val items = buildList {
                add(KeepItem(SelfSetting.BATTERY, SystemChecks.ignoringBatteryOptimizations(context)))
                add(KeepItem(SelfSetting.BACKGROUND, context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted != true))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    add(KeepItem(SelfSetting.UNUSED, context.packageManager.isAutoRevokeWhitelisted))
                }
                if (maker == PhoneMaker.XIAOMI) {
                    add(KeepItem(SelfSetting.AUTOSTART, xiaomiOp(context, shizuku, SelfSetting.OP_AUTOSTART)))
                    if (popups) add(KeepItem(SelfSetting.POPUPS, xiaomiOp(context, shizuku, SelfSetting.OP_POPUPS)))
                } else if (maker.autostartText != null) {
                    add(KeepItem(SelfSetting.AUTOSTART, null))
                }
            }
            KeepState(items, killHistory(context), maker)
        }

    private suspend fun xiaomiOp(context: Context, shizuku: ShizukuManager, op: Int): Boolean? =
        ownOp(context, op) ?: if (shizuku.status.value is ShizukuStatus.Ready) shizuku.readSelfOp(op) else null

    /**
     * Zgody Xiaomi mają numery spoza Androida, a publiczne API przyjmuje tylko nazwy, stąd wywołanie przez refleksję.
     * Nowszy system może je zablokować — wtedy null, czyli „nie da się sprawdzić”, nigdy zgadywanie.
     */
    @android.annotation.SuppressLint("DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi")
    private fun ownOp(context: Context, op: Int): Boolean? = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val int = Int::class.javaPrimitiveType
        val m = AppOpsManager::class.java.getMethod("checkOpNoThrow", int, int, String::class.java)
        when (m.invoke(ops, op, Process.myUid(), context.packageName) as? Int) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED -> false
            else -> null
        }
    }.getOrNull()

    private fun killHistory(context: Context): KillHistory? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val am = context.getSystemService(ActivityManager::class.java) ?: return null
        val exits = runCatching { am.getHistoricalProcessExitReasons(context.packageName, 0, 50) }.getOrNull() ?: return null
        return kills(
            exits.filter { it.processName == context.packageName }.map { ProcessExit(it.reason, it.importance, it.timestamp, it.description) },
            System.currentTimeMillis(),
        )
    }

    /**
     * Liczą się tylko zamknięcia Tarczy, która coś robiła. Proces leżący w pamięci podręcznej system sprząta zawsze i to
     * niczego nie psuje, a awarie, aktualizacje i zmiany zgód nie są winą telefonu.
     */
    fun kills(exits: List<ProcessExit>, now: Long): KillHistory {
        val hits = exits.filter { e ->
            now - e.time < WEEK_MS &&
                e.importance < ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED &&
                e.reason in BY_PHONE &&
                e.description?.contains("install", ignoreCase = true) != true
        }
        return KillHistory(hits.size, hits.maxOfOrNull { it.time })
    }

    private val BY_PHONE = setOf(
        ApplicationExitInfo.REASON_SIGNALED,
        ApplicationExitInfo.REASON_LOW_MEMORY,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
        ApplicationExitInfo.REASON_USER_REQUESTED,
        ApplicationExitInfo.REASON_USER_STOPPED,
        ApplicationExitInfo.REASON_OTHER,
    )

    fun intents(context: Context, setting: SelfSetting, maker: PhoneMaker): List<Intent> = when (setting) {
        SelfSetting.BATTERY -> SystemChecks.batteryIntents(context)
        SelfSetting.AUTOSTART -> BackgroundGuide.autostartIntents(context, maker)
        SelfSetting.POPUPS -> listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", context.packageName),
            BackgroundGuide.appInfo(context),
        )
        SelfSetting.UNUSED -> listOfNotNull(
            runCatching { IntentCompat.createManageUnusedAppRestrictionsIntent(context, context.packageName) }.getOrNull(),
            BackgroundGuide.appInfo(context),
        )
        else -> listOf(BackgroundGuide.appInfo(context))
    }

    /** Ustawia przez Shizuku to, co wybrane, i zapamiętuje zgodę na powtórzenie wyjątków po restarcie telefonu. */
    suspend fun apply(context: Context, shizuku: ShizukuManager, settings: Collection<SelfSetting>) {
        shizuku.applySelf(settings)
        settings.filter { it in SelfSetting.KEEP_ALIVE }.forEach { context.appContainer.transferStore.markOpened(it.name) }
        prefs(context).edit().putBoolean(REAPPLY, true).apply()
    }

    /** Xiaomi bywa, że cofa autostart po restarcie. Gdy Shizuku znów działa, Tarcza ustawia brakujące wyjątki jeszcze raz. */
    suspend fun reapplyIfNeeded(context: Context, shizuku: ShizukuManager, popups: Boolean) {
        if (!prefs(context).getBoolean(REAPPLY, false)) return
        withTimeoutOrNull(30_000) { shizuku.status.first { it is ShizukuStatus.Ready } } ?: return
        val missing = read(context, shizuku, popups).missing.map { it.setting }.filter { it in SelfSetting.KEEP_ALIVE }
        if (missing.isNotEmpty()) shizuku.applySelf(missing)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
