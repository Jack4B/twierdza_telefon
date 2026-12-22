package io.github.jack4b.shield.engine.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallGuardTest {
    private val bank = "pl.pkobp.iko"

    @Test
    fun `bank otwarty w trakcie rozmowy ostrzega raz`() {
        val s = CallGuardSession(0)
        assertEquals(GuardStep.Wait, s.step(1_000, CallAudio.RINGING, emptyList()))
        assertEquals(GuardStep.Wait, s.step(5_000, CallAudio.IN_CALL, emptyList()))
        val w = s.step(20_000, CallAudio.IN_CALL, listOf(OpenedApp(bank, 19_500))) as GuardStep.Warn
        assertEquals(GuardTarget.BANK, w.warning.target)
        assertEquals("IKO (PKO BP)", w.warning.appName)
        assertEquals(GuardStep.Wait, s.step(21_000, CallAudio.IN_CALL, listOf(OpenedApp(bank, 20_900))))
    }

    @Test
    fun `bank otwarty przed odebraniem nie ostrzega`() {
        val s = CallGuardSession(0)
        s.step(1_000, CallAudio.RINGING, listOf(OpenedApp(bank, 900)))
        assertEquals(GuardStep.Wait, s.step(10_000, CallAudio.IN_CALL, listOf(OpenedApp(bank, 900))))
    }

    @Test
    fun `zdalny pulpit ostrzega osobno od banku`() {
        val s = CallGuardSession(0)
        s.step(1_000, CallAudio.IN_CALL, emptyList())
        val opened = listOf(OpenedApp(bank, 2_000), OpenedApp("com.anydesk.anydeskandroid", 3_000))
        assertEquals(GuardTarget.REMOTE, (s.step(4_000, CallAudio.IN_CALL, opened) as GuardStep.Warn).warning.target)
        assertEquals(GuardTarget.BANK, (s.step(5_000, CallAudio.IN_CALL, opened) as GuardStep.Warn).warning.target)
    }

    @Test
    fun `konczy po rozlaczeniu ale nie przy przelaczeniu na glosnik`() {
        val s = CallGuardSession(0)
        s.step(1_000, CallAudio.IN_CALL, emptyList())
        assertEquals(GuardStep.Wait, s.step(2_000, CallAudio.IDLE, emptyList()))
        assertEquals(GuardStep.Wait, s.step(3_000, CallAudio.IN_CALL, emptyList()))
        assertEquals(GuardStep.Wait, s.step(4_000, CallAudio.IDLE, emptyList()))
        assertEquals(GuardStep.End, s.step(8_000, CallAudio.IDLE, emptyList()))
    }

    @Test
    fun `nieodebrane polaczenie konczy czuwanie`() {
        val s = CallGuardSession(0)
        assertEquals(GuardStep.Wait, s.step(60_000, CallAudio.RINGING, emptyList()))
        assertEquals(GuardStep.End, s.step(91_000, CallAudio.IDLE, emptyList()))
    }

    @Test
    fun `zwykle aplikacje i portfel przy kasie nie ostrzegaja`() {
        listOf("com.google.android.youtube", "com.google.android.apps.walletnfcrel", "pl.gov.cez.mojeikp", "com.android.chrome").forEach { assertNull(it, CallGuardApps.match(it)) }
        assertTrue(CallGuardApps.match("pl.nask.mobywatel") != null)
    }
}
