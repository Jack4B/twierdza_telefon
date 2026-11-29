package io.github.jack4b.shield.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Settings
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

@Serializable data class LinkCheckRoute(val url: String? = null)

@Serializable data class ServiceRoute(val serviceId: String)

@Serializable data object CallShieldRoute

@Serializable data object MessageShieldRoute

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

@Serializable data object AdblockListsRoute

@Serializable data object AdblockFamilyRoute

@Serializable data object AdblockScheduleRoute

/** Cele dolnego paska — zawsze widoczne na ekranach głównych. */
enum class TopLevelDestination(
    val route: Any,
    @StringRes val label: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    HOME(HomeRoute, R.string.nav_home, Icons.Outlined.Shield, Icons.Rounded.Shield),
    HISTORY(HistoryRoute, R.string.nav_history, Icons.Outlined.History, Icons.Rounded.History),
    CALLS(CallManagerRoute(), R.string.nav_calls, Icons.Outlined.Call, Icons.Rounded.Call),
    NETWORK(NetworkRoute(), R.string.nav_network, Icons.Outlined.Insights, Icons.Rounded.Insights),
    SETTINGS(SettingsRoute, R.string.nav_settings, Icons.Outlined.Settings, Icons.Rounded.Settings),
}
