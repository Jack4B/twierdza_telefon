package io.github.jack4b.shield.data

import io.github.jack4b.shield.data.refresh.WeekSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekSummaryTest {
    @Test
    fun `polskie liczebniki w podsumowaniu`() {
        assertEquals("1 połączenie, 3 podejrzane wiadomości, 5 groźnych linków, 1 234 reklamy i trackerów", WeekSummary(1, 3, 5, 1234).text())
        assertEquals("12 połączeń, 22 groźne linki", WeekSummary(12, 0, 22, 0).text())
        assertEquals("Spokojny tydzień — nic groźnego nie dotarło.", WeekSummary(0, 0, 0, 0).text())
    }
}
