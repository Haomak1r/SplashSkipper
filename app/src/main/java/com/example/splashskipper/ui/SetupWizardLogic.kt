package com.example.splashskipper.ui

import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.service.ServiceStatus

/** Number of pages in the first-run setup wizard. */
const val SETUP_TOTAL_STEPS = 6

/** Start destination: first-run wizard until completed, afterwards always the main home. */
fun setupStartRoute(setupCompleted: Boolean): String =
    if (setupCompleted) Routes.MAIN_HOME else Routes.SETUP

/** Top progress label, e.g. "第 1 / 6 步". */
fun setupStepLabel(stepIndex: Int, total: Int = SETUP_TOTAL_STEPS): String {
    val safeTotal = total.coerceAtLeast(1)
    val page = (stepIndex + 1).coerceIn(1, safeTotal)
    return "第 $page / $safeTotal 步"
}

/** Mode summary for the selected apps (derived from persisted AppConfig values). */
enum class SetupSelectedMode(val label: String) {
    NONE("未选择应用（可稍后在「应用」页选择）"),
    PREVIEW("仅识别（安全，先验证）"),
    AUTO_CLICK("自动点击（弱文案仍需先预览确认）")
}

fun setupSelectedMode(settings: AppSettings): SetupSelectedMode {
    val selected = settings.apps.values.filter { it.selected }
    return when {
        selected.isEmpty() -> SetupSelectedMode.NONE
        selected.all { it.autoClick } -> SetupSelectedMode.AUTO_CLICK
        else -> SetupSelectedMode.PREVIEW
    }
}

/** True when every currently selected app has autoClick enabled. */
fun setupAllSelectedAutoClick(settings: AppSettings): Boolean {
    val selected = settings.apps.values.filter { it.selected }
    return selected.isNotEmpty() && selected.all { it.autoClick }
}

fun serviceStatusShortLabel(status: ServiceStatus): String = when (status) {
    ServiceStatus.RUNNING -> "正在运行"
    ServiceStatus.CONFIRMING -> "正在确认服务状态…"
    ServiceStatus.AUTHORIZED_NOT_RUNNING -> "已授权但未运行"
    ServiceStatus.NOT_AUTHORIZED -> "未开启"
}

data class SetupSummary(
    val selectedCount: Int,
    val modeLabel: String,
    val serviceLabel: String,
    val serviceRunning: Boolean,
    val keepAliveLabel: String,
    val needsServiceAttention: Boolean
)

fun buildSetupSummary(
    settings: AppSettings,
    status: ServiceStatus,
    batteryOptimizationIgnored: Boolean
): SetupSummary {
    val keepAliveLabel = when {
        !settings.keepAliveNotificationEnabled -> "常驻通知已关闭"
        batteryOptimizationIgnored -> "常驻通知已开启 · 电池优化已忽略"
        else -> "常驻通知已开启 · 电池优化未忽略（可选）"
    }
    return SetupSummary(
        selectedCount = settings.selectedCount,
        modeLabel = setupSelectedMode(settings).label,
        serviceLabel = serviceStatusShortLabel(status),
        serviceRunning = status == ServiceStatus.RUNNING,
        keepAliveLabel = keepAliveLabel,
        needsServiceAttention = status == ServiceStatus.NOT_AUTHORIZED ||
            status == ServiceStatus.AUTHORIZED_NOT_RUNNING
    )
}
