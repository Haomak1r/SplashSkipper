package com.example.splashskipper.ui.components

import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.SkipRecord

/**
 * Result-based filter for the records page list (the weekly chart and counters always use all
 * records). Chip labels are user-facing Chinese:
 *  - 已跳过 (VERIFIED): CLICK_VERIFIED_GONE
 *  - 仅识别 (PREVIEW_ONLY): MATCH_ONLY
 *  - 已点击 (DISPATCHED): CLICK_DISPATCHED (click dispatched but not confirmed gone)
 *  - 误触回弹 (REVERTED): JUMP_REVERTED (accidental-jump guard returned via BACK)
 *  - 未成功 (UNSUCCESSFUL): CLICK_FAILED, SAFE_ABORT, NO_MATCH
 */
enum class RecordFilter(val label: String) {
    ALL("全部"),
    VERIFIED("已跳过"),
    PREVIEW_ONLY("仅识别"),
    DISPATCHED("已点击"),
    REVERTED("误触回弹"),
    UNSUCCESSFUL("未成功");

    fun matches(record: SkipRecord): Boolean = when (this) {
        ALL -> true
        VERIFIED -> record.result == RecordResult.CLICK_VERIFIED_GONE
        PREVIEW_ONLY -> record.result == RecordResult.MATCH_ONLY
        DISPATCHED -> record.result == RecordResult.CLICK_DISPATCHED
        REVERTED -> record.result == RecordResult.JUMP_REVERTED
        UNSUCCESSFUL -> record.result == RecordResult.CLICK_FAILED ||
            record.result == RecordResult.SAFE_ABORT ||
            record.result == RecordResult.NO_MATCH
    }
}

/** Filters records for display, preserving the original (newest-first) order. */
fun filterRecords(records: List<SkipRecord>, filter: RecordFilter): List<SkipRecord> =
    if (filter == RecordFilter.ALL) records else records.filter { filter.matches(it) }
