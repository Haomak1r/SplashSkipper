package com.example.splashskipper.ui

import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.service.ServiceStatus

/** The single primary "next step" shown on the home screen (C1). */
enum class HomeStepAction {
    OPEN_DISCLOSURE,
    OPEN_ACCESSIBILITY_SETTINGS,
    OPEN_APPS,
    OPEN_RECORDS
}

data class HomeNextStep(
    val title: String,
    val detail: String,
    val buttonText: String,
    val action: HomeStepAction
)

fun computeHomeNextStep(
    consentAccepted: Boolean,
    status: ServiceStatus,
    selectedInstalledConfigs: List<AppConfig>,
    selectedInstalledCount: Int
): HomeNextStep = when {
    !consentAccepted -> HomeNextStep(
        title = "先了解用途说明",
        detail = "同意无障碍用途说明后才会开始工作；本应用不会自动开启系统无障碍服务。",
        buttonText = "查看用途说明并开启",
        action = HomeStepAction.OPEN_DISCLOSURE
    )
    status == ServiceStatus.CONFIRMING -> HomeNextStep(
        title = "正在确认服务状态…",
        detail = "正在确认服务状态，请稍候。",
        buttonText = "查看无障碍设置",
        action = HomeStepAction.OPEN_ACCESSIBILITY_SETTINGS
    )
    status != ServiceStatus.RUNNING -> HomeNextStep(
        title = "开启系统无障碍服务",
        detail = "服务是否开启由系统控制，需要你在系统设置中手动开启。",
        buttonText = "去开启无障碍服务",
        action = HomeStepAction.OPEN_ACCESSIBILITY_SETTINGS
    )
    selectedInstalledCount <= 0 -> HomeNextStep(
        title = "选择要处理的应用",
        detail = "在「应用」里勾选要处理的应用；默认先用“仅识别”，确认可靠后再开启自动点击。",
        buttonText = "选择要处理的应用",
        action = HomeStepAction.OPEN_APPS
    )
    selectedInstalledConfigs.any { !it.autoClick && !it.everMatchedInPreview } -> HomeNextStep(
        title = "去打开应用试试",
        detail = "打开已勾选的应用后，回到「记录」查看识别结果。",
        buttonText = "打开应用后回来查看记录",
        action = HomeStepAction.OPEN_RECORDS
    )
    else -> HomeNextStep(
        title = "一切就绪",
        detail = "已选应用出现官方“跳过”按钮时会按你的设置处理。",
        buttonText = "查看无障碍设置",
        action = HomeStepAction.OPEN_ACCESSIBILITY_SETTINGS
    )
}

/**
 * Master switch subtitle reflects the EFFECTIVE state (F1): it never claims recognition is active
 * when the system service is not running or no app is selected.
 */
fun masterSwitchSubtitle(
    masterEnabled: Boolean,
    consentAccepted: Boolean,
    status: ServiceStatus,
    selectedInstalledCount: Int
): String = when {
    !masterEnabled || !consentAccepted -> "已关闭，不会识别或点击"
    status != ServiceStatus.RUNNING -> "已开启，等待系统服务运行"
    selectedInstalledCount <= 0 -> "已开启，尚未选择应用"
    else -> "已开启，正在处理你勾选的应用"
}

/** Status explanation line shown under the RUNNING badge on Home and Settings (C5). */
fun engineSubstatus(
    settings: AppSettings,
    status: ServiceStatus,
    selectedInstalledCount: Int
): String? {
    if (status != ServiceStatus.RUNNING) return null
    return when {
        !settings.masterEnabled -> "总开关已关闭"
        selectedInstalledCount <= 0 -> "尚未选择应用"
        else -> "已就绪，只处理你勾选的应用"
    }
}

enum class AppsEmptyAction {
    RETRY,
    REFRESH,
    CLEAR_SEARCH,
    SHOW_ALL
}

data class AppsEmptyState(
    val message: String,
    val actionLabel: String,
    val action: AppsEmptyAction
)

/**
 * Decides which empty/error state the Apps screen shows (F8), or null when rows are available.
 * Failure and refresh errors take precedence over the other empty states.
 */
fun appsEmptyState(
    initialLoading: Boolean,
    error: Boolean,
    totalInstalledApps: Int,
    installedSelectedCount: Int,
    uninstalledSelectedCount: Int,
    selectedOnly: Boolean,
    query: String,
    installedFilteredCount: Int,
    uninstalledFilteredCount: Int
): AppsEmptyState? {
    if (initialLoading) return null
    if (error && totalInstalledApps == 0) {
        return AppsEmptyState("读取应用列表失败", "重试", AppsEmptyAction.RETRY)
    }
    if (totalInstalledApps == 0) {
        return AppsEmptyState("没有找到可从桌面启动的应用", "刷新", AppsEmptyAction.REFRESH)
    }
    if (installedFilteredCount > 0 || uninstalledFilteredCount > 0) return null
    return when {
        selectedOnly && installedSelectedCount + uninstalledSelectedCount == 0 ->
            AppsEmptyState("还没有选择应用", "查看全部", AppsEmptyAction.SHOW_ALL)
        selectedOnly ->
            AppsEmptyState("已选择的应用中没有匹配项", "清除搜索", AppsEmptyAction.CLEAR_SEARCH)
        else ->
            AppsEmptyState("没有找到「${query.trim()}」", "清除搜索", AppsEmptyAction.CLEAR_SEARCH)
    }
}
