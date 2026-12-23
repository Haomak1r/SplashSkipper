package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.AppStat
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.data.RecordsState
import com.example.splashskipper.ui.screens.StatsScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Round 8 B: the new "统计" tab (banner numbers, 7-day chart, per-app rows, empty state). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h1600dp")
class StatsScreenUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.now().toString()

    @Test
    fun statsScreenShowsBannerNumbersWeeklyChartAndPerAppRows() {
        val iconLoader = AppIconLoader(rule.activity)
        val state = UiState(
            settingsLoaded = true,
            settings = AppSettings(consentAccepted = true, consentVersion = 3, masterEnabled = true),
            records = RecordsState(
                records = emptyList(),
                todayTriggers = 9,
                totalTriggers = 12,
                todayVerified = 3,
                totalVerified = 5,
                todayDate = today,
                perAppStats = mapOf(
                    "com.example.a" to AppStat(todayVerified = 2, totalVerified = 4, todayReverted = 1, totalReverted = 1),
                    "com.example.uninstalled" to AppStat(todayVerified = 1, totalVerified = 1)
                )
            )
        )
        val appList = AppListState(
            initialLoading = false,
            refreshing = false,
            apps = listOf(LaunchableApp("com.example.a", "应用A")),
            error = false
        )
        rule.setContent {
            MaterialTheme {
                StatsScreen(uiState = state, appListState = appList, iconLoader = iconLoader)
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag("stats_banner").assertExists()
        rule.onNodeWithTag("stats_today_value").assertTextEquals("3")
        rule.onNodeWithTag("stats_total_value").assertTextEquals("5")
        rule.onNodeWithTag("stats_triggers_value").assertTextEquals("12")
        rule.onNodeWithText("今日拦截").assertExists()
        rule.onNodeWithText("累计拦截").assertExists()
        rule.onNodeWithText("识别次数（含预览）").assertExists()

        // 7-day chart moved here from the records page.
        rule.onNodeWithText("最近 7 天").assertExists()
        rule.onNodeWithText("基于最近 200 条记录统计").assertExists()

        // Per-app rows: installed app with reverted count, uninstalled package grey with label.
        rule.onNodeWithTag("stats_app_row_com.example.a").assertExists()
        rule.onNodeWithText("应用A").assertExists()
        rule.onNodeWithText("今日 2 次 / 累计 4 次").assertExists()
        rule.onNodeWithText("误触回弹 1 次").assertExists()
        rule.onNodeWithTag("stats_app_row_com.example.uninstalled").assertExists()
        rule.onNodeWithText("已卸载").assertExists()
        rule.onNodeWithText("今日 1 次 / 累计 1 次").assertExists()
        rule.onNodeWithTag("stats_empty").assertDoesNotExist()
    }

    @Test
    fun statsScreenEmptyStateShowsMascotAndCopy() {
        val iconLoader = AppIconLoader(rule.activity)
        val state = UiState(
            settingsLoaded = true,
            records = RecordsState(todayDate = today)
        )
        rule.setContent {
            MaterialTheme {
                StatsScreen(
                    uiState = state,
                    appListState = AppListState(initialLoading = false, refreshing = false, apps = emptyList(), error = false),
                    iconLoader = iconLoader
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("stats_empty").assertExists()
        rule.onNodeWithTag("stats_empty_mascot").assertExists()
        rule.onNodeWithText("还没有拦截记录。先在「应用」里勾选应用，再打开它试试。").assertExists()
        rule.onNodeWithText("还没有跳过记录").assertExists()
    }
}
