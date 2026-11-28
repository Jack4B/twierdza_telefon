package io.github.jack4b.shield.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.data.services.VirusTotalResult
import io.github.jack4b.shield.data.settings.AppSettings
import io.github.jack4b.shield.data.settings.ThemeMode
import io.github.jack4b.shield.engine.link.LinkAnalyzer
import io.github.jack4b.shield.feature.home.HomeContent
import io.github.jack4b.shield.feature.home.HomeUiState
import io.github.jack4b.shield.feature.links.LinkActions
import io.github.jack4b.shield.feature.links.LinkReportCard
import io.github.jack4b.shield.feature.links.VtAvailability
import io.github.jack4b.shield.feature.links.VtState
import io.github.jack4b.shield.feature.settings.ServiceDetailActions
import io.github.jack4b.shield.feature.settings.ServiceDetailContent
import io.github.jack4b.shield.feature.settings.ServiceDetailUiState
import io.github.jack4b.shield.feature.settings.SettingsContent
import io.github.jack4b.shield.feature.settings.SettingsUiState
import io.github.jack4b.shield.ui.navigation.TopLevelDestination
import io.github.jack4b.shield.ui.theme.ShieldTheme
import io.github.jack4b.shield.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Zrzuty kluczowych ekranów (bez emulatora). Generowanie:
 *   ./gradlew :app:recordRoborazziDebug
 * Wynik: app/build/outputs/roborazzi/
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private val analyzer = LinkAnalyzer()
    private val noActions = LinkActions({}, {}, {}, {})

    private fun capture(name: String, content: @Composable () -> Unit) {
        compose.setContent(content)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test
    fun home_dark() = capture("01_home_dark") {
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.HOME) { HomeContent(HomeUiState(), {}, {}) }
        }
    }

    @Test
    fun home_light() = capture("02_home_light") {
        ShieldTheme(ThemeMode.LIGHT) {
            WithBottomBar(TopLevelDestination.HOME) { HomeContent(HomeUiState(), {}, {}) }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h1100dp-xxhdpi")
    fun link_dangerous() = capture("03_link_dangerous") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                LinkReportCard(
                    report = analyzer.analyze("http://inpost-doplata.top/pl/paczka.apk")!!,
                    vtState = VtState.Done(VirusTotalResult.Found(9, 2, 55, 8, null, "")),
                    vtAvailability = VtAvailability.READY,
                    actions = noActions,
                )
            }
        }
    }

    @Test
    fun link_homograph() = capture("04_link_homograph") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                LinkReportCard(analyzer.analyze("https://xn--80ak6aa92e.com/login")!!, VtState.Idle, VtAvailability.NO_KEY, noActions)
            }
        }
    }

    @Test
    fun link_safe_trackers() = capture("05_link_safe") {
        ShieldTheme(ThemeMode.DARK) {
            Sheet {
                LinkReportCard(
                    analyzer.analyze("https://allegro.pl/oferta/rower-123?utm_source=sms&fbclid=IwAR0x")!!,
                    VtState.Idle,
                    VtAvailability.READY,
                    noActions,
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h1500dp-xxhdpi")
    fun settings() = capture("06_settings") {
        ShieldTheme(ThemeMode.DARK) {
            WithBottomBar(TopLevelDestination.SETTINGS) {
                SettingsContent(
                    state = SettingsUiState(
                        settings = AppSettings(serviceConsent = setOf(ExternalService.VIRUSTOTAL)),
                        savedKeys = setOf(ExternalService.VIRUSTOTAL),
                    ),
                    onOpenService = {},
                    onThemeMode = {},
                    onDynamicColor = {},
                    onLinkShield = {},
                )
            }
        }
    }

    @Test
    fun virustotal_enter_key() = capture("07_virustotal_enter_key") {
        ShieldTheme(ThemeMode.DARK) {
            ServiceDetailContent(
                state = ServiceDetailUiState(ExternalService.VIRUSTOTAL, keyInput = "3f9a1c0d7e", editing = true),
                actions = ServiceDetailActions(),
                onBack = {},
            )
        }
    }

    @Test
    fun virustotal_saved_key() = capture("08_virustotal_saved_key") {
        ShieldTheme(ThemeMode.DARK) {
            ServiceDetailContent(
                state = ServiceDetailUiState(ExternalService.VIRUSTOTAL, consent = true, maskedKey = "••••8b2e"),
                actions = ServiceDetailActions(),
                onBack = {},
            )
        }
    }

    @Composable
    private fun WithBottomBar(selected: TopLevelDestination, content: @Composable () -> Unit) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                NavigationBar {
                    TopLevelDestination.entries.forEach { top ->
                        NavigationBarItem(
                            selected = top == selected,
                            onClick = {},
                            icon = { Icon(if (top == selected) top.selectedIcon else top.icon, null) },
                            label = { Text(top.label) },
                        )
                    }
                }
            },
        ) { padding -> Column(Modifier.padding(padding)) { content() } }
    }

    /** Imitacja arkusza "Otwórz za pomocą" nad inną aplikacją. */
    @Composable
    private fun Sheet(content: @Composable () -> Unit) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.cardGap),
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(Spacing.screen),
            ) { content() }
        }
    }
}
