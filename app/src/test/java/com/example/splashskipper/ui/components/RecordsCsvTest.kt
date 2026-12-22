package com.example.splashskipper.ui.components

import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.SkipRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RecordsCsvTest {
    private val zone = ZoneId.systemDefault()

    private fun ts(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute, second).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun emptyRecordsExportHeaderOnlyWithCrlfAndNoBom() {
        val csv = buildRecordsCsv(emptyList())
        assertEquals("时间,包名,结果,候选类型,规则ID,原因代码\r\n", csv)
        assertFalse(csv.startsWith(CSV_UTF8_BOM))
        assertTrue(csv.endsWith("\r\n"))
    }

    @Test
    fun recordsAreSortedNewestFirstWithChineseLabelsAndRawCodes() {
        val old = SkipRecord(
            id = 1L,
            timestampMs = ts(2026, 12, 20, 9, 5, 7),
            packageName = "com.example.old",
            result = RecordResult.NO_MATCH,
            ruleId = null,
            candidateType = null,
            reasonCode = "MAX_SCANS_REACHED"
        )
        val newest = SkipRecord(
            id = 2L,
            timestampMs = ts(2026, 12, 22, 8, 9, 10),
            packageName = "com.example.new",
            result = RecordResult.CLICK_VERIFIED_GONE,
            ruleId = "custom-text-1",
            candidateType = "WEAK_TEXT",
            reasonCode = null
        )
        val middle = SkipRecord(
            id = 3L,
            timestampMs = ts(2026, 12, 21, 23, 59, 59),
            packageName = "com.example.mid",
            result = RecordResult.MATCH_ONLY,
            ruleId = "rules@1.0.0",
            candidateType = "STRONG_DESCRIPTION",
            reasonCode = "PREVIEW_MODE"
        )
        val safeAbort = SkipRecord(
            id = 4L,
            timestampMs = ts(2026, 12, 19, 0, 0, 0),
            packageName = "com.example.abort",
            result = RecordResult.SAFE_ABORT,
            candidateType = "VIEW_ID",
            reasonCode = "TREE_INVALID"
        )
        // Input is deliberately unsorted: export is newest first (stable for equal timestamps).
        val csv = buildRecordsCsv(listOf(old, middle, newest, safeAbort))
        val expected =
            "时间,包名,结果,候选类型,规则ID,原因代码\r\n" +
                "2026-12-22 08:09:10,com.example.new,点击后按钮消失,弱文案按钮,custom-text-1,\r\n" +
                "2026-12-21 23:59:59,com.example.mid,仅匹配（未点击）,按钮说明,rules@1.0.0,PREVIEW_MODE\r\n" +
                "2026-12-20 09:05:07,com.example.old,未匹配,,,MAX_SCANS_REACHED\r\n" +
                "2026-12-19 00:00:00,com.example.abort,安全中止,控件 ID,,TREE_INVALID\r\n"
        assertEquals(expected, csv)
        // Every line uses CRLF: header + 4 records, each terminated by \r\n.
        assertEquals(6, csv.split("\r\n").size) // 5 rows + trailing empty segment
    }

    @Test
    fun fieldsWithCommasQuotesAndNewlinesAreEscapedPerRfc4180() {
        val tricky = SkipRecord(
            id = 1L,
            timestampMs = ts(2026, 12, 22, 10, 0, 0),
            packageName = "com.example,\"quoted\"",
            result = RecordResult.CLICK_FAILED,
            ruleId = "rule,\"id\"",
            candidateType = "TYPE,\"X\"\nY",
            reasonCode = "LINE1\r\nLINE2"
        )
        val csv = buildRecordsCsv(listOf(tricky))
        val expectedRow =
            "2026-12-22 10:00:00,\"com.example,\"\"quoted\"\"\",点击失败,\"TYPE,\"\"X\"\"\nY\",\"rule,\"\"id\"\"\",\"LINE1\r\nLINE2\"\r\n"
        assertEquals("时间,包名,结果,候选类型,规则ID,原因代码\r\n$expectedRow", csv)

        assertEquals("plain", escapeCsvField("plain"))
        assertEquals("", escapeCsvField(""))
        assertEquals("\"a,b\"", escapeCsvField("a,b"))
        assertEquals("\"a\"\"b\"", escapeCsvField("a\"b"))
        assertEquals("\"a\nb\"", escapeCsvField("a\nb"))
        assertEquals("\"a\rb\"", escapeCsvField("a\rb"))
        assertEquals("\"a\"\"b,c\"\"\"", escapeCsvField("a\"b,c\""))
    }

    @Test
    fun bomConstantAndExportFileName() {
        assertEquals("\uFEFF", CSV_UTF8_BOM)
        assertTrue(
            (CSV_UTF8_BOM + buildRecordsCsv(emptyList()))
                .startsWith("\uFEFF时间,包名,结果,候选类型,规则ID,原因代码\r\n")
        )
        assertEquals("SplashSkipper-records-20261222.csv", recordsCsvFileName(LocalDate.of(2026, 12, 22)))
        assertTrue(Regex("SplashSkipper-records-\\d{8}\\.csv").matches(recordsCsvFileName()))
    }
}
