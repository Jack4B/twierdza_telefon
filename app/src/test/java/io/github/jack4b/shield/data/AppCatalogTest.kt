package io.github.jack4b.shield.data

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.apps.AppCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class AppCatalogTest {
    private val ctx = ApplicationProvider.getApplicationContext<Application>()

    private fun install(pkg: String, label: String, updated: Long) {
        val ai = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label; flags = 0 }
        shadowOf(ctx.packageManager).installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = ai; lastUpdateTime = updated })
    }

    @Test
    fun `katalog - zapis na dysk, odswiezanie zmienionych, usuniete znikaja`() = runBlocking<Unit> {
        install("com.example.a", "Aplikacja A", 100)
        install("com.example.b", "Aplikacja B", 100)
        val first = AppCatalog(ctx).refresh()
        assertEquals("Aplikacja A", first.single { it.packageName == "com.example.a" }.label)
        assertTrue(File(ctx.filesDir, "apps_cache.tsv").readText().contains("com.example.b"))

        // Nowa instancja (np. po restarcie procesu) czyta listę z dysku; zmieniona aplikacja dostaje nową nazwę.
        install("com.example.a", "Aplikacja A2", 200)
        shadowOf(ctx.packageManager).deletePackage("com.example.b")
        val second = AppCatalog(ctx)
        val apps = second.refresh()
        assertEquals("Aplikacja A2", apps.single { it.packageName == "com.example.a" }.label)
        assertNull(apps.firstOrNull { it.packageName == "com.example.b" })
        assertEquals(apps, second.apps.value)
    }
}
