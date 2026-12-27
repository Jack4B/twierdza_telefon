package io.github.jack4b.shield.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.jack4b.shield.R
import kotlinx.serialization.Serializable

// Type-safe trasy Navigation Compose.

@Serializable data object HomeRoute

@Serializable data object HistoryRoute

@Serializable data object RulesRoute
@Serializable data class CallManagerRoute(val focusInput: Boolean = false, val number: String? = null)

@Serializable data object SettingsRoute

/** Podstrona Ochrony: SERVICES / APPEARANCE / BACKUP / ABOUT. */
@Serializable data class SettingsSectionRoute(val section: String)

@Serializable data class LinkCheckRoute(val url: String? = null)

@Serializable data class ServiceRoute(val serviceId: String)

@Serializable data object CallShieldRoute

/** [testText] — tekst z pola „Sprawdź” na Starcie: od razu sprawdzany w testerze. */
@Serializable data class MessageShieldRoute(val testText: String? = null)

@Serializable data object ScanRoute

@Serializable data object DiagnosticsRoute

@Serializable data object LinkShieldRoute

@Serializable data object AdblockRoute

/** Sekcja Sieć (dolny pasek): 0 = Przegląd, 1 = Domeny, 2 = Aplikacje, 3 = Dziennik. */
@Serializable data class NetworkRoute(val tab: Int = 0)

@Serializable data class NetworkAppRoute(val packageName: String)

@Serializable data object PermissionAuditRoute

@Serializable data object NotificationsRoute

@Serializable data object QrRoute

/** [subscribe] — link `abp:`/`ubo:subscribe?…` z przycisku na stronie z listami (lista dodawana od razu). */
@Serializable data class AdblockListsRoute(val subscribe: String? = null)

@Serializable data object AdblockFamilyRoute

@Serializable data object AdblockScheduleRoute

// Podstrony Blokera (4.0).
@Serializable data object AdblockDomainsRoute

@Serializable data object NetworkProtectionRoute

@Serializable data object DnsServerRoute

@Serializable data object WireGuardRoute

@Serializable data object AdblockBackgroundRoute

@Serializable data object BankingAppsRoute

@Serializable data object PrivacyReportRoute

/** Wyszukiwarka ustawień (pole „Szukaj ustawienia” w Ochronie). */
@Serializable data object SettingsSearchRoute

/** „Coś nie działa?”; [problem] = nazwa [io.github.jack4b.shield.feature.troubleshoot.Problem], gdy objaw już znamy. */
@Serializable data class TroubleshootRoute(val problem: String? = null)

@Serializable data object ScamGuideRoute

/** Strażnik rozmowy: zgody, przełącznik i przykład ostrzeżenia. */
@Serializable data object CallGuardRoute

/** Bliska osoba i hasło rodzinne. */
@Serializable data object FamilyRoute

@Serializable data object TrackerRadarRoute

@Serializable data object SecurityToolsRoute

@Serializable data object PanicRoute

@Serializable data object HardeningRoute

@Serializable data object HttpsShieldRoute

@Serializable data object HelpRoute
/** Przenosiny na ten telefon: pobieranie i zgody. */
@Serializable data object TransferRoute
@Serializable data object KeepAliveRoute
@Serializable data object AdvancedRoute

/** Cele dolnego paska — zawsze widoczne na ekranach głównych. */
enum class TopLevelDestination(
    val route: Any,
    @StringRes val label: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    HOME(HomeRoute, R.string.nav_home, Icons.Outlined.SpaceDashboard, Icons.Rounded.SpaceDashboard),
    NETWORK(NetworkRoute(), R.string.nav_network, Icons.AutoMirrored.Outlined.ShowChart, Icons.AutoMirrored.Rounded.ShowChart),
    CALLS(CallManagerRoute(), R.string.nav_calls, Icons.Outlined.Call, Icons.Rounded.Call),
    HISTORY(HistoryRoute, R.string.nav_history, Icons.AutoMirrored.Outlined.Notes, Icons.AutoMirrored.Rounded.Notes),
    SETTINGS(SettingsRoute, R.string.nav_settings, Icons.Outlined.Shield, Icons.Rounded.Shield),
}
