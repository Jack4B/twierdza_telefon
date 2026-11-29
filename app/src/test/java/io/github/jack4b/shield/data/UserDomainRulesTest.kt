package io.github.jack4b.shield.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.links.UserDomainReputation
import io.github.jack4b.shield.data.settings.SettingsRepository
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.engine.link.ReputationHit
import io.github.jack4b.shield.engine.link.Verdict
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class UserDomainRulesTest {

    @Test
    fun `reguly domen dzialaja od razu i wykluczaja sie`() = runBlocking<Unit> {
        val settings = SettingsRepository(ApplicationProvider.getApplicationContext())
        val rules = UserDomainReputation(settings)
        val analyzer = LinkAnalyzer(rules)
        assertNull(rules.lookup("zly-sklep.pl", "/"))

        settings.setDomainRule("zly-sklep.pl", trusted = false)
        assertTrue(rules.lookup("promo.zly-sklep.pl", "/x") is ReputationHit.Blocked)
        assertEquals(Verdict.DANGEROUS, analyzer.analyze("https://promo.zly-sklep.pl/x")!!.verdict)

        settings.setDomainRule("zly-sklep.pl", trusted = true) // przeniesienie na listę zaufanych
        assertTrue(rules.lookup("zly-sklep.pl", "/") is ReputationHit.Trusted)
        assertEquals(Verdict.SAFE, analyzer.analyze("https://zly-sklep.pl/")!!.verdict)

        settings.removeDomainRule("zly-sklep.pl")
        assertNull(rules.lookup("zly-sklep.pl", "/"))
    }
}
