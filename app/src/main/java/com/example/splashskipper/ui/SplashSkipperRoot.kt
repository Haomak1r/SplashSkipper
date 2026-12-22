package com.example.splashskipper.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.splashskipper.BuildConfig
import com.example.splashskipper.di.AppContainer
import com.example.splashskipper.ui.screens.AppsScreen
import com.example.splashskipper.ui.screens.DisclosureScreen
import com.example.splashskipper.ui.screens.HomeScreen
import com.example.splashskipper.ui.screens.RecordsScreen
import com.example.splashskipper.ui.screens.ServiceSetupScreen
import com.example.splashskipper.ui.screens.SettingsScreen
import com.example.splashskipper.ui.screens.WelcomeScreen

object Routes {
    const val WELCOME = "welcome"
    const val DISCLOSURE = "disclosure"
    const val SERVICE_SETUP = "service_setup"
    const val MAIN_HOME = "main_home"
    const val MAIN_APPS = "main_apps"
}

private enum class MainTab { HOME, APPS, RECORDS, SETTINGS }

@Composable
fun SplashSkipperRoot(container: AppContainer) {
    val vm: AppViewModel = viewModel(factory = AppViewModel.factory(container))
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val appListState by vm.appList.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val navController = rememberNavController()

    var startRoute by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(uiState.settingsLoaded) {
        if (uiState.settingsLoaded && startRoute == null) {
            startRoute = when {
                uiState.settings.consentAccepted && !uiState.settings.serviceSetupAcknowledged -> Routes.SERVICE_SETUP
                uiState.settings.consentAccepted -> Routes.MAIN_HOME
                uiState.settings.onboardingDismissed -> Routes.MAIN_HOME
                else -> Routes.WELCOME
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshAccessibilityEnabled(context)
    }

    val appLabels = remember(appListState.apps) {
        appListState.apps.associate { it.packageName to it.label }
    }

    val start = startRoute
    if (start == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    NavHost(navController = navController, startDestination = start) {
        composable(Routes.WELCOME) {
            WelcomeScreen(
                onStart = { navController.navigate(Routes.DISCLOSURE) },
                onSkip = {
                    vm.dismissOnboarding()
                    navController.navigateAndClear(Routes.MAIN_HOME)
                }
            )
        }
        composable(Routes.DISCLOSURE) {
            DisclosureScreen(
                onAgreeAndOpen = {
                    vm.acceptConsent()
                    SystemSettingsNavigator.openAccessibilitySettings(context)
                    navController.navigate(Routes.SERVICE_SETUP) {
                        launchSingleTop = true
                    }
                },
                onNotNow = {
                    vm.dismissOnboarding()
                    navController.navigateAndClear(Routes.MAIN_HOME)
                },
                onBack = if (navController.previousBackStackEntry != null) {
                    { navController.popBackStack() }
                } else null
            )
        }
        composable(Routes.SERVICE_SETUP) {
            ServiceSetupScreen(
                uiState = uiState,
                onOpenAccessibilitySettings = { SystemSettingsNavigator.openAccessibilitySettings(context) },
                onOpenAppDetails = { SystemSettingsNavigator.openAppDetails(context) },
                onOpenDisclosure = { navController.navigate(Routes.DISCLOSURE) },
                onContinue = { goToApps ->
                    vm.acknowledgeServiceSetup()
                    navController.navigateAndClear(if (goToApps) Routes.MAIN_APPS else Routes.MAIN_HOME)
                }
            )
        }
        composable(Routes.MAIN_HOME) {
            MainScaffold(
                uiState = uiState,
                appListState = appListState,
                appLabels = appLabels,
                initialTab = MainTab.HOME,
                vm = vm,
                context = context,
                onOpenDisclosure = { navController.navigate(Routes.DISCLOSURE) },
                onOpenAccessibilitySettings = { SystemSettingsNavigator.openAccessibilitySettings(context) },
                onOpenAppDetails = { SystemSettingsNavigator.openAppDetails(context) }
            )
        }
        composable(Routes.MAIN_APPS) {
            MainScaffold(
                uiState = uiState,
                appListState = appListState,
                appLabels = appLabels,
                initialTab = MainTab.APPS,
                vm = vm,
                context = context,
                onOpenDisclosure = { navController.navigate(Routes.DISCLOSURE) },
                onOpenAccessibilitySettings = { SystemSettingsNavigator.openAccessibilitySettings(context) },
                onOpenAppDetails = { SystemSettingsNavigator.openAppDetails(context) }
            )
        }
    }
}

private fun NavHostController.navigateAndClear(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { inclusive = true }
        launchSingleTop = true
    }
}

@Composable
private fun MainScaffold(
    uiState: UiState,
    appListState: AppListState,
    appLabels: Map<String, String>,
    initialTab: MainTab,
    vm: AppViewModel,
    context: Context,
    onOpenDisclosure: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetails: () -> Unit
) {
    // Save the tab as a String so rememberSaveable never has to serialize an enum.
    var tabKey by rememberSaveable { mutableStateOf(initialTab.name) }
    val tab = remember(tabKey) { MainTab.valueOf(tabKey) }
    fun selectTab(target: MainTab) { tabKey = target.name }
    val openFixture: (() -> Unit)? = if (BuildConfig.DEBUG) {
        { runCatching { context.startActivity(vm.debugFixtureIntent()) } }
    } else null

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == MainTab.HOME,
                    onClick = { selectTab(MainTab.HOME) },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("首页") }
                )
                NavigationBarItem(
                    selected = tab == MainTab.APPS,
                    onClick = { selectTab(MainTab.APPS) },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text("应用") }
                )
                NavigationBarItem(
                    selected = tab == MainTab.RECORDS,
                    onClick = { selectTab(MainTab.RECORDS) },
                    icon = { Icon(Icons.Default.Info, contentDescription = null) },
                    label = { Text("记录") }
                )
                NavigationBarItem(
                    selected = tab == MainTab.SETTINGS,
                    onClick = { selectTab(MainTab.SETTINGS) },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("设置") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                MainTab.HOME -> HomeScreen(
                    uiState = uiState,
                    appLabels = appLabels,
                    onOpenDisclosure = onOpenDisclosure,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onToggleMaster = { vm.setMasterEnabled(it) },
                    onOpenApps = { selectTab(MainTab.APPS) },
                    onOpenRecords = { selectTab(MainTab.RECORDS) },
                    onOpenSettings = { selectTab(MainTab.SETTINGS) }
                )
                MainTab.APPS -> AppsScreen(
                    appListState = appListState,
                    settings = uiState.settings,
                    onRefresh = { vm.refreshAppList() },
                    onToggleSelected = { pkg, selected -> vm.setAppSelected(pkg, selected) },
                    onSetAutoClick = { pkg, auto -> vm.setAppAutoClick(pkg, auto) },
                    onClearAll = { vm.clearAllSelections() },
                    onOpenDebugFixture = openFixture
                )
                MainTab.RECORDS -> RecordsScreen(
                    records = uiState.records,
                    appLabels = appLabels,
                    onClearRecords = { vm.clearRecords() }
                )
                MainTab.SETTINGS -> SettingsScreen(
                    uiState = uiState,
                    onOpenDisclosure = onOpenDisclosure,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenAppDetails = onOpenAppDetails,
                    onDisableService = { vm.disableAccessibilityService() },
                    onWithdrawConsent = { vm.withdrawConsentAndDisableService() },
                    onClearRecords = { vm.clearRecords() },
                    onOpenDebugFixture = openFixture
                )
            }
        }
    }
}
