package com.example.splashskipper.engine

import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.data.SkipRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SkipToastPolicyTest {

    @Test
    fun verifiedGoneShowsSkippedToastWithAppName() {
        assertEquals(
            "已跳过「示例应用」的开屏广告",
            SkipToastPolicy.messageFor(RecordResult.CLICK_VERIFIED_GONE, null, "示例应用")
        )
        assertEquals(
            "已跳过「示例应用」的开屏广告",
            SkipToastPolicy.messageFor(RecordResult.CLICK_VERIFIED_GONE, ReasonCodes.PREVIEW_MODE, "示例应用")
        )
    }

    @Test
    fun previewAndWeakPendingProduceDistinctRecognitionMessages() {
        assertEquals(
            "已识别到「示例应用」的跳过按钮（仅识别，未点击）",
            SkipToastPolicy.messageFor(RecordResult.MATCH_ONLY, ReasonCodes.PREVIEW_MODE, "示例应用")
        )
        assertEquals(
            "已识别到「示例应用」的跳过按钮，确认记录后可开启自动点击",
            SkipToastPolicy.messageFor(RecordResult.MATCH_ONLY, ReasonCodes.WEAK_RULE_NEEDS_PREVIEW, "示例应用")
        )
        // MATCH_ONLY without a preview/weak reason (defensive) stays silent.
        assertNull(SkipToastPolicy.messageFor(RecordResult.MATCH_ONLY, null, "示例应用"))
        assertNull(SkipToastPolicy.messageFor(RecordResult.MATCH_ONLY, "OTHER_REASON", "示例应用"))
    }

    @Test
    fun otherResultsNeverToast() {
        for (result in listOf(
            RecordResult.CLICK_DISPATCHED,
            RecordResult.NO_MATCH,
            RecordResult.SAFE_ABORT,
            RecordResult.CLICK_FAILED,
            RecordResult.JUMP_REVERTED
        )) {
            assertNull("$result must not toast", SkipToastPolicy.messageFor(result, null, "示例应用"))
            assertNull("$result must not toast", SkipToastPolicy.messageFor(result, ReasonCodes.PREVIEW_MODE, "示例应用"))
        }
        assertNull(SkipToastPolicy.messageFor(RecordResult.CLICK_FAILED, ReasonCodes.GESTURE_CANCELLED, "示例应用"))
        assertNull(SkipToastPolicy.messageFor(RecordResult.NO_MATCH, ReasonCodes.MAX_SCANS_REACHED, "示例应用"))
        assertNull(SkipToastPolicy.messageFor(RecordResult.SAFE_ABORT, ReasonCodes.SENSITIVE_PAGE_PASSWORD, "示例应用"))
    }

    @Test
    fun recordOverloadUsesResultAndReasonCode() {
        val preview = SkipRecord(
            id = 1L,
            timestampMs = 1000L,
            packageName = "com.example.a",
            result = RecordResult.MATCH_ONLY,
            reasonCode = ReasonCodes.PREVIEW_MODE
        )
        assertEquals("已识别到「应用A」的跳过按钮（仅识别，未点击）", SkipToastPolicy.messageFor(preview, "应用A"))

        val verified = preview.copy(result = RecordResult.CLICK_VERIFIED_GONE, reasonCode = null)
        assertEquals("已跳过「应用A」的开屏广告", SkipToastPolicy.messageFor(verified, "应用A"))

        val failed = preview.copy(result = RecordResult.CLICK_FAILED, reasonCode = ReasonCodes.CLICK_FAILED)
        assertNull(SkipToastPolicy.messageFor(failed, "应用A"))
    }
}
