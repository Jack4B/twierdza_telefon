package io.github.jack4b.shield.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.ui.unit.dp
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.jack4b.shield.data.services.ExternalService
import io.github.jack4b.shield.feature.calls.CallShieldScreen
import io.github.jack4b.shield.feature.history.HistoryScreen
import io.github.jack4b.shield.feature.diagnostics.DiagnosticsScreen
import io.github.jack4b.shield.feature.home.HomeScreen
import io.github.jack4b.shield.feature.links.LinkShieldScreen
import io.github.jack4b.shield.feature.links.LinkCheckScreen
import io.github.jack4b.shield.feature.messages.MessageShieldScreen
import io.github.jack4b.shield.feature.scan.ScanScreen
import io.github.jack4b.shield.feature.rules.RulesScreen
import io.github.jack4b.shield.feature.settings.ServiceDetailScreen
import io.github.jack4b.shield.feature.settings.SettingsScreen

@Composable
fun ShieldNavHost(
    pendingRoute: Any?,
    onPendingRouteHandled: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val showBottomBar = destination == null ||
        TopLevelDestination.entries.any { top -> destination.hasRoute(top.route::class) }

    // Wejście z zewnątrz (arkusz linku → "Dodaj VirusTotal", powiadomienie → Historia).
    LaunchedEffect(pendingRoute) {
        when (pendingRoute) {
            null -> return@LaunchedEffect
            HistoryRoute -> navController.navigateToTopLevel(TopLevelDestination.HISTORY)
            HomeRoute -> navController.navigateToTopLevel(TopLevelDestination.HOME)
            SettingsRoute -> navController.navigateToTopLevel(TopLevelDestination.SETTINGS)
            is SettingsSectionRoute -> {
                navController.navigateToTopLevel(TopLevelDestination.SETTINGS)
                navController.navigate(pendingRoute)
            }
            is NetworkRoute -> navController.navigateToTopLevel(TopLevelDestination.NETWORK, pendingRoute)
            is CallManagerRoute -> navController.navigateToTopLevel(TopLevelDestination.CALLS, pendingRoute)
            else -> navController.navigate(pendingRoute) { launchSingleTop = true }
        }
        onPendingRouteHandled()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showBottomBar) {
                ShieldBottomBar(
                    isSelected = { top -> destination?.hierarchy?.any { it.hasRoute(top.route::class) } == true },
                    onSelect = { navController.navigateToTopLevel(it) },
                )
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            composable<HomeRoute> {
                HomeScreen(
                    onCheckLink = { navController.navigate(LinkCheckRoute(it)) },
                    onOpenCallShield = { navController.navigate(CallShieldRoute) },
                    onOpenMessageShield = { navController.navigate(MessageShieldRoute()) },
                    onOpenHistory = { navController.navigateToTopLevel(TopLevelDestination.HISTORY) },
                    onOpenService = { navController.navigate(ServiceRoute(it.id)) },
                    onOpenScanner = { navController.navigate(ScanRoute) },
                    onOpenAdblock = { navController.navigate(AdblockRoute) },
                    onScanQr = { navController.navigate(QrRoute) },
                    onOpenLinks = { navController.navigate(LinkShieldRoute) },
                    onOpenDiagnostics = { navController.navigate(DiagnosticsRoute) },
                    onOpenRules = { navController.navigateToTopLevel(TopLevelDestination.CALLS, CallManagerRoute(focusInput = true)) },
                    onCheckNumber = { navController.navigateToTopLevel(TopLevelDestination.CALLS, CallManagerRoute(number = it)) },
                    onCheckMessage = { navController.navigate(MessageShieldRoute(testText = it)) },
                    onOpenCallManager = { navController.navigateToTopLevel(TopLevelDestination.CALLS) },
                    onOpenNetwork = { navController.navigateToTopLevel(TopLevelDestination.NETWORK) },
                    onOpenTools = { navController.navigate(SecurityToolsRoute) },
                    onOpenPanic = { navController.navigate(PanicRoute) },
                    onOpenHardening = { navController.navigate(HardeningRoute) },
                    onOpenHelp = { navController.navigate(HelpRoute) },
                )
            }
            composable<CallManagerRoute> { entry ->
                val route = entry.toRoute<CallManagerRoute>()
                io.github.jack4b.shield.feature.calls.CallManagerScreen(
                    focusInput = route.focusInput,
                    number = route.number,
                    onOpenRules = { navController.navigate(RulesRoute) },
                    onOpenCallShield = { navController.navigate(CallShieldRoute) },
                    onOpenPhoneBlock = { navController.navigate(ServiceRoute(ExternalService.PHONEBLOCK.id)) },
                )
            }
            composable<HistoryRoute> {
                HistoryScreen(
                    onCheckLink = { navController.navigate(LinkCheckRoute(it)) },
                    onOpenPhoneBlock = { navController.navigate(ServiceRoute(ExternalService.PHONEBLOCK.id)) },
                    onOpenAdblock = { navController.navigateToTopLevel(TopLevelDestination.NETWORK) },
                )
            }
            composable<RulesRoute> { RulesScreen(onBack = { navController.popBackStack() }) }
            composable<SettingsRoute> {
                SettingsScreen(
                    onOpenService = { navController.navigate(ServiceRoute(it.id)) },
                    onOpenCallShield = { navController.navigate(CallShieldRoute) },
                    onOpenMessageShield = { navController.navigate(MessageShieldRoute()) },
                    onOpenScanner = { navController.navigate(ScanRoute) },
                    onOpenAdblock = { navController.navigate(AdblockRoute) },
                    onOpenLinks = { navController.navigate(LinkShieldRoute) },
                    onOpenDiagnostics = { navController.navigate(DiagnosticsRoute) },
                    onOpenNotifications = { navController.navigate(NotificationsRoute) },
                    onOpenRules = { navController.navigate(RulesRoute) },
                    onOpenTools = { navController.navigate(SecurityToolsRoute) },
                    onOpenPanic = { navController.navigate(PanicRoute) },
                    onOpenHardening = { navController.navigate(HardeningRoute) },
                    onOpenHelp = { navController.navigate(HelpRoute) },
                    onScanQr = { navController.navigate(QrRoute) },
                    onOpenSection = { navController.navigate(SettingsSectionRoute(it.name)) },
                )
            }
            composable<SettingsSectionRoute> { entry ->
                val section = runCatching { io.github.jack4b.shield.feature.settings.SettingsSection.valueOf(entry.toRoute<SettingsSectionRoute>().section) }
                    .getOrDefault(io.github.jack4b.shield.feature.settings.SettingsSection.SERVICES)
                SettingsScreen(
                    onOpenService = { navController.navigate(ServiceRoute(it.id)) },
                    onOpenCallShield = { navController.navigate(CallShieldRoute) },
                    onOpenMessageShield = { navController.navigate(MessageShieldRoute()) },
                    onOpenHelp = { navController.navigate(HelpRoute) },
                    onScanQr = { navController.navigate(QrRoute) },
                    section = section,
                    onBack = { navController.popBackStack() },
                )
            }
            composable<HelpRoute> {
                io.github.jack4b.shield.feature.help.HelpScreen(onBack = { navController.popBackStack() })
            }
            composable<DiagnosticsRoute> {
                DiagnosticsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenService = { navController.navigate(ServiceRoute(it.id)) },
                    onOpenLinks = { navController.navigate(LinkShieldRoute) },
                    onOpenCallShield = { navController.navigate(CallShieldRoute) },
                    onOpenAdblock = { navController.navigate(AdblockRoute) },
                    onOpenHttps = { navController.navigate(HttpsShieldRoute) },
                )
            }
            composable<AdblockRoute> {
                io.github.jack4b.shield.feature.adblock.AdblockScreen(
                    onBack = { navController.popBackStack() },
                    onOpenNetwork = { tab -> navController.navigateToTopLevel(TopLevelDestination.NETWORK, NetworkRoute(tab)) },
                    onOpenLists = { navController.navigate(AdblockListsRoute()) },
                    onOpenFamily = { navController.navigate(AdblockFamilyRoute) },
                    onOpenSchedule = { navController.navigate(AdblockScheduleRoute) },
                    onOpenHttpsShield = { navController.navigate(HttpsShieldRoute) },
                )
            }
            composable<HttpsShieldRoute> {
                io.github.jack4b.shield.feature.adblock.HttpsShieldScreen(onBack = { navController.popBackStack() })
            }
            composable<NetworkRoute> { entry ->
                io.github.jack4b.shield.feature.network.NetworkScreen(
                    initialTab = entry.toRoute<NetworkRoute>().tab,
                    onOpenBlocker = { navController.navigate(AdblockRoute) },
                    onOpenApp = { navController.navigate(NetworkAppRoute(it)) },
                    onOpenSchedule = { navController.navigate(AdblockScheduleRoute) },
                    onOpenLists = { navController.navigate(AdblockListsRoute()) },
                    onOpenFamily = { navController.navigate(AdblockFamilyRoute) },
                    onOpenTrackerRadar = { navController.navigate(TrackerRadarRoute) },
                )
            }
            composable<NetworkAppRoute> { entry ->
                io.github.jack4b.shield.feature.network.NetworkAppScreen(
                    packageName = entry.toRoute<NetworkAppRoute>().packageName,
                    onBack = { navController.popBackStack() },
                )
            }
            composable<AdblockListsRoute> { entry ->
                io.github.jack4b.shield.feature.adblock.AdblockListsScreen(onBack = { navController.popBackStack() }, subscribe = entry.toRoute<AdblockListsRoute>().subscribe)
            }
            composable<AdblockFamilyRoute> { io.github.jack4b.shield.feature.adblock.AdblockFamilyScreen(onBack = { navController.popBackStack() }) }
            composable<AdblockScheduleRoute> { io.github.jack4b.shield.feature.adblock.AdblockScheduleScreen(onBack = { navController.popBackStack() }) }
            composable<LinkShieldRoute> { LinkShieldScreen(onBack = { navController.popBackStack() }) }
            composable<QrRoute> {
                io.github.jack4b.shield.feature.qr.QrScanScreen(
                    onBack = { navController.popBackStack() },
                    onCheckLink = { navController.navigate(LinkCheckRoute(it)) },
                )
            }
            composable<NotificationsRoute> { io.github.jack4b.shield.feature.settings.NotificationsScreen(onBack = { navController.popBackStack() }) }
            composable<PermissionAuditRoute> { io.github.jack4b.shield.feature.scan.PermissionAuditScreen(onBack = { navController.popBackStack() }) }
            composable<TrackerRadarRoute> {
                io.github.jack4b.shield.feature.scan.TrackerRadarScreen(
                    onBack = { navController.popBackStack() },
                    onOpenApp = { navController.navigate(NetworkAppRoute(it)) },
                )
            }
            composable<SecurityToolsRoute> {
                io.github.jack4b.shield.feature.tools.SecurityToolsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenAudit = { navController.navigate(PermissionAuditRoute) },
                    onOpenTrackerRadar = { navController.navigate(TrackerRadarRoute) },
                    onOpenHardening = { navController.navigate(HardeningRoute) },
                )
            }
            composable<PanicRoute> {
                io.github.jack4b.shield.feature.security.PanicScreen(
                    onBack = { navController.popBackStack() },
                    onOpenAudit = { navController.navigate(PermissionAuditRoute) },
                    onOpenHardening = { navController.navigate(HardeningRoute) },
                    onOpenTools = { navController.navigate(SecurityToolsRoute) },
                )
            }
            composable<HardeningRoute> {
                io.github.jack4b.shield.feature.security.HardeningScreen(
                    onBack = { navController.popBackStack() },
                    onOpenAudit = { navController.navigate(PermissionAuditRoute) },
                    onOpenTrackerRadar = { navController.navigate(TrackerRadarRoute) },
                )
            }
            composable<ScanRoute> {
                ScanScreen(
                    onBack = { navController.popBackStack() },
                    onOpenAudit = { navController.navigate(PermissionAuditRoute) },
                    onOpenTrackerRadar = { navController.navigate(TrackerRadarRoute) },
                    onManageSignatures = { navController.navigate(ServiceRoute(ExternalService.MALWAREBAZAAR.id)) },
                    onOpenServices = { navController.navigate(SettingsSectionRoute("SERVICES")) },
                )
            }
            composable<MessageShieldRoute> { entry ->
                MessageShieldScreen(
                    testText = entry.toRoute<MessageShieldRoute>().testText,
                    onBack = { navController.popBackStack() },
                    onOpenRules = { navController.navigate(RulesRoute) },
                    onOpenHistory = { navController.navigateToTopLevel(TopLevelDestination.HISTORY) },
                )
            }
            composable<CallShieldRoute> {
                CallShieldScreen(
                    onBack = { navController.popBackStack() },
                    onOpenManager = { navController.navigateToTopLevel(TopLevelDestination.CALLS) },
                    onOpenRules = { navController.navigate(RulesRoute) },
                    onOpenHistory = { navController.navigateToTopLevel(TopLevelDestination.HISTORY) },
                )
            }
            composable<LinkCheckRoute> { entry ->
                LinkCheckScreen(
                    initialUrl = entry.toRoute<LinkCheckRoute>().url,
                    onBack = { navController.popBackStack() },
                    onConfigureServices = { navController.navigateToTopLevel(TopLevelDestination.SETTINGS) },
                )
            }
            composable<ServiceRoute> { entry ->
                val service = ExternalService.fromId(entry.toRoute<ServiceRoute>().serviceId)
                if (service == null) {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                } else {
                    ServiceDetailScreen(service, onBack = { navController.popBackStack() })
                }
            }
        }
    }
}

private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination, route: Any = destination.route) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        // Konkretna zakładka (np. Sieć → Dziennik z powiadomienia) — bez przywracania starego stanu.
        restoreState = route == destination.route
    }
}
