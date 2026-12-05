package io.github.jack4b.shield.engine.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TrackerRadarTest {

    /** Buduje minimalny poprawny binarny plik DEX zawierający podane deskryptory typów. */
    private fun buildSyntheticDex(descriptors: List<String>): ByteArray {
        val headerSize = 112
        val stringIdsOff = headerSize
        val stringIdsSize = descriptors.size
        val typeIdsOff = stringIdsOff + stringIdsSize * 4
        val typeIdsSize = descriptors.size
        var dataPos = typeIdsOff + typeIdsSize * 4

        val stringOffsets = IntArray(stringIdsSize)
        val stringData = ByteArrayOutputStream()
        for ((idx, desc) in descriptors.withIndex()) {
            stringOffsets[idx] = dataPos + stringData.size()
            val bytes = desc.toByteArray(Charsets.UTF_8)
            // ULEB128 length (zakładamy < 128 dla testu)
            stringData.write(bytes.size)
            stringData.write(bytes)
            stringData.write(0)
        }
        val rawStrings = stringData.toByteArray()
        val dex = ByteArray(dataPos + rawStrings.size)
        // Magic "dex\n035\0"
        "dex\n035\u0000".toByteArray(Charsets.US_ASCII).copyInto(dex, 0)
        put32le(dex, 56, stringIdsSize)
        put32le(dex, 60, stringIdsOff)
        put32le(dex, 64, typeIdsSize)
        put32le(dex, 68, typeIdsOff)
        for (i in 0 until stringIdsSize) {
            put32le(dex, stringIdsOff + i * 4, stringOffsets[i])
            put32le(dex, typeIdsOff + i * 4, i)
        }
        rawStrings.copyInto(dex, dataPos)
        return dex
    }

    private fun put32le(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v ushr 8) and 0xFF).toByte()
        b[off + 2] = ((v ushr 16) and 0xFF).toByte()
        b[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    @Test
    fun `skanuje binarny DEX w APK i rozpoznaje SDK sledzace oraz ocene prywatnosci`() {
        val dex = buildSyntheticDex(
            listOf(
                "Lcom/example/app/MainActivity;",
                "Lcom/appsflyer/AppsFlyerLib;",
                "Lcom/adjust/sdk/Adjust;",
                "Lcom/facebook/appevents/AppEventsLogger;",
                "Lcom/yandex/metrica/YandexMetrica;",
                "Lcom/unity3d/ads/UnityAds;",
            ),
        )
        val tmpApk = File.createTempFile("test-tracker", ".apk")
        try {
            ZipOutputStream(tmpApk.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("classes.dex"))
                zos.write(dex)
                zos.closeEntry()
            }
            val report = TrackerRadar.scanApkFiles(listOf(tmpApk))
            assertEquals(1, report.dexCount)
            assertEquals(5, report.count)
            assertEquals(PrivacyGrade.D, report.grade)
            val ids = report.trackers.map { it.id }.toSet()
            assertTrue("appsflyer" in ids)
            assertTrue("adjust" in ids)
            assertTrue("meta_analytics" in ids)
            assertTrue("yandex_metrica" in ids)
            assertTrue("unity_ads" in ids)
        } finally {
            tmpApk.delete()
        }
    }

    @Test
    fun `aplikacja bez trackerow otrzymuje ocene A`() {
        val report = TrackerRadar.matchClassNames(listOf("io.github.jack4b.shield.MainActivity", "androidx.compose.ui.Modifier"))
        assertEquals(0, report.count)
        assertEquals(PrivacyGrade.A, report.grade)
    }
}
