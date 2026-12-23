package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.ui.screens.SettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Round 8 C/D: 开机自启与保活 checklist + 误触保护 switch in Settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp")
class KeepAliveSettingsUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun baseState(): UiState = UiState(
        settingsLoaded = true,
        settings = AppSettings(
            consentAccepted = true,
            consentVersion = 3,
            masterEnabled = true,
            keepAliveNotificationEnabled = true,
            accidentalJumpGuardEnabled = false
        ),
        batteryOptimizationIgnored = false,
        notificationsGranted = true
    )

    @Test
    fun keepAliveChecklistShowsStatusesAndInvokesCallbacks() {
        val state = mutableStateOf(baseState())
        val keepAliveCalls = mutableListOf<Boolean>()
        var batteryCalls = 0
        var autoStartCalls = 0
        rule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = state.value,
                    onOpenDisclosure = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfo = {},
                    onDisableService = { false },
                    onWithdrawConsent = { WithdrawResult(false, false) },
                    onClearRecords = {},
                    onShowSnackbar = {},
                    onToggleSkipToast = {},
                    onToggleKeepAliveNotification = { checked ->
                        keepAliveCalls += checked
                        state.value = state.value.copy(
                            settings = state.value.settings.copy(keepAliveNotificationEnabled = checked)
                        )
                    },
                    onOpenBatteryOptimizationSettings = { batteryCalls++ },
                    onOpenAutoStartSettings = { autoStartCalls++ }
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("开机自启与保活").performScrollTo().assertExists()
        rule.onNodeWithText("常驻通知与保活（推荐）").assertExists()
        rule.onNodeWithText("电池优化").assertExists()
        rule.onNodeWithText("未忽略").assertExists()
        rule.onNodeWithText("自启动管理（小米/华为/荣耀/OPPO/vivo/三星等）").assertExists()
        rule.onNodeWithText("无法可靠检测").assertExists()
        rule.onNodeWithText("请在系统里允许清屏自启动、后台运行，并在最近任务中锁定清屏。").assertExists()
        rule.onNodeWithText("无障碍服务由系统在开机后自动重新连接，清屏会在开机后同时恢复常驻通知以确保尽快工作。").assertExists()

        // Whole-row switch toggles the keep-alive notification preference.
        rule.onNodeWithTag("keep_alive_switch").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf(false), keepAliveCalls)

        // Battery optimization and OEM auto-start buttons trigger the navigator callbacks.
        rule.onNodeWithTag("keepalive_check_battery_action").performScrollTo().performClick()
        rule.onNodeWithTag("keepalive_check_autostart_action").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, batteryCalls)
        assertEquals(1, autoStartCalls)
    }

    @Test
    fun batteryIgnoredAndNotificationDeniedStatusesAreShown() {
        val state = baseState().copy(
            batteryOptimizationIgnored = true,
            notificationsGranted = false
        )
        rule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = state,
                    onOpenDisclosure = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfo = {},
                    onDisableService = { false },
                    onWithdrawConsent = { WithdrawResult(false, false) },
                    onClearRecords = {},
                    onShowSnackbar = {},
                    onToggleSkipToast = {}
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("已忽略（不限制）").performScrollTo().assertExists()
        rule.onNodeWithText("通知权限：未授权（拒绝后保活服务仍运行，但常驻通知不可见）").assertExists()
    }

    @Test
    fun accidentalJumpGuardSwitchIsOffByDefaultAndToggles() {
        val state = mutableStateOf(baseState())
        val guardCalls = mutableListOf<Boolean>()
        rule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = state.value,
                    onOpenDisclosure = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfo = {},
                    onDisableService = { false },
                    onWithdrawConsent = { WithdrawResult(false, false) },
                    onClearRecords = {},
                    onShowSnackbar = {},
                    onToggleSkipToast = {},
                    onToggleAccidentalJumpGuard = { checked ->
                        guardCalls += checked
                        state.value = state.value.copy(
                            settings = state.value.settings.copy(accidentalJumpGuardEnabled = checked)
                        )
                    }
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("误触保护").performScrollTo().assertExists()
        rule.onNodeWithText("开屏期间自动退出误触跳转（实验）").assertExists()
        rule.onNodeWithTag("accidental_jump_guard_switch").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf(true), guardCalls)
    }
}
