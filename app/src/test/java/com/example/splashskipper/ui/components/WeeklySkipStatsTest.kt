package com.example.splashskipper.ui.components

import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.SkipRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WeeklySkipStatsTest {
    private val zone = ZoneId.systemDefault()

    private var nextId = 1L
    private fun record(
        date: LocalDate,
        result: RecordResult = RecordResult.CLICK_VERIFIED_GONE,
        hour: Int = 12,
        packageName: String = "com.example.a"
    ): SkipRecord = SkipRecord(
        id = nextId++,
        timestampMs = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(),
        packageName = packageName,
        result = result
    )

    @Test
    fun emptyRecordsProduceSevenZeroDaysEndingToday() {
        val today = LocalDate.of(2026, 12, 22) // Tuesday
        val stats = buildWeeklySkipStats(emptyList(), today)

        assertEquals(7, stats.days.size)
        assertEquals(0, stats.totalVerified)
        assertEquals(0, stats.maxCount)
        assertTrue(stats.isEmpty)
        assertEquals(
            listOf(
                LocalDate.of(2026, 12, 16),
                LocalDate.of(2026, 12, 17),
                LocalDate.of(2026, 12, 18),
                LocalDate.of(2026, 12, 19),
                LocalDate.of(2026, 12, 20),
                LocalDate.of(2026, 12, 21),
                LocalDate.of(2026, 12, 22)
            ),
            stats.days.map { it.date }
        )
        assertEquals(listOf("周三", "周四", "周五", "周六", "周日", "周一", "周二"), stats.days.map { it.weekdayLabel })
        assertEquals(listOf("周三", "周四", "周五", "周六", "周日", "周一", "今天"), stats.days.map { it.displayLabel })
        assertTrue(stats.days.all { it.verifiedCount == 0 })
        assertEquals(listOf(false, false, false, false, false, false, true), stats.days.map { it.isToday })
        assertEquals(today, stats.days.last().date)
    }

    @Test
    fun onlyTodayVerifiedGoneRecordsCountAndOtherResultsAreIgnored() {
        val today = LocalDate.of(2026, 12, 22)
        val records = listOf(
            record(today, RecordResult.CLICK_VERIFIED_GONE, hour = 8, packageName = "com.example.a"),
            record(today, RecordResult.CLICK_VERIFIED_GONE, hour = 9, packageName = "com.example.b"),
            record(today, RecordResult.CLICK_DISPATCHED),
            record(today, RecordResult.MATCH_ONLY),
            record(today, RecordResult.NO_MATCH),
            record(today, RecordResult.SAFE_ABORT),
            record(today, RecordResult.CLICK_FAILED)
        )
        val stats = buildWeeklySkipStats(records, today)

        assertEquals(2, stats.totalVerified)
        assertEquals(2, stats.maxCount)
        assertFalse(stats.isEmpty)
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 2), stats.days.map { it.verifiedCount })
        assertEquals(2, stats.days.last().verifiedCount)
        assertTrue(stats.days.dropLast(1).all { it.verifiedCount == 0 })
    }

    @Test
    fun nonVerifiedResultsAloneProduceEmptyChart() {
        val today = LocalDate.of(2026, 12, 22)
        val records = listOf(RecordResult.CLICK_DISPATCHED, RecordResult.MATCH_ONLY, RecordResult.NO_MATCH, RecordResult.SAFE_ABORT, RecordResult.CLICK_FAILED)
            .map { record(today, it) }
        val stats = buildWeeklySkipStats(records, today)
        assertEquals(0, stats.totalVerified)
        assertTrue(stats.isEmpty)
        assertTrue(stats.days.all { it.verifiedCount == 0 })
    }

    @Test
    fun crossMonthWindowKeepsSevenConsecutiveDays() {
        val today = LocalDate.of(2026, 3, 2) // Monday
        val records = listOf(
            record(LocalDate.of(2026, 2, 24)), // first day of window (Tuesday)
            record(LocalDate.of(2026, 2, 28)),
            record(LocalDate.of(2026, 2, 28)),
            record(LocalDate.of(2026, 3, 1))
        )
        val stats = buildWeeklySkipStats(records, today)

        assertEquals(
            listOf(
                LocalDate.of(2026, 2, 24),
                LocalDate.of(2026, 2, 25),
                LocalDate.of(2026, 2, 26),
                LocalDate.of(2026, 2, 27),
                LocalDate.of(2026, 2, 28),
                LocalDate.of(2026, 3, 1),
                LocalDate.of(2026, 3, 2)
            ),
            stats.days.map { it.date }
        )
        assertEquals(listOf("周二", "周三", "周四", "周五", "周六", "周日", "今天"), stats.days.map { it.displayLabel })
        assertEquals(listOf(1, 0, 0, 0, 2, 1, 0), stats.days.map { it.verifiedCount })
        assertEquals(4, stats.totalVerified)
        assertEquals(2, stats.maxCount)
    }

    @Test
    fun crossYearWindowSpansDecemberAndJanuary() {
        val today = LocalDate.of(2026, 1, 2) // Friday
        val records = listOf(
            record(LocalDate.of(2025, 12, 27)),
            record(LocalDate.of(2025, 12, 31)),
            record(LocalDate.of(2026, 1, 1)),
            record(LocalDate.of(2026, 1, 1))
        )
        val stats = buildWeeklySkipStats(records, today)

        assertEquals(
            listOf(
                LocalDate.of(2025, 12, 27), // Saturday
                LocalDate.of(2025, 12, 28),
                LocalDate.of(2025, 12, 29),
                LocalDate.of(2025, 12, 30),
                LocalDate.of(2025, 12, 31),
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 2)
            ),
            stats.days.map { it.date }
        )
        assertEquals(listOf("周六", "周日", "周一", "周二", "周三", "周四", "今天"), stats.days.map { it.displayLabel })
        assertEquals(listOf(1, 0, 0, 0, 1, 2, 0), stats.days.map { it.verifiedCount })
        assertEquals(4, stats.totalVerified)
    }

    @Test
    fun leapYearFebruary29IsIncludedWhenInWindow() {
        // 2024 is a leap year: Mar 2 window is Feb 25 .. Mar 2 and includes Feb 29 (Thursday).
        val leapToday = LocalDate.of(2024, 3, 2)
        val records = listOf(
            record(LocalDate.of(2024, 2, 29), RecordResult.CLICK_VERIFIED_GONE, packageName = "com.example.a"),
            record(LocalDate.of(2024, 2, 29), RecordResult.CLICK_VERIFIED_GONE, packageName = "com.example.b"),
            record(LocalDate.of(2024, 3, 2))
        )
        val stats = buildWeeklySkipStats(records, leapToday)
        assertEquals(
            listOf(
                LocalDate.of(2024, 2, 25),
                LocalDate.of(2024, 2, 26),
                LocalDate.of(2024, 2, 27),
                LocalDate.of(2024, 2, 28),
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2024, 3, 1),
                LocalDate.of(2024, 3, 2)
            ),
            stats.days.map { it.date }
        )
        assertEquals("周四", stats.days[4].weekdayLabel)
        assertEquals(listOf(0, 0, 0, 0, 2, 0, 1), stats.days.map { it.verifiedCount })
        assertEquals(3, stats.totalVerified)

        // On Feb 29 itself the window is Feb 23 .. Feb 29 and today is marked as 今天 (Thursday).
        val onLeapDay = buildWeeklySkipStats(records, LocalDate.of(2024, 2, 29))
        assertEquals(LocalDate.of(2024, 2, 23), onLeapDay.days.first().date)
        assertEquals(7, onLeapDay.days.size)
        assertEquals("周四", onLeapDay.days.last().weekdayLabel)
        assertEquals("今天", onLeapDay.days.last().displayLabel)
        assertEquals(2, onLeapDay.days.last().verifiedCount)
        assertFalse(onLeapDay.days.any { it.date == LocalDate.of(2024, 3, 2) })

        // A non-leap year window never invents a Feb 29.
        val nonLeap = buildWeeklySkipStats(emptyList(), LocalDate.of(2025, 3, 2))
        assertEquals(
            listOf(
                LocalDate.of(2025, 2, 24),
                LocalDate.of(2025, 2, 25),
                LocalDate.of(2025, 2, 26),
                LocalDate.of(2025, 2, 27),
                LocalDate.of(2025, 2, 28),
                LocalDate.of(2025, 3, 1),
                LocalDate.of(2025, 3, 2)
            ),
            nonLeap.days.map { it.date }
        )
    }

    @Test
    fun recordsOutsideWindowOrInTheFutureAreIgnored() {
        val today = LocalDate.of(2026, 12, 22)
        val start = today.minusDays(6) // 2026-12-16
        val records = listOf(
            record(start.minusDays(1)), // 7 days ago: outside
            record(LocalDate.of(2026, 11, 30)),
            record(today.plusDays(1)), // future: outside
            record(start, RecordResult.CLICK_VERIFIED_GONE, hour = 0),
            record(today, RecordResult.CLICK_VERIFIED_GONE, hour = 23)
        )
        val stats = buildWeeklySkipStats(records, today)

        assertEquals(2, stats.totalVerified)
        assertEquals(1, stats.days.first().verifiedCount)
        assertEquals(1, stats.days.last().verifiedCount)
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 1), stats.days.map { it.verifiedCount })
        // The final milliseconds of the previous day also fall outside the window.
        val boundaryOutside = SkipRecord(
            id = 99,
            timestampMs = start.atStartOfDay(zone).toInstant().toEpochMilli() - 1L,
            packageName = "com.example.a",
            result = RecordResult.CLICK_VERIFIED_GONE
        )
        assertEquals(0, buildWeeklySkipStats(listOf(boundaryOutside), today).totalVerified)
    }

    @Test
    fun contentDescriptionSummarizesAllSevenDaysAndTotal() {
        val today = LocalDate.of(2026, 12, 22)
        val records = listOf(
            record(LocalDate.of(2026, 12, 17)), // Thursday
            record(LocalDate.of(2026, 12, 17)),
            record(LocalDate.of(2026, 12, 18)), // Friday
            record(today),
            record(today)
        )
        val stats = buildWeeklySkipStats(records, today)
        assertEquals(
            "最近 7 天跳过统计：周三 0 次，周四 2 次，周五 1 次，周六 0 次，周日 0 次，周一 0 次，今天 2 次，共 5 次",
            weeklyStatsContentDescription(stats)
        )
        val empty = buildWeeklySkipStats(emptyList(), today)
        assertEquals(
            "最近 7 天跳过统计：周三 0 次，周四 0 次，周五 0 次，周六 0 次，周日 0 次，周一 0 次，今天 0 次，共 0 次",
            weeklyStatsContentDescription(empty)
        )
    }
}
