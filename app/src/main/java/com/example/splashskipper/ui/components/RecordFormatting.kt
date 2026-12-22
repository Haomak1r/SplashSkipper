package com.example.splashskipper.ui.components

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val CLOCK_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val HOUR_MINUTE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

fun formatClock(timestampMs: Long): String =
    Instant.ofEpochMilli(timestampMs).atZone(ZoneId.systemDefault()).format(CLOCK_FORMATTER)

fun formatHourMinute(timestampMs: Long): String =
    Instant.ofEpochMilli(timestampMs).atZone(ZoneId.systemDefault()).format(HOUR_MINUTE_FORMATTER)

fun formatDateTime(timestampMs: Long): String {
    val date = recordLocalDate(timestampMs)
    return "${date.monthValue}月${date.dayOfMonth}日 ${formatClock(timestampMs)}"
}

fun recordLocalDate(timestampMs: Long): LocalDate =
    Instant.ofEpochMilli(timestampMs).atZone(ZoneId.systemDefault()).toLocalDate()

fun formatDayLabel(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> "今天"
    today.minusDays(1) -> "昨天"
    else -> "${date.monthValue}月${date.dayOfMonth}日"
}
