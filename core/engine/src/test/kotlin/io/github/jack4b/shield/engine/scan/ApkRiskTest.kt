package io.github.jack4b.shield.engine.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkRiskTest {

    @Test
    fun `typowa aplikacja ma niskie ryzyko`() {
        val r = ApkRisk.analyze(listOf("android.permission.INTERNET", "android.permission.CAMERA"), emptyList())
        assertEquals(ApkRiskLevel.LOW, r.level)
        assertEquals(listOf(ApkCapability.CAMERA), r.capabilities)
    }

    @Test
    fun `ulatwienia dostepu z SMS to profil trojana bankowego`() {
        val r = ApkRisk.analyze(
            listOf("android.permission.RECEIVE_SMS", "android.permission.INTERNET"),
            listOf("android.permission.BIND_ACCESSIBILITY_SERVICE"),
        )
        assertEquals(ApkRiskLevel.HIGH, r.level)
        assertEquals(ApkCapability.ACCESSIBILITY, r.capabilities.first())
    }

    @Test
    fun `same SMS to podwyzszone ryzyko, bez duplikatow`() {
        val r = ApkRisk.analyze(listOf("android.permission.RECEIVE_SMS", "android.permission.READ_SMS"), emptyList())
        assertEquals(ApkRiskLevel.ELEVATED, r.level)
        assertEquals(1, r.capabilities.size)
    }

    @Test
    fun `wiele uprawnien sumuje sie do wysokiego`() {
        val r = ApkRisk.analyze(
            listOf("android.permission.SEND_SMS", "android.permission.READ_SMS", "android.permission.SYSTEM_ALERT_WINDOW", "android.permission.REQUEST_INSTALL_PACKAGES"),
            listOf("android.permission.BIND_DEVICE_ADMIN"),
        )
        assertTrue(r.score >= 12)
        assertEquals(ApkRiskLevel.HIGH, r.level)
    }
}
