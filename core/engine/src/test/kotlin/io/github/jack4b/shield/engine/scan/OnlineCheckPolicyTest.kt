package io.github.jack4b.shield.engine.scan

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OnlineCheckPolicyTest {
    @Test
    fun `ryzykowne pliki sprawdzane, media pomijane`() {
        listOf("bank.APK", "gra.xapk", "faktura.pdf", "umowa.docm", "paczka.zip", "setup.exe", "skrypt.js", "dropper").forEach {
            assertTrue(OnlineCheckPolicy.worthChecking(it), it)
        }
        listOf("IMG_2026.jpg", "film.mp4", "notatka.txt", "piosenka.mp3", "zdjecie.HEIC").forEach {
            assertFalse(OnlineCheckPolicy.worthChecking(it), it)
        }
        assertTrue(OnlineCheckPolicy.isAndroidPackage("aplikacja.apk"))
        assertFalse(OnlineCheckPolicy.isAndroidPackage("archiwum.zip"))
    }
}
