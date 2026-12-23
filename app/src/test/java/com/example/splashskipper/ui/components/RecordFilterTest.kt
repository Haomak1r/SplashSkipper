package com.example.splashskipper.ui.components

import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.SkipRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordFilterTest {
    private fun record(id: Long, result: RecordResult) = SkipRecord(
        id = id,
        timestampMs = 1_700_000_000_000L + id,
        packageName = "com.example.app$id",
        result = result
    )

    @Test
    fun chipLabelsAndResultMappingsAreExact() {
        assertEquals(
            listOf("全部", "已跳过", "仅识别", "已点击", "误触回弹", "未成功"),
            RecordFilter.entries.map { it.label }
        )
        fun matching(result: RecordResult): List<RecordFilter> =
            RecordFilter.entries.filter { it.matches(record(1, result)) }

        assertEquals(listOf(RecordFilter.ALL, RecordFilter.VERIFIED), matching(RecordResult.CLICK_VERIFIED_GONE))
        assertEquals(listOf(RecordFilter.ALL, RecordFilter.PREVIEW_ONLY), matching(RecordResult.MATCH_ONLY))
        assertEquals(listOf(RecordFilter.ALL, RecordFilter.DISPATCHED), matching(RecordResult.CLICK_DISPATCHED))
        assertEquals(listOf(RecordFilter.ALL, RecordFilter.REVERTED), matching(RecordResult.JUMP_REVERTED))
        assertEquals(listOf(RecordFilter.ALL, RecordFilter.UNSUCCESSFUL), matching(RecordResult.CLICK_FAILED))
        assertEquals(listOf(RecordFilter.ALL, RecordFilter.UNSUCCESSFUL), matching(RecordResult.SAFE_ABORT))
        assertEquals(listOf(RecordFilter.ALL, RecordFilter.UNSUCCESSFUL), matching(RecordResult.NO_MATCH))
    }

    @Test
    fun filterRecordsPreservesOrderAndGroupsUnsuccessfulResults() {
        val records = listOf(
            record(1, RecordResult.CLICK_VERIFIED_GONE),
            record(2, RecordResult.MATCH_ONLY),
            record(3, RecordResult.CLICK_DISPATCHED),
            record(4, RecordResult.NO_MATCH),
            record(5, RecordResult.SAFE_ABORT),
            record(6, RecordResult.CLICK_FAILED),
            record(7, RecordResult.CLICK_VERIFIED_GONE),
            record(8, RecordResult.JUMP_REVERTED)
        )
        assertEquals(records, filterRecords(records, RecordFilter.ALL))
        assertEquals(listOf(1L, 7L), filterRecords(records, RecordFilter.VERIFIED).map { it.id })
        assertEquals(listOf(2L), filterRecords(records, RecordFilter.PREVIEW_ONLY).map { it.id })
        assertEquals(listOf(3L), filterRecords(records, RecordFilter.DISPATCHED).map { it.id })
        assertEquals(listOf(8L), filterRecords(records, RecordFilter.REVERTED).map { it.id })
        assertEquals(listOf(4L, 5L, 6L), filterRecords(records, RecordFilter.UNSUCCESSFUL).map { it.id })
        assertTrue(filterRecords(emptyList(), RecordFilter.VERIFIED).isEmpty())
        assertTrue(filterRecords(emptyList(), RecordFilter.ALL).isEmpty())
        assertTrue(filterRecords(listOf(record(1, RecordResult.MATCH_ONLY)), RecordFilter.VERIFIED).isEmpty())
    }
}
