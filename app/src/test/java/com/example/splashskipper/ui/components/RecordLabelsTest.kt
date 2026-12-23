package com.example.splashskipper.ui.components

import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.data.SkipRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class RecordLabelsTest {

    @Test
    fun candidateTypesAreMappedToChinese() {
        assertEquals("文字按钮", candidateTypeLabel("STRONG_TEXT"))
        assertEquals("按钮说明", candidateTypeLabel("STRONG_DESCRIPTION"))
        assertEquals("控件 ID", candidateTypeLabel("VIEW_ID"))
        assertEquals("弱文案按钮", candidateTypeLabel("WEAK_TEXT"))
        assertEquals("弱按钮说明", candidateTypeLabel("WEAK_DESCRIPTION"))
        assertNull(candidateTypeLabel(null))
        assertEquals("SOME_NEW_CODE", candidateTypeLabel("SOME_NEW_CODE"))
    }

    @Test
    fun everyStoredReasonCodeHasAChineseLabel() {
        val allCodes = listOf(
            ReasonCodes.PREVIEW_MODE to "预览模式，只识别不点击",
            ReasonCodes.WEAK_RULE_NEEDS_PREVIEW to "弱规则首次识别，先确认一次",
            ReasonCodes.WINDOW_EXPIRED to "启动窗口内未发现跳过按钮",
            ReasonCodes.MAX_SCANS_REACHED to "达到扫描上限仍未确认",
            ReasonCodes.LEFT_FOREGROUND to "已离开应用",
            ReasonCodes.SCREEN_OFF to "屏幕已关闭",
            ReasonCodes.NO_CANDIDATE to "未发现符合条件的按钮",
            ReasonCodes.AMBIGUOUS_TARGETS to "发现多个相似按钮，已放弃",
            ReasonCodes.ROOT_PACKAGE_MISMATCH to "界面不属于目标应用",
            ReasonCodes.ROOT_UNAVAILABLE to "暂时无法读取界面",
            ReasonCodes.TREE_INVALID to "界面结构异常",
            ReasonCodes.SENSITIVE_PAGE_PASSWORD to "检测到密码输入页面",
            ReasonCodes.SENSITIVE_PAGE_AUTH to "检测到敏感授权页面",
            ReasonCodes.ONLY_FULLSCREEN_CLICKABLE to "只能点全屏广告区域，已放弃",
            ReasonCodes.UNCONFIRMED_CLICK_AREA to "无法确认点击区域",
            ReasonCodes.CLICK_ACTION_RETURNED_FALSE to "系统未接受点击动作",
            ReasonCodes.GESTURE_REJECTED to "手势被系统拒绝",
            ReasonCodes.GESTURE_CANCELLED to "手势被系统取消",
            ReasonCodes.GESTURE_NOT_CONFIRMED to "重扫后按钮位置不稳定，已放弃",
            ReasonCodes.GESTURE_IN_FLIGHT to "上一次手势尚未结束",
            ReasonCodes.NODE_UNAVAILABLE to "按钮控件已失效",
            ReasonCodes.CLICK_FAILED to "点击未成功",
            ReasonCodes.CLICK_RESULT_UNKNOWN to "未收到点击结果，已超时放弃",
            ReasonCodes.NEAR_MISS_OUTSIDE_REGION to "发现疑似跳过按钮，但不在允许点击的区域",
            ReasonCodes.NEAR_MISS_TOO_LARGE to "发现疑似跳过按钮，但尺寸过大",
            ReasonCodes.NEAR_MISS_TOO_SMALL to "发现疑似跳过按钮，但尺寸过小",
            ReasonCodes.NEAR_MISS_DANGEROUS_CONTEXT to "发现疑似跳过按钮，但周围包含需谨慎的内容",
            ReasonCodes.WEAK_TEXT_SEEN to "发现只写「跳过」的按钮。可在应用行的「更多选项」中开启弱文案识别，并先用仅识别验证",
            "TIME_BUDGET_EXCEEDED" to "读取界面超时",
            "NODE_LIMIT_EXCEEDED" to "界面元素过多，无法读取",
            "DEPTH_LIMIT_EXCEEDED" to "界面层级过深，无法读取",
            "EXTRACTION_EXCEPTION" to "读取界面失败",
            "EXTRACTION_TRUNCATED" to "界面结构过大，已只读取按钮可能出现的位置"
        )
        for ((code, expected) in allCodes) {
            assertEquals("mapping for $code", expected, reasonCodeLabel(code))
        }
        // ReasonCodes.GESTURE_CANCELLED is present and mapped (A4).
        assertEquals("GESTURE_CANCELLED", ReasonCodes.GESTURE_CANCELLED)
        assertEquals("手势被系统取消", reasonCodeLabel(ReasonCodes.GESTURE_CANCELLED))
        assertNull(reasonCodeLabel(null))
        assertEquals("UNKNOWN_CODE", reasonCodeLabel("UNKNOWN_CODE"))
    }

    @Test
    fun recordDetailLineHidesRuleIdAndShowsChineseOnly() {
        val ts = LocalDateTime.of(2026, 12, 22, 9, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val record = SkipRecord(
            id = 1,
            timestampMs = ts,
            packageName = "com.example.app",
            result = RecordResult.MATCH_ONLY,
            ruleId = "rule.skip.ad",
            candidateType = "STRONG_TEXT",
            reasonCode = ReasonCodes.PREVIEW_MODE
        )
        val line = recordDetailLine(record)
        assertEquals("文字按钮 · 预览模式，只识别不点击", line)
        assertFalse(line!!.contains("STRONG_TEXT"))
        assertFalse(line.contains("PREVIEW_MODE"))
        assertFalse(line.contains("rule.skip.ad"))
        assertFalse(line.contains("ruleId"))

        assertNull(recordDetailLine(record.copy(candidateType = null, reasonCode = null)))
        assertEquals("手势被系统取消", recordDetailLine(record.copy(candidateType = null, reasonCode = ReasonCodes.GESTURE_CANCELLED)))
    }

    @Test
    fun nearMissReasonLabelsIncludeGridRegionAndKeepRawCodeInDetails() {
        val ts = LocalDateTime.of(2026, 12, 23, 9, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val outside = SkipRecord(
            id = 9,
            timestampMs = ts,
            packageName = "com.example.app",
            result = RecordResult.NO_MATCH,
            candidateType = "STRONG_TEXT",
            reasonCode = ReasonCodes.NEAR_MISS_OUTSIDE_REGION,
            region = "右下"
        )
        assertEquals(
            "发现疑似跳过按钮，但不在允许点击的区域（位置：右下）",
            reasonCodeLabel(ReasonCodes.NEAR_MISS_OUTSIDE_REGION, "右下")
        )
        assertEquals(
            "文字按钮 · 发现疑似跳过按钮，但不在允许点击的区域（位置：右下）",
            recordDetailLine(outside)
        )
        val raw = recordRawDetails(outside, "示例")
        assertTrue(raw.contains("NEAR_MISS_OUTSIDE_REGION"))
        assertTrue(raw.contains("所在区域：右下"))

        val weak = outside.copy(candidateType = "WEAK_TEXT", reasonCode = ReasonCodes.WEAK_TEXT_SEEN, region = "右上")
        assertTrue(recordDetailLine(weak)!!.contains("发现只写「跳过」的按钮"))
        assertEquals("发现疑似跳过按钮，但尺寸过大", reasonCodeLabel(ReasonCodes.NEAR_MISS_TOO_LARGE))
        assertEquals("发现疑似跳过按钮，但尺寸过小", reasonCodeLabel(ReasonCodes.NEAR_MISS_TOO_SMALL))
        assertEquals("发现疑似跳过按钮，但周围包含需谨慎的内容", reasonCodeLabel(ReasonCodes.NEAR_MISS_DANGEROUS_CONTEXT))

        // Round 8 D: JUMP_REVERTED shows its Chinese label and the landing package in details.
        val reverted = outside.copy(
            candidateType = null,
            reasonCode = null,
            region = null,
            result = RecordResult.JUMP_REVERTED,
            targetPackage = "com.android.vending"
        )
        assertEquals("已退出误触跳转", reverted.result.label)
        assertEquals("已退出跳转到：com.android.vending", recordDetailLine(reverted))
        val revertedRaw = recordRawDetails(reverted, "示例")
        assertTrue(revertedRaw.contains("JUMP_REVERTED"))
        assertTrue(revertedRaw.contains("目标包名：com.android.vending"))
    }

    @Test
    fun rawDetailsContainOriginalCodesForLongPressDialogAndCopy() {
        val ts = LocalDateTime.of(2026, 12, 22, 9, 30, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val record = SkipRecord(
            id = 42,
            timestampMs = ts,
            packageName = "com.example.app",
            result = RecordResult.CLICK_FAILED,
            ruleId = "rule.skip.ad",
            candidateType = "VIEW_ID",
            reasonCode = ReasonCodes.GESTURE_CANCELLED
        )
        val raw = recordRawDetails(record, "示例应用")
        assertTrue(raw.contains("示例应用（com.example.app）"))
        assertTrue(raw.contains("CLICK_FAILED"))
        assertTrue(raw.contains("rule.skip.ad"))
        assertTrue(raw.contains("VIEW_ID"))
        assertTrue(raw.contains("GESTURE_CANCELLED"))
        assertTrue(raw.contains("42"))
        assertTrue(raw.contains(ts.toString()))
        assertNotNull(raw)
    }
}
