package io.github.jack4b.shield.engine.call

import io.github.jack4b.shield.engine.call.NumberInfo.Kind
import kotlin.test.Test
import kotlin.test.assertEquals

class PhoneNumberInfoTest {
    private fun kind(n: String, home: String = "48") = PhoneNumberInfo.describe(n, home).kind

    @Test
    fun `polski plan numeracji`() {
        assertEquals(Kind.MOBILE, kind("+48600123456"))
        assertEquals(Kind.MOBILE, kind("+48881234567"))
        assertEquals(Kind.LANDLINE, kind("+48221234567"))
        assertEquals("Warszawa", PhoneNumberInfo.describe("+48221234567").region)
        assertEquals("Kraków", PhoneNumberInfo.describe("+48121234567").region)
        assertEquals("Gorzów Wielkopolski", PhoneNumberInfo.describe("+48951234567").region)
        assertEquals(Kind.VOIP, kind("+48391234567"))
        assertEquals(Kind.TOLL_FREE, kind("+48800123456"))
        assertEquals(Kind.SHARED_COST, kind("+48801123456"))
        assertEquals(Kind.PREMIUM, kind("+48708123456"))
        assertEquals(Kind.SHORT, kind("8080"))
        assertEquals(Kind.UNKNOWN, kind("+4812345"))
    }

    @Test
    fun `numery zagraniczne i satelitarne`() {
        val ci = PhoneNumberInfo.describe("+2250712345678")
        assertEquals(Kind.FOREIGN, ci.kind)
        assertEquals("ci", ci.countryIso)
        assertEquals("225", ci.countryCode)
        assertEquals("de", PhoneNumberInfo.describe("+4930123456").countryIso)
        assertEquals("us", PhoneNumberInfo.describe("+12025550123").countryIso)
        assertEquals(Kind.SATELLITE, kind("+881612345678"))
        assertEquals(Kind.SATELLITE, kind("+979123456789"))
        assertEquals(Kind.DOMESTIC, kind("+4930123456", home = "49"))
    }

    @Test
    fun `formatowanie z kodem kraju z pelnej tabeli`() {
        assertEquals("+225 0712 345 678", PhoneNumbers.format("+2250712345678"))
        assertEquals("+48 600 123 456", PhoneNumbers.format("+48600123456"))
    }
}
