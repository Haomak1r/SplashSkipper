package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.SkipRecord
import com.example.splashskipper.ui.screens.AppsScreen
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * E14: Compose UI tests for AppsScreen state transitions (F5/F8/C4) and the inline auto-click
 * action (C4). Executed on the JVM with Robolectric + Compose UI test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class AppsStatesUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val appA = LaunchableApp("com.example.a", "应用A")
    private val appB = LaunchableApp("com.example.b", "应用B")

    private fun scrollTo(matcher: SemanticsMatcher) {
        rule.onNodeWithTag("apps_list").performScrollToNode(matcher)
    }

    private fun scrollToText(text: String) = scrollTo(hasText(text))

    private fun scrollToDesc(desc: String) = scrollTo(hasContentDescription(desc))

    private fun updateSelection(settings: AppSettings, pkg: String, selected: Boolean): AppSettings {
        val cur = settings.apps[pkg] ?: AppConfig()
        val updated = cur.copy(selected = selected, autoClick = if (selected) cur.autoClick else false)
        return settings.copy(apps = settings.apps + (pkg to updated))
    }

    @Test
    fun loadingErrorRefreshingEmptyAndRefreshFailureStates() {
        val listState = mutableStateOf(AppListState(initialLoading = true))
        val settingsState = mutableStateOf(AppSettings(consentAccepted = true, masterEnabled = true))
        val refreshCalls = AtomicInteger(0)
        val iconLoader = AppIconLoader(rule.activity)

        rule.setContent {
            MaterialTheme {
                AppsScreen(
                    appListState = listState.value,
                    settings = settingsState.value,
                    unsupportedPackages = emptySet(),
                    lastRecords = emptyMap(),
                    iconLoader = iconLoader,
                    onRefresh = { refreshCalls.incrementAndGet() },
                    onToggleSelected = { pkg, selected ->
                        settingsState.value = updateSelection(settingsState.value, pkg, selected)
                    },
                    onSetAutoClick = { _, _ -> },
                    onClearAll = {},
                    onOpenDebugFixture = null
                )
            }
        }

        // Initial loading: progress text, refresh button disabled, no error empty state.
        rule.onNodeWithText("正在读取可启动应用…").assertIsDisplayed()
        rule.onNodeWithContentDescription("刷新应用列表").assertIsNotEnabled()
        rule.onNodeWithText("读取应用列表失败").assertDoesNotExist()

        // a) Initial read failure -> "读取应用列表失败" + "重试".
        rule.runOnIdle {
            listState.value = AppListState(initialLoading = false, refreshing = false, apps = emptyList(), error = true)
        }
        rule.waitForIdle()
        rule.onNodeWithText("正在读取可启动应用…").assertDoesNotExist()
        scrollToText("读取应用列表失败")
        rule.onNodeWithText("读取应用列表失败").assertIsDisplayed()
        rule.onNodeWithText("没有找到可从桌面启动的应用").assertDoesNotExist()
        rule.onNodeWithText("重试").performClick()
        rule.waitForIdle()
        assertEquals(1, refreshCalls.get())

        // Refreshing with an old list: old row kept, LinearProgressIndicator shown, refresh disabled.
        rule.runOnIdle {
            listState.value = AppListState(initialLoading = false, refreshing = true, apps = listOf(appA), error = false)
        }
        rule.waitForIdle()
        rule.onNodeWithText("正在读取可启动应用…").assertDoesNotExist()
        rule.onNodeWithTag("apps_refreshing").assertExists()
        rule.onNodeWithContentDescription("刷新应用列表").assertIsNotEnabled()
        rule.onNodeWithText("读取应用列表失败").assertDoesNotExist()
        scrollToDesc("选择 应用A")
        rule.onNodeWithContentDescription("选择 应用A").assertExists()

        // Refresh failure keeps the old list and shows "刷新失败" + "重试".
        rule.runOnIdle {
            listState.value = AppListState(initialLoading = false, refreshing = false, apps = listOf(appA), error = true)
        }
        rule.waitForIdle()
        scrollToText("刷新失败")
        rule.onNodeWithText("刷新失败").assertIsDisplayed()
        rule.onNodeWithTag("apps_refresh_error").assertExists()
        rule.onNodeWithText("重试").performClick()
        rule.waitForIdle()
        assertEquals(2, refreshCalls.get())
        scrollToDesc("选择 应用A")
        rule.onNodeWithContentDescription("选择 应用A").assertExists()
        rule.onNodeWithContentDescription("刷新应用列表").assertIsEnabled()

        // b) Device has no launchable apps -> "没有找到可从桌面启动的应用" + "刷新".
        rule.runOnIdle {
            listState.value = AppListState(initialLoading = false, refreshing = false, apps = emptyList(), error = false)
        }
        rule.waitForIdle()
        scrollToText("没有找到可从桌面启动的应用")
        rule.onNodeWithText("没有找到可从桌面启动的应用").assertIsDisplayed()
        rule.onNodeWithText("刷新失败").assertDoesNotExist()
        rule.onNodeWithText("刷新").performClick()
        rule.waitForIdle()
        assertEquals(3, refreshCalls.get())

        // Normal list with rows + footer copy.
        rule.runOnIdle {
            listState.value = AppListState(initialLoading = false, refreshing = false, apps = listOf(appA, appB), error = false)
        }
        rule.waitForIdle()
        scrollToDesc("选择 应用A")
        rule.onNodeWithContentDescription("选择 应用A").assertExists()
        scrollToDesc("选择 应用B")
        rule.onNodeWithContentDescription("选择 应用B").assertExists()
        scrollToText("只处理你勾选的应用；从桌面返回时也会识别。")
        rule.onNodeWithText("只处理你勾选的应用；从桌面返回时也会识别。").assertExists()
    }

    @Test
    fun searchAndSelectedFiltersShowExactEmptyStates() {
        val listState = mutableStateOf(
            AppListState(initialLoading = false, refreshing = false, apps = listOf(appA, appB), error = false)
        )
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
                    onToggleSelected = { pkg, selected ->
                        settingsState.value = updateSelection(settingsState.value, pkg, selected)
                    },
                    onSetAutoClick = { _, _ -> },
                    onClearAll = {},
                    onOpenDebugFixture = null
                )
            }
        }

        // Search field always shows its label "搜索应用".
        rule.onNodeWithText("搜索应用").assertExists()

        // d) Selected-only with nothing selected -> "还没有选择应用" + "查看全部".
        rule.onNodeWithText("仅看已选择").assertIsOff()
        rule.onNodeWithText("仅看已选择").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("仅看已选择").assertIsOn()
        scrollToText("还没有选择应用")
        rule.onNodeWithText("还没有选择应用").assertIsDisplayed()
        rule.onNodeWithText("查看全部").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("还没有选择应用").assertDoesNotExist()
        rule.onNodeWithText("仅看已选择").assertIsOff()

        // Select app A through the whole-row toggle (F3 semantics: "选择 应用A" + Role.Switch).
        scrollToDesc("选择 应用A")
        rule.onNodeWithContentDescription("选择 应用A").assertIsOff()
        rule.onNodeWithContentDescription("选择 应用A").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("选择 应用A").assertIsOn()
        rule.onNodeWithText("已选 1").assertExists()
        // Selected apps are sorted to the top (A moves above B).
        // Inline auto-click button appears only after a preview match; not here yet.
        rule.onNodeWithText("开启自动点击").assertDoesNotExist()

        // Selected-only + search without match -> "已选择的应用中没有匹配项" + "清除搜索".
        rule.onNodeWithText("仅看已选择").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("apps_search").performTextInput("zzz")
        rule.waitForIdle()
        scrollToText("已选择的应用中没有匹配项")
        rule.onNodeWithText("已选择的应用中没有匹配项").assertIsDisplayed()
        rule.onNodeWithContentDescription("清除搜索").assertExists()
        rule.onNodeWithText("清除搜索").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("已选择的应用中没有匹配项").assertDoesNotExist()
        scrollToDesc("选择 应用A")
        rule.onNodeWithContentDescription("选择 应用A").assertExists()
        rule.onNodeWithContentDescription("选择 应用B").assertDoesNotExist()

        // Filter off + search without match -> "没有找到「qqq」" + "清除搜索" and trailing clear icon.
        rule.onNodeWithText("仅看已选择").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("apps_search").performTextInput("qqq")
        rule.waitForIdle()
        scrollToText("没有找到「qqq」")
        rule.onNodeWithText("没有找到「qqq」").assertIsDisplayed()
        rule.onNodeWithContentDescription("清除搜索").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("没有找到「qqq」").assertDoesNotExist()
        scrollToDesc("选择 应用A")
        rule.onNodeWithContentDescription("选择 应用A").assertExists()
        rule.onNodeWithText("搜索应用").assertExists()
    }

    @Test
    fun uninstalledSelectedGroupShowsRemoveAndIsNotCountedAsSelected() {
        val listState = mutableStateOf(
            AppListState(initialLoading = false, refreshing = false, apps = listOf(appA), error = false)
        )
        val settingsState = mutableStateOf(
            AppSettings(
                consentAccepted = true,
                masterEnabled = true,
                apps = mapOf("com.example.gone" to AppConfig(selected = true, autoClick = true))
            )
        )
        val removed = mutableListOf<Pair<String, Boolean>>()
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
                    onToggleSelected = { pkg, selected ->
                        removed += pkg to selected
                        settingsState.value = updateSelection(settingsState.value, pkg, selected)
                    },
                    onSetAutoClick = { _, _ -> },
                    onClearAll = {},
                    onOpenDebugFixture = null
                )
            }
        }

        // Uninstalled selection is NOT counted in "已选 N".
        rule.onNodeWithText("已选 0").assertExists()
        scrollToText("已卸载")
        rule.onNodeWithText("已卸载").assertIsDisplayed()
        rule.onNodeWithText("com.example.gone").assertIsDisplayed()
        rule.onNodeWithText("移除").performClick()
        rule.waitForIdle()
        assertEquals(listOf("com.example.gone" to false), removed)
        rule.onNodeWithText("已卸载").assertDoesNotExist()
        rule.onNodeWithText("com.example.gone").assertDoesNotExist()
        // The installed list is still shown.
        scrollToDesc("选择 应用A")
        rule.onNodeWithContentDescription("选择 应用A").assertExists()
    }

    @Test
    fun unsupportedHintInlineAutoClickButtonAndShortDialogCopies() {
        val listState = mutableStateOf(
            AppListState(initialLoading = false, refreshing = false, apps = listOf(appA), error = false)
        )
        val settingsState = mutableStateOf(
            AppSettings(
                consentAccepted = true,
                masterEnabled = true,
                apps = mapOf(
                    "com.example.a" to AppConfig(selected = true, autoClick = false, everMatchedInPreview = true)
                )
            )
        )
        val autoClickCalls = mutableListOf<Pair<String, Boolean>>()
        val iconLoader = AppIconLoader(rule.activity)

        rule.setContent {
            MaterialTheme {
                AppsScreen(
                    appListState = listState.value,
                    settings = settingsState.value,
                    unsupportedPackages = setOf("com.example.a"),
                    lastRecords = emptyMap(),
                    iconLoader = iconLoader,
                    onRefresh = {},
                    onToggleSelected = { pkg, selected ->
                        settingsState.value = updateSelection(settingsState.value, pkg, selected)
                    },
                    onSetAutoClick = { pkg, auto ->
                        autoClickCalls += pkg to auto
                        val cur = settingsState.value.apps[pkg] ?: AppConfig()
                        settingsState.value = settingsState.value.copy(
                            apps = settingsState.value.apps + (pkg to cur.copy(autoClick = auto))
                        )
                    },
                    onClearAll = {},
                    onOpenDebugFixture = null
                )
            }
        }

        // Neutral hint for unsupported packages.
        scrollToText("可能不支持：界面结构无法读取")
        rule.onNodeWithText("可能不支持：界面结构无法读取").assertExists()

        // Preview matched + not auto -> inline "开启自动点击" button opens the same short dialog.
        scrollToText("开启自动点击")
        rule.onNodeWithText("开启自动点击").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("开启自动点击？").assertIsDisplayed()
        rule.onNodeWithText("开启后，打开「应用A」出现跳过按钮时会自动点一下，每次打开最多点一次。").assertIsDisplayed()
        rule.onNodeWithText("强烈建议", substring = true).assertDoesNotExist()
        rule.onNodeWithText("开启").performClick()
        rule.waitForIdle()
        assertEquals(listOf("com.example.a" to true), autoClickCalls)
        rule.onNodeWithText("开启自动点击？").assertDoesNotExist()
        rule.onNodeWithText("开启自动点击").assertDoesNotExist()

        // Switching back to preview clears autoClick; without a preview match the dialog adds the weak-rule hint.
        rule.onNodeWithText("仅识别").performClick()
        rule.waitForIdle()
        assertEquals("com.example.a" to false, autoClickCalls.last())
        rule.runOnIdle {
            val cur = settingsState.value.apps["com.example.a"]!!
            settingsState.value = settingsState.value.copy(
                apps = settingsState.value.apps + ("com.example.a" to cur.copy(everMatchedInPreview = false))
            )
        }
        rule.onNodeWithText("自动点击").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("部分应用的按钮只写「跳过」两字，第一次会先记录不点击，确认一次后再自动点。", substring = true)
            .assertIsDisplayed()
        rule.onNodeWithText("取消").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("开启自动点击？").assertDoesNotExist()
    }

    @Test
    fun appRowsShowLastRecordSummaryOrNotRecordedYet() {
        val appC = LaunchableApp("com.example.c", "应用C")
        val listState = mutableStateOf(
            AppListState(initialLoading = false, refreshing = false, apps = listOf(appA, appB, appC), error = false)
        )
        val settingsState = mutableStateOf(AppSettings(consentAccepted = true, masterEnabled = true))
        val zinc = java.time.ZoneId.systemDefault()
        fun ts(dayOffset: Long, hour: Int, minute: Int): Long =
            LocalDate.now().minusDays(dayOffset).atTime(hour, minute).atZone(zinc).toInstant().toEpochMilli()
        val lastRecords = mapOf(
            "com.example.a" to SkipRecord(
                id = 1L,
                timestampMs = ts(0, 8, 12),
                packageName = "com.example.a",
                result = RecordResult.CLICK_VERIFIED_GONE
            ),
            "com.example.b" to SkipRecord(
                id = 2L,
                timestampMs = ts(1, 21, 40),
                packageName = "com.example.b",
                result = RecordResult.SAFE_ABORT
            )
        )
        val iconLoader = AppIconLoader(rule.activity)
        rule.setContent {
            MaterialTheme {
                AppsScreen(
                    appListState = listState.value,
                    settings = settingsState.value,
                    unsupportedPackages = emptySet(),
                    lastRecords = lastRecords,
                    iconLoader = iconLoader,
                    onRefresh = {},
                    onToggleSelected = { _, _ -> },
                    onSetAutoClick = { _, _ -> },
                    onClearAll = {},
                    onOpenDebugFixture = null
                )
            }
        }
        scrollToText("上次：已跳过 · 今天 08:12")
        rule.onNodeWithText("上次：已跳过 · 今天 08:12").assertExists()
        scrollToText("上次：安全中止 · 昨天 21:40")
        rule.onNodeWithText("上次：安全中止 · 昨天 21:40").assertExists()
        scrollToText("尚未记录")
        rule.onNodeWithText("尚未记录").assertExists()
    }
}
