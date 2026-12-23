package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.ui.screens.SettingsScreen
import com.example.splashskipper.ui.screens.SetupWizardScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Round 9 A: 6-step first-run setup wizard UI tests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h1600dp")
class SetupWizardUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf(
        LaunchableApp(packageName = "com.example.a", label = "应用A"),
        LaunchableApp(packageName = "com.example.b", label = "应用B")
    )

    private fun loadedAppList() = AppListState(
        initialLoading = false,
        refreshing = false,
        apps = apps,
        error = false
    )

    private fun acceptedSettings() = AppSettings(
        consentAccepted = true,
        consentVersion = 3,
        masterEnabled = true,
        setupCompleted = false,
        keepAliveNotificationEnabled = true,
        skipToastEnabled = true,
        accidentalJumpGuardEnabled = false
    )

    private fun selectedPreviewSettings(): AppSettings = acceptedSettings().copy(
        apps = mapOf(
            "com.example.a" to AppConfig(selected = true, autoClick = false),
            "com.example.b" to AppConfig(selected = true, autoClick = false)
        )
    )

    private fun baseState(settings: AppSettings = acceptedSettings()): UiState = UiState(
        settingsLoaded = true,
        settings = settings,
        serviceConnected = false,
        accessibilityEnabled = false,
        batteryOptimizationIgnored = false,
        notificationsGranted = true
    )

    private fun setWizard(
        state: MutableState<UiState>,
        appListState: AppListState = loadedAppList(),
        acceptResult: () -> Boolean = { true },
        onAccept: () -> Unit = {},
        onSelectAll: () -> Unit = {},
        onSetSelected: (String, Boolean) -> Unit = { _, _ -> },
        onSetAllAuto: (Boolean) -> Unit = {},
        onKeepAlive: (Boolean) -> Unit = {},
        onSkipToast: (Boolean) -> Unit = {},
        onGuard: (Boolean) -> Unit = {},
        onRefresh: () -> Unit = {},
        onOpenA11y: () -> Unit = {},
        onOpenAppInfo: () -> Unit = {},
        onOpenBattery: () -> Unit = {},
        onOpenAutoStart: () -> Unit = {},
        completeResult: () -> Boolean = { true },
        onComplete: () -> Unit = {},
        onFinished: () -> Unit = {}
    ) {
        rule.setContent {
            CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides TestBackOwner(rule.activity)) {
                MaterialTheme {
                    SetupWizardScreen(
                        uiState = state.value,
                        appListState = appListState,
                        onAcceptConsent = {
                            onAccept()
                            acceptResult()
                        },
                        onSelectAllAppsPreview = onSelectAll,
                        onSetAppSelected = onSetSelected,
                        onSetAllSelectedAutoClick = onSetAllAuto,
                        onSetKeepAliveNotification = onKeepAlive,
                        onSetSkipToast = onSkipToast,
                        onSetAccidentalJumpGuard = onGuard,
                        onRefreshSystemPermissions = onRefresh,
                        onOpenAccessibilitySettings = onOpenA11y,
                        onOpenAppInfo = onOpenAppInfo,
                        onOpenBatteryOptimizationSettings = onOpenBattery,
                        onOpenAutoStartSettings = onOpenAutoStart,
                        onComplete = {
                            onComplete()
                            completeResult()
                        },
                        onFinished = onFinished
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun waitForText(text: String) {
        rule.waitUntil(5_000L) {
            rule.onAllNodesWithText(text, substring = false).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForTag(tag: String) {
        rule.waitUntil(5_000L) {
            runCatching { rule.onNodeWithTag(tag).fetchSemanticsNode() }.isSuccess
        }
    }

    private fun clickStart() {
        rule.onNodeWithTag("setup_start").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("setup_step_label").assertIsDisplayed()
    }

    /** From the welcome step through consent and service (pre-accepted state) to step 3. */
    private fun advanceToStep3() {
        clickStart()
        assertEquals("第 2 / 6 步", stepLabel())
        rule.onNodeWithTag("setup_next").performClick()
        rule.waitForIdle()
        assertEquals("第 3 / 6 步", stepLabel())
        rule.onNodeWithTag("setup_next").performClick()
        rule.waitForIdle()
        assertEquals("第 4 / 6 步", stepLabel())
    }

    private fun advanceToStep4() {
        advanceToStep3()
        rule.onNodeWithTag("setup_next").performClick()
        rule.waitForIdle()
        assertEquals("第 5 / 6 步", stepLabel())
    }

    private fun advanceToDone() {
        advanceToStep4()
        rule.onNodeWithTag("setup_next").performClick()
        rule.waitForIdle()
        waitForText("一切就绪")
        assertEquals("第 6 / 6 步", stepLabel())
    }

    private fun stepLabel(): String {
        val node = rule.onNodeWithTag("setup_step_label").fetchSemanticsNode()
        return node.config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .joinToString("") { it.text }
    }

    // ------------------------------------------------------------------ step 1/2: welcome + consent

    @Test
    fun welcomeStepShowsBrandCopyProgressAndStartsWizard() {
        val state = mutableStateOf(baseState(AppSettings(consentAccepted = false, consentVersion = 0)))
        setWizard(state)

        rule.onNodeWithTag("setup_step_label").assertIsDisplayed()
        assertEquals("第 1 / 6 步", stepLabel())
        rule.onNodeWithText("清屏").assertIsDisplayed()
        rule.onNodeWithText("只需这一次设置，之后打开即用").assertIsDisplayed()
        rule.onNodeWithTag("setup_start").assertIsDisplayed().assertIsEnabled()

        clickStart()
        assertEquals("第 2 / 6 步", stepLabel())
        waitForText("用途说明与同意")
    }

    @Test
    fun consentStepRequiresCheckboxAndPersistsBeforeAdvancing() {
        val state = mutableStateOf(baseState(AppSettings(consentAccepted = false, consentVersion = 0)))
        var acceptCalls = 0
        setWizard(
            state = state,
            onAccept = { acceptCalls++ },
            acceptResult = {
                state.value = state.value.copy(
                    settings = state.value.settings.copy(
                        consentAccepted = true,
                        consentVersion = 3,
                        masterEnabled = true
                    )
                )
                true
            }
        )

        clickStart()
        waitForText("用途说明与同意")
        // Required text explaining the safe default is shown.
        rule.onNodeWithText("默认会把所有应用设为「仅识别」，确认无误后可一键切换为自动点击。", substring = true)
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("重大变更仍会通过应用更新说明告知", substring = true)
            .performScrollTo().assertIsDisplayed()
        // Disclosure sections are reused in full.
        rule.onNodeWithText("为什么需要无障碍服务").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("如何关闭服务与删除记录").performScrollTo().assertIsDisplayed()

        // Next stays disabled until the checkbox is ticked; no consent write occurs before that.
        rule.onNodeWithTag("setup_next").assertIsNotEnabled()
        rule.onNodeWithTag("setup_consent_checkbox").performScrollTo().assertIsOff().performClick()
        rule.onNodeWithTag("setup_consent_checkbox").assertIsOn()
        rule.onNodeWithTag("setup_next").assertIsEnabled().performClick()
        rule.waitForIdle()
        waitForText("开启无障碍服务")
        assertEquals("第 3 / 6 步", stepLabel())
        assertEquals(1, acceptCalls)
        assertTrue(state.value.settings.consentAccepted)

        // Back returns to the consent step with the persisted choice still checked.
        rule.onNodeWithTag("setup_back").performClick()
        rule.waitForIdle()
        assertEquals("第 2 / 6 步", stepLabel())
        rule.onNodeWithTag("setup_consent_checkbox").assertIsOn()
    }

    @Test
    fun consentWriteFailureStaysOnStepShowsRetryAndDoesNotAdvance() {
        val state = mutableStateOf(baseState(AppSettings(consentAccepted = false, consentVersion = 0)))
        var attempts = 0
        setWizard(
            state = state,
            onAccept = { attempts++ },
            acceptResult = { false }
        )
        clickStart()
        waitForText("用途说明与同意")
        rule.onNodeWithTag("setup_consent_checkbox").performScrollTo().performClick()
        rule.onNodeWithTag("setup_next").performClick()
        rule.waitForIdle()
        waitForText("保存失败，请重试")
        assertEquals(1, attempts)
        assertEquals("第 2 / 6 步", stepLabel())
        rule.onNodeWithTag("setup_consent_error").assertExists()
        rule.onNodeWithTag("setup_next").assertIsEnabled().performClick()
        rule.waitForIdle()
        rule.waitUntil(5_000L) { attempts == 2 }
        assertEquals("第 2 / 6 步", stepLabel())
    }

    @Test
    fun alreadyAcceptedRerunKeepsConsentCheckedAndAdvancesWithoutRewriting() {
        val state = mutableStateOf(baseState(acceptedSettings().copy(setupCompleted = false)))
        var acceptCalls = 0
        setWizard(state = state, onAccept = { acceptCalls++ })
        clickStart()
        waitForText("用途说明与同意")
        rule.onNodeWithTag("setup_consent_checkbox").performScrollTo().assertIsOn()
        rule.onNodeWithTag("setup_next").assertIsEnabled().performClick()
        rule.waitForIdle()
        waitForText("开启无障碍服务")
        assertEquals("第 3 / 6 步", stepLabel())
        assertEquals("already-effective consent is not rewritten", 0, acceptCalls)
    }

    // ------------------------------------------------------------------ step 3: accessibility service

    @Test
    fun serviceStepShowsStatusRestrictedGuideAndAllowsSkipOrHighlightWhenRunning() {
        val state = mutableStateOf(baseState())
        var openA11yCalls = 0
        setWizard(state = state, onOpenA11y = { openA11yCalls++ })
        clickStart()
        rule.onNodeWithTag("setup_next").performClick()
        rule.waitForIdle()
        waitForText("开启无障碍服务")
        assertEquals("第 3 / 6 步", stepLabel())

        rule.onNodeWithText("未授权").assertExists()
        rule.onNodeWithText("尚未在系统无障碍设置中开启“清屏”。").assertExists()
        rule.onNodeWithTag("setup_open_accessibility").assertExists().performClick()
        assertEquals(1, openA11yCalls)
        rule.onNodeWithText("Android 13+ 侧载安装：允许受限设置").assertExists()
        rule.onAllNodesWithText("打开本应用的应用信息页").fetchSemanticsNodes().let {
            assertTrue("service step exposes the app-info entry", it.isNotEmpty())
        }
        rule.onNodeWithText("也可以稍后再开启").assertExists()

        // Next is allowed even while the service is not enabled.
        rule.onNodeWithTag("setup_next").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals("第 4 / 6 步", stepLabel())

        // Returning while the service is connected shows running status.
        state.value = state.value.copy(accessibilityEnabled = true, serviceConnected = true)
        rule.waitForIdle()
        rule.onNodeWithTag("setup_back").performClick()
        rule.waitForIdle()
        assertEquals("第 3 / 6 步", stepLabel())
        waitForText("正在运行")
        rule.onNodeWithText("已开启，查看无障碍设置").assertExists()
        rule.onNodeWithTag("setup_next").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals("第 4 / 6 步", stepLabel())
    }

    // ------------------------------------------------------------------ step 4: apps + default mode

    @Test
    fun appsStepSelectsAllOrIndividualAppsCountsAndConfirmsAutoClickMode() {
        val state = mutableStateOf(baseState())
        val setAutoCalls = mutableListOf<Boolean>()
        var selectAllCalls = 0
        setWizard(
            state = state,
            onSelectAll = {
                selectAllCalls++
                state.value = state.value.copy(
                    settings = state.value.settings.copy(
                        apps = apps.associate { it.packageName to AppConfig(selected = true, autoClick = false) }
                    )
                )
            },
            onSetSelected = { pkg, selected ->
                val current = state.value.settings.apps.toMutableMap()
                current[pkg] = (current[pkg] ?: AppConfig()).copy(
                    selected = selected,
                    autoClick = if (selected) (current[pkg]?.autoClick ?: false) else false
                )
                state.value = state.value.copy(settings = state.value.settings.copy(apps = current))
            },
            onSetAllAuto = { auto ->
                setAutoCalls += auto
                val updated = state.value.settings.apps.mapValues { (_, cfg) ->
                    if (cfg.selected) cfg.copy(autoClick = auto) else cfg
                }
                state.value = state.value.copy(settings = state.value.settings.copy(apps = updated))
            }
        )
        advanceToStep3()

        rule.onNodeWithText("选择应用与默认模式").assertExists()
        rule.onNodeWithTag("setup_accept_all_apps").assertExists().performClick()
        rule.waitForIdle()
        assertEquals(1, selectAllCalls)
        waitForText("已选应用：2 个")
        rule.onNodeWithTag("setup_mode_hint").assertExists()
        rule.onNodeWithText("当前为仅识别（安全，先验证）：只记录不点击；确认无误后可随时切换为自动点击。").assertExists()

        // "我来选择" opens the embedded picker; rows toggle individual apps and the count updates.
        rule.onNodeWithTag("setup_choose_apps").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("setup_app_picker").assertExists()
        rule.onNodeWithTag("setup_app_row_com.example.b").performClick()
        rule.waitForIdle()
        waitForText("已选应用：1 个")
        rule.onNodeWithTag("setup_app_row_com.example.b").assertIsOff()
        rule.onNodeWithTag("setup_app_row_com.example.b").performClick()
        rule.waitForIdle()
        waitForText("已选应用：2 个")
        rule.onNodeWithTag("setup_app_row_com.example.b").assertIsOn()

        // Choosing 自动点击 opens the confirmation dialog with the exact copy; cancel keeps preview.
        rule.onNodeWithText("自动点击").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("开启自动点击？").assertIsDisplayed()
        rule.onNodeWithText(
            "开启后，打开应用出现跳过按钮时会自动点一下，每次打开最多点一次；只写「跳过」两字的按钮仍需先预览确认一次"
        ).assertIsDisplayed()
        rule.onNodeWithTag("setup_cancel_auto_click").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("开启自动点击？").assertDoesNotExist()
        assertTrue(setAutoCalls.isEmpty())
        rule.onNodeWithText("当前为仅识别（安全，先验证）：只记录不点击；确认无误后可随时切换为自动点击。").assertExists()

        // Confirm calls the atomic batch callback once and switches the summary hint.
        rule.onNodeWithText("自动点击").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("setup_confirm_auto_click").performClick()
        rule.waitForIdle()
        assertEquals(listOf(true), setAutoCalls)
        waitForText("当前为自动点击：每次启动最多点一次；只写「跳过」两字的按钮仍需先预览确认一次。")

        // Switching back to preview turns autoClick off for all selected apps.
        rule.onNodeWithText("仅识别（安全，先验证）").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf(true, false), setAutoCalls)
        waitForText("当前为仅识别（安全，先验证）：只记录不点击；确认无误后可随时切换为自动点击。")
        assertEquals(2, state.value.settings.selectedCount)
        assertTrue(state.value.settings.apps.values.none { it.autoClick })
    }

    @Test
    fun appsStepShowsHintWhenNoAppsSelectedAndDoesNotPromptModeChange() {
        val state = mutableStateOf(baseState())
        var autoCalls = 0
        setWizard(state = state, onSetAllAuto = { autoCalls++ })
        advanceToStep3()
        rule.onNodeWithText("已选应用：0 个").assertExists()
        rule.onNodeWithText("请先选择应用，再选择模式（默认「仅识别」）。").assertExists()
        rule.onNodeWithText("自动点击").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("开启自动点击？").assertDoesNotExist()
        assertEquals(0, autoCalls)
    }

    // ------------------------------------------------------------------ step 5: keep-alive + more options

    @Test
    fun keepAliveStepShowsStatusesActionsPermissionNoteAndCollapsibleMoreOptions() {
        val state = mutableStateOf(
            baseState(selectedPreviewSettings()).copy(
                notificationsGranted = false
            )
        )
        val keepAliveCalls = mutableListOf<Boolean>()
        val skipToastCalls = mutableListOf<Boolean>()
        val guardCalls = mutableListOf<Boolean>()
        var batteryCalls = 0
        var autoStartCalls = 0
        var refreshCalls = 0
        setWizard(
            state = state,
            onKeepAlive = { keepAliveCalls += it },
            onSkipToast = { checked ->
                skipToastCalls += checked
                state.value = state.value.copy(
                    settings = state.value.settings.copy(skipToastEnabled = checked)
                )
            },
            onGuard = { checked ->
                guardCalls += checked
                state.value = state.value.copy(
                    settings = state.value.settings.copy(accidentalJumpGuardEnabled = checked)
                )
            },
            onRefresh = { refreshCalls++ },
            onOpenBattery = { batteryCalls++ },
            onOpenAutoStart = { autoStartCalls++ }
        )
        advanceToStep4()

        rule.onNodeWithText("保活与通知（可跳过）").assertExists()
        rule.onNodeWithText("部分手机需在系统里允许自启动/后台运行", substring = true).assertExists()
        rule.onNodeWithText(
            "通知权限：未授权（拒绝后保活服务仍运行，但常驻通知不可见，不影响继续设置）"
        ).assertExists()
        rule.onNodeWithText("未忽略").assertExists()
        rule.onNodeWithText("无法可靠检测").assertExists()
        rule.onNodeWithTag("setup_keep_alive_switch").assertIsOn().performClick()
        rule.waitForIdle()
        assertEquals(listOf(false), keepAliveCalls)

        // Battery optimization and OEM auto-start buttons call their flows and refresh state.
        rule.onNodeWithTag("setup_battery_action").performScrollTo().performClick()
        rule.onNodeWithTag("setup_autostart_action").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, batteryCalls)
        assertEquals(1, autoStartCalls)
        assertEquals("battery action must refresh permission state", 1, refreshCalls)
        rule.onNodeWithText("设置为不限制").assertExists()
        rule.onNodeWithText("去设置").assertExists()

        // More options starts collapsed: toast default on, accidental guard default off.
        rule.onNodeWithText("跳过提示（Toast，默认开）").assertDoesNotExist()
        rule.onNodeWithText("误触保护（实验，默认关）").assertDoesNotExist()
        rule.onNodeWithText("更多选项").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("setup_skip_toast_switch").performScrollTo().assertIsOn().performClick()
        rule.waitForIdle()
        assertEquals(listOf(false), skipToastCalls)
        rule.onNodeWithTag("setup_skip_toast_switch").assertIsOff()
        rule.onNodeWithTag("setup_accidental_guard_switch").performScrollTo().assertIsOff().performClick()
        rule.waitForIdle()
        assertEquals(listOf(true), guardCalls)
        rule.onNodeWithTag("setup_accidental_guard_switch").assertIsOn()
        rule.onNodeWithText("快捷设置磁贴", substring = true).performScrollTo().assertExists()

        // Skipping is allowed: next goes straight to the done summary.
        rule.onNodeWithTag("setup_next").assertIsEnabled().performClick()
        rule.waitForIdle()
        waitForText("一切就绪")
        assertEquals("第 6 / 6 步", stepLabel())
    }

    // ------------------------------------------------------------------ step 6: done

    @Test
    fun doneStepShowsMascotSummaryPendingServiceAndFinishesOnlyAfterPersist() {
        val state = mutableStateOf(baseState(selectedPreviewSettings()))
        var openA11yCalls = 0
        val sequence = mutableListOf<String>()
        setWizard(
            state = state,
            onOpenA11y = { openA11yCalls++ },
            onComplete = { sequence += "complete" },
            onFinished = { sequence += "finished" }
        )
        advanceToDone()

        rule.onNodeWithText("一切就绪").assertIsDisplayed()
        rule.onNodeWithTag("setup_done_mascot").assertExists()
        rule.onNodeWithText("已选应用").assertExists()
        rule.onNodeWithText("2 个").assertExists()
        rule.onNodeWithText("仅识别（安全，先验证）").assertExists()
        rule.onNodeWithText("未开启").assertExists()
        rule.onNodeWithText("常驻通知已开启 · 电池优化未忽略（可选）").assertExists()
        rule.onNodeWithTag("setup_done_pending").assertExists()
        rule.onNodeWithText("无障碍服务尚未开启").assertExists()
        rule.onNodeWithTag("setup_done_open_service").assertExists().performClick()
        assertEquals(1, openA11yCalls)

        rule.onNodeWithTag("setup_next").assertIsDisplayed().assertIsEnabled().performClick()
        rule.waitUntil(5_000L) { sequence == listOf("complete", "finished") }
        assertEquals(listOf("complete", "finished"), sequence)
    }

    @Test
    fun doneStepCompleteFailureShowsRetryAndStaysOnSummary() {
        val state = mutableStateOf(
            baseState(
                selectedPreviewSettings().copy(
                    apps = mapOf("com.example.a" to AppConfig(selected = true, autoClick = true))
                )
            ).copy(accessibilityEnabled = true, serviceConnected = true)
        )
        var completeCalls = 0
        var finishedCalls = 0
        var allowPersist = false
        setWizard(
            state = state,
            completeResult = {
                completeCalls++
                allowPersist
            },
            onFinished = { finishedCalls++ }
        )
        advanceToDone()

        // Running service + selected apps => no pending card, auto mode summary, no error yet.
        rule.onNodeWithTag("setup_done_pending").assertDoesNotExist()
        rule.onNodeWithText("正在运行").assertExists()
        rule.onNodeWithText("自动点击（弱文案仍需先预览确认）").assertExists()
        rule.onNodeWithText("开始使用").assertExists()

        rule.onNodeWithTag("setup_next").performClick()
        rule.waitForIdle()
        waitForText("保存失败，请重试")
        assertEquals(1, completeCalls)
        assertEquals(0, finishedCalls)
        assertEquals("第 6 / 6 步", stepLabel())
        rule.onNodeWithTag("setup_complete_error").assertExists()

        // Retry after persistence succeeds finishes the wizard.
        allowPersist = true
        rule.onNodeWithTag("setup_next").assertIsEnabled().performClick()
        rule.waitUntil(5_000L) { finishedCalls == 1 }
        assertEquals(2, completeCalls)
        assertEquals(1, finishedCalls)
    }

    @Test
    fun doneStepWithSelectedNoneAndKeepAliveOffListsBothPendingNeutrally() {
        val settings = acceptedSettings().copy(
            keepAliveNotificationEnabled = false,
            apps = emptyMap()
        )
        val state = mutableStateOf(baseState(settings))
        setWizard(state = state)
        advanceToDone()
        rule.onNodeWithTag("setup_done_pending").assertExists()
        rule.onNodeWithText("无障碍服务尚未开启").assertExists()
        rule.onNodeWithText("尚未选择应用").assertExists()
        rule.onNodeWithText("未选择应用（可稍后在「应用」页选择）").assertExists()
        rule.onNodeWithText("常驻通知已关闭").assertExists()
    }

    // ------------------------------------------------------------------ settings rerun entry

    @Test
    fun settingsAboutCardHasRerunSetupWizardButton() {
        var rerunCalls = 0
        rule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = baseState(),
                    onOpenDisclosure = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfo = {},
                    onDisableService = { false },
                    onWithdrawConsent = { WithdrawResult(false, false) },
                    onClearRecords = {},
                    onShowSnackbar = {},
                    onToggleSkipToast = {},
                    onRerunSetupWizard = { rerunCalls++ }
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("关于清屏").performScrollTo().assertExists()
        rule.onNodeWithTag("rerun_setup_wizard").performScrollTo().assertExists().performClick()
        rule.waitForIdle()
        assertEquals(1, rerunCalls)
        rule.onNodeWithText("重新走一遍首次设置流程；会保留现有应用选择、模式和其他设置，不会清空白名单。", substring = true)
            .assertExists()
    }

    private class TestBackOwner(private val activity: ComponentActivity) : OnBackPressedDispatcherOwner {
        override val lifecycle: Lifecycle get() = activity.lifecycle
        override val onBackPressedDispatcher: OnBackPressedDispatcher get() = activity.onBackPressedDispatcher
    }
}
