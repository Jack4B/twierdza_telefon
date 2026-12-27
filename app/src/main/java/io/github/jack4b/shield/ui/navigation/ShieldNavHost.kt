package io.github.jack4b.shield.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import io.github.jack4b.shield.ui.components.LocalBarSpace
import io.github.jack4b.shield.ui.components.backdropSource
import io.github.jack4b.shield.ui.components.rememberBackdrop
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
import io.github.jack4b.shield.feature.settings.ProtectionScreen
import io.github.jack4b.shield.feature.settings.SettingsScreen
import io.github.jack4b.shield.feature.settings.SettingsSearchScreen
import io.github.jack4b.shield.feature.settings.SettingsSection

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

    // Trasa z Ochrony i wyszukiwarki: zakładki dolnego paska przełączamy, resztę otwieramy na wierzchu.
    val open: (Any) -> Unit = { route ->
        when (route) {
            is NetworkRoute -> navController.navigateToTopLevel(TopLevelDestination.NETWORK, route)
            is CallManagerRoute -> navController.navigateToTopLevel(TopLevelDestination.CALLS, route)
            else -> navController.navigate(route) { launchSingleTop = true }
        }
    }
    val openGuide = { navController.navigate(ScamGuideRoute) }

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

    val backdrop = rememberBackdrop()
    CompositionLocalProvider(LocalBarSpace provides floatingBarSpace()) {
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) { Box {
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            modifier = Modifier.fillMaxSize().then(if (showBottomBar) Modifier.backdropSource(backdrop) else Modifier),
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
                    onOpenGuard = { navController.navigate(CallGuardRoute) },
                    onOpenLog = { navController.navigateToTopLevel(TopLevelDestination.NETWORK, NetworkRoute(io.github.jack4b.shield.feature.network.NetworkTab.LOG.ordinal)) },
                    onScanQr = { navController.navigate(QrRoute) },
                    onOpenLinks = { navController.navigate(LinkShieldRoute) },
                    onOpenDiagnostics = { navController.navigate(DiagnosticsRoute) },
                    onOpenRules = { navController.navigateToTopLevel(TopLevelDestination.CALLS, CallManagerRoute(focusInput = true)) },
                    onCheckNumber = { navController.navigateToTopLevel(TopLevelDestination.CALLS, CallManagerRoute(number = it)) },
                    onCheckMessage = { navController.navigate(MessageShieldRoute(testText = it)) },
                    onOpenCallManager = { navController.navigateToTopLevel(TopLevelDestination.CALLS) },
                    onOpenNetwork = { navController.navigateToTopLevel(TopLevelDestination.NETWORK) },
                    onOpenTools = { navController.navigate(SecurityToolsRoute) },
                    onOpenWireGuard = { navController.navigate(WireGuardRoute) },
                    onOpenTroubleshoot = { navController.navigate(TroubleshootRoute()) },
                    onOpenPanic = { navController.navigate(PanicRoute) },
                    onOpenHardening = { navController.navigate(HardeningRoute) },
                    onOpenHelp = { navController.navigate(HelpRoute) },
                    onOpenTransfer = { navController.navigate(TransferRoute) },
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
                    onOpenScamGuide = openGuide,
                )
            }
            composable<RulesRoute> { RulesScreen(onBack = { navController.popBackStack() }) }
            composable<SettingsRoute> { ProtectionScreen(onOpen = open) }
            composable<SettingsSearchRoute> { SettingsSearchScreen(onBack = { navController.popBackStack() }, onOpen = open) }
            composable<SettingsSectionRoute> { entry ->
                val section = SettingsSection.entries.firstOrNull { it.name == entry.toRoute<SettingsSectionRoute>().section } ?: SettingsSection.SERVICES
                SettingsScreen(
                    section = section,
                    onBack = { navController.popBackStack() },
                    onOpenService = { navController.navigate(ServiceRoute(it.id)) },
                    onOpenSection = { navController.navigate(SettingsSectionRoute(it.name)) },
                    onScanQr = { navController.navigate(QrRoute) },
                    onOpenTransfer = { navController.navigate(TransferRoute) { launchSingleTop = true } },
                )
            }
            composable<TransferRoute> {
                io.github.jack4b.shield.feature.setup.TransferScreen(
                    onBack = { navController.popBackStack() },
                    onDone = { navController.navigateToTopLevel(TopLevelDestination.HOME) },
                    onOpenServices = { navController.navigate(SettingsSectionRoute(SettingsSection.SERVICES.name)) },
                    onOpenHttps = { navController.navigate(HttpsShieldRoute) },
                    onOpenGuard = { navController.navigate(CallGuardRoute) },
                    onOpenKeepAlive = { navController.navigate(KeepAliveRoute) },
                )
            }
            composable<KeepAliveRoute> { io.github.jack4b.shield.feature.setup.KeepAliveScreen(onBack = { navController.popBackStack() }) }
            composable<AdvancedRoute> { io.github.jack4b.shield.feature.settings.AdvancedScreen(onBack = { navController.popBackStack() }, onOpen = open) }
            composable<ScamGuideRoute> {
                io.github.jack4b.shield.feature.security.ScamGuideScreen(onBack = { navController.popBackStack() }, onOpen = open)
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
                    onOpenWireGuard = { navController.navigate(WireGuardRoute) },
                    onOpenHttps = { navController.navigate(HttpsShieldRoute) },
                    onOpenGuard = { navController.navigate(CallGuardRoute) },
                    onOpenKeepAlive = { navController.navigate(KeepAliveRoute) },
                )
            }
            composable<FamilyRoute> { io.github.jack4b.shield.feature.family.FamilyScreen(onBack = { navController.popBackStack() }) }
            composable<CallGuardRoute> { io.github.jack4b.shield.feature.guard.CallGuardScreen(onBack = { navController.popBackStack() }) }
            composable<AdblockRoute> {
                io.github.jack4b.shield.feature.adblock.AdblockScreen(
                    onBack = { navController.popBackStack() },
                    nav = io.github.jack4b.shield.feature.adblock.AdblockNav(
                        onOpenNetwork = { tab -> navController.navigateToTopLevel(TopLevelDestination.NETWORK, NetworkRoute(tab)) },
                        onOpenLists = { navController.navigate(AdblockListsRoute()) },
                        onOpenDomains = { navController.navigate(AdblockDomainsRoute) },
                        onOpenHttpsShield = { navController.navigate(HttpsShieldRoute) },
                        onOpenProtection = { navController.navigate(NetworkProtectionRoute) },
                        onOpenDns = { navController.navigate(DnsServerRoute) },
                        onOpenWireGuard = { navController.navigate(WireGuardRoute) },
                        onOpenBanking = { navController.navigate(BankingAppsRoute) },
                        onOpenFamily = { navController.navigate(AdblockFamilyRoute) },
                        onOpenSchedule = { navController.navigate(AdblockScheduleRoute) },
                        onOpenBackground = { navController.navigate(AdblockBackgroundRoute) },
                        onOpenTroubleshoot = { navController.navigate(TroubleshootRoute()) },
                    ),
                )
            }
            composable<AdblockDomainsRoute> { io.github.jack4b.shield.feature.adblock.AdblockDomainsScreen(onBack = { navController.popBackStack() }) }
            composable<NetworkProtectionRoute> { io.github.jack4b.shield.feature.adblock.NetworkProtectionScreen(onBack = { navController.popBackStack() }) }
            composable<DnsServerRoute> { io.github.jack4b.shield.feature.adblock.DnsServerScreen(onBack = { navController.popBackStack() }) }
            composable<WireGuardRoute> {
                io.github.jack4b.shield.feature.wireguard.WireGuardScreen(onBack = { navController.popBackStack() }, onOpenBanks = { navController.navigate(BankingAppsRoute) })
            }
            composable<AdblockBackgroundRoute> { io.github.jack4b.shield.feature.adblock.AdblockBackgroundScreen(onBack = { navController.popBackStack() }, onOpenKeepAlive = { navController.navigate(KeepAliveRoute) }) }
            composable<BankingAppsRoute> {
                io.github.jack4b.shield.feature.network.BankingAppsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenApp = { navController.navigate(NetworkAppRoute(it)) },
                )
            }
            composable<PrivacyReportRoute> {
                io.github.jack4b.shield.feature.network.PrivacyReportScreen(
                    onBack = { navController.popBackStack() },
                    onOpenApp = { navController.navigate(NetworkAppRoute(it)) },
                )
            }
            composable<TroubleshootRoute> { entry ->
                val name = entry.toRoute<TroubleshootRoute>().problem
                io.github.jack4b.shield.feature.troubleshoot.TroubleshootScreen(
                    initial = io.github.jack4b.shield.feature.troubleshoot.Problem.entries.firstOrNull { it.name == name },
                    onBack = { navController.popBackStack() },
                    nav = io.github.jack4b.shield.feature.troubleshoot.TroubleshootNav(
                        onOpenBanks = { navController.navigate(BankingAppsRoute) },
                        onOpenDns = { navController.navigate(DnsServerRoute) },
                        onOpenWireGuard = { navController.navigate(WireGuardRoute) },
                        onOpenLists = { navController.navigate(AdblockListsRoute()) },
                        onOpenHttps = { navController.navigate(HttpsShieldRoute) },
                        onOpenApps = { navController.navigateToTopLevel(TopLevelDestination.NETWORK, NetworkRoute(io.github.jack4b.shield.feature.network.NetworkTab.APPS.ordinal)) },
                        onOpenDiagnostics = { navController.navigate(DiagnosticsRoute) },
                    ),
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
                    onOpenTrackerRadar = { navController.navigate(TrackerRadarRoute) },
                    onOpenTroubleshoot = { navController.navigate(TroubleshootRoute()) },
                    onOpenReport = { navController.navigate(PrivacyReportRoute) },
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
                    onOpenFamily = { navController.navigate(FamilyRoute) },
                    onOpenScamGuide = openGuide,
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
                    onOpenScamGuide = openGuide,
                    onOpenFamily = { navController.navigate(FamilyRoute) },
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
                    onOpenScamGuide = openGuide,
                    onOpenFamily = { navController.navigate(FamilyRoute) },
                    onScreenshot = { navController.navigate(QrRoute) },
                )
            }
            composable<CallShieldRoute> {
                CallShieldScreen(
                    onBack = { navController.popBackStack() },
                    onOpenManager = { navController.navigateToTopLevel(TopLevelDestination.CALLS) },
                    onOpenRules = { navController.navigate(RulesRoute) },
                    onOpenHistory = { navController.navigateToTopLevel(TopLevelDestination.HISTORY) },
                    onOpenGuard = { navController.navigate(CallGuardRoute) },
                )
            }
            composable<LinkCheckRoute> { entry ->
                LinkCheckScreen(
                    initialUrl = entry.toRoute<LinkCheckRoute>().url,
                    onBack = { navController.popBackStack() },
                    onConfigureServices = { navController.navigate(SettingsSectionRoute(SettingsSection.SERVICES.name)) },
                    onOpenScamGuide = openGuide,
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
        if (showBottomBar) {
            ShieldBottomBar(
                isSelected = { top -> destination?.hierarchy?.any { it.hasRoute(top.route::class) } == true },
                onSelect = { navController.navigateToTopLevel(it) },
                backdrop = backdrop,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    } }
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
