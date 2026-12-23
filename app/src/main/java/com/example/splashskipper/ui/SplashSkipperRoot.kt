package com.example.splashskipper.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.splashskipper.BuildConfig
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.SettingsBackupData
import com.example.splashskipper.di.AppContainer
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.screens.AppsScreen
import com.example.splashskipper.ui.screens.DisclosureMode
import com.example.splashskipper.ui.screens.DisclosureScreen
import com.example.splashskipper.ui.screens.HomeScreen
import com.example.splashskipper.ui.screens.RecordsScreen
import com.example.splashskipper.ui.screens.ServiceSetupScreen
import com.example.splashskipper.ui.screens.SetupWizardScreen
import com.example.splashskipper.ui.screens.SettingsScreen
import com.example.splashskipper.ui.screens.StatsScreen
import com.example.splashskipper.ui.screens.WelcomeScreen
import kotlinx.coroutines.launch

object Routes {
    const val SETUP = "setup"
    const val WELCOME = "welcome"
    const val DISCLOSURE_CONSENT = "disclosure_consent"
    const val DISCLOSURE_REVIEW = "disclosure_review"
    const val SERVICE_SETUP = "service_setup"
    const val MAIN_HOME = "main_home"
    const val MAIN_APPS = "main_apps"
}

private enum class MainTab { HOME, APPS, STATS, RECORDS, SETTINGS }

@Composable
fun SplashSkipperRoot(container: AppContainer) {
    val vm: AppViewModel = viewModel(factory = AppViewModel.factory(container))
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val appListState by vm.appList.collectAsStateWithLifecycle()
    val pendingImport by vm.pendingImport.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val showSnackbar: (SnackbarMessage) -> Unit = remember(snackbarHostState, scope) {
        { message ->
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = message.text,
                    actionLabel = message.actionLabel,
                    duration = if (message.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed) message.onAction?.invoke()
            }
        }
    }

    LaunchedEffect(Unit) {
        vm.uiMessages.collect { text -> showSnackbar(SnackbarMessage(text)) }
    }

    var startRoute by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(uiState.settingsLoaded) {
        if (uiState.settingsLoaded && startRoute == null) {
            // New users always start in the 6-step wizard. Legacy users who already completed the
            // old onboarding are migrated to setupCompleted = true by SettingsRepository, so they
            // open straight to the home screen. The legacy welcome/disclosure/service routes stay
            // registered below for "re-view disclosure" and similar entries.
            startRoute = setupStartRoute(uiState.settings.setupCompleted)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshAccessibilityEnabled(context)
        vm.refreshAppList()
        vm.refreshSystemPermissions(context)
    }

    val openAccessibilitySettings: () -> Unit = {
        handleNavResult(SystemSettingsNavigator.openAccessibilitySettings(context), showSnackbar)
    }
    val openAppInfo: () -> Unit = {
        val opened = runCatching { SystemSettingsNavigator.openAppInfo(context) }.getOrDefault(false)
        if (!opened) {
            showSnackbar(
                SnackbarMessage(
                    "无法打开应用信息页，请手动打开：设置 → 应用 → 查看全部应用 → 清屏"
                )
            )
        }
    }
    // Consented users review the disclosure read-only; everyone else goes through re-consent.
    val openBatteryOptimizationSettings: () -> Unit = {
        val opened = SystemSettingsNavigator.requestIgnoreBatteryOptimizations(context)
        if (!opened) {
            showSnackbar(SnackbarMessage("无法打开电池优化设置，请在系统设置中手动将清屏设为不限制"))
        }
    }
    val openAutoStartSettings: () -> Unit = {
        val opened = SystemSettingsNavigator.openAutoStartSettings(context)
        if (!opened) {
            showSnackbar(SnackbarMessage("无法打开自启动管理，请在本应用的应用信息页中手动允许后台运行"))
        }
    }
    // Re-running the wizard keeps all existing settings (whitelist, modes, keep-alive, ...) and
    // only flips setupCompleted back to false so the get-started route shows the wizard again.
    val rerunSetupWizard: () -> Unit = {
        scope.launch {
            if (vm.setSetupCompleted(false)) {
                navController.navigate(Routes.SETUP) { launchSingleTop = true }
            } else {
                showSnackbar(SnackbarMessage("保存失败，请重试"))
            }
        }
    }
    val openDisclosure: () -> Unit = {
        val route = if (uiState.settings.consentAccepted) Routes.DISCLOSURE_REVIEW else Routes.DISCLOSURE_CONSENT
        navController.navigate(route) { launchSingleTop = true }
    }
    val agreeAndOpen: suspend () -> Boolean = {
        val ok = vm.acceptConsent()
        if (ok) {
            handleNavResult(SystemSettingsNavigator.openAccessibilitySettings(context), showSnackbar)
            navController.navigate(Routes.SERVICE_SETUP) { launchSingleTop = true }
        }
        ok
    }

    val appLabels = remember(appListState.apps) {
        appListState.apps.associate { it.packageName to it.label }
    }

    val start = startRoute
    // Also wait for the first settings snapshot after process restore: a saved startRoute must
    // not render pages with default (not-yet-loaded) settings for a frame.
    if (start == null || !uiState.settingsLoaded) {
        ScreenBackground {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "正在准备…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val onMainRoute = currentRoute == Routes.MAIN_HOME || currentRoute == Routes.MAIN_APPS

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(navController = navController, startDestination = start) {
            composable(Routes.SETUP) {
                SetupWizardScreen(
                    uiState = uiState,
                    appListState = appListState,
                    onAcceptConsent = { vm.acceptConsent() },
                    onSelectAllAppsPreview = { vm.selectAllAppsForPreview() },
                    onSetAppSelected = { pkg, selected -> vm.setAppSelected(pkg, selected) },
                    onSetAllSelectedAutoClick = { auto -> vm.setAllSelectedAutoClick(auto) },
                    onSetKeepAliveNotification = { vm.setKeepAliveNotificationEnabled(it) },
                    onSetSkipToast = { vm.setSkipToastEnabled(it) },
                    onSetAccidentalJumpGuard = { vm.setAccidentalJumpGuardEnabled(it) },
                    onRefreshSystemPermissions = { vm.refreshSystemPermissions(context) },
                    onOpenAccessibilitySettings = openAccessibilitySettings,
                    onOpenAppInfo = openAppInfo,
                    onOpenBatteryOptimizationSettings = openBatteryOptimizationSettings,
                    onOpenAutoStartSettings = openAutoStartSettings,
                    onComplete = { vm.setSetupCompleted(true) },
                    onFinished = { navController.navigateAndClear(Routes.MAIN_HOME) }
                )
            }
            composable(Routes.WELCOME) {
                WelcomeScreen(
                    onStart = { navController.navigate(Routes.DISCLOSURE_CONSENT) },
                    onSkip = {
                        vm.dismissOnboarding()
                        navController.navigateAndClear(Routes.MAIN_HOME)
                    }
                )
            }
            composable(Routes.DISCLOSURE_CONSENT) {
                DisclosureScreen(
                    mode = DisclosureMode.CONSENT,
                    onAgreeAndOpen = agreeAndOpen,
                    onNotNow = {
                        vm.dismissOnboarding()
                        navController.navigateAndClear(Routes.MAIN_HOME)
                    },
                    onClose = { navController.popBackStack() },
                    onBack = if (navController.previousBackStackEntry != null) {
                        { navController.popBackStack() }
                    } else null
                )
            }
            composable(Routes.DISCLOSURE_REVIEW) {
                DisclosureScreen(
                    mode = DisclosureMode.REVIEW,
                    onAgreeAndOpen = { true },
                    onNotNow = { navController.popBackStack() },
                    onClose = { navController.popBackStack() },
                    onBack = if (navController.previousBackStackEntry != null) {
                        { navController.popBackStack() }
                    } else null
                )
            }
            composable(Routes.SERVICE_SETUP) {
                ServiceSetupScreen(
                    uiState = uiState,
                    onOpenAccessibilitySettings = openAccessibilitySettings,
                    onOpenAppInfo = openAppInfo,
                    onOpenDisclosure = openDisclosure,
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
                    iconLoader = vm.iconLoader,
                    initialTab = MainTab.HOME,
                    vm = vm,
                    context = context,
                    snackbarHostState = snackbarHostState,
                    showSnackbar = showSnackbar,
                    pendingImport = pendingImport,
                    onOpenDisclosure = openDisclosure,
                    onOpenAccessibilitySettings = openAccessibilitySettings,
                    onOpenAppInfo = openAppInfo,
                    onOpenBatteryOptimizationSettings = openBatteryOptimizationSettings,
                    onOpenAutoStartSettings = openAutoStartSettings,
                    onRerunSetupWizard = rerunSetupWizard
                )
            }
            composable(Routes.MAIN_APPS) {
                MainScaffold(
                    uiState = uiState,
                    appListState = appListState,
                    appLabels = appLabels,
                    iconLoader = vm.iconLoader,
                    initialTab = MainTab.APPS,
                    vm = vm,
                    context = context,
                    snackbarHostState = snackbarHostState,
                    showSnackbar = showSnackbar,
                    pendingImport = pendingImport,
                    onOpenDisclosure = openDisclosure,
                    onOpenAccessibilitySettings = openAccessibilitySettings,
                    onOpenAppInfo = openAppInfo,
                    onOpenBatteryOptimizationSettings = openBatteryOptimizationSettings,
                    onOpenAutoStartSettings = openAutoStartSettings,
                    onRerunSetupWizard = rerunSetupWizard
                )
            }
        }
        // The main tabs host snackbars inside their Scaffold (above the bottom bar); onboarding /
        // disclosure routes use this overlay host so navigator failures can still be shown (F7).
        if (!onMainRoute) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp)
            )
        }
    }
}

private fun handleNavResult(result: SettingsNavResult, showSnackbar: (SnackbarMessage) -> Unit) {
    when (result) {
        SettingsNavResult.OPENED_ACCESSIBILITY -> Unit
        SettingsNavResult.OPENED_GENERAL_SETTINGS ->
            showSnackbar(SnackbarMessage("已打开设置，请进入「无障碍」"))
        SettingsNavResult.FAILED ->
            showSnackbar(SnackbarMessage("无法打开系统设置，请手动打开：设置 → 无障碍"))
    }
}

/**
 * Clears the whole back stack including the start destination (popUpTo(0) with inclusive). This
 * fixes the old failure where the original startDestination id was already gone and the stack was
 * not cleared, letting system Back reveal the disclosure page again (F6).
 */
internal fun NavHostController.navigateAndClear(route: String) {
    navigate(route) {
        popUpTo(0) { inclusive = true }
        launchSingleTop = true
    }
}

@Composable
private fun MainScaffold(
    uiState: UiState,
    appListState: AppListState,
    appLabels: Map<String, String>,
    iconLoader: AppIconLoader,
    initialTab: MainTab,
    vm: AppViewModel,
    context: Context,
    snackbarHostState: SnackbarHostState,
    showSnackbar: (SnackbarMessage) -> Unit,
    pendingImport: SettingsBackupData?,
    onOpenDisclosure: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onOpenAutoStartSettings: () -> Unit,
    onRerunSetupWizard: () -> Unit
) {
    // Save each tab's scroll/list state so switching tabs feels instant and keeps position.
    val tabStateHolder = rememberSaveableStateHolder()
    var tabKey by rememberSaveable { mutableStateOf(initialTab.name) }
    val tab = remember(tabKey) { MainTab.valueOf(tabKey) }
    fun selectTab(target: MainTab) { tabKey = target.name }

    val openFixture: (() -> Unit)? = if (BuildConfig.DEBUG) {
        { runCatching { context.startActivity(vm.debugFixtureIntent()) } }
    } else null

    // Set by a WEAK_TEXT_SEEN record's "去设置": switches to the Apps tab and opens that app's
    // "更多选项" overlay once the list is available.
    var openOptionsPackage by rememberSaveable { mutableStateOf<String?>(null) }
    val scheme = MaterialTheme.colorScheme
    val navColors = NavigationBarItemDefaults.colors(
        selectedIconColor = scheme.primary,
        selectedTextColor = scheme.primary,
        indicatorColor = scheme.primaryContainer,
        unselectedIconColor = scheme.onSurfaceVariant,
        unselectedTextColor = scheme.onSurfaceVariant
    )

    Scaffold(
        containerColor = scheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                NavigationBar(
                    containerColor = scheme.surface,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = tab == MainTab.HOME,
                        onClick = { selectTab(MainTab.HOME) },
                        icon = { Icon(Icons.Default.Home, contentDescription = null) },
                        label = { Text("首页") },
                        colors = navColors
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.APPS,
                        onClick = { selectTab(MainTab.APPS) },
                        icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                        label = { Text("应用") },
                        colors = navColors
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.STATS,
                        onClick = { selectTab(MainTab.STATS) },
                        icon = { Icon(Icons.Default.Star, contentDescription = null) },
                        label = { Text("统计") },
                        colors = navColors
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.RECORDS,
                        onClick = { selectTab(MainTab.RECORDS) },
                        icon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                        label = { Text("记录") },
                        colors = navColors
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.SETTINGS,
                        onClick = { selectTab(MainTab.SETTINGS) },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("设置") },
                        colors = navColors
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            tabStateHolder.SaveableStateProvider(tabKey) {
                when (tab) {
                    MainTab.HOME -> HomeScreen(
                        uiState = uiState,
                        appLabels = appLabels,
                        onOpenDisclosure = onOpenDisclosure,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        onToggleMaster = { vm.setMasterEnabled(it) },
                        onOpenApps = { selectTab(MainTab.APPS) },
                        onOpenRecords = { selectTab(MainTab.RECORDS) }
                    )
                    MainTab.APPS -> AppsScreen(
                        appListState = appListState,
                        settings = uiState.settings,
                        unsupportedPackages = uiState.unsupportedPackages,
                        lastRecords = uiState.lastRecords,
                        iconLoader = iconLoader,
                        onRefresh = { vm.refreshAppList() },
                        onToggleSelected = { pkg, selected -> vm.setAppSelected(pkg, selected) },
                        onSetAutoClick = { pkg, auto -> vm.setAppAutoClick(pkg, auto) },
                        onClearAll = { vm.clearAllSelections() },
                        onAddCustomText = { pkg, text -> vm.addAppCustomText(pkg, text) },
                        onRemoveCustomText = { pkg, text -> vm.removeAppCustomText(pkg, text) },
                        onSelectAllPreview = { vm.selectAllAppsForPreview() },
                        onDisableAllAutoClick = { vm.disableAllAutoClick() },
                        onSetAllowWeakText = { pkg, allow -> vm.setAppAllowWeakText(pkg, allow) },
                        onOpenDebugFixture = openFixture,
                        openOptionsPackage = openOptionsPackage,
                        onOpenOptionsHandled = { openOptionsPackage = null }
                    )
                    MainTab.STATS -> StatsScreen(
                        uiState = uiState,
                        appListState = appListState,
                        iconLoader = iconLoader
                    )
                    MainTab.RECORDS -> RecordsScreen(
                        records = uiState.records,
                        appLabels = appLabels,
                        onClearRecords = { vm.clearRecords() },
                        onGoToApps = { selectTab(MainTab.APPS) },
                        onExportRecords = { uri -> vm.exportRecordsCsv(uri) },
                        onOpenWeakTextSettings = { pkg ->
                            openOptionsPackage = pkg
                            selectTab(MainTab.APPS)
                        }
                    )
                    MainTab.SETTINGS -> SettingsScreen(
                        uiState = uiState,
                        onOpenDisclosure = onOpenDisclosure,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        onOpenAppInfo = onOpenAppInfo,
                        onDisableService = { vm.disableAccessibilityService() },
                        onWithdrawConsent = { vm.withdrawConsentAndDisableService() },
                        onClearRecords = { vm.clearRecords() },
                        onShowSnackbar = showSnackbar,
                        onToggleSkipToast = { vm.setSkipToastEnabled(it) },
                        onToggleKeepAliveNotification = { vm.setKeepAliveNotificationEnabled(it) },
                        onToggleAccidentalJumpGuard = { vm.setAccidentalJumpGuardEnabled(it) },
                        onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
                        onOpenAutoStartSettings = onOpenAutoStartSettings,
                        onRerunSetupWizard = onRerunSetupWizard,
                        onOpenDebugFixture = openFixture,
                        pendingImport = pendingImport,
                        onExportSettings = { uri -> vm.exportSettings(uri) },
                        onImportSettings = { uri -> vm.importSettingsFromUri(uri) },
                        onConfirmImport = { vm.confirmPendingImport() },
                        onCancelImport = { vm.cancelPendingImport() }
                    )
                }
            }
        }
    }
}
