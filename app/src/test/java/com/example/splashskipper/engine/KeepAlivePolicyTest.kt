package com.example.splashskipper.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepAlivePolicyTest {
    @Test
    fun foregroundServiceRunsOnlyWhenAllFourConditionsHold() {
        assertTrue(KeepAlivePolicy.shouldRun(true, true, true, true))
        assertFalse(KeepAlivePolicy.shouldRun(false, true, true, true))
        assertFalse(KeepAlivePolicy.shouldRun(true, false, true, true))
        assertFalse(KeepAlivePolicy.shouldRun(true, true, false, true))
        assertFalse(KeepAlivePolicy.shouldRun(true, true, true, false))
        assertTrue(KeepAlivePolicy.flagsEnabled(true, true, true))
        assertFalse(KeepAlivePolicy.flagsEnabled(true, false, true))
        assertFalse(KeepAlivePolicy.flagsEnabled(false, true, true))
        assertFalse(KeepAlivePolicy.flagsEnabled(true, true, false))
        assertTrue(KeepAlivePolicy.shouldStartAtBoot(true, true, true, true))
        assertFalse(KeepAlivePolicy.shouldStartAtBoot(true, true, true, false))
        assertFalse(KeepAlivePolicy.shouldStartAtBoot(true, false, true, true))
        assertTrue(KeepAlivePolicy.shouldRestartOnTaskRemoved(true, true, true))
        assertFalse(KeepAlivePolicy.shouldRestartOnTaskRemoved(true, true, false))
        assertFalse(KeepAlivePolicy.shouldRestartOnTaskRemoved(false, true, true))
    }

    @Test
    fun bootReceiverDecisionCoversAllBranches() {
        // Not consented / master off / toggle off -> nothing.
        assertEquals(BootAction.NONE, BootReceiverPolicy.decide(false, true, true, true, true))
        assertEquals(BootAction.NONE, BootReceiverPolicy.decide(true, false, true, true, true))
        assertEquals(BootAction.NONE, BootReceiverPolicy.decide(true, true, false, true, true))
        // Accessibility enabled -> restore keep-alive foreground service.
        assertEquals(BootAction.START_KEEP_ALIVE, BootReceiverPolicy.decide(true, true, true, true, false))
        assertEquals(BootAction.START_KEEP_ALIVE, BootReceiverPolicy.decide(true, true, true, true, true))
        // Accessibility disabled + notifications granted -> "清屏未运行，点此重新开启".
        assertEquals(BootAction.NOTIFY_NOT_RUNNING, BootReceiverPolicy.decide(true, true, true, false, true))
        // Accessibility disabled + notifications not granted -> stay silent.
        assertEquals(BootAction.NONE, BootReceiverPolicy.decide(true, true, true, false, false))
    }

    @Test
    fun notificationUpdateThrottleLimitsUpdatesToOneSecond() {
        val throttle = NotificationUpdateThrottle()
        assertTrue(throttle.shouldUpdate(10_000L))
        assertFalse(throttle.shouldUpdate(10_100L))
        assertFalse(throttle.shouldUpdate(10_999L))
        assertTrue(throttle.shouldUpdate(11_000L))
        assertFalse(throttle.shouldUpdate(11_500L))
        assertTrue(throttle.shouldUpdate(12_001L))
    }
}
