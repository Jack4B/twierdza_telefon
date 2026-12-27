package io.github.jack4b.shield.data

import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.BuildConfig
import io.github.jack4b.shield.data.update.AutoUpdater
import io.github.jack4b.shield.data.update.DownloadedApk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class AutoUpdaterTest {
    private val ctx = ApplicationProvider.getApplicationContext<Application>()
    private fun posted() = shadowOf(ctx.getSystemService(NotificationManager::class.java)).allNotifications

    @Test
    fun `w tle instaluje sie tylko plik ze zgodna suma, podpisem i pakietem`() {
        val pkg = "io.github.jack4b.shield"
        val good = DownloadedApk(File("x.apk"), "ab", sha256Verified = true, signatureMatches = true)
        assertTrue(AutoUpdater.trusted(good, pkg, pkg))
        assertFalse(AutoUpdater.trusted(good.copy(sha256Verified = false), pkg, pkg))
        assertFalse(AutoUpdater.trusted(good.copy(signatureMatches = null), pkg, pkg))
        assertFalse(AutoUpdater.trusted(good.copy(signatureMatches = false), pkg, pkg))
        assertFalse(AutoUpdater.trusted(good, "$pkg.preview", pkg))
        assertFalse(AutoUpdater.trusted(good, null, pkg))
    }

    @Test
    fun `nowa wersja zaczyna liczenie prob od poczatku`() {
        repeat(AutoUpdater.MAX_TRIES) { AutoUpdater.countTry(ctx, "9.0.0") }
        assertEquals(AutoUpdater.MAX_TRIES, AutoUpdater.tries(ctx, "9.0.0"))
        assertEquals(0, AutoUpdater.tries(ctx, "9.0.1"))
        AutoUpdater.countTry(ctx, "9.0.1")
        assertEquals(1, AutoUpdater.tries(ctx, "9.0.1"))
    }

    @Test
    fun `o tej samej wersji przypomina raz`() {
        AutoUpdater.notifyAvailable(ctx, "9.0.0")
        assertEquals(1, posted().size)
        ctx.getSystemService(NotificationManager::class.java).cancelAll()
        AutoUpdater.notifyAvailable(ctx, "9.0.0")
        assertEquals(0, posted().size)
        AutoUpdater.notifyAvailable(ctx, "9.1.0")
        assertEquals(1, posted().size)
    }

    @Test
    fun `po aktualizacji sprzata pliki i mowi o niej tylko wtedy, gdy sama ja zrobila`() {
        val file = File(ctx.cacheDir, "updates").apply { mkdirs() }.resolve("tarcza.apk").apply { writeText("x") }
        AutoUpdater.onUpdated(ctx)
        assertFalse(file.exists())
        assertEquals(0, posted().size)
        AutoUpdater.countTry(ctx, BuildConfig.VERSION_NAME)
        AutoUpdater.onUpdated(ctx)
        assertEquals(1, posted().size)
        assertEquals(0, AutoUpdater.tries(ctx, BuildConfig.VERSION_NAME))
    }
}
