package io.github.jack4b.shield.feature.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.jack4b.shield.data.settings.ThemeMode
import io.github.jack4b.shield.ui.theme.ShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "pl-rPL-w411dp-h400dp-xhdpi")
class LiveShieldTest {
    @get:Rule
    val compose = createComposeRule()

    /** Zegar rusza, nowa blokada rysuje błysk, dotknięcie tarczy uruchamia główną akcję. */
    @Test
    fun animates_new_blocks_and_reacts_to_tap() {
        compose.mainClock.autoAdvance = false
        val blocks = mutableStateOf(listOf(LiveBlock(1, "stara.example", null)))
        lateinit var clock: State<Long>
        var taps = 0
        compose.setContent {
            ShieldTheme(ThemeMode.DARK) {
                Surface(Modifier.fillMaxSize()) {
                    clock = rememberLiveClock(true)
                    val scheme = MaterialTheme.colorScheme
                    val hit = ShieldTheme.status.danger.content
                    Box {
                        LiveAurora(scheme.primary, scheme.tertiary, clock, { 0f })
                        LiveShield(
                            ShieldMark.CHECK, 1f, scheme.primary, scheme.tertiary, hit, clock,
                            moving = true, live = { blocks.value }, actionLabel = "Wstrzymaj", onClick = { taps++ },
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val before = clock.value
        blocks.value = listOf(LiveBlock(4, "tracker.example", "Gra"), LiveBlock(3, "ads.example", null), LiveBlock(2, "pixel.example", null)) + blocks.value
        compose.mainClock.advanceTimeBy(1_250)
        assertTrue(clock.value > before + 1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/95_live_shield_hits.png")
        compose.onNodeWithContentDescription("Wstrzymaj").performClick()
        compose.mainClock.advanceTimeBy(100)
        assertEquals(1, taps)
    }
}
