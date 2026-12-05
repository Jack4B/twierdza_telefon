package io.github.jack4b.shield.engine.security

import io.github.jack4b.shield.engine.scan.ApkCapability
import io.github.jack4b.shield.engine.scan.ApkRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AntiTrojanAuditTest {

    @Test
    fun `wykrywa narzedzia zdalnego pulpitu uzywane w vishingu`() {
        assertEquals("AnyDesk", RemoteAccessCatalog.match("com.anydesk.anydeskandroid")?.family)
        assertEquals("TeamViewer", RemoteAccessCatalog.match("com.teamviewer.quicksupport.market")?.family)
        assertEquals("RustDesk", RemoteAccessCatalog.match("com.carriez.flutter_hbb")?.family)
        assertEquals("AirDroid", RemoteAccessCatalog.match("com.sand.airdroid")?.family)
        assertNull(RemoteAccessCatalog.match("pl.pkobp.iko"))
    }

    @Test
    fun `wykrywa wektor trojana bankowego Anatsa i Octo (sideload + accessibility + overlay)`() {
        val risk = ApkRisk.analyze(
            permissions = listOf("android.permission.SYSTEM_ALERT_WINDOW", "android.permission.RECEIVE_SMS"),
            componentPermissions = listOf("android.permission.BIND_ACCESSIBILITY_SERVICE"),
        )
        val app = AppSecuritySnapshot(
            packageName = "com.fake.courier.update",
            label = "Aktualizacja Kurier",
            risk = risk,
            activeCapabilities = setOf(ApkCapability.ACCESSIBILITY),
            overlayGranted = true,
            sideloaded = true,
            hasLauncherIcon = true,
        )
        val report = AntiTrojanAnalyzer.analyze(listOf(app), emptyList())
        assertEquals(TrojanThreatLevel.CRITICAL, report.level)
        assertEquals(1, report.findings.size)
        val f = report.findings.single()
        assertTrue(TrojanVector.BANKING_TROJAN_COMBO in f.vectors)
        assertTrue(TrojanVector.ACTIVE_ACCESSIBILITY in f.vectors)
        assertTrue(TrojanVector.SIDELOADED_SENSITIVE in f.vectors)
        assertTrue(f.matchedPatterns.any { "Anatsa" in it })
        assertTrue(f.matchedPatterns.any { "Cerberus" in it })
    }

    @Test
    fun `wykrywa ukryta aplikacje bez ikony (stalkerware) oraz obcy certyfikat CA`() {
        val risk = ApkRisk.analyze(
            permissions = listOf("android.permission.READ_SMS", "android.permission.ACCESS_FINE_LOCATION"),
            componentPermissions = emptyList(),
        )
        val hidden = AppSecuritySnapshot(
            packageName = "com.hidden.tracker.agent",
            label = "System Service",
            risk = risk,
            activeCapabilities = emptySet(),
            sideloaded = true,
            hasLauncherIcon = false,
            isSystem = false,
        )
        val cert = UserCaCertificate("user:deadbeef.0", "CN=Corporate MITM Proxy", "CN=Corporate MITM Proxy", "AA:BB:CC")
        val report = AntiTrojanAnalyzer.analyze(listOf(hidden), listOf(cert))

        assertEquals(TrojanThreatLevel.CRITICAL, report.level)
        assertEquals(1, report.hiddenApps.size)
        assertEquals(1, report.userCaCertificates.size)
        assertNotNull(report.hiddenApps.single())
        assertTrue(TrojanVector.HIDDEN_NO_LAUNCHER_ICON in report.hiddenApps.single().vectors)
    }

    @Test
    fun `czysty telefon bez wektorow daje status SAFE`() {
        val clean = AppSecuritySnapshot(
            packageName = "com.example.calculator",
            label = "Kalkulator",
            risk = ApkRisk.analyze(emptyList(), emptyList()),
            activeCapabilities = emptySet(),
            sideloaded = false,
            hasLauncherIcon = true,
        )
        val report = AntiTrojanAnalyzer.analyze(listOf(clean), emptyList())
        assertEquals(TrojanThreatLevel.SAFE, report.level)
        assertTrue(report.findings.isEmpty())
    }
}
