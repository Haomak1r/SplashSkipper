package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.ui.screens.AppsScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 5.C: Compose UI tests for the batch operations row on the Apps page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h1600dp")
class AppsBatchActionsUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val appA = LaunchableApp("com.example.a", "应用A")
    private val appB = LaunchableApp("com.example.b", "应用B")
    private val batchTags = listOf("batch_select_all_preview", "batch_all_preview", "batch_clear_selection")

    @Test
    fun batchButtonsAreDisabledWhileLoadingErrorOrEmptyAndEnabledWithApps() {
        val listState = mutableStateOf(AppListState(initialLoading = true))
        val settingsState = mutableStateOf(AppSettings(consentAccepted = true, masterEnabled = true))
        val iconLoader = AppIconLoader(rule.activity)
        rule.setContent {
            MaterialTheme {
                AppsScreen(
                    appListState = listState.value,
                    settings = settingsState.value,
                    unsupportedPackages = emptySet(),
                    lastRecords = emptyMap(),
                    iconLoader = iconLoader,
                    onRefresh = {},
                    onToggleSelected = { _, _ -> },
                    onSetAutoClick = { _, _ -> },
                    onClearAll = {},
                    onOpenDebugFixture = null
                )
            }
        }
        rule.waitForIdle()

        // Loading: all three batch buttons exist but are disabled.
        rule.onNodeWithText("全选（仅识别）").assertExists()
        rule.onNodeWithText("全部设为仅识别").assertExists()
        rule.onNodeWithText("清空选择").assertExists()
        for (tag in batchTags) rule.onNodeWithTag(tag).assertIsNotEnabled()

        // Error with a stale list: disabled.
        rule.runOnIdle {
            listState.value = AppListState(initialLoading = false, refreshing = false, apps = listOf(appA), error = true)
        }
        rule.waitForIdle()
        for (tag in batchTags) rule.onNodeWithTag(tag).assertIsNotEnabled()

        // Empty list: disabled.
        rule.runOnIdle {
            listState.value = AppListState(initialLoading = false, refreshing = false, apps = emptyList(), error = false)
        }
        rule.waitForIdle()
        for (tag in batchTags) rule.onNodeWithTag(tag).assertIsNotEnabled()

        // Normal non-empty list: enabled.
        rule.runOnIdle {
            listState.value = AppListState(initialLoading = false, refreshing = false, apps = listOf(appA, appB), error = false)
        }
        rule.waitForIdle()
        for (tag in batchTags) rule.onNodeWithTag(tag).assertIsEnabled()
    }

    @Test
    fun batchActionsInvokeCallbacksAndRequireConfirmationWhereSpecified() {
        val listState = mutableStateOf(
            AppListState(initialLoading = false, refreshing = false, apps = listOf(appA, appB), error = false)
        )
        val settingsState = mutableStateOf(
            AppSettings(
                consentAccepted = true,
                masterEnabled = true,
                apps = mapOf(
                    "com.example.a" to AppConfig(selected = true, autoClick = true, everMatchedInPreview = true),
                    "com.example.b" to AppConfig(selected = true, autoClick = true, everMatchedInPreview = true)
                )
            )
        )
        var selectAllCalls = 0
        var disableCalls = 0
        var clearCalls = 0
        val iconLoader = AppIconLoader(rule.activity)
        rule.setContent {
            MaterialTheme {
                AppsScreen(
                    appListState = listState.value,
                    settings = settingsState.value,
                    unsupportedPackages = emptySet(),
                    lastRecords = emptyMap(),
                    iconLoader = iconLoader,
                    onRefresh = {},
                    onToggleSelected = { _, _ -> },
                    onSetAutoClick = { _, _ -> },
                    onClearAll = { clearCalls++ },
                    onSelectAllPreview = { selectAllCalls++ },
                    onDisableAllAutoClick = { disableCalls++ },
                    onOpenDebugFixture = null
                )
            }
        }
        rule.waitForIdle()

        // 全选（仅识别）: immediate, no confirmation dialog.
        rule.onNodeWithTag("batch_select_all_preview").performClick()
        rule.waitForIdle()
        assertEquals(1, selectAllCalls)
        assertEquals(0, disableCalls)
        assertEquals(0, clearCalls)
        rule.onNodeWithText("全部设为仅识别？").assertDoesNotExist()

        // 全部设为仅识别: cancel does nothing, confirm invokes callback once.
        rule.onNodeWithTag("batch_all_preview").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("全部设为仅识别？").assertIsDisplayed()
        rule.onNodeWithText("将所有应用的自动点击关闭，只保留识别与记录？").assertIsDisplayed()
        rule.onNodeWithTag("cancel_all_preview").performClick()
        rule.waitForIdle()
        assertEquals(0, disableCalls)
        rule.onNodeWithText("全部设为仅识别？").assertDoesNotExist()

        rule.onNodeWithTag("batch_all_preview").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("confirm_all_preview").performClick()
        rule.waitForIdle()
        assertEquals(1, disableCalls)
        rule.onNodeWithText("全部设为仅识别？").assertDoesNotExist()

        // 清空选择: cancel does not clear; confirm invokes callback once.
        rule.onNodeWithTag("batch_clear_selection").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("清空选择？").assertIsDisplayed()
        rule.onNodeWithText("将取消全部已选择的应用，并停止处理它们。记录不会被删除。").assertIsDisplayed()
        rule.onNodeWithTag("cancel_clear_selection").performClick()
        rule.waitForIdle()
        assertEquals(0, clearCalls)
        rule.onNodeWithText("清空选择？").assertDoesNotExist()

        rule.onNodeWithTag("batch_clear_selection").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("confirm_clear_selection").performClick()
        rule.waitForIdle()
        assertEquals(1, clearCalls)
        rule.onNodeWithText("清空选择？").assertDoesNotExist()
    }
}
