package com.example.splashskipper.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTrackerTest {
    private val a = "com.example.a"
    private val b = "com.example.b"

    private fun tracker(vararg pkgs: String, timing: SessionTiming = SessionTiming(), enabled: Boolean = true): SessionTracker {
        val t = SessionTracker(timing, enabled)
        t.updateWhitelist(pkgs.toSet(), 0L)
        return t
    }

    @Test
    fun defaultTimingMatchesSpecifiedInitialValues() {
        val timing = SessionTiming()
        assertEquals(7000L, timing.launchWindowMs)
        assertEquals(150L, timing.scanThrottleMs)
        assertEquals(45, timing.maxScans)
        assertEquals(5000L, timing.cooldownMs)
    }

    @Test
    fun sessionStartsForWhitelistedForegroundApp() {
        val t = tracker(a)
        val ev = t.onWindowStateChanged(a, "SplashActivity", a, 1000)
        assertTrue(ev is TrackerEvent.Started)
        val s = t.activeSession()!!
        assertEquals(a, s.packageName)
        assertEquals("SplashActivity", s.activityClass)
        assertEquals(1000L, s.startedAtMs)
        assertEquals(8000L, s.deadlineAtMs)
        assertEquals(SessionTiming(), s.timing)
    }

    @Test
    fun nonWhitelistedAndRootMismatchEventsAreIgnored() {
        val t = tracker(a)
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(b, "X", b, 1000))
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "X", b, 1000))
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "X", null, 1000))
        assertNull(t.activeSession())
    }

    @Test
    fun internalActivitySwitchDoesNotRestartOrExtendSession() {
        val t = tracker(a)
        val started = t.onWindowStateChanged(a, "SplashActivity", a, 1000) as TrackerEvent.Started
        val before = t.activeSession()!!
        val deadline = before.deadlineAtMs
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "MainActivity", a, 2500))
        val after = t.activeSession()!!
        assertEquals(started.sessionId, after.id)
        assertEquals(1000L, after.startedAtMs)
        assertEquals(deadline, after.deadlineAtMs)
        assertEquals("SplashActivity", after.activityClass)
    }

    @Test
    fun afterSessionEndsInternalSwitchesDoNotRearmConservatively() {
        val t = tracker(a)
        val started = t.onWindowStateChanged(a, "SplashActivity", a, 1000) as TrackerEvent.Started
        assertTrue(t.tryAcquireScan(started.sessionId, 1000) is ScanPermit.Granted)
        assertTrue(t.markClickAttempted(started.sessionId, 1100))
        val ended = t.endSession(started.sessionId, EndReason.CLICK_ATTEMPTED, 1200)
        assertEquals(EndReason.CLICK_ATTEMPTED, ended?.reason)
        // Same-package window events are treated as internal Activity switches, even long after cooldown.
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "MainActivity", a, 3000))
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "DetailActivity", a, 60000))
        assertNull(t.activeSession())
    }

    @Test
    fun switchingToAnotherWhitelistedAppRearms() {
        val t = tracker(a, b)
        val aStarted = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        t.endSession(aStarted.sessionId, EndReason.CLICK_ATTEMPTED, 1100)
        val bEv = t.onWindowStateChanged(b, "BHome", b, 1200)
        assertTrue(bEv is TrackerEvent.Started)
        val bStarted = bEv as TrackerEvent.Started
        val ret = t.onWindowStateChanged(a, "AHome", a, 6200)
        assertTrue(ret is TrackerEvent.EndedAndStarted)
        ret as TrackerEvent.EndedAndStarted
        assertEquals(b, ret.ended.packageName)
        assertEquals(EndReason.LEFT_FOREGROUND, ret.ended.reason)
        assertEquals(a, ret.started.packageName)
        assertNotEquals(bStarted.sessionId, ret.started.sessionId)
    }

    @Test
    fun cooldownBlocksRearmAndIsClampedToAtLeastFiveSeconds() {
        val shortCooldown = SessionTiming(launchWindowMs = 1000, scanThrottleMs = 50, maxScans = 5, cooldownMs = 100)
        val t = tracker(a, timing = shortCooldown)
        val started = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        t.endSession(started.sessionId, EndReason.CLICK_ATTEMPTED, 1000)
        assertEquals(5000L, t.cooldownRemainingMs(a, 1000))
        t.onScreenOff(1500)
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Splash", a, 2000))
        t.onScreenOff(5900)
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Splash", a, 5999))
        t.onScreenOff(5999)
        val ev = t.onWindowStateChanged(a, "Splash", a, 6000)
        assertTrue("expected session after cooldown, got $ev", ev is TrackerEvent.Started)
    }

    @Test
    fun scanThrottleAndTimeout() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        val p1 = t.tryAcquireScan(s.sessionId, 1000)
        assertTrue(p1 is ScanPermit.Granted && p1.scanNumber == 1 && p1.isFirstScan)
        val p2 = t.tryAcquireScan(s.sessionId, 1100)
        assertEquals(ScanPermit.Denied(ScanDenyReason.THROTTLED, 50), p2)
        val p3 = t.tryAcquireScan(s.sessionId, 1150)
        assertTrue(p3 is ScanPermit.Granted && p3.scanNumber == 2 && !p3.isFirstScan)
        assertEquals(ScanPermit.Denied(ScanDenyReason.EXPIRED), t.tryAcquireScan(s.sessionId, 8000))
        assertNull(t.activeSession())
        assertEquals(ScanPermit.Denied(ScanDenyReason.NO_ACTIVE_SESSION), t.tryAcquireScan(s.sessionId, 8001))
    }

    @Test
    fun timerEndsSessionOnlyAfterDeadline() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        assertNull(t.onTimer(s.sessionId, 7999))
        assertNotNull(t.activeSession())
        val ended = t.onTimer(s.sessionId, 8000)
        assertEquals(EndReason.TIMEOUT, ended?.reason)
        assertNull(t.activeSession())
        assertNull(t.onTimer(s.sessionId, 9000))
    }

    @Test
    fun maxScansEndsSession() {
        val timing = SessionTiming(launchWindowMs = 10000, scanThrottleMs = 10, maxScans = 3, cooldownMs = 5000)
        val t = tracker(a, timing = timing)
        val s = t.onWindowStateChanged(a, "Splash", a, 0) as TrackerEvent.Started
        assertTrue(t.tryAcquireScan(s.sessionId, 0) is ScanPermit.Granted)
        assertTrue(t.tryAcquireScan(s.sessionId, 10) is ScanPermit.Granted)
        assertTrue(t.tryAcquireScan(s.sessionId, 20) is ScanPermit.Granted)
        assertEquals(ScanPermit.Denied(ScanDenyReason.MAX_SCANS_REACHED), t.tryAcquireScan(s.sessionId, 30))
        assertNull(t.activeSession())
    }

    @Test
    fun clickAttemptedOncePerSessionAndNoFurtherScans() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 100) as TrackerEvent.Started
        assertTrue(t.markClickAttempted(s.sessionId, 200))
        assertFalse(t.markClickAttempted(s.sessionId, 201))
        assertEquals(ScanPermit.Denied(ScanDenyReason.CLICK_ALREADY_ATTEMPTED), t.tryAcquireScan(s.sessionId, 500))
        assertFalse(t.onContentChanged(a, a, 500))
        val ended = t.endSession(s.sessionId, EndReason.CLICK_ATTEMPTED, 600)
        assertEquals(EndReason.CLICK_ATTEMPTED, ended?.reason)
        assertNull(t.activeSession())
        assertFalse(t.markClickAttempted(s.sessionId, 700))
    }

    @Test
    fun markClickAttemptedRejectedAfterExpiry() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        assertFalse(t.markClickAttempted(s.sessionId, 8000))
        assertNull(t.activeSession())
    }

    @Test
    fun whitelistChangesStopActiveSessionImmediately() {
        val t = tracker(a, b)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        val ended = t.updateWhitelist(setOf(b), 1200)
        assertEquals(EndReason.WHITELIST_REMOVED, ended?.reason)
        assertEquals(a, ended?.packageName)
        assertNull(t.activeSession())
        assertEquals(ScanPermit.Denied(ScanDenyReason.NO_ACTIVE_SESSION), t.tryAcquireScan(s.sessionId, 1300))
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Splash", a, 1400))

        val s2 = t.onWindowStateChanged(b, "B", b, 2000) as TrackerEvent.Started
        val ended2 = t.updateWhitelist(emptySet(), 2100)
        assertEquals(EndReason.WHITELIST_REMOVED, ended2?.reason)
        assertNull(t.activeSession())
        assertFalse(t.onContentChanged(b, b, 2200))
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(b, "B", b, 9000))
        assertNotNull(s2)
    }

    @Test
    fun disablingEndsSessionAndIgnoresEventsUntilReenabled() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        val ended = t.setEnabled(false, 1100)
        assertEquals(EndReason.DISABLED, ended?.reason)
        assertNull(t.activeSession())
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Splash", a, 1200))
        assertEquals(ScanPermit.Denied(ScanDenyReason.DISABLED), t.tryAcquireScan(s.sessionId, 1200))
        assertFalse(t.markClickAttempted(s.sessionId, 1200))
        t.setEnabled(true, 7000)
        assertTrue(t.onWindowStateChanged(a, "Splash", a, 7100) is TrackerEvent.Started)
    }

    @Test
    fun screenOffEndsSessionAndRearmsAfterCooldown() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        val ended = t.onScreenOff(2000)
        assertEquals(EndReason.SCREEN_OFF, ended?.reason)
        assertNull(t.activeSession())
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Splash", a, 3000))
        t.onScreenOff(7100)
        assertTrue(t.onWindowStateChanged(a, "Splash", a, 7200) is TrackerEvent.Started)
        assertNotNull(s)
    }

    @Test
    fun interruptAndServiceStopEndSessions() {
        val t = tracker(a)
        val s1 = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        val ended = t.onInterrupt(1500)
        assertEquals(EndReason.INTERRUPTED, ended?.reason)
        assertNull(t.activeSession())
        // Conservative: same foreground stays disarmed until a leave signal or another whitelisted app.
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Main", a, 7000))
        t.onScreenOff(7500)
        val s2 = t.onWindowStateChanged(a, "Splash", a, 8000)
        assertTrue(s2 is TrackerEvent.Started)
        val stopped = t.onServiceStopped(8100)
        assertEquals(EndReason.SERVICE_STOPPED, stopped?.reason)
        assertNull(t.activeSession())
        assertEquals(0L, t.cooldownRemainingMs(a, 8100))
        assertTrue(t.onWindowStateChanged(a, "Splash", a, 8200) is TrackerEvent.Started)
        assertNotNull(s1)
    }

    @Test
    fun primeForegroundPreventsSessionUntilRealForegroundChange() {
        val t = tracker(a, b)
        t.primeForeground(a)
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Main", a, 1000))
        assertTrue(t.onWindowStateChanged(b, "B", b, 1100) is TrackerEvent.Started)
        val ev = t.onWindowStateChanged(a, "Main", a, 1200)
        assertTrue(ev is TrackerEvent.EndedAndStarted)
    }

    @Test
    fun contentChangedOnlySignalsActiveSessionForSamePackage() {
        val t = tracker(a, b)
        assertFalse(t.onContentChanged(a, a, 1000))
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        assertTrue(t.onContentChanged(a, a, 1100))
        assertTrue(t.onContentChanged(a, null, 1100))
        assertFalse(t.onContentChanged(a, b, 1100))
        assertFalse(t.onContentChanged(b, b, 1100))
        assertFalse(t.onContentChanged(a, a, 8000))
        t.onTimer(s.sessionId, 8000)
        assertFalse(t.onContentChanged(a, a, 8001))
    }

    @Test
    fun eventStormAndOutOfOrderTimestampsAreSafe() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        assertTrue(t.tryAcquireScan(s.sessionId, 1000) is ScanPermit.Granted)
        assertEquals(ScanPermit.Denied(ScanDenyReason.THROTTLED, 150), t.tryAcquireScan(s.sessionId, 900L))
        var additionalGrants = 0
        for (i in 0 until 900) {
            when (i % 3) {
                0 -> t.onContentChanged(a, a, 1000L + i)
                1 -> t.onWindowStateChanged(a, "Activity$i", a, 1000L + i)
                else -> {
                    val permit = t.tryAcquireScan(s.sessionId, 1000L + i * 5L)
                    if (permit is ScanPermit.Granted) additionalGrants++
                }
            }
        }
        assertTrue("grants=$additionalGrants", additionalGrants in 1..44)
        assertNotNull(t.activeSession())
        assertEquals(1L, t.activeSession()!!.id)
        assertTrue(t.activeSession()!!.scans <= 45)
    }

    @Test
    fun staleSessionIdIsRejectedAfterNewSession() {
        val t = tracker(a, b)
        val aStarted = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        val bEvent = t.onWindowStateChanged(b, "B", b, 1100) as TrackerEvent.EndedAndStarted
        assertEquals(aStarted.sessionId, bEvent.ended.sessionId)
        assertEquals(ScanPermit.Denied(ScanDenyReason.SESSION_MISMATCH), t.tryAcquireScan(aStarted.sessionId, 1200))
        assertFalse(t.markClickAttempted(aStarted.sessionId, 1200))
        assertNull(t.endSession(aStarted.sessionId, EndReason.CLICK_ATTEMPTED, 1200))
        assertTrue(t.tryAcquireScan(bEvent.started.sessionId, 1200) is ScanPermit.Granted)
    }
}
