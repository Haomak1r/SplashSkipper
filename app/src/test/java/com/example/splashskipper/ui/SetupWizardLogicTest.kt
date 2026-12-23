package com.example.splashskipper.ui

import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.service.ServiceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Round 9 A: pure logic for routing, step labels and the wizard summary. */
class SetupWizardLogicTest {
    @Test
    fun startRouteUsesSetupUntilCompletedThenHome() {
        assertEquals(Routes.SETUP, setupStartRoute(setupCompleted = false))
        assertEquals(Routes.MAIN_HOME, setupStartRoute(setupCompleted = true))
        assertEquals("setup", Routes.SETUP)
    }

    @Test
    fun stepLabelsCoverAllSixStepsAndClampOutOfRange() {
        assertEquals(6, SETUP_TOTAL_STEPS)
        assertEquals("第 1 / 6 步", setupStepLabel(0))
        assertEquals("第 2 / 6 步", setupStepLabel(1))
        assertEquals("第 3 / 6 步", setupStepLabel(2))
        assertEquals("第 4 / 6 步", setupStepLabel(3))
        assertEquals("第 5 / 6 步", setupStepLabel(4))
        assertEquals("第 6 / 6 步", setupStepLabel(5))
        assertEquals("第 1 / 6 步", setupStepLabel(-3))
        assertEquals("第 6 / 6 步", setupStepLabel(99))
        assertEquals("第 1 / 1 步", setupStepLabel(0, total = 1))
        assertEquals("第 2 / 2 步", setupStepLabel(5, total = 2))
    }

    @Test
    fun selectedModeReflectsOnlySelectedApps() {
        val empty = AppSettings()
        assertEquals(SetupSelectedMode.NONE, setupSelectedMode(empty))
        assertFalse(setupAllSelectedAutoClick(empty))
        assertTrue(SetupSelectedMode.NONE.label.contains("未选择应用"))

        // Unselected autoClick entries must not make the selection look auto.
        val onlyUnselected = AppSettings(
            apps = mapOf("com.example.a" to AppConfig(selected = false, autoClick = true))
        )
        assertEquals(SetupSelectedMode.NONE, setupSelectedMode(onlyUnselected))
        assertFalse(setupAllSelectedAutoClick(onlyUnselected))

        val preview = AppSettings(
            apps = mapOf(
                "com.example.a" to AppConfig(selected = true, autoClick = false),
                "com.example.b" to AppConfig(selected = true, autoClick = true)
            )
        )
        assertEquals(SetupSelectedMode.PREVIEW, setupSelectedMode(preview))
        assertFalse("mixed mode must not show auto selected", setupAllSelectedAutoClick(preview))
        assertTrue(SetupSelectedMode.PREVIEW.label.contains("仅识别"))

        val auto = AppSettings(
            apps = mapOf(
                "com.example.a" to AppConfig(selected = true, autoClick = true),
                "com.example.b" to AppConfig(selected = true, autoClick = true),
                "com.example.c" to AppConfig(selected = false, autoClick = false)
            )
        )
        assertEquals(SetupSelectedMode.AUTO_CLICK, setupSelectedMode(auto))
        assertTrue(setupAllSelectedAutoClick(auto))
        assertTrue(SetupSelectedMode.AUTO_CLICK.label.contains("自动点击"))
        assertTrue(SetupSelectedMode.AUTO_CLICK.label.contains("弱文案仍需先预览确认"))
    }

    @Test
    fun serviceStatusShortLabels() {
        assertEquals("正在运行", serviceStatusShortLabel(ServiceStatus.RUNNING))
        assertEquals("正在确认服务状态…", serviceStatusShortLabel(ServiceStatus.CONFIRMING))
        assertEquals("已授权但未运行", serviceStatusShortLabel(ServiceStatus.AUTHORIZED_NOT_RUNNING))
        assertEquals("未开启", serviceStatusShortLabel(ServiceStatus.NOT_AUTHORIZED))
    }

    @Test
    fun summaryCombinesSelectionModeServiceAndKeepAliveFallbacks() {
        val settings = AppSettings(
            keepAliveNotificationEnabled = true,
            apps = mapOf(
                "com.example.a" to AppConfig(selected = true, autoClick = false),
                "com.example.b" to AppConfig(selected = true, autoClick = false)
            )
        )
        val running = buildSetupSummary(settings, ServiceStatus.RUNNING, batteryOptimizationIgnored = true)
        assertEquals(2, running.selectedCount)
        assertEquals(SetupSelectedMode.PREVIEW.label, running.modeLabel)
        assertEquals("正在运行", running.serviceLabel)
        assertTrue(running.serviceRunning)
        assertEquals("常驻通知已开启 · 电池优化已忽略", running.keepAliveLabel)
        assertFalse(running.needsServiceAttention)

        val notAuthorized = buildSetupSummary(settings, ServiceStatus.NOT_AUTHORIZED, batteryOptimizationIgnored = false)
        assertEquals("未开启", notAuthorized.serviceLabel)
        assertFalse(notAuthorized.serviceRunning)
        assertEquals("常驻通知已开启 · 电池优化未忽略（可选）", notAuthorized.keepAliveLabel)
        assertTrue("未开启 must be listed as a pending item", notAuthorized.needsServiceAttention)

        val authorizedNotRunning = buildSetupSummary(
            settings,
            ServiceStatus.AUTHORIZED_NOT_RUNNING,
            batteryOptimizationIgnored = false
        )
        assertEquals("已授权但未运行", authorizedNotRunning.serviceLabel)
        assertTrue(authorizedNotRunning.needsServiceAttention)

        val confirming = buildSetupSummary(settings, ServiceStatus.CONFIRMING, batteryOptimizationIgnored = false)
        assertEquals("正在确认服务状态…", confirming.serviceLabel)
        assertFalse("confirming is transient, not a pending failure", confirming.needsServiceAttention)

        val autoNoKeepAlive = buildSetupSummary(
            AppSettings(
                keepAliveNotificationEnabled = false,
                apps = mapOf("com.example.a" to AppConfig(selected = true, autoClick = true))
            ),
            ServiceStatus.RUNNING,
            batteryOptimizationIgnored = true
        )
        assertEquals(1, autoNoKeepAlive.selectedCount)
        assertEquals(SetupSelectedMode.AUTO_CLICK.label, autoNoKeepAlive.modeLabel)
        assertEquals("常驻通知已关闭", autoNoKeepAlive.keepAliveLabel)

        val none = buildSetupSummary(AppSettings(), ServiceStatus.RUNNING, batteryOptimizationIgnored = false)
        assertEquals(0, none.selectedCount)
        assertEquals(SetupSelectedMode.NONE.label, none.modeLabel)
    }

    @Test
    fun consentVersionNoteExplainsSilentRefreshAndReleaseNotesForMajorChanges() {
        assertTrue(CONSENT_VERSION_NOTE.contains("静默更新同意版本"))
        assertTrue(CONSENT_VERSION_NOTE.contains("重大变更仍会通过应用更新说明告知"))
        assertTrue(CONSENT_VERSION_NOTE.contains("撤回同意"))
        val consentInfo = DISCLOSURE_SECTIONS.first { it.heading == "保存在本机的数据" }.body
        assertTrue(consentInfo.contains("同意时间"))
    }
}
