package io.github.jack4b.shield.data

import android.app.Application
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.data.refresh.WeekSummary
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class WeekSummaryTest {
    private fun res(tag: String): android.content.res.Resources {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val conf = Configuration(ctx.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return ctx.createConfigurationContext(conf).resources
    }
    private val pl get() = res("pl-PL")

    @Test
    fun `angielskie liczby mnogie`() {
        val en = res("en-US")
        assertEquals("1 call, 3 suspicious messages, 5 dangerous links, 1\u00A0234 ads and trackers", WeekSummary(1, 3, 5, 1234).text(en))
    }

    @Test
    fun `polskie liczebniki w podsumowaniu`() {
        assertEquals("1 połączenie, 3 podejrzane wiadomości, 5 groźnych linków, 1 234 reklamy i trackerów", WeekSummary(1, 3, 5, 1234).text(pl))
        assertEquals("12 połączeń, 22 groźne linki", WeekSummary(12, 0, 22, 0).text(pl))
        assertEquals("Spokojny tydzień — nic groźnego nie dotarło.", WeekSummary(0, 0, 0, 0).text(pl))
    }
}
