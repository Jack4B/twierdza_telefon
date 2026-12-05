package io.github.jack4b.shield.data

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class AppUpdaterInstallerTest {

    private val ctx: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun clearFileProviderCache() {
        // FileProvider.sCache caches PathStrategy by authority across tests, while Robolectric
        // creates a fresh temp cacheDir per test method.
        runCatching {
            val field = FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    @Test
    fun `manifest declares exactly one FileProvider with files authority and serves updates cache`() {
        val pkgInfo = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PROVIDERS)
        val fileProviders = (pkgInfo.providers ?: emptyArray())
            .filter { it.name == FileProvider::class.java.name }

        assertEquals(
            "Manifest must declare exactly one FileProvider to avoid authority collision",
            1,
            fileProviders.size,
        )
        assertEquals(AppUpdater.fileProviderAuthority(ctx.packageName), fileProviders.single().authority)

        val updatesDir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val apk = File(updatesDir, "tarcza-2.0.1.apk").apply { writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04)) }

        val intent = AppUpdater.buildInstallIntent(ctx, apk)
        assertNotNull(intent)
        val uri = intent!!.data!!
        assertEquals("content", uri.scheme)
        assertEquals("${ctx.packageName}.files", uri.authority)
        assertTrue(uri.path!!.contains("updates/tarcza-2.0.1.apk"))
        assertEquals(AppUpdater.APK_MIME_TYPE, intent.type)
        assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertEquals(uri, intent.clipData?.getItemAt(0)?.uri)
    }

    @Test
    fun `resolveInstallerPackage skips Tarcza ScanFileActivity and prefers system packageinstaller`() {
        val updatesDir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val apk = File(updatesDir, "tarcza-2.0.1.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val uri = FileProvider.getUriForFile(ctx, AppUpdater.fileProviderAuthority(ctx.packageName), apk)

        val probe = Intent(Intent.ACTION_VIEW).setDataAndType(uri, AppUpdater.APK_MIME_TYPE)
        val spm = shadowOf(ctx.packageManager)

        fun ri(pkg: String, cls: String, system: Boolean) = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = cls
                applicationInfo = ApplicationInfo().apply {
                    packageName = pkg
                    flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0
                }
            }
        }

        // Simulate Tarcza ScanFileActivity + third-party APK viewer + OEM installer + Google PackageInstaller
        spm.addResolveInfoForIntent(probe, ri(ctx.packageName, "${ctx.packageName}.feature.scan.ScanFileActivity", false))
        spm.addResolveInfoForIntent(probe, ri("com.example.apkviewer", "com.example.apkviewer.Main", false))
        spm.addResolveInfoForIntent(probe, ri("com.oplus.appdetail", "com.oplus.appdetail.Install", true))
        spm.addResolveInfoForIntent(probe, ri("com.google.android.packageinstaller", "com.android.packageinstaller.InstallStart", true))

        val intent = AppUpdater.buildInstallIntent(ctx, apk)!!
        assertEquals("com.google.android.packageinstaller", intent.`package`)
    }

    @Test
    fun `resolveInstallerPackage falls back to OEM system installer when packageinstaller absent`() {
        val updatesDir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val apk = File(updatesDir, "tarcza-2.0.1.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val uri = FileProvider.getUriForFile(ctx, AppUpdater.fileProviderAuthority(ctx.packageName), apk)

        val probe = Intent(Intent.ACTION_VIEW).setDataAndType(uri, AppUpdater.APK_MIME_TYPE)
        val spm = shadowOf(ctx.packageManager)

        fun ri(pkg: String, cls: String, system: Boolean) = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = cls
                applicationInfo = ApplicationInfo().apply {
                    packageName = pkg
                    flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0
                }
            }
        }

        spm.addResolveInfoForIntent(probe, ri(ctx.packageName, "${ctx.packageName}.feature.scan.ScanFileActivity", false))
        spm.addResolveInfoForIntent(probe, ri("com.example.apkviewer", "com.example.apkviewer.Main", false))
        spm.addResolveInfoForIntent(probe, ri("com.oplus.appdetail", "com.oplus.appdetail.Install", true))

        val intent = AppUpdater.buildInstallIntent(ctx, apk)!!
        assertEquals("com.oplus.appdetail", intent.`package`)
    }

    @Test
    fun `buildInstallIntent returns null when apk file is missing`() {
        val missing = File(ctx.cacheDir, "updates/missing.apk").apply { delete() }
        assertNull(AppUpdater.buildInstallIntent(ctx, missing))
    }
}
