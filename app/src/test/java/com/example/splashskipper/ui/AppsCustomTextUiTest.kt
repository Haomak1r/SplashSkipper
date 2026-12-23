package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.ui.screens.AppsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 4.B: Compose UI tests for the per-app "更多选项" custom recognition text dialog. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h1400dp")
class AppsCustomTextUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val appA = LaunchableApp("com.example.a", "应用A")



    @Test
    fun moreOptionsDialogValidatesAddsRemovesAndCapsCustomTexts() {
        val settingsState = mutableStateOf(AppSettings(consentAccepted = true, masterEnabled = true))
        val addedCalls = mutableListOf<Pair<String, String>>()
        val removedCalls = mutableListOf<Pair<String, String>>()
        val iconLoader = AppIconLoader(rule.activity)

        fun updateTexts(pkg: String, transform: (List<String>) -> List<String>) {
            val cur = settingsState.value.apps[pkg] ?: AppConfig()
            settingsState.value = settingsState.value.copy(
                apps = settingsState.value.apps + (pkg to cur.copy(customTexts = transform(cur.customTexts)))
            )
        }

        rule.setContent {
            MaterialTheme {
                AppsScreen(
                    appListState = AppListState(
                        initialLoading = false,
                        refreshing = false,
                        apps = listOf(appA),
                        error = false
                    ),
                    settings = settingsState.value,
                    unsupportedPackages = emptySet(),
                    lastRecords = emptyMap(),
                    iconLoader = iconLoader,
                    onRefresh = {},
                    onToggleSelected = { _, _ -> },
                    onSetAutoClick = { _, _ -> },
                    onClearAll = {},
                    onAddCustomText = { pkg, text ->
                        addedCalls += pkg to text
                        updateTexts(pkg) { it + text }
                    },
                    onRemoveCustomText = { pkg, text ->
                        removedCalls += pkg to text
                        updateTexts(pkg) { it - text }
                    },
                    onOpenDebugFixture = null
                )
            }
        }

        // Every app row has a "更多选项：{应用名}" button that opens the dialog.
        rule.onNodeWithContentDescription("更多选项：应用A").assertExists().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("「应用A」的更多选项").assertIsDisplayed()
        rule.onNodeWithText(
            "某个应用的跳过按钮文案很特别时，可以在这里添加它的文字。自定义文案仍受安全规则限制，并且需要先完成一次「仅识别」预览确认后才会自动点击。"
        ).assertIsDisplayed()
        rule.onNodeWithText("还没有自定义文案").assertExists()

        // Blank input -> in-dialog error, nothing added.
        rule.onNodeWithTag("custom_text_add").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("请输入要添加的文案").assertExists()
        assertTrue(addedCalls.isEmpty())

        // Overlong input (17 chars) -> in-dialog error.
        rule.onNodeWithTag("custom_text_input").performTextInput("a".repeat(17))
        rule.onNodeWithTag("custom_text_add").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("文案不能超过 16 个字符").assertExists()
        assertTrue(addedCalls.isEmpty())

        // Valid input is trimmed and saved immediately; a removable chip appears and input clears.
        rule.onNodeWithTag("custom_text_input").performTextClearance()
        rule.onNodeWithTag("custom_text_input").performTextInput("  免广告  ")
        rule.onNodeWithTag("custom_text_add").performClick()
        rule.waitForIdle()
        assertEquals(listOf("com.example.a" to "免广告"), addedCalls)
        rule.onNodeWithTag("custom_text_chip_免广告").assertExists()
        rule.onNodeWithText("该文案已添加").assertDoesNotExist()
        rule.onNodeWithText("还没有自定义文案").assertDoesNotExist()

        // Normalized duplicate -> in-dialog error, no extra callback.
        rule.onNodeWithTag("custom_text_input").performTextInput("免广告")
        rule.onNodeWithTag("custom_text_add").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("该文案已添加").assertExists()
        assertEquals(1, addedCalls.size)

        // Fill up to the 5-entry cap.
        for (text in listOf("VIP", "限时", "免流量", "看视频免广告")) {
            rule.onNodeWithTag("custom_text_input").performTextClearance()
            rule.onNodeWithTag("custom_text_input").performTextInput(text)
            rule.onNodeWithTag("custom_text_add").performClick()
            rule.waitForIdle()
        }
        assertEquals(5, addedCalls.size)
        assertEquals(listOf("免广告", "VIP", "限时", "免流量", "看视频免广告"), settingsState.value.apps["com.example.a"]!!.customTexts)
        rule.onNodeWithText("已达到上限：最多 5 条", substring = true).assertExists()

        // 6th entry -> cap error text in the dialog, nothing added.
        rule.onNodeWithTag("custom_text_input").performTextClearance()
        rule.onNodeWithTag("custom_text_input").performTextInput("第六条")
        rule.onNodeWithTag("custom_text_add").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("最多添加 5 条自定义文案").assertExists()
        assertEquals(5, addedCalls.size)

        // Removing a chip calls the callback immediately and clears the previous error.
        rule.onNodeWithTag("custom_text_chip_免广告").performClick()
        rule.waitForIdle()
        assertEquals(listOf("com.example.a" to "免广告"), removedCalls)
        rule.onNodeWithTag("custom_text_chip_免广告").assertDoesNotExist()
        assertEquals(listOf("VIP", "限时", "免流量", "看视频免广告"), settingsState.value.apps["com.example.a"]!!.customTexts)
        rule.onNodeWithText("最多添加 5 条自定义文案").assertDoesNotExist()

        rule.onNodeWithTag("custom_texts_close").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("「应用A」的更多选项").assertDoesNotExist()
    }

    @Test
    fun moreOptionsDialogTogglesWeakTextRecognitionRow() {
        val settingsState = mutableStateOf(
            AppSettings(
                consentAccepted = true,
                masterEnabled = true,
                apps = mapOf("com.example.a" to AppConfig(selected = true, everMatchedInPreview = true))
            )
        )
        val allowCalls = mutableListOf<Pair<String, Boolean>>()
        val iconLoader = AppIconLoader(rule.activity)

        rule.setContent {
            MaterialTheme {
                AppsScreen(
                    appListState = AppListState(
                        initialLoading = false,
                        refreshing = false,
                        apps = listOf(appA),
                        error = false
                    ),
                    settings = settingsState.value,
                    unsupportedPackages = emptySet(),
                    lastRecords = emptyMap(),
                    iconLoader = iconLoader,
                    onRefresh = {},
                    onToggleSelected = { _, _ -> },
                    onSetAutoClick = { _, _ -> },
                    onClearAll = {},
                    onSetAllowWeakText = { pkg, allow ->
                        allowCalls += pkg to allow
                        val cur = settingsState.value.apps[pkg] ?: AppConfig()
                        settingsState.value = settingsState.value.copy(
                            apps = settingsState.value.apps + (pkg to cur.copy(allowWeakText = allow))
                        )
                    },
                    onOpenDebugFixture = null
                )
            }
        }

        rule.onNodeWithContentDescription("更多选项：应用A").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("识别只写「跳过」的按钮").assertIsDisplayed()
        rule.onNodeWithText("部分应用的跳过按钮只写「跳过」两字。开启后仍需先用「仅识别」验证一次。").assertIsDisplayed()
        rule.onNodeWithTag("allow_weak_text_switch").assertIsOff()

        // The whole row is tappable and toggles the per-app switch.
        rule.onNodeWithTag("allow_weak_text_switch").performClick()
        rule.waitForIdle()
        assertEquals(listOf("com.example.a" to true), allowCalls)
        rule.onNodeWithTag("allow_weak_text_switch").assertIsOn()
        assertTrue(settingsState.value.apps.getValue("com.example.a").allowWeakText)

        rule.onNodeWithTag("allow_weak_text_switch").performClick()
        rule.waitForIdle()
        assertEquals(listOf("com.example.a" to true, "com.example.a" to false), allowCalls)
        rule.onNodeWithTag("allow_weak_text_switch").assertIsOff()
    }

    @Test
    fun openOptionsPackageOpensThatAppsMoreOptionsDialog() {
        var handled = 0
        val iconLoader = AppIconLoader(rule.activity)
        rule.setContent {
            MaterialTheme {
                AppsScreen(
                    appListState = AppListState(
                        initialLoading = false,
                        refreshing = false,
                        apps = listOf(appA),
                        error = false
                    ),
                    settings = AppSettings(consentAccepted = true, masterEnabled = true),
                    unsupportedPackages = emptySet(),
                    lastRecords = emptyMap(),
                    iconLoader = iconLoader,
                    onRefresh = {},
                    onToggleSelected = { _, _ -> },
                    onSetAutoClick = { _, _ -> },
                    onClearAll = {},
                    onOpenDebugFixture = null,
                    openOptionsPackage = "com.example.a",
                    onOpenOptionsHandled = { handled++ }
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("「应用A」的更多选项").assertIsDisplayed()
        assertEquals(1, handled)
    }
}
