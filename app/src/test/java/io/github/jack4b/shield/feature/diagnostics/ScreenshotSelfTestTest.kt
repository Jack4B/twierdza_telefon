package io.github.jack4b.shield.feature.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ScreenshotSelfTestTest {
    @Test
    fun `przechodzi tylko przy poprawnym odczycie`() {
        assertTrue(ScreenshotSelfTest.run { "Mamo, to mój nowy numer.\nPrześlij mi szybko\nkod BLIK na 500 zł\n" })
        assertFalse(ScreenshotSelfTest.run { "" })
        assertFalse(ScreenshotSelfTest.run { throw UnsatisfiedLinkError("brak biblioteki") })
    }
}
