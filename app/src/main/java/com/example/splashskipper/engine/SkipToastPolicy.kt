package com.example.splashskipper.engine

import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.data.SkipRecord

/**
 * Pure policy for the optional skip feedback Toast. Only successful/user-relevant outcomes
 * produce a short message; NO_MATCH, SAFE_ABORT and CLICK_FAILED stay silent to avoid noise.
 * Messages contain only the app display name and the outcome, never screen text.
 */
object SkipToastPolicy {
    fun messageFor(result: RecordResult, reasonCode: String?, appName: String): String? = when (result) {
        RecordResult.CLICK_VERIFIED_GONE ->
            "已跳过「$appName」的开屏广告"
        RecordResult.MATCH_ONLY -> when (reasonCode) {
            ReasonCodes.PREVIEW_MODE ->
                "已识别到「$appName」的跳过按钮（仅识别，未点击）"
            ReasonCodes.WEAK_RULE_NEEDS_PREVIEW ->
                "已识别到「$appName」的跳过按钮，确认记录后可开启自动点击"
            else -> null
        }
        RecordResult.CLICK_DISPATCHED,
        RecordResult.NO_MATCH,
        RecordResult.SAFE_ABORT,
        RecordResult.CLICK_FAILED,
        RecordResult.JUMP_REVERTED -> null
    }

    fun messageFor(record: SkipRecord, appName: String): String? =
        messageFor(record.result, record.reasonCode, appName)
}
