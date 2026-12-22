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

class RecordListBuilderTest {
    private val zone = ZoneId.systemDefault()
    private fun epochMs(dateTime: LocalDateTime): Long = dateTime.atZone(zone).toInstant().toEpochMilli()

    private fun sameDayRecords(count: Int, day: LocalDate = LocalDate.of(2026, 12, 22)): List<SkipRecord> {
        val base = day.atStartOfDay().plusHours(8).plusMinutes(30)
        return (0 until count).map { i ->
            SkipRecord(
                id = 10_000L + i,
                timestampMs = epochMs(base.plusSeconds(i.toLong())),
                packageName = "com.example.app${i % 3}",
                result = if (i % 2 == 0) RecordResult.CLICK_DISPATCHED else RecordResult.MATCH_ONLY,
                ruleId = "rule.skip.ad",
                candidateType = "STRONG_TEXT",
                reasonCode = if (i % 2 == 0) null else ReasonCodes.PREVIEW_MODE
            )
        }.sortedByDescending { it.timestampMs }
    }

    @Test
    fun twoHundredSameDayRecordsProduceOneHeaderAndTwoHundredRecordItemsWithUniqueKeys() {
        val today = LocalDate.of(2026, 12, 22)
        val records = sameDayRecords(200, today)
        val entries = buildRecordListEntries(records, today)

        assertEquals("1 day header + 200 record items", 201, entries.size)
        val headers = entries.filterIsInstance<RecordListEntry.DayHeader>()
        val items = entries.filterIsInstance<RecordListEntry.RecordItem>()
        assertEquals(1, headers.size)
        assertEquals(200, items.size)
        assertEquals("今天", headers.single().label)
        assertEquals(200, items.map { it.record.id }.toSet().size)
        assertEquals(records.map { it.id }, items.map { it.record.id })

        // Every LazyColumn key is unique (required by Compose LazyColumn).
        val keys = entries.map { it.key }
        assertEquals(201, keys.size)
        assertEquals(201, keys.toSet().size)
        assertTrue(entries.first() is RecordListEntry.DayHeader)
        assertEquals(entries.first().key, "day-$today")
        assertTrue(items.first().key.startsWith("record-"))
        // First/last flags mark the boundaries of each day group.
        assertEquals(1, items.count { it.isFirstInDay })
        assertEquals(1, items.count { it.isLastInDay })
        assertTrue(items.first().isFirstInDay)
        assertTrue(items.last().isLastInDay)
    }

    @Test
    fun groupsByLocalDateWithDayHeadersAndPreservesDescendingOrder() {
        val today = LocalDate.of(2026, 12, 22)
        val yesterday = today.minusDays(1)
        val older = LocalDate.of(2026, 12, 20)
        val records = listOf(
            SkipRecord(id = 1, timestampMs = epochMs(today.atTime(9, 0)), packageName = "a", result = RecordResult.NO_MATCH),
            SkipRecord(id = 2, timestampMs = epochMs(today.atTime(8, 0)), packageName = "a", result = RecordResult.MATCH_ONLY),
            SkipRecord(id = 3, timestampMs = epochMs(yesterday.atTime(23, 59)), packageName = "b", result = RecordResult.CLICK_DISPATCHED),
            SkipRecord(id = 4, timestampMs = epochMs(older.atTime(12, 0)), packageName = "c", result = RecordResult.SAFE_ABORT)
        )
        val entries = buildRecordListEntries(records, today)
        assertEquals(4 + 3, entries.size)
        val headers = entries.filterIsInstance<RecordListEntry.DayHeader>()
        assertEquals(listOf("今天", "昨天", "12月20日"), headers.map { it.label })
        assertEquals(listOf(today, yesterday, older), headers.map { it.date })
        val items = entries.filterIsInstance<RecordListEntry.RecordItem>()
        assertEquals(listOf(1L, 2L, 3L, 4L), items.map { it.record.id })
        assertEquals(listOf(true, false, true, true), items.map { it.isFirstInDay })
        assertEquals(listOf(false, true, true, true), items.map { it.isLastInDay })
        val keys = entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun duplicateRecordIdsStillProduceUniqueKeys() {
        val today = LocalDate.of(2026, 12, 22)
        val ts = epochMs(today.atTime(10, 0))
        val records = listOf(
            SkipRecord(id = 7, timestampMs = ts, packageName = "a", result = RecordResult.NO_MATCH),
            SkipRecord(id = 7, timestampMs = ts - 1, packageName = "b", result = RecordResult.NO_MATCH)
        )
        val entries = buildRecordListEntries(records, today)
        val keys = entries.map { it.key }
        assertEquals(3, keys.size)
        assertEquals(3, keys.toSet().size)
        val first = keys.first { it.startsWith("record-") }
        assertTrue(first == "record-7")
        assertTrue(keys.any { it == "record-7#1" })
    }

    @Test
    fun emptyRecordsProduceNoEntries() {
        assertTrue(buildRecordListEntries(emptyList(), LocalDate.of(2026, 12, 22)).isEmpty())
    }
}
