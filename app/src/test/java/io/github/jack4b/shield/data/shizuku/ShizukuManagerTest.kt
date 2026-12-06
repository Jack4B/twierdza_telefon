package io.github.jack4b.shield.data.shizuku

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuManagerTest {

    @Test
    fun `parsuje wynik cmd appops get dla tla, schowka i nakladek`() {
        val sample = """
            Uid mode: COARSE_LOCATION: foreground
            RUN_ANY_IN_BACKGROUND: ignore; rejectTime=+2m15s ago
            READ_CLIPBOARD: ignore; time=+10s ago
            SYSTEM_ALERT_WINDOW: default
        """.trimIndent()
        val ops = ShizukuManager.parseAppOps(sample)
        assertTrue(ops.backgroundRestricted)
        assertTrue(ops.clipboardBlocked)
        assertFalse(ops.overlayBlocked)
    }

    @Test
    fun `rozpoznaje blokade nakladek i domyslne zezwolenia`() {
        val sample = """
            RUN_ANY_IN_BACKGROUND: allow
            READ_CLIPBOARD: allow
            SYSTEM_ALERT_WINDOW: deny
        """.trimIndent()
        val ops = ShizukuManager.parseAppOps(sample)
        assertFalse(ops.backgroundRestricted)
        assertFalse(ops.clipboardBlocked)
        assertTrue(ops.overlayBlocked)
    }
}
