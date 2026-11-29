package io.github.jack4b.shield.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jack4b.shield.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** Spójność zasobów PL/EN: te same klucze, te same wstawki, zachowane spacje na brzegach. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "pl-rPL")
class StringResourcesTest {
    private fun parse(path: String): Map<String, String> {
        val f = listOf(File(path), File("app/$path")).first { it.exists() }
        val s = f.readText()
        val out = LinkedHashMap<String, String>()
        Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(s).forEach { out[it.groupValues[1]] = it.groupValues[2] }
        Regex("""<plurals name="([^"]+)">(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL).findAll(s).forEach { out["plurals:" + it.groupValues[1]] = it.groupValues[2] }
        return out
    }

    private fun placeholders(v: String) = Regex("""%(\d+)\$[sd]""").findAll(v).map { it.value }.toSortedSet()

    @Test
    fun `te same klucze i wstawki w obu jezykach`() {
        val en = parse("src/main/res/values/strings.xml")
        val pl = parse("src/main/res/values-pl/strings.xml")
        assertEquals("klucze tylko w EN: ${en.keys - pl.keys}, tylko w PL: ${pl.keys - en.keys}", en.keys, pl.keys)
        en.forEach { (k, v) -> assertEquals("wstawki w $k", placeholders(v), placeholders(pl.getValue(k))) }
    }

    @Test
    fun `spacje na brzegach tekstow sa zachowane`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(ctx.getString(R.string.scan_6).startsWith("  "))
        assertTrue(ctx.getString(R.string.hist_3).endsWith(" "))
    }
}
