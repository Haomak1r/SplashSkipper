package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.SettingsBackupData
import com.example.splashskipper.ui.screens.SettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 5.A: Compose UI tests for the settings backup & restore section and import confirmation dialog. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2000dp")
class SettingsBackupUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun uiState(): UiState = UiState(
        settingsLoaded = true,
        settings = AppSettings(
            consentAccepted = true,
            consentVersion = 2,
            consentAcceptedAtMs = 1_700_000_000_000L,
            masterEnabled = true
        )
    )

    @Test
    fun backupSectionShowsCopyButtonsAndImportConfirmationDialog() {
        val pending = mutableStateOf<SettingsBackupData?>(null)
        var confirmCalls = 0
        var cancelCalls = 0
        val sample = SettingsBackupData(
            masterEnabled = false,
            skipToastEnabled = true,
            apps = mapOf(
                "com.example.a" to AppConfig(selected = true, autoClick = true, everMatchedInPreview = false, customTexts = listOf("免广告")),
                "com.example.b" to AppConfig(selected = true, autoClick = false),
                "com.example.c" to AppConfig(selected = false)
            )
        )

        rule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = uiState(),
                    onOpenDisclosure = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfo = {},
                    onDisableService = { false },
                    onWithdrawConsent = { WithdrawResult(consentPersisted = false, disableRequested = false) },
                    onClearRecords = {},
                    onShowSnackbar = {},
                    onToggleSkipToast = {},
                    pendingImport = pending.value,
                    onConfirmImport = {
                        confirmCalls++
                        pending.value = null
                    },
                    onCancelImport = {
                        cancelCalls++
                        pending.value = null
                    }
                )
            }
        }
        rule.waitForIdle()

        // Backup & restore group with the exact description copy and both buttons.
        rule.onNodeWithText("备份与恢复").assertExists()
        rule.onNodeWithText(
            "只包含本应用的选择与设置（勾选的应用、每个应用的模式、自定义文案、提示开关、总开关），不包含同意状态，也不包含记录。"
        ).assertExists()
        rule.onNodeWithTag("settings_export_button").assertExists().assertIsEnabled()
        rule.onNodeWithTag("settings_import_button").assertExists().assertIsEnabled()
        rule.onNodeWithText("导出设置").assertExists()
        rule.onNodeWithText("导入设置").assertExists()
        rule.onNodeWithText("导入设置？").assertDoesNotExist()

        // Validated backup -> confirmation dialog with app/auto-click counts and overwrite warning.
        rule.runOnIdle { pending.value = sample }
        rule.waitForIdle()
        rule.onNodeWithText("导入设置？").assertIsDisplayed()
        rule.onNodeWithText("将导入 3 个应用的设置（其中已勾选 2 个、自动点击 1 个）。").assertIsDisplayed()
        rule.onNodeWithText(
            "将覆盖当前的总开关、提示开关、应用选择、每个应用的模式与自定义文案；当前同意状态与处理记录不受影响。"
        ).assertExists()
        rule.onNodeWithText(
            "导入后所有应用的“已有预览匹配”标记都会重置为否，弱规则需要重新完成一次「仅识别」预览确认后才会自动点击。"
        ).assertExists()

        // Cancel: dialog closes, nothing imported.
        rule.onNodeWithTag("cancel_import_settings").performClick()
        rule.waitForIdle()
        assertEquals(0, confirmCalls)
        assertEquals(1, cancelCalls)
        rule.onNodeWithText("导入设置？").assertDoesNotExist()

        // Confirm: callback fires once and dialog closes.
        rule.runOnIdle { pending.value = sample }
        rule.waitForIdle()
        rule.onNodeWithTag("confirm_import_settings").performClick()
        rule.waitForIdle()
        assertEquals(1, confirmCalls)
        assertEquals(1, cancelCalls)
        rule.onNodeWithText("导入设置？").assertDoesNotExist()
    }
}
