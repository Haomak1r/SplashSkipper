package com.example.splashskipper.ui.components

import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.SkipRecord
import java.time.LocalDate

/**
 * Latest record per package from the (at most 200) locally stored records. Records are already
 * sorted newest-first by RecordsRepository, but the timestamp comparison keeps this correct for
 * any input order. Derived once in the ViewModel, never iterated per composition.
 */
fun latestRecordsByPackage(records: List<SkipRecord>): Map<String, SkipRecord> {
    val latest = LinkedHashMap<String, SkipRecord>()
    for (record in records) {
        val existing = latest[record.packageName]
        if (existing == null || record.timestampMs > existing.timestampMs) {
            latest[record.packageName] = record
        }
    }
    return latest
}

/** Short user-readable outcome for the App list subtitle; reuses RecordLabels Chinese mappings. */
fun recordSummaryStatus(record: SkipRecord): String = when (record.result) {
    RecordResult.CLICK_VERIFIED_GONE -> "已跳过"
    RecordResult.CLICK_DISPATCHED -> "点击已派发"
    RecordResult.MATCH_ONLY -> "仅匹配（未点击）"
    RecordResult.NO_MATCH -> record.reasonCode?.let { reasonCodeLabel(it, record.region) } ?: "未匹配"
    RecordResult.SAFE_ABORT -> "安全中止"
    RecordResult.CLICK_FAILED -> "点击失败"
    RecordResult.JUMP_REVERTED -> "已退出误触跳转"
}

/**
 * App list subtitle summary, e.g. "上次：已跳过 · 今天 08:12" / "上次：安全中止 · 12月20日".
 * [today] is supplied by the caller from LocalDate.now() at composition time (never cached).
 */
fun appLastRecordSummary(record: SkipRecord?, today: LocalDate): String {
    if (record == null) return "尚未记录"
    val date = recordLocalDate(record.timestampMs)
    val datePart = when (date) {
        today -> "今天 ${formatHourMinute(record.timestampMs)}"
        today.minusDays(1) -> "昨天 ${formatHourMinute(record.timestampMs)}"
        else -> "${date.monthValue}月${date.dayOfMonth}日"
    }
    return "上次：${recordSummaryStatus(record)} · $datePart"
}
