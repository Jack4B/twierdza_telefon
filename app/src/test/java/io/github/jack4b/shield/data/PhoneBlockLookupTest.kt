package io.github.jack4b.shield.data

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.services.HttpResponse
import io.github.jack4b.shield.data.services.PhoneBlockCheck
import io.github.jack4b.shield.data.services.PhoneBlockLookup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Odpowiedzi zbudowane wg api.proto PhoneBlock (PrefixCheckResult / PhoneInfo) — bez tokenu w środowisku. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class PhoneBlockLookupTest {

    @Test
    fun `wysylany jest tylko fragment skrotu, nie numer`() = runBlocking<Unit> {
        var url = ""
        var headers = emptyMap<String, String>()
        val body = """{"numbers":[{"phone":"+48600999888","votes":3},{"phone":"+48600123456","votes":12,"rating":"G_FRAUD"}],"range10":[]}"""
        val lookup = PhoneBlockLookup { u, h -> url = u; headers = h; HttpResponse(200, body) }
        val r = lookup.check("token", "+48600123456")
        assertEquals("5ec9", PhoneBlockLookup.prefix("+48600123456"))
        assertEquals(PhoneBlockLookup.URL + "?sha1=5ec9", url)
        assertFalse(url.contains("600123456"))
        assertEquals("Bearer token", headers["Authorization"])
        assertEquals(PhoneBlockCheck.Listed(12, "G_FRAUD", false), r)
    }

    @Test
    fun `brak numeru w kubelku, biala lista i bledy`() = runBlocking<Unit> {
        assertEquals(PhoneBlockCheck.NotListed, PhoneBlockLookup.parse("""{"numbers":[{"phone":"+48111222333","votes":5}]}""", "+48600123456"))
        val white = PhoneBlockLookup.parse("""{"numbers":[{"phone":"+48600123456","votes":0,"rating":"A_LEGITIMATE","whiteListed":true}]}""", "+48600123456")
        assertTrue((white as PhoneBlockCheck.Listed).whitelisted)
        assertEquals(PhoneBlockCheck.MissingKey, PhoneBlockLookup { _, _ -> HttpResponse(200, "{}") }.check(null, "+48600123456"))
        assertEquals(PhoneBlockCheck.InvalidKey, PhoneBlockLookup { _, _ -> HttpResponse(401, "") }.check("x", "+48600123456"))
    }
}
