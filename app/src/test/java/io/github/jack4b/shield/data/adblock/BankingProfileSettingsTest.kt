package io.github.jack4b.shield.data.adblock

import io.github.jack4b.shield.feature.adblock.AppMode
import io.github.jack4b.shield.feature.network.modeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BankingProfileSettingsTest {

    private val installedBanking = setOf(
        "pl.nask.mobywatel",
        "pl.gov.cez.mojeikp",
        "pl.pkobp.iko",
        "com.barclays.android.barclaysmobilebanking",
    )

    @Test
    fun `banking profile is enabled by default and excludes installed banking and eID apps`() {
        val settings = AdblockSettings()
        assertTrue(settings.excludeBankingApps)

        val excluded = settings.effectiveExcluded(now = 1_000L, installedBanking = installedBanking)
        assertTrue("pl.nask.mobywatel" in excluded)
        assertTrue("pl.gov.cez.mojeikp" in excluded)
        assertTrue("pl.pkobp.iko" in excluded)
        assertTrue("com.barclays.android.barclaysmobilebanking" in excluded)

        assertTrue(settings.isAutoExcludedBanking("pl.nask.mobywatel"))
        assertTrue(settings.isAutoExcludedBanking("pl.gov.cez.mojeikp"))
        assertEquals(AppMode.BYPASS, modeOf(settings, "pl.nask.mobywatel"))
        assertEquals(AppMode.BYPASS, modeOf(settings, "com.barclays.android.barclaysmobilebanking"))
    }

    @Test
    fun `disabling banking profile returns banking apps to normal filtering`() {
        val settings = AdblockSettings(excludeBankingApps = false)
        val excluded = settings.effectiveExcluded(now = 1_000L, installedBanking = installedBanking)
        assertTrue(excluded.isEmpty())
        assertFalse(settings.isAutoExcludedBanking("pl.nask.mobywatel"))
        assertEquals(AppMode.FILTERED, modeOf(settings, "pl.nask.mobywatel"))
    }

    @Test
    fun `manual force filter and internet block override banking auto bypass`() {
        val settings = AdblockSettings(
            excludeBankingApps = true,
            bankingForceFiltered = setOf("pl.pkobp.iko"),
            blockedApps = setOf("com.barclays.android.barclaysmobilebanking"),
        )
        val excluded = settings.effectiveExcluded(now = 1_000L, installedBanking = installedBanking)
        assertTrue("pl.nask.mobywatel" in excluded)
        assertTrue("pl.gov.cez.mojeikp" in excluded)
        assertFalse("pl.pkobp.iko" in excluded)
        assertFalse("com.barclays.android.barclaysmobilebanking" in excluded)

        assertEquals(AppMode.FILTERED, modeOf(settings, "pl.pkobp.iko"))
        assertEquals(AppMode.BLOCKED, modeOf(settings, "com.barclays.android.barclaysmobilebanking"))
        assertEquals(AppMode.BYPASS, modeOf(settings, "pl.gov.cez.mojeikp"))
    }
}
