package io.github.jack4b.shield.data

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.VirusTotalClient
import io.github.jack4b.shield.data.services.VirusTotalResult
import io.github.jack4b.shield.feature.settings.ServiceDetailUiState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class VirusTotalClientTest {

    @Test
    fun `parsuje statystyki analizy`() {
        val body = """
            {"data":{"id":"abc123","type":"url","attributes":{
              "last_analysis_date":1764000000,
              "last_analysis_stats":{"malicious":3,"suspicious":1,"harmless":60,"undetected":8,"timeout":0}
            }}}
        """.trimIndent()
        val result = assertIs<VirusTotalResult.Found>(VirusTotalClient().parse(body))
        assertEquals(3, result.malicious)
        assertEquals(72, result.total)
        assertEquals(1764000000L, result.lastAnalysis)
        assertEquals("https://www.virustotal.com/gui/url/abc123", result.reportUrl)
    }

    @Test
    fun `nieoczekiwana odpowiedz nie wywraca aplikacji`() {
        assertIs<VirusTotalResult.Failure>(VirusTotalClient().parse("<html>"))
    }

    @Test
    fun `walidacja formatu klucza to tylko ostrzezenie`() {
        val ok = ServiceDetailUiState(ExternalService.VIRUSTOTAL, keyInput = "a".repeat(64))
        assertFalse(ok.formatWarning)
        assertTrue(ok.canSave)
        val odd = ServiceDetailUiState(ExternalService.VIRUSTOTAL, keyInput = "zbyt-krotki")
        assertTrue(odd.formatWarning)
        assertTrue(odd.canSave)
    }
}
