package io.github.jack4b.shield.data

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.services.AbuseIpDbClient
import io.github.jack4b.shield.data.services.OnlineVerdict
import io.github.jack4b.shield.data.services.SafeBrowsingClient
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class OnlineClientsTest {

    @Test
    fun `safe browsing pusta odpowiedz to czysto`() {
        assertEquals(OnlineVerdict.Level.CLEAN, SafeBrowsingClient().parse("{}").level)
    }

    @Test
    fun `safe browsing trafienie`() {
        val body = """{"matches":[{"threatType":"SOCIAL_ENGINEERING","platformType":"ANY_PLATFORM","threat":{"url":"http://x"}}]}"""
        val v = SafeBrowsingClient().parse(body)
        assertEquals(OnlineVerdict.Level.MALICIOUS, v.level)
        assertEquals("phishing / oszustwo", v.detail)
    }

    @Test
    fun `abuseipdb progi`() {
        fun body(score: Int, reports: Int) =
            """{"data":{"ipAddress":"1.2.3.4","abuseConfidenceScore":$score,"totalReports":$reports,"countryCode":"NL","isp":"Hoster"}}"""
        val client = AbuseIpDbClient()
        assertEquals(OnlineVerdict.Level.MALICIOUS, client.parse(body(87, 120), "1.2.3.4").level)
        assertEquals(OnlineVerdict.Level.SUSPICIOUS, client.parse(body(20, 3), "1.2.3.4").level)
        assertEquals(OnlineVerdict.Level.UNKNOWN, client.parse(body(0, 0), "1.2.3.4").level)
        assertEquals("Zgłoszeń: 120 · NL · Hoster", client.parse(body(87, 120), "1.2.3.4").detail)
    }
}
