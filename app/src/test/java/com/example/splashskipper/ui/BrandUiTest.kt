package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.example.splashskipper.BuildConfig
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.RecordsState
import com.example.splashskipper.ui.screens.HomeScreen
import com.example.splashskipper.ui.screens.SettingsScreen
import com.example.splashskipper.ui.screens.WelcomeScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Round 8 A: brand rename to 清屏 + mascot UI elements. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h1200dp")
class BrandUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun welcomeScreenShowsBrandTitleTaglineSublineAndActions() {
        rule.setContent {
            MaterialTheme {
                WelcomeScreen(onStart = {}, onSkip = {})
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("清屏").assertExists()
        rule.onNodeWithText("开屏广告自动跳过，少一点打扰").assertExists()
        rule.onNodeWithText("本地运行 · 无需联网 · 只点官方「跳过」按钮").assertExists()
        rule.onNodeWithText("开始设置").assertExists()
        rule.onNodeWithText("暂不开启，先看看").assertExists()
    }

    @Test
    fun homeBannerShowsTodayCounterServiceStatusAndFloatingMascot() {
        val today = LocalDate.now().toString()
        val state = UiState(
            settingsLoaded = true,
            settings = AppSettings(consentAccepted = true, consentVersion = 3, masterEnabled = true),
            records = RecordsState(
                records = emptyList(),
                todayTriggers = 9,
                totalTriggers = 20,
                todayVerified = 7,
                totalVerified = 15,
                todayDate = today
            ),
            serviceConnected = true,
            accessibilityEnabled = true
        )
        rule.setContent {
            MaterialTheme {
                HomeScreen(
                    uiState = state,
                    appLabels = emptyMap(),
                    onOpenDisclosure = {},
                    onOpenAccessibilitySettings = {},
                    onToggleMaster = {},
                    onOpenApps = {},
                    onOpenRecords = {}
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("清屏").assertExists()
        rule.onNodeWithTag("home_banner").assertExists()
        rule.onNodeWithText("今日已跳过 7").assertExists()
        rule.onNodeWithText("无障碍服务运行中").assertExists()
        rule.onNodeWithTag("home_next_mascot").assertExists()
    }

    @Test
    fun settingsShowsAboutQingpingCardWithMascotVersionAndCredit() {
        rule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = UiState(settingsLoaded = true),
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
        rule.onNodeWithText("关于清屏").performScrollTo().assertExists()
        rule.onNodeWithTag("about_mascot").assertExists()
        rule.onNodeWithText("版本 ${BuildConfig.VERSION_NAME}", substring = true).assertExists()
        rule.onNodeWithText("看板娘：小清（AI 生成插画，doubao-seedream-5.0-pro）").assertExists()
    }
}
