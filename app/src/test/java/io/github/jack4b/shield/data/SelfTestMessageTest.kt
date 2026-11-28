package io.github.jack4b.shield.data

import io.github.jack4b.shield.data.selftest.SelfTestBus
import io.github.jack4b.shield.engine.link.Verdict
import io.github.jack4b.shield.engine.message.MessageAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Test

class SelfTestMessageTest {
    @Test
    fun `testowy SMS z Testu dzialania jest oznaczany jako niebezpieczny offline`() {
        val report = MessageAnalyzer().analyze("InPost (test)", SelfTestBus.TEST_SMS)
        assertEquals(Verdict.DANGEROUS, report.verdict)
    }
}
