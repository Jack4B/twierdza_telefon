package io.github.jack4b.shield.data

import io.github.jack4b.shield.data.services.HttpResponse
import io.github.jack4b.shield.data.update.AppUpdater
import io.github.jack4b.shield.data.update.UpdateCheckResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun `compareVersions handles semver properly`() {
        assertTrue(AppUpdater.compareVersions("1.6.0", "1.5.0") > 0)
        assertTrue(AppUpdater.compareVersions("1.10.0", "1.9.9") > 0)
        assertEquals(0, AppUpdater.compareVersions("v1.5.0", "1.5.0"))
        assertTrue(AppUpdater.compareVersions("1.4.0", "1.5.0") < 0)
        assertEquals(0, AppUpdater.compareVersions("1.5.0-preview", "1.5.0"))
    }

    @Test
    fun `parseLatestAndroidRelease skips windows tags, drafts, and prereleases`() {
        val sampleJson = """
            [
              {
                "tag_name": "windows-v1.9.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/Jack4B/twierdza_telefon/releases/tag/windows-v1.9.0",
                "body": "Windows only",
                "assets": [
                  {"name": "tarcza-windows-1.9.0.msi", "size": 50000000, "browser_download_url": "https://github.com/Jack4B/twierdza_telefon/releases/download/windows-v1.9.0/tarcza-windows-1.9.0.msi"}
                ]
              },
              {
                "tag_name": "v2.0.0",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/Jack4B/twierdza_telefon/releases/tag/v2.0.0",
                "body": "Beta",
                "assets": [
                  {"name": "tarcza-2.0.0.apk", "size": 6000000, "browser_download_url": "https://github.com/Jack4B/twierdza_telefon/releases/download/v2.0.0/tarcza-2.0.0.apk"}
                ]
              },
              {
                "tag_name": "v1.6.0",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-04T16:00:00Z",
                "html_url": "https://github.com/Jack4B/twierdza_telefon/releases/tag/v1.6.0",
                "body": "• Mechanizm aktualizacji w Ustawieniach",
                "assets": [
                  {"name": "tarcza-1.6.0.apk", "size": 6123456, "browser_download_url": "https://github.com/Jack4B/twierdza_telefon/releases/download/v1.6.0/tarcza-1.6.0.apk"},
                  {"name": "tarcza-1.6.0.apk.sha256", "size": 85, "browser_download_url": "https://github.com/Jack4B/twierdza_telefon/releases/download/v1.6.0/tarcza-1.6.0.apk.sha256"}
                ]
              },
              {
                "tag_name": "v1.5.0",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {"name": "tarcza-1.5.0.apk", "size": 6000000, "browser_download_url": "https://github.com/Jack4B/twierdza_telefon/releases/download/v1.5.0/tarcza-1.5.0.apk"}
                ]
              }
            ]
        """.trimIndent()

        val rel = AppUpdater.parseLatestAndroidRelease(sampleJson)
        assertNotNull(rel)
        assertEquals("1.6.0", rel!!.version)
        assertEquals("tarcza-1.6.0.apk", rel.apkName)
        assertEquals(6123456L, rel.apkSizeBytes)
        assertTrue(rel.sha256Url!!.endsWith(".sha256"))
        assertTrue(rel.notes.contains("aktualizacji"))

        runBlocking {
            val avail = AppUpdater.check("1.5.0") { HttpResponse(200, sampleJson) }
            assertTrue(avail is UpdateCheckResult.Available)
            assertEquals("1.6.0", (avail as UpdateCheckResult.Available).release.version)

            val upToDate = AppUpdater.check("1.6.0") { HttpResponse(200, sampleJson) }
            assertTrue(upToDate is UpdateCheckResult.UpToDate)
        }
    }

    @Test
    fun `parseSha256 extracts 64-hex hash from checksum file`() {
        val hash = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
        assertEquals(hash, AppUpdater.parseSha256("$hash  tarcza-1.6.0.apk\n"))
        assertNull(AppUpdater.parseSha256("not a valid sha256"))
    }
}
