package com.example.splashskipper.ui.components

import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.SkipRecord
import java.time.DayOfWeek
import java.time.LocalDate

/** Number of calendar days shown in the records-page weekly skip chart (including today). */
const val WEEKLY_STATS_DAYS = 7

/** One day in the 7-day skip chart (list order is oldest -> newest, ending with today). */
data class DayStat(
    val date: LocalDate,
    /** Chinese weekday label such as "周三". */
    val weekdayLabel: String,
    /** Number of CLICK_VERIFIED_GONE records on this local date. */
    val verifiedCount: Int,
    val isToday: Boolean
) {
    /** Axis label under the bar: "今天" for today, otherwise the weekday label. */
    val displayLabel: String get() = if (isToday) "今天" else weekdayLabel
}

data class WeeklySkipStats(
    val days: List<DayStat>,
    val totalVerified: Int
) {
    /** Highest daily count in the window (0 when there are no verified skips). */
    val maxCount: Int get() = days.maxOfOrNull { it.verifiedCount } ?: 0

    /** True when no CLICK_VERIFIED_GONE record falls into the 7-day window. */
    val isEmpty: Boolean get() = totalVerified == 0
}

fun weekdayLabel(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
    DayOfWeek.MONDAY -> "周一"
    DayOfWeek.TUESDAY -> "周二"
    DayOfWeek.WEDNESDAY -> "周三"
    DayOfWeek.THURSDAY -> "周四"
    DayOfWeek.FRIDAY -> "周五"
    DayOfWeek.SATURDAY -> "周六"
    DayOfWeek.SUNDAY -> "周日"
}

/**
 * Builds the last 7 days (including [today], oldest first) of verified skip counts from local
 * records. Only CLICK_VERIFIED_GONE counts; every other result is ignored, and records outside
 * the 7-day window (before the start date or after today) are ignored. LocalDate arithmetic
 * handles month, year and leap-day boundaries correctly.
 */
fun buildWeeklySkipStats(records: List<SkipRecord>, today: LocalDate): WeeklySkipStats {
    val start = today.minusDays((WEEKLY_STATS_DAYS - 1).toLong())
    val counts = HashMap<LocalDate, Int>()
    for (record in records) {
        if (record.result != RecordResult.CLICK_VERIFIED_GONE) continue
        val date = recordLocalDate(record.timestampMs)
        if (date.isBefore(start) || date.isAfter(today)) continue
        counts[date] = (counts[date] ?: 0) + 1
    }
    val days = (0 until WEEKLY_STATS_DAYS).map { offset ->
        val date = start.plusDays(offset.toLong())
        DayStat(
            date = date,
            weekdayLabel = weekdayLabel(date.dayOfWeek),
            verifiedCount = counts[date] ?: 0,
            isToday = date == today
        )
    }
    return WeeklySkipStats(days = days, totalVerified = days.sumOf { it.verifiedCount })
}

/** One-sentence Chinese summary used as the merged accessibility contentDescription of the chart. */
fun weeklyStatsContentDescription(stats: WeeklySkipStats): String {
    val parts = stats.days.joinToString("，") { "${it.displayLabel} ${it.verifiedCount} 次" }
    return "最近 7 天跳过统计：$parts，共 ${stats.totalVerified} 次"
}
