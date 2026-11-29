package io.github.jack4b.shield.engine.message

import io.github.jack4b.shield.engine.link.Verdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EnglishMessageTest {
    private val analyzer = MessageAnalyzer()

    private fun signals(text: String, sender: String? = "+447700900123") = analyzer.analyze(sender, text).findings.map { it.signal }.toSet()

    @Test
    fun `angielskie oszustwa`() {
        val parcel = analyzer.analyze("+447700900123", "Royal Mail: your parcel is on hold. Pay the redelivery fee £1.99 within 24 hours: http://rm-redelivery.top/pay")
        assertTrue(parcel.isFlagged)
        assertTrue(MessageSignal.PAYMENT_REQUEST in parcel.findings.map { it.signal })
        assertTrue(MessageSignal.BRAND_FROM_PHONE_NUMBER in parcel.findings.map { it.signal })

        val family = signals("Hi Mum, I broke my phone, this is my new number. Can you send me £200?")
        assertTrue(MessageSignal.FAMILY_NEW_NUMBER in family)

        val code = analyzer.analyze("+15551234567", "PayPal security team: please send us the verification code you just received to keep your account active")
        assertTrue(MessageSignal.CREDENTIALS_REQUEST in code.findings.map { it.signal })

        val threat = signals("Your account will be suspended today. Verify your account details now")
        assertTrue(MessageSignal.ACCOUNT_THREAT in threat)
    }

    @Test
    fun `ostrzezenia banku i zwykle wiadomosci nie sa oszustwem`() {
        assertEquals(Verdict.SAFE, analyzer.analyze("Barclays", "Your code is 482910. Never share this code with anyone, not even us.").verdict)
        assertEquals(Verdict.SAFE, analyzer.analyze("+447700900123", "Do not share your PIN. See you at 7 for dinner?").verdict)
        assertEquals(Verdict.SAFE, analyzer.analyze("+447700900123", "Your package arrived, I left it at the door").verdict)
    }
}
