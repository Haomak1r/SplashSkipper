package com.example.splashskipper.ui

import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.service.computeServiceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiLogicTest {

    // ---------------------------------------------------------------- C1: home next step

    @Test
    fun homeNextStepFollowsTheFiveStates() {
        // 1) Not consented -> read disclosure and enable.
        val notConsented = computeHomeNextStep(
            consentAccepted = false,
            status = ServiceStatus.NOT_AUTHORIZED,
            selectedInstalledConfigs = emptyList(),
            selectedInstalledCount = 0
        )
        assertEquals("查看用途说明并开启", notConsented.buttonText)
        assertEquals(HomeStepAction.OPEN_DISCLOSURE, notConsented.action)

        // 2) Consented but system service not running -> open accessibility settings.
        val notRunning = computeHomeNextStep(
            consentAccepted = true,
            status = ServiceStatus.AUTHORIZED_NOT_RUNNING,
            selectedInstalledConfigs = emptyList(),
            selectedInstalledCount = 0
        )
        assertEquals("去开启无障碍服务", notRunning.buttonText)
        assertEquals(HomeStepAction.OPEN_ACCESSIBILITY_SETTINGS, notRunning.action)

        val notAuthorized = computeHomeNextStep(
            consentAccepted = true,
            status = ServiceStatus.NOT_AUTHORIZED,
            selectedInstalledConfigs = emptyList(),
            selectedInstalledCount = 0
        )
        assertEquals("去开启无障碍服务", notAuthorized.buttonText)
        assertEquals(HomeStepAction.OPEN_ACCESSIBILITY_SETTINGS, notAuthorized.action)

        // 2b) Confirming is neutral: no repair advice, neutral button.
        val confirming = computeHomeNextStep(
            consentAccepted = true,
            status = ServiceStatus.CONFIRMING,
            selectedInstalledConfigs = emptyList(),
            selectedInstalledCount = 0
        )
        assertEquals("正在确认服务状态…", confirming.title)
        assertEquals("查看无障碍设置", confirming.buttonText)
        assertEquals(HomeStepAction.OPEN_ACCESSIBILITY_SETTINGS, confirming.action)
        assertFalse(confirming.detail.contains("已授权但未运行"))

        // 3) Running but no app selected -> choose apps.
        val noApps = computeHomeNextStep(
            consentAccepted = true,
            status = ServiceStatus.RUNNING,
            selectedInstalledConfigs = emptyList(),
            selectedInstalledCount = 0
        )
        assertEquals("选择要处理的应用", noApps.buttonText)
        assertEquals(HomeStepAction.OPEN_APPS, noApps.action)

        // 4) An app is in preview without a preview match yet -> open app, then check records.
        val preview = computeHomeNextStep(
            consentAccepted = true,
            status = ServiceStatus.RUNNING,
            selectedInstalledConfigs = listOf(
                AppConfig(selected = true, autoClick = false, everMatchedInPreview = false),
                AppConfig(selected = true, autoClick = true, everMatchedInPreview = false)
            ),
            selectedInstalledCount = 2
        )
        assertEquals("打开应用后回来查看记录", preview.buttonText)
        assertEquals(HomeStepAction.OPEN_RECORDS, preview.action)

        // 5) Everything ready -> "一切就绪" + open accessibility settings.
        val readyAllAuto = computeHomeNextStep(
            consentAccepted = true,
            status = ServiceStatus.RUNNING,
            selectedInstalledConfigs = listOf(AppConfig(selected = true, autoClick = true)),
            selectedInstalledCount = 1
        )
        assertEquals("一切就绪", readyAllAuto.title)
        assertEquals("查看无障碍设置", readyAllAuto.buttonText)
        assertEquals(HomeStepAction.OPEN_ACCESSIBILITY_SETTINGS, readyAllAuto.action)

        val readyPreviewVerified = computeHomeNextStep(
            consentAccepted = true,
            status = ServiceStatus.RUNNING,
            selectedInstalledConfigs = listOf(
                AppConfig(selected = true, autoClick = false, everMatchedInPreview = true)
            ),
            selectedInstalledCount = 1
        )
        assertEquals("一切就绪", readyPreviewVerified.title)
        assertEquals("查看无障碍设置", readyPreviewVerified.buttonText)
    }

    // ---------------------------------------------------------------- F1: master switch subtitle

    @Test
    fun masterSwitchSubtitleReflectsEffectiveState() {
        val all = listOf(
            masterSwitchSubtitle(false, true, ServiceStatus.RUNNING, 2),
            masterSwitchSubtitle(true, false, ServiceStatus.NOT_AUTHORIZED, 2),
            masterSwitchSubtitle(true, true, ServiceStatus.NOT_AUTHORIZED, 2),
            masterSwitchSubtitle(true, true, ServiceStatus.AUTHORIZED_NOT_RUNNING, 2),
            masterSwitchSubtitle(true, true, ServiceStatus.CONFIRMING, 2),
            masterSwitchSubtitle(true, true, ServiceStatus.RUNNING, 0),
            masterSwitchSubtitle(true, true, ServiceStatus.RUNNING, 2)
        )
        // Never claims recognition is active based on masterEnabled alone.
        for (subtitle in all) {
            assertFalse("must not claim 自动识别已启用: $subtitle", subtitle.contains("自动识别已启用"))
        }
        assertEquals("已关闭，不会识别或点击", all[0])
        assertEquals("已关闭，不会识别或点击", all[1])
        // Consented + master on + system service not running: consistent with "未授权", no false claim.
        assertEquals("已开启，等待系统服务运行", all[2])
        assertEquals("已开启，等待系统服务运行", all[3])
        assertEquals("已开启，等待系统服务运行", all[4])
        assertEquals("已开启，尚未选择应用", all[5])
        assertEquals("已开启，正在处理你勾选的应用", all[6])
    }

    // ---------------------------------------------------------------- C5: running substatus

    @Test
    fun engineSubstatusOnlyShownWhileRunning() {
        val base = AppSettings(consentAccepted = true, masterEnabled = true)
        assertEquals("已就绪，只处理你勾选的应用", engineSubstatus(base, ServiceStatus.RUNNING, 1))
        assertEquals("尚未选择应用", engineSubstatus(base, ServiceStatus.RUNNING, 0))
        assertEquals("总开关已关闭", engineSubstatus(base.copy(masterEnabled = false), ServiceStatus.RUNNING, 1))
        assertNull(engineSubstatus(base, ServiceStatus.CONFIRMING, 1))
        assertNull(engineSubstatus(base, ServiceStatus.AUTHORIZED_NOT_RUNNING, 1))
        assertNull(engineSubstatus(base, ServiceStatus.NOT_AUTHORIZED, 1))
    }

    // ---------------------------------------------------------------- C5 / F4: service status

    @Test
    fun serviceStatusHandlesConfirmingWindowAndConnection() {
        val noConsent = AppSettings(consentAccepted = false)
        val consented = AppSettings(consentAccepted = true)
        assertEquals(ServiceStatus.NOT_AUTHORIZED, computeServiceStatus(noConsent, true, true, false))
        assertEquals(ServiceStatus.NOT_AUTHORIZED, computeServiceStatus(consented, false, false, false))
        // Right after returning from system settings: system enabled, service not connected yet.
        assertEquals(ServiceStatus.CONFIRMING, computeServiceStatus(consented, true, false, confirming = true))
        // After the 1.5s window expires it becomes the abnormal state.
        assertEquals(ServiceStatus.AUTHORIZED_NOT_RUNNING, computeServiceStatus(consented, true, false, confirming = false))
        // Connected wins and ends the confirming window immediately.
        assertEquals(ServiceStatus.RUNNING, computeServiceStatus(consented, true, true, confirming = true))
        assertEquals(ServiceStatus.RUNNING, computeServiceStatus(consented, true, true, confirming = false))
        // A connected service is running even if the cached system flag has not refreshed yet.
        assertEquals(ServiceStatus.RUNNING, computeServiceStatus(consented, false, true, confirming = false))
    }

    // ---------------------------------------------------------------- F8: apps empty states

    @Test
    fun appsEmptyStatesCoverAllFiveCasesAndTransitions() {
        // Loading -> no empty card.
        assertNull(
            appsEmptyState(
                initialLoading = true, error = false, totalInstalledApps = 0,
                installedSelectedCount = 0, uninstalledSelectedCount = 0, selectedOnly = false,
                query = "", installedFilteredCount = 0, uninstalledFilteredCount = 0
            )
        )
        // a) Initial read failure.
        assertEquals(
            AppsEmptyState("读取应用列表失败", "重试", AppsEmptyAction.RETRY),
            appsEmptyState(
                initialLoading = false, error = true, totalInstalledApps = 0,
                installedSelectedCount = 0, uninstalledSelectedCount = 0, selectedOnly = false,
                query = "", installedFilteredCount = 0, uninstalledFilteredCount = 0
            )
        )
        // b) Device has no launchable apps.
        assertEquals(
            AppsEmptyState("没有找到可从桌面启动的应用", "刷新", AppsEmptyAction.REFRESH),
            appsEmptyState(
                initialLoading = false, error = false, totalInstalledApps = 0,
                installedSelectedCount = 0, uninstalledSelectedCount = 0, selectedOnly = false,
                query = "", installedFilteredCount = 0, uninstalledFilteredCount = 0
            )
        )
        // c) Search has no results.
        assertEquals(
            AppsEmptyState("没有找到「wechat」", "清除搜索", AppsEmptyAction.CLEAR_SEARCH),
            appsEmptyState(
                initialLoading = false, error = false, totalInstalledApps = 5,
                installedSelectedCount = 2, uninstalledSelectedCount = 0, selectedOnly = false,
                query = " wechat ", installedFilteredCount = 0, uninstalledFilteredCount = 0
            )
        )
        // d) Selected-only filter with nothing selected.
        assertEquals(
            AppsEmptyState("还没有选择应用", "查看全部", AppsEmptyAction.SHOW_ALL),
            appsEmptyState(
                initialLoading = false, error = false, totalInstalledApps = 5,
                installedSelectedCount = 0, uninstalledSelectedCount = 0, selectedOnly = true,
                query = "", installedFilteredCount = 0, uninstalledFilteredCount = 0
            )
        )
        // e) Selected-only + search with no match among selected apps.
        assertEquals(
            AppsEmptyState("已选择的应用中没有匹配项", "清除搜索", AppsEmptyAction.CLEAR_SEARCH),
            appsEmptyState(
                initialLoading = false, error = false, totalInstalledApps = 5,
                installedSelectedCount = 2, uninstalledSelectedCount = 0, selectedOnly = true,
                query = "zzz", installedFilteredCount = 0, uninstalledFilteredCount = 0
            )
        )
        // c2) Selected-only with zero selected apps still wins over "no match" when query is present.
        assertEquals(
            AppsEmptyState("还没有选择应用", "查看全部", AppsEmptyAction.SHOW_ALL),
            appsEmptyState(
                initialLoading = false, error = false, totalInstalledApps = 5,
                installedSelectedCount = 0, uninstalledSelectedCount = 0, selectedOnly = true,
                query = "zzz", installedFilteredCount = 0, uninstalledFilteredCount = 0
            )
        )

        // Rows are available -> no empty state.
        assertNull(
            appsEmptyState(
                initialLoading = false, error = false, totalInstalledApps = 5,
                installedSelectedCount = 2, uninstalledSelectedCount = 0, selectedOnly = false,
                query = "", installedFilteredCount = 5, uninstalledFilteredCount = 0
            )
        )
        // Refresh failure with an old list still shows the old rows (error banner, not empty state).
        assertNull(
            appsEmptyState(
                initialLoading = false, error = true, totalInstalledApps = 5,
                installedSelectedCount = 2, uninstalledSelectedCount = 0, selectedOnly = false,
                query = "", installedFilteredCount = 5, uninstalledFilteredCount = 0
            )
        )
        // Only uninstalled selected entries match -> not empty, rows are in the 已卸载 group.
        assertNull(
            appsEmptyState(
                initialLoading = false, error = false, totalInstalledApps = 5,
                installedSelectedCount = 0, uninstalledSelectedCount = 1, selectedOnly = true,
                query = "", installedFilteredCount = 0, uninstalledFilteredCount = 1
            )
        )
    }
}
