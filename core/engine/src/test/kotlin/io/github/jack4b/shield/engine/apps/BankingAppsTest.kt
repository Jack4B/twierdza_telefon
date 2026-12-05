package io.github.jack4b.shield.engine.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BankingAppsTest {

    @Test
    fun `matches Polish banking and government apps including mObywatel and mojeIKP`() {
        val mobywatel = BankingApps.match("pl.nask.mobywatel")
        assertNotNull(mobywatel)
        assertEquals(BankingApps.Region.PL, mobywatel!!.region)
        assertEquals(BankingApps.Category.EID_GOV, mobywatel.category)
        assertFalse(mobywatel.heuristic)

        val ikp = BankingApps.match("pl.gov.cez.mojeikp")
        assertNotNull(ikp)
        assertEquals("mojeIKP", ikp!!.displayName)
        assertEquals(BankingApps.Category.EID_GOV, ikp.category)

        assertTrue(BankingApps.isBankingOrEid("pl.pkobp.iko"))
        assertTrue(BankingApps.isBankingOrEid("pl.mbank"))
        assertTrue(BankingApps.isBankingOrEid("pl.ing.mojeing"))
        assertTrue(BankingApps.isBankingOrEid("pl.bzwbk.bzwbk24"))
    }

    @Test
    fun `matches UK, DE, DK, BE and EU banking and eID apps`() {
        // UK
        assertEquals(BankingApps.Region.UK, BankingApps.match("com.barclays.android.barclaysmobilebanking")?.region)
        assertEquals(BankingApps.Region.UK, BankingApps.match("com.grppl.android.shell.CMBlloydsTSB73")?.region)
        assertEquals(BankingApps.Region.UK, BankingApps.match("uk.co.hsbc.hsbcukmobilebanking")?.region)
        assertEquals(BankingApps.Region.UK, BankingApps.match("com.rbs.mobile.android.natwest")?.region)
        assertEquals(BankingApps.Region.UK, BankingApps.match("co.uk.Nationwide.Mobile")?.region)
        assertEquals(BankingApps.Region.UK, BankingApps.match("co.uk.getmondo")?.region)

        // DE
        assertEquals(BankingApps.Region.DE, BankingApps.match("com.starfinanz.smob.android.sfinanzstatus")?.region)
        assertEquals(BankingApps.Category.AUTH_2FA, BankingApps.match("com.starfinanz.mobile.android.pushtan")?.category)
        assertEquals(BankingApps.Category.EID_GOV, BankingApps.match("com.governikus.ausweisapp2")?.category)

        // DK
        assertEquals(BankingApps.Region.DK, BankingApps.match("dk.mitid.app.android")?.region)
        assertEquals(BankingApps.Region.DK, BankingApps.match("dk.danskebank.mobilepay")?.region)

        // BE
        assertEquals(BankingApps.Region.BE, BankingApps.match("be.bmid.itsme")?.region)
        assertEquals(BankingApps.Region.BE, BankingApps.match("com.kbc.mobile.android.phone.kbc")?.region)
        assertEquals(BankingApps.Region.BE, BankingApps.match("be.belfius.directmobile.android")?.region)
    }

    @Test
    fun `heuristics detect regional cooperative banks and gov apps without false positives on games or browsers`() {
        val coop = BankingApps.match("pl.bs.katowice.mobile")
        assertNotNull(coop)
        assertTrue(coop!!.heuristic)
        assertEquals(BankingApps.Region.PL, coop.region)

        val unknownUk = BankingApps.match("uk.co.example.mobilebanking")
        assertNotNull(unknownUk)
        assertTrue(unknownUk!!.heuristic)

        // Must NOT match regular apps or games
        assertNull(BankingApps.match("org.mozilla.firefox"))
        assertNull(BankingApps.match("com.whatsapp"))
        assertNull(BankingApps.match("com.example.bank.tycoon.game"))
        assertNull(BankingApps.match("io.github.jack4b.shield"))
    }

    @Test
    fun `phishing brand list protects mojeIKP, mObywatel, MitID, itsme and UK banks`() {
        val analyzer = io.github.jack4b.shield.engine.link.LinkAnalyzer()
        val fakeIkp = analyzer.analyze("https://mojeikp-recepta-logowanie.xyz/login")!!
        assertTrue(fakeIkp.findings.any { it.code == io.github.jack4b.shield.engine.link.FindingCode.BRAND_IMPERSONATION })

        val realIkp = analyzer.analyze("https://pacjent.gov.pl/aplikacja-mojeikp")!!
        assertFalse(realIkp.findings.any { it.code == io.github.jack4b.shield.engine.link.FindingCode.BRAND_IMPERSONATION })

        val fakeBarclays = analyzer.analyze("https://barclays-verify-sca.top/auth")!!
        assertTrue(fakeBarclays.findings.any { it.code == io.github.jack4b.shield.engine.link.FindingCode.BRAND_IMPERSONATION })

        val fakeMitId = analyzer.analyze("https://mitid-sikkerhed.xyz/confirm")!!
        assertTrue(fakeMitId.findings.any { it.code == io.github.jack4b.shield.engine.link.FindingCode.BRAND_IMPERSONATION })
    }
}
