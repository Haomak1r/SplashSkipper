package com.example.splashskipper.ui.components

import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.data.SkipRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RecordSummaryTest {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 22)

    private fun epochMs(dateTime: LocalDateTime): Long =
        dateTime.atZone(zone).toInstant().toEpochMilli()

    private fun record(
        id: Long,
        pkg: String,
        time: LocalDateTime,
        result: RecordResult,
        reason: String? = null
    ) = SkipRecord(
        id = id,
        timestampMs = epochMs(time),
        packageName = pkg,
        result = result,
        reasonCode = reason
    )

    @Test
    fun latestRecordsByPackagePicksMostRecentRecordPerPackage() {
        val records = listOf(
            record(1, "com.example.a", LocalDateTime.of(2026, 12, 20, 8, 0), RecordResult.CLICK_DISPATCHED),
            record(2, "com.example.b", LocalDateTime.of(2026, 12, 21, 9, 0), RecordResult.NO_MATCH, ReasonCodes.MAX_SCANS_REACHED),
            record(3, "com.example.a", LocalDateTime.of(2026, 12, 22, 8, 12), RecordResult.CLICK_VERIFIED_GONE),
            record(4, "com.example.c", LocalDateTime.of(2026, 12, 22, 7, 0), RecordResult.SAFE_ABORT),
            record(5, "com.example.a", LocalDateTime.of(2026, 12, 21, 12, 0), RecordResult.MATCH_ONLY, ReasonCodes.PREVIEW_MODE)
        )
        val latest = latestRecordsByPackage(records)
        assertEquals(setOf("com.example.a", "com.example.b", "com.example.c"), latest.keys)
        assertEquals(3L, latest.getValue("com.example.a").id)
        assertEquals(2L, latest.getValue("com.example.b").id)
        assertEquals(4L, latest.getValue("com.example.c").id)
        assertTrue(latestRecordsByPackage(emptyList()).isEmpty())
    }

    @Test
    fun summaryFormatsRelativeDatesAndReusesChineseStatusLabels() {
        val skip = record(1, "com.example.a", LocalDateTime.of(2026, 12, 22, 8, 12), RecordResult.CLICK_VERIFIED_GONE)
        assertEquals("上次：已跳过 · 今天 08:12", appLastRecordSummary(skip, today))

        val legacyNoMatch = record(2, "com.example.a", LocalDateTime.of(2026, 12, 21, 21, 40), RecordResult.NO_MATCH, ReasonCodes.WINDOW_EXPIRED)
        assertEquals("上次：启动窗口内未发现跳过按钮 · 昨天 21:40", appLastRecordSummary(legacyNoMatch, today))

        val ambiguous = record(3, "com.example.a", LocalDateTime.of(2026, 12, 22, 9, 5), RecordResult.NO_MATCH, ReasonCodes.AMBIGUOUS_TARGETS)
        assertEquals("上次：发现多个相似按钮，已放弃 · 今天 09:05", appLastRecordSummary(ambiguous, today))

        val safeAbort = record(4, "com.example.a", LocalDateTime.of(2026, 12, 20, 18, 0), RecordResult.SAFE_ABORT)
        assertEquals("上次：安全中止 · 12月20日", appLastRecordSummary(safeAbort, today))

        val preview = record(5, "com.example.a", LocalDateTime.of(2026, 12, 22, 10, 0), RecordResult.MATCH_ONLY, ReasonCodes.PREVIEW_MODE)
        assertEquals("上次：仅匹配（未点击） · 今天 10:00", appLastRecordSummary(preview, today))

        val dispatched = record(6, "com.example.a", LocalDateTime.of(2026, 12, 21, 0, 5), RecordResult.CLICK_DISPATCHED)
        assertEquals("上次：点击已派发 · 昨天 00:05", appLastRecordSummary(dispatched, today))

        val failed = record(7, "com.example.a", LocalDateTime.of(2026, 12, 22, 11, 30), RecordResult.CLICK_FAILED, ReasonCodes.CLICK_FAILED)
        assertEquals("上次：点击失败 · 今天 11:30", appLastRecordSummary(failed, today))

        // No record: plain "尚未记录".
        assertEquals("尚未记录", appLastRecordSummary(null, today))
        // A record with NO_MATCH but no reason code still gets a readable fallback.
        val noReason = record(8, "com.example.a", LocalDateTime.of(2026, 12, 22, 12, 0), RecordResult.NO_MATCH)
        assertEquals("上次：未匹配 · 今天 12:00", appLastRecordSummary(noReason, today))

        // Near-miss diagnostics show the Chinese reason (with grid region) in the app row summary.
        val outside = record(9, "com.example.a", LocalDateTime.of(2026, 12, 22, 12, 5), RecordResult.NO_MATCH, ReasonCodes.NEAR_MISS_OUTSIDE_REGION)
            .copy(region = "右下")
        assertEquals("上次：发现疑似跳过按钮，但不在允许点击的区域（位置：右下） · 今天 12:05", appLastRecordSummary(outside, today))
        val weakSeen = record(10, "com.example.a", LocalDateTime.of(2026, 12, 22, 12, 6), RecordResult.NO_MATCH, ReasonCodes.WEAK_TEXT_SEEN)
        assertEquals(
            "上次：发现只写「跳过」的按钮。可在应用行的「更多选项」中开启弱文案识别，并先用仅识别验证 · 今天 12:06",
            appLastRecordSummary(weakSeen, today)
        )
        val reverted = record(11, "com.example.a", LocalDateTime.of(2026, 12, 22, 12, 7), RecordResult.JUMP_REVERTED)
        assertEquals("上次：已退出误触跳转 · 今天 12:07", appLastRecordSummary(reverted, today))
    }
}
