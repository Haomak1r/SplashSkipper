package com.example.splashskipper.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccidentalJumpPolicyTest {
    private val target = "com.example.target"
    private val own = "com.example.splashskipper"
    private val launcher = "com.example.launcher"

    @Test
    fun browsersStoresShoppingAndVideoLandingPagesAreCandidates() {
        for (pkg in listOf(
            "com.android.chrome",
            "com.UCMobile",
            "com.tencent.mtt",
            "com.android.vending",
            "com.xiaomi.market",
            "com.huawei.appmarket",
            "com.taobao.taobao",
            "com.jingdong.app.mall",
            "com.xunmeng.pinduoduo",
            "com.ss.android.ugc.aweme",
            "com.smile.gifmaker",
            "com.xingin.xhs"
        )) {
            assertTrue("$pkg should be treated as a landing page", AccidentalJumpPolicy.isCandidate(pkg, target, own, launcher))
        }
    }

    @Test
    fun targetOwnLauncherSystemUiInputMethodsAndUnknownAppsNeverTrigger() {
        assertFalse(AccidentalJumpPolicy.isCandidate(target, target, own, launcher))
        assertFalse(AccidentalJumpPolicy.isCandidate(own, target, own, launcher))
        assertFalse(AccidentalJumpPolicy.isCandidate(launcher, target, own, launcher))
        assertFalse(AccidentalJumpPolicy.isCandidate("com.android.systemui", target, own, launcher))
        for (ime in listOf(
            "com.sohu.inputmethod.sogou",
            "com.baidu.input",
            "com.iflytek.inputmethod",
            "com.google.android.inputmethod.latin",
            "com.vendor.custom.inputmethod",
            "com.example.keyboard.ime"
        )) {
            assertFalse("IME $ime must not trigger", AccidentalJumpPolicy.isCandidate(ime, target, own, launcher))
        }
        assertFalse(AccidentalJumpPolicy.isCandidate(null, target, own, launcher))
        assertFalse(AccidentalJumpPolicy.isCandidate("", target, own, launcher))
        assertFalse(AccidentalJumpPolicy.isCandidate("com.example.randomapp", target, own, launcher))
        // Candidate check works even when the default launcher is unknown.
        assertTrue(AccidentalJumpPolicy.isCandidate("com.android.chrome", target, own, null))
    }

    @Test
    fun guardOnlyAppliesWithinTheLaunchWindow() {
        assertFalse(AccidentalJumpPolicy.isWithinWindow(1000L, 999L, 7000L))
        assertTrue(AccidentalJumpPolicy.isWithinWindow(1000L, 1000L, 7000L))
        assertTrue(AccidentalJumpPolicy.isWithinWindow(1000L, 8000L, 7000L))
        assertFalse(AccidentalJumpPolicy.isWithinWindow(1000L, 8001L, 7000L))
    }

    @Test
    fun trackerAllowsOneJumpRevertPerSessionAndCountsTowardActionBudget() {
        val tracker = SessionTracker(SessionTiming(), enabled = true)
        tracker.updateWhitelist(setOf(target), 0L)
        tracker.onWindowStateChanged(target, null, target, 100L)
        val sessionId = tracker.activeSession()!!.id
        assertTrue(tracker.markJumpRevertAttempted(sessionId, 200L))
        assertFalse("only one revert per session", tracker.markJumpRevertAttempted(sessionId, 300L))
        val active = tracker.activeSession()!!
        assertEquals(1, active.actionAttempts)
        assertTrue(active.jumpRevertAttempted)
        val denied = tracker.tryAcquireScan(sessionId, 400L)
        assertTrue(denied is ScanPermit.Denied)
        assertEquals(ScanDenyReason.CLICK_ALREADY_ATTEMPTED, (denied as ScanPermit.Denied).reason)
        assertNotNull(tracker.endSession(sessionId, EndReason.CLICK_ATTEMPTED, 500L))

        // After the click cooldown a fresh session may revert once again.
        tracker.onLeftForeground(600L)
        tracker.onWindowStateChanged(target, null, target, 6000L)
        val nextId = tracker.activeSession()!!.id
        assertTrue(nextId != sessionId)
        assertTrue(tracker.markJumpRevertAttempted(nextId, 6100L))
        assertFalse(tracker.markJumpRevertAttempted(nextId, 6200L))
    }
}
