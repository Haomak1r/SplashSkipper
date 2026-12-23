package com.example.splashskipper.ui.components

import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.SkipRecord

/**
 * Pure Chinese mappings for stored record codes. Records keep only codes; the UI shows plain
 * Chinese by default and exposes the raw codes only in the long-press detail dialog / raw copy.
 */
fun candidateTypeLabel(code: String?): String? = when (code) {
    null -> null
    "STRONG_TEXT" -> "文字按钮"
    "STRONG_DESCRIPTION" -> "按钮说明"
    "VIEW_ID" -> "控件 ID"
    "WEAK_TEXT" -> "弱文案按钮"
    "WEAK_DESCRIPTION" -> "弱按钮说明"
    else -> code
}

/**
 * Chinese label for a stored reason code. [region] is the optional coarse 3x3 grid cell stored
 * with near-miss diagnostics (e.g. "右下"); it is only used by NEAR_MISS_OUTSIDE_REGION.
 */
fun reasonCodeLabel(code: String?, region: String? = null): String? = when (code) {
    null -> null
    ReasonCodes.NEAR_MISS_OUTSIDE_REGION ->
        if (region.isNullOrBlank()) {
            "发现疑似跳过按钮，但不在允许点击的区域"
        } else {
            "发现疑似跳过按钮，但不在允许点击的区域（位置：$region）"
        }
    ReasonCodes.NEAR_MISS_TOO_LARGE -> "发现疑似跳过按钮，但尺寸过大"
    ReasonCodes.NEAR_MISS_TOO_SMALL -> "发现疑似跳过按钮，但尺寸过小"
    ReasonCodes.NEAR_MISS_DANGEROUS_CONTEXT -> "发现疑似跳过按钮，但周围包含需谨慎的内容"
    ReasonCodes.WEAK_TEXT_SEEN -> "发现只写「跳过」的按钮。可在应用行的「更多选项」中开启弱文案识别，并先用仅识别验证"
    ReasonCodes.PREVIEW_MODE -> "预览模式，只识别不点击"
    ReasonCodes.WEAK_RULE_NEEDS_PREVIEW -> "弱规则首次识别，先确认一次"
    ReasonCodes.WINDOW_EXPIRED -> "启动窗口内未发现跳过按钮"
    ReasonCodes.MAX_SCANS_REACHED -> "达到扫描上限仍未确认"
    ReasonCodes.LEFT_FOREGROUND -> "已离开应用"
    ReasonCodes.SCREEN_OFF -> "屏幕已关闭"
    ReasonCodes.NO_CANDIDATE -> "未发现符合条件的按钮"
    ReasonCodes.AMBIGUOUS_TARGETS -> "发现多个相似按钮，已放弃"
    ReasonCodes.ROOT_PACKAGE_MISMATCH -> "界面不属于目标应用"
    ReasonCodes.ROOT_UNAVAILABLE -> "暂时无法读取界面"
    ReasonCodes.TREE_INVALID -> "界面结构异常"
    ReasonCodes.SENSITIVE_PAGE_PASSWORD -> "检测到密码输入页面"
    ReasonCodes.SENSITIVE_PAGE_AUTH -> "检测到敏感授权页面"
    ReasonCodes.ONLY_FULLSCREEN_CLICKABLE -> "只能点全屏广告区域，已放弃"
    ReasonCodes.UNCONFIRMED_CLICK_AREA -> "无法确认点击区域"
    ReasonCodes.CLICK_ACTION_RETURNED_FALSE -> "系统未接受点击动作"
    ReasonCodes.GESTURE_REJECTED -> "手势被系统拒绝"
    ReasonCodes.GESTURE_CANCELLED -> "手势被系统取消"
    ReasonCodes.GESTURE_NOT_CONFIRMED -> "重扫后按钮位置不稳定，已放弃"
    ReasonCodes.GESTURE_IN_FLIGHT -> "上一次手势尚未结束"
    ReasonCodes.NODE_UNAVAILABLE -> "按钮控件已失效"
    ReasonCodes.CLICK_FAILED -> "点击未成功"
    ReasonCodes.CLICK_RESULT_UNKNOWN -> "未收到点击结果，已超时放弃"
    // Legacy extraction failure codes (pre-v0.4.2 records only; budgets are soft limits now).
    "TIME_BUDGET_EXCEEDED" -> "读取界面超时"
    "NODE_LIMIT_EXCEEDED" -> "界面元素过多，无法读取"
    "DEPTH_LIMIT_EXCEEDED" -> "界面层级过深，无法读取"
    "EXTRACTION_EXCEPTION" -> "读取界面失败"
    // v0.4.2: debug / long-press raw-details label for a soft-budget truncated read. Never
    // persisted as a record reason code on its own (truncated snapshots are evaluated normally).
    "EXTRACTION_TRUNCATED" -> "界面结构过大，已只读取按钮可能出现的位置"
    else -> code
}

/** Secondary line shown under a record row: Chinese candidate type / reason, never ruleId. */
fun recordDetailLine(record: SkipRecord): String? {
    val parts = listOfNotNull(
        record.candidateType?.let { candidateTypeLabel(it) },
        record.reasonCode?.let { reasonCodeLabel(it, record.region) },
        if (record.result == RecordResult.JUMP_REVERTED) {
            record.targetPackage?.takeIf { it.isNotBlank() }?.let { "已退出跳转到：$it" }
        } else {
            null
        }
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** Raw technical detail text for the long-press dialog and clipboard copy. */
fun recordRawDetails(record: SkipRecord, appLabel: String): String = buildString {
    appendLine("时间：${formatDateTime(record.timestampMs)}（${record.timestampMs}）")
    appendLine("应用：$appLabel（${record.packageName}）")
    appendLine("结果：${record.result.name}（${record.result.label}）")
    appendLine("规则 ID：${record.ruleId ?: "—"}")
    appendLine("候选类型：${record.candidateType ?: "—"}")
    appendLine("原因代码：${record.reasonCode ?: "—"}")
    appendLine("所在区域：${record.region ?: "—"}")
    appendLine("目标包名：${record.targetPackage ?: "—"}")
    append("记录 ID：${record.id}")
}
