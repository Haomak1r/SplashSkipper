package com.example.splashskipper.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.RecordsState
import com.example.splashskipper.data.SkipRecord
import com.example.splashskipper.ui.screens.RecordsScreen
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 4.A/4.C: Compose UI tests for the records page: weekly skip chart card, result FilterChips,
 * empty filter state, and rememberSaveable filter persistence across tab switches.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2000dp")
class RecordsScreenUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.systemDefault()
    private val today: LocalDate = LocalDate.now()
    private val yesterday: LocalDate = today.minusDays(1)

    private val pkgVerified = "com.example.verified"
    private val pkgPreview = "com.example.preview"
    private val pkgDispatched = "com.example.dispatched"
    private val pkgNoMatch = "com.example.nomatch"
    private val pkgAbort = "com.example.abort"
    private val pkgFailed = "com.example.failed"

    private val appLabels = mapOf(
        pkgVerified to "已跳过应用",
        pkgPreview to "仅识别应用",
        pkgDispatched to "已点击应用",
        pkgNoMatch to "未匹配应用",
        pkgAbort to "中止应用",
        pkgFailed to "失败应用"
    )

    private fun record(
        id: Long,
        date: LocalDate,
        hour: Int,
        pkg: String,
        result: RecordResult,
        candidateType: String? = "STRONG_TEXT",
        reasonCode: String? = null
    ): SkipRecord = SkipRecord(
        id = id,
        timestampMs = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(),
        packageName = pkg,
        result = result,
        ruleId = "rules@test",
        candidateType = candidateType,
        reasonCode = reasonCode
    )

    private fun mixedRecords(): List<SkipRecord> = listOf(
        record(1, today, 9, pkgVerified, RecordResult.CLICK_VERIFIED_GONE),
        record(2, today, 8, pkgPreview, RecordResult.MATCH_ONLY, reasonCode = "PREVIEW_MODE"),
        record(3, yesterday, 22, pkgDispatched, RecordResult.CLICK_DISPATCHED),
        record(4, yesterday, 21, pkgNoMatch, RecordResult.NO_MATCH, candidateType = null, reasonCode = "MAX_SCANS_REACHED"),
        record(5, yesterday, 20, pkgAbort, RecordResult.SAFE_ABORT, candidateType = null, reasonCode = "TREE_INVALID"),
        record(6, yesterday, 19, pkgFailed, RecordResult.CLICK_FAILED, reasonCode = "CLICK_FAILED")
    )

    private fun stateOf(records: List<SkipRecord>): RecordsState {
        val verified = records.count { it.result == RecordResult.CLICK_VERIFIED_GONE }
        val triggers = records.count { it.result.countsAsTrigger() }
        return RecordsState(
            records = records,
            totalTriggers = triggers.toLong(),
            todayTriggers = 0,
            totalVerified = verified.toLong(),
            todayVerified = 0,
            todayDate = ""
        )
    }

    @Composable
    private fun RecordsContent(records: List<SkipRecord>) {
        MaterialTheme {
            RecordsScreen(
                records = stateOf(records),
                appLabels = appLabels,
                onClearRecords = {},
                onGoToApps = {}
            )
        }
    }

    @Test
    fun statsCardsAndFilterChipsRenderWithoutWeeklyChart() {
        val records = mixedRecords()
        rule.setContent { RecordsContent(records) }
        rule.waitForIdle()

        // Round 8 B: the 7-day chart moved to the Stats page and is no longer duplicated here.
        rule.onNodeWithText("最近 7 天").assertDoesNotExist()
        rule.onNodeWithText("基于最近 200 条记录统计").assertDoesNotExist()
        rule.onNodeWithText("今日已跳过").assertExists()
        rule.onNodeWithText("累计已跳过").assertExists()

        // Result filter chips exist (including 误触回弹) and "全部" is selected by default.
        for (label in listOf("全部", "已跳过", "仅识别", "已点击", "误触回弹", "未成功")) {
            rule.onNodeWithText(label).assertExists()
        }
        rule.onNodeWithTag("record_filter_ALL").assertIsSelected()

        // 5.B: CSV export entry exists on the records page (enabled even when records are empty).
        rule.onNodeWithTag("records_export_button").assertExists()
        rule.onNodeWithText("导出记录").assertExists()
    }

    @Test
    fun revertedFilterShowsOnlyJumpRevertedRecords() {
        val reverted = SkipRecord(
            id = 20,
            timestampMs = today.atTime(9, 5).atZone(zone).toInstant().toEpochMilli(),
            packageName = pkgVerified,
            result = RecordResult.JUMP_REVERTED,
            targetPackage = "com.android.vending"
        )
        val verified = record(21, today, 9, pkgAbort, RecordResult.CLICK_VERIFIED_GONE)
        rule.setContent { RecordsContent(listOf(reverted, verified)) }
        rule.waitForIdle()
        rule.onNodeWithTag("record_filter_REVERTED").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("record_filter_REVERTED").assertIsSelected()
        rule.onNodeWithText("已跳过应用").assertExists()
        rule.onNodeWithText("中止应用").assertDoesNotExist()
        rule.onNodeWithText("已退出误触跳转").assertExists()
        rule.onNodeWithText("已退出跳转到：com.android.vending", substring = true).assertExists()
    }

    @Test
    fun filterChipsRebuildListAndHideEmptyDayHeaders() {
        val records = mixedRecords()
        rule.setContent { RecordsContent(records) }
        rule.waitForIdle()

        // Unfiltered: all six apps and both day headers are shown.
        for (app in appLabels.values) rule.onNodeWithText(app).assertExists()
        rule.onNodeWithText("今天").assertExists()
        rule.onNodeWithText("昨天").assertExists()

        // 仅识别 -> only the preview record (today) remains; the yesterday header disappears.
        rule.onNodeWithTag("record_filter_PREVIEW_ONLY").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("record_filter_PREVIEW_ONLY").assertIsSelected()
        rule.onNodeWithText("仅识别应用").assertExists()
        rule.onNodeWithText("今天").assertExists()
        rule.onNodeWithText("昨天").assertDoesNotExist()
        for (gone in listOf("已跳过应用", "已点击应用", "未匹配应用", "中止应用", "失败应用")) {
            rule.onNodeWithText(gone).assertDoesNotExist()
        }

        // 已点击 -> only the dispatched-but-unconfirmed record (yesterday); today's header disappears.
        rule.onNodeWithTag("record_filter_DISPATCHED").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("record_filter_DISPATCHED").assertIsSelected()
        rule.onNodeWithText("已点击应用").assertExists()
        rule.onNodeWithText("昨天").assertExists()
        rule.onNodeWithText("今天").assertDoesNotExist()
        rule.onNodeWithText("仅识别应用").assertDoesNotExist()
        rule.onNodeWithText("已跳过应用").assertDoesNotExist()

        // 未成功 -> CLICK_FAILED + SAFE_ABORT + NO_MATCH, grouped under yesterday.
        rule.onNodeWithTag("record_filter_UNSUCCESSFUL").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("record_filter_UNSUCCESSFUL").assertIsSelected()
        rule.onNodeWithText("未匹配应用").assertExists()
        rule.onNodeWithText("中止应用").assertExists()
        rule.onNodeWithText("失败应用").assertExists()
        rule.onNodeWithText("昨天").assertExists()
        rule.onNodeWithText("今天").assertDoesNotExist()
        for (gone in listOf("已跳过应用", "仅识别应用", "已点击应用")) {
            rule.onNodeWithText(gone).assertDoesNotExist()
        }

        // 已跳过 -> only CLICK_VERIFIED_GONE (today).
        rule.onNodeWithTag("record_filter_VERIFIED").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("record_filter_VERIFIED").assertIsSelected()
        rule.onNodeWithText("已跳过应用").assertExists()
        rule.onNodeWithText("今天").assertExists()
        rule.onNodeWithText("昨天").assertDoesNotExist()
        for (gone in listOf("仅识别应用", "已点击应用", "未匹配应用", "中止应用", "失败应用")) {
            rule.onNodeWithText(gone).assertDoesNotExist()
        }

        // Back to 全部: full list and both headers are restored.
        rule.onNodeWithTag("record_filter_ALL").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("record_filter_ALL").assertIsSelected()
        for (app in appLabels.values) rule.onNodeWithText(app).assertExists()
        rule.onNodeWithText("今天").assertExists()
        rule.onNodeWithText("昨天").assertExists()
    }

    @Test
    fun emptyFilterResultShowsMessageAndClearFilterButton() {
        val records = listOf(
            record(1, today, 8, pkgPreview, RecordResult.MATCH_ONLY, reasonCode = "PREVIEW_MODE")
        )
        rule.setContent { RecordsContent(records) }
        rule.waitForIdle()

        rule.onNodeWithText("仅识别应用").assertExists()

        rule.onNodeWithTag("record_filter_VERIFIED").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("没有符合条件的记录").assertIsDisplayed()
        rule.onNodeWithText("清除筛选").assertExists()
        rule.onNodeWithText("仅识别应用").assertDoesNotExist()
        rule.onNodeWithTag("records_filter_empty").assertExists()

        rule.onNodeWithText("清除筛选").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("没有符合条件的记录").assertDoesNotExist()
        rule.onNodeWithTag("record_filter_ALL").assertIsSelected()
        rule.onNodeWithText("仅识别应用").assertExists()
    }

    @Test
    fun nearMissDiagnosticsShowChineseReasonAndWeakTextRecordHasGoToSettings() {
        val weakRecord = SkipRecord(
            id = 10,
            timestampMs = today.atTime(9, 30).atZone(zone).toInstant().toEpochMilli(),
            packageName = pkgNoMatch,
            result = RecordResult.NO_MATCH,
            candidateType = "WEAK_TEXT",
            reasonCode = ReasonCodes.WEAK_TEXT_SEEN,
            region = "右上"
        )
        val outsideRecord = SkipRecord(
            id = 11,
            timestampMs = today.atTime(9, 20).atZone(zone).toInstant().toEpochMilli(),
            packageName = pkgAbort,
            result = RecordResult.NO_MATCH,
            candidateType = "STRONG_TEXT",
            reasonCode = ReasonCodes.NEAR_MISS_OUTSIDE_REGION,
            region = "中部"
        )
        val opened = mutableListOf<String>()
        rule.setContent {
            MaterialTheme {
                RecordsScreen(
                    records = stateOf(listOf(weakRecord, outsideRecord)),
                    appLabels = appLabels,
                    onClearRecords = {},
                    onGoToApps = {},
                    onOpenWeakTextSettings = { opened += it }
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("发现只写「跳过」的按钮", substring = true).assertExists()
        rule.onNodeWithText("发现疑似跳过按钮，但不在允许点击的区域（位置：中部）", substring = true).assertExists()
        rule.onNodeWithText("去设置").assertExists()
        rule.onNodeWithTag("record_open_weak_text_settings_10").performClick()
        rule.waitForIdle()
        assertEquals(listOf(pkgNoMatch), opened)
    }

    @Test
    fun filterSurvivesTabSwitchWithSaveableState() {
        val records = mixedRecords()
        rule.setContent {
            val holder = rememberSaveableStateHolder()
            var showRecords by remember { mutableStateOf(true) }
            MaterialTheme {
                Column {
                    TextButton(onClick = { showRecords = !showRecords }) { Text("切换标签") }
                    if (showRecords) {
                        holder.SaveableStateProvider("records_tab") {
                            RecordsScreen(
                                records = stateOf(records),
                                appLabels = appLabels,
                                onClearRecords = {},
                                onGoToApps = {}
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("record_filter_PREVIEW_ONLY").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("record_filter_PREVIEW_ONLY").assertIsSelected()
        rule.onNodeWithText("仅识别应用").assertExists()
        rule.onNodeWithText("已跳过应用").assertDoesNotExist()

        // Leave the "tab" (dispose the saveable state provider content), then come back.
        rule.onNodeWithText("切换标签").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("record_filter_PREVIEW_ONLY").assertDoesNotExist()
        rule.onNodeWithText("切换标签").performClick()
        rule.waitForIdle()

        // The filter selection and filtered list are restored.
        rule.onNodeWithTag("record_filter_PREVIEW_ONLY").assertIsSelected()
        rule.onNodeWithText("仅识别应用").assertExists()
        rule.onNodeWithText("已跳过应用").assertDoesNotExist()
        rule.onNodeWithText("昨天").assertDoesNotExist()
    }
}
