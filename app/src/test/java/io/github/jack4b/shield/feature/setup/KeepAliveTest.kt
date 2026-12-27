package io.github.jack4b.shield.feature.setup

import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
import android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
import android.app.Application
import android.app.ApplicationExitInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.shizuku.SelfSetting
import io.github.jack4b.shield.data.shizuku.ShizukuManager
import io.github.jack4b.shield.feature.messages.ShieldNotificationListener
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class KeepAliveTest {
    private val ctx = ApplicationProvider.getApplicationContext<Application>()
    private val day = 24L * 3600 * 1000
    private val now = 100 * day

    private fun exit(reason: Int, ago: Long = 1, importance: Int = IMPORTANCE_FOREGROUND_SERVICE, text: String? = null) = ProcessExit(reason, importance, now - ago * day, text)

    @Test
    fun `licza sie tylko zamkniecia pracujacej Tarczy przez telefon`() {
        val history = KeepAlive.kills(
            listOf(
                exit(ApplicationExitInfo.REASON_SIGNALED, ago = 3),
                exit(ApplicationExitInfo.REASON_USER_REQUESTED, ago = 2),
                exit(ApplicationExitInfo.REASON_SIGNALED, ago = 9),
                exit(ApplicationExitInfo.REASON_LOW_MEMORY, importance = IMPORTANCE_CACHED),
                exit(ApplicationExitInfo.REASON_CRASH),
                exit(ApplicationExitInfo.REASON_PERMISSION_CHANGE),
                exit(ApplicationExitInfo.REASON_USER_REQUESTED, text = "stop io.github.jack4b.shield due to installPackageLI"),
            ),
            now,
        )
        assertEquals(KillHistory(2, now - 2 * day), history)
        assertEquals(KillHistory(), KeepAlive.kills(emptyList(), now))
    }

    @Test
    fun `Xiaomi ma w tescie autostart, a okna z tla tylko ze Straznikiem rozmowy`() = runBlocking {
        val shizuku = ShizukuManager(ctx)
        fun KeepState.settings() = items.map { it.setting }
        val plain = KeepAlive.read(ctx, shizuku, popups = false, maker = PhoneMaker.XIAOMI)
        assertTrue(SelfSetting.AUTOSTART in plain.settings())
        assertFalse(SelfSetting.POPUPS in plain.settings())
        assertTrue(SelfSetting.POPUPS in KeepAlive.read(ctx, shizuku, popups = true, maker = PhoneMaker.XIAOMI).settings())
        assertFalse(SelfSetting.AUTOSTART in KeepAlive.read(ctx, shizuku, popups = true, maker = PhoneMaker.OTHER).settings())
        // Realme: autostartu nie da się odczytać i Tarcza nie może udawać, że jest inaczej.
        assertNull(KeepAlive.read(ctx, shizuku, popups = false, maker = PhoneMaker.OPLUS).items.last().ok)
    }

    @Test
    fun `odpowiedz telefonu Xiaomi na pytanie o autostart`() {
        val op = SelfSetting.OP_AUTOSTART
        assertEquals(true, SelfSetting.parseOp("MIUIOP(10008): allow; time=+3d2h ago", op))
        assertEquals(true, SelfSetting.parseOp("MIUIOP(10008): allow", op))
        assertEquals(false, SelfSetting.parseOp("MIUIOP(10008): ignore; rejectTime=+1h ago", op))
        assertNull(SelfSetting.parseOp("No operations.", op))
        assertNull(SelfSetting.parseOp("Error: Unknown operation string: 10008", op))
        assertNull(SelfSetting.parseOp("", op))
    }

    @Test
    fun `polecenia Shizuku dotycza wylacznie Tarczy`() {
        val pkg = "io.github.jack4b.shield"
        SelfSetting.entries.forEach { s ->
            assertTrue(s.commands(pkg).isNotEmpty())
            s.commands(pkg).forEach { cmd ->
                assertTrue(cmd.toString(), cmd.first() in setOf("cmd", "pm"))
                assertEquals(cmd.toString(), 1, cmd.count { it == pkg || it == "+$pkg" || it.startsWith("$pkg/") })
            }
        }
        // Nazwa usługi jest tekstem, więc przeniesienie klasy musi tu wybuchnąć, a nie po cichu przestać nadawać dostęp.
        assertEquals(ShieldNotificationListener::class.java.name, SelfSetting.LISTENER)
    }
}
