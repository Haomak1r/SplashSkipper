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
    fun screenOffEndsSessionAndRearmsAfterShortDebounce() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        val ended = t.onScreenOff(2000)
        assertEquals(EndReason.SCREEN_OFF, ended?.reason)
        assertNull(t.activeSession())
        // Non-click ends only get the short re-entry debounce, not the 5s click cooldown.
        assertEquals(SessionTracker.NON_CLICK_REARM_DEBOUNCE_MS, t.cooldownRemainingMs(a, 2000))
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Splash", a, 2799))
        t.onScreenOff(2799)
        assertTrue(t.onWindowStateChanged(a, "Splash", a, 2800) is TrackerEvent.Started)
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

    // ---------------------------------------------------------------- A7: cooldown only for clicks

    @Test
    fun onlyClickAttemptedGetsFiveSecondCooldownOtherEndsGetShortDebounce() {
        val nonClickReasons = listOf(
            EndReason.TIMEOUT,
            EndReason.MAX_SCANS_REACHED,
            EndReason.LEFT_FOREGROUND,
            EndReason.PREVIEW_MATCHED,
            EndReason.SAFETY_ABORT,
            EndReason.AMBIGUOUS_TARGETS,
            EndReason.TRANSIENT_FAILURE,
            EndReason.WHITELIST_REMOVED,
            EndReason.DISABLED,
            EndReason.SERVICE_STOPPED,
            EndReason.SCREEN_OFF,
            EndReason.INTERRUPTED
        )
        for (reason in nonClickReasons) {
            val t = tracker(a)
            val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
            val ended = t.endSession(s.sessionId, reason, 1000)
            assertEquals(reason, ended?.reason)
            assertEquals(
                "reason $reason must use the short re-entry debounce",
                SessionTracker.NON_CLICK_REARM_DEBOUNCE_MS,
                t.cooldownRemainingMs(a, 1000)
            )
            assertEquals(0L, t.cooldownRemainingMs(a, 1000 + SessionTracker.NON_CLICK_REARM_DEBOUNCE_MS))
        }

        // CLICK_ATTEMPTED always gets at least 5s, even if configured shorter.
        val clicked = tracker(a)
        val s = clicked.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        clicked.endSession(s.sessionId, EndReason.CLICK_ATTEMPTED, 1000)
        assertEquals(SessionTracker.MIN_CLICK_COOLDOWN_MS, clicked.cooldownRemainingMs(a, 1000))
        assertEquals(1L, clicked.cooldownRemainingMs(a, 5999))
        assertEquals(0L, clicked.cooldownRemainingMs(a, 6000))
    }

    @Test
    fun reEnteringWithinOneSecondAfterTimeoutRearms() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        val ended = t.onTimer(s.sessionId, 8000)
        assertEquals(EndReason.TIMEOUT, ended?.reason)
        assertEquals(SessionTracker.NON_CLICK_REARM_DEBOUNCE_MS, t.cooldownRemainingMs(a, 8000))
        // User leaves (launcher/leave signal) and returns 1s after timeout: 800ms debounce has passed.
        assertNull(t.onLeftForeground(8100))
        val ev = t.onWindowStateChanged(a, "Splash", a, 9000)
        assertTrue("expected re-arm 1s after timeout, got $ev", ev is TrackerEvent.Started)
    }

    // ---------------------------------------------------------------- A8: single gesture downgrade budget

    @Test
    fun gestureFallbackAllowedOnceAfterClickAndNoThirdAction() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        assertTrue(t.tryAcquireScan(s.sessionId, 1000) is ScanPermit.Granted)
        // Not allowed before a primary click was attempted.
        assertFalse(t.allowGestureFallback(s.sessionId, 1050))
        assertFalse(t.markGestureAttempted(s.sessionId, 1050))
        assertTrue(t.markClickAttempted(s.sessionId, 1100))
        // Primary click in flight: no rescans until a gesture downgrade is explicitly allowed.
        assertEquals(ScanPermit.Denied(ScanDenyReason.CLICK_ALREADY_ATTEMPTED), t.tryAcquireScan(s.sessionId, 1100))
        assertFalse(t.onContentChanged(a, a, 1150))

        assertTrue(t.allowGestureFallback(s.sessionId, 1200))
        assertFalse("fallback can only be allowed once", t.allowGestureFallback(s.sessionId, 1201))
        assertFalse("cannot mark gesture before reconfirm scan", t.markGestureAttempted(s.sessionId, 1200))
        // Re-confirmation scan is permitted while fallback is pending.
        val rescan = t.tryAcquireScan(s.sessionId, 1200)
        assertTrue(rescan is ScanPermit.Granted && rescan.scanNumber == 2)
        assertEquals(ScanPermit.Denied(ScanDenyReason.THROTTLED, 150), t.tryAcquireScan(s.sessionId, 1200))
        assertTrue(t.onContentChanged(a, a, 1250))

        // Single gesture downgrade: second and final action of the session.
        assertTrue(t.markGestureAttempted(s.sessionId, 1300))
        assertEquals(2, t.activeSession()!!.actionAttempts)
        assertFalse(t.markGestureAttempted(s.sessionId, 1301))
        assertFalse(t.markClickAttempted(s.sessionId, 1301))
        assertFalse(t.allowGestureFallback(s.sessionId, 1301))
        assertEquals(ScanPermit.Denied(ScanDenyReason.CLICK_ALREADY_ATTEMPTED), t.tryAcquireScan(s.sessionId, 1400))
        assertFalse(t.onContentChanged(a, a, 1400))

        val ended = t.endSession(s.sessionId, EndReason.CLICK_ATTEMPTED, 1500)
        assertEquals(EndReason.CLICK_ATTEMPTED, ended?.reason)
        assertEquals(5000L, t.cooldownRemainingMs(a, 1500))
        assertNull(t.activeSession())
    }

    @Test
    fun gestureFallbackRejectedAfterExpiryOrSessionEnd() {
        val t = tracker(a)
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        assertTrue(t.markClickAttempted(s.sessionId, 1100))
        assertFalse(t.allowGestureFallback(s.sessionId, 8000))
        // Session was already ended by the expiry check in markClickAttempted? No: allowGestureFallback
        // only refuses after deadline; the timer path ends the session.
        t.onTimer(s.sessionId, 8000)
        assertFalse(t.allowGestureFallback(s.sessionId, 8001))
        assertFalse(t.markGestureAttempted(s.sessionId, 8002))

        val t2 = tracker(a)
        val s2 = t2.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        assertTrue(t2.markClickAttempted(s2.sessionId, 1100))
        t2.endSession(s2.sessionId, EndReason.CLICK_ATTEMPTED, 1200)
        assertFalse(t2.allowGestureFallback(s2.sessionId, 1300))
    }

    // ---------------------------------------------------------------- 1.3: state machine boundaries

    @Test
    fun launcherInternalWindowSwitchesDoNotBlockOrDuplicateRearm() {
        val t = tracker(a, b)
        val s1 = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        t.endSession(s1.sessionId, EndReason.PREVIEW_MATCHED, 1200)
        // Without a leave signal, same-package events stay disarmed.
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Main", a, 3000))

        // User presses Home: the launcher produces several windowStateChanged events while the
        // drawer / folder / search is opened. Each is only a leave signal.
        assertNull(t.onLeftForeground(4000))
        assertNull(t.onLeftForeground(4200))
        assertNull(t.onLeftForeground(4500))
        assertNull(t.activeSession())

        // Opening A afterwards arms a fresh session.
        val s2 = t.onWindowStateChanged(a, "Splash", a, 5000)
        assertTrue("expected re-arm after launcher internal switches, got $s2", s2 is TrackerEvent.Started)
        s2 as TrackerEvent.Started
        val deadline = t.activeSession()!!.deadlineAtMs

        // Internal Activity switches inside A neither restart nor extend the session.
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "MainActivity", a, 5500))
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "DetailActivity", a, 5800))
        assertEquals(s2.sessionId, t.activeSession()!!.id)
        assertEquals(deadline, t.activeSession()!!.deadlineAtMs)

        // Going Home while A is active ends the session without a record reason, and further
        // launcher window events are harmless; A can still re-arm afterwards (after debounce).
        val ended = t.onLeftForeground(6000)
        assertEquals(EndReason.LEFT_FOREGROUND, ended?.reason)
        assertEquals(s2.sessionId, ended?.sessionId)
        assertNull(t.onLeftForeground(6100))
        assertNull(t.onLeftForeground(6200))
        val s3 = t.onWindowStateChanged(a, "Splash", a, 7000)
        assertTrue(s3 is TrackerEvent.Started)

        // After a session ends, internal switches inside A never re-arm on their own.
        t.endSession((s3 as TrackerEvent.Started).sessionId, EndReason.CLICK_ATTEMPTED, 7100)
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "MainActivity", a, 13000))
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "DetailActivity", a, 14000))
        assertNull(t.activeSession())
    }

    @Test
    fun returningFromSelectedAppBToAVWithin800msDebounceSkipsOneRearm() {
        val t = tracker(a, b)
        val a1 = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        assertNotNull(a1)

        // A -> B at 1500ms: A ends with LEFT_FOREGROUND and gets only the 800ms debounce.
        val switchToB = t.onWindowStateChanged(b, "BHome", b, 1500)
        assertTrue(switchToB is TrackerEvent.EndedAndStarted)
        switchToB as TrackerEvent.EndedAndStarted
        assertEquals(a, switchToB.ended.packageName)
        assertEquals(EndReason.LEFT_FOREGROUND, switchToB.ended.reason)
        assertEquals(SessionTracker.NON_CLICK_REARM_DEBOUNCE_MS, t.cooldownRemainingMs(a, 1500))

        // B -> A at 2000ms (700ms after A ended, inside A's 800ms debounce): B ends, A is NOT armed.
        val backToA = t.onWindowStateChanged(a, "Splash", a, 2000)
        assertTrue("expected only an Ended event while A is in debounce, got $backToA", backToA is TrackerEvent.Ended)
        backToA as TrackerEvent.Ended
        assertEquals(b, backToA.packageName)
        assertEquals(EndReason.LEFT_FOREGROUND, backToA.reason)
        assertNull(t.activeSession())
        // A's baseline was consumed, so further internal A switches do not re-arm either.
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "MainActivity", a, 2500))

        // Leaving to the launcher and waiting out the debounce arms A again.
        assertNull(t.onLeftForeground(3000))
        val a2 = t.onWindowStateChanged(a, "Splash", a, 3800)
        assertTrue("expected re-arm after leaving again and waiting out debounce, got $a2", a2 is TrackerEvent.Started)
    }

    // ---------------------------------------------------------------- B: launcher leave signal / content arming

    @Test
    fun launcherLeaveThenSamePackageRearms() {
        val t = tracker(a)
        val s1 = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        assertTrue(t.markClickAttempted(s1.sessionId, 1100))
        t.endSession(s1.sessionId, EndReason.CLICK_ATTEMPTED, 1200)
        // Without a leave signal, same-package events stay disarmed.
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Main", a, 3000))

        // Default launcher becomes foreground: resets foreground baseline even with no active session.
        assertNull(t.onLeftForeground(7000))
        val reopened = t.onWindowStateChanged(a, "Splash", a, 7100)
        assertTrue("expected re-arm after launcher, got $reopened", reopened is TrackerEvent.Started)
        val s2 = reopened as TrackerEvent.Started

        // While a session is active, going to the launcher ends it as LEFT_FOREGROUND (no record).
        val ended = t.onLeftForeground(7500)
        assertEquals(EndReason.LEFT_FOREGROUND, ended?.reason)
        assertEquals(s2.sessionId, ended?.sessionId)
        assertNull(t.activeSession())
        // Short debounce blocks immediate re-entry, then same package arms again.
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Splash", a, 8000))
        assertNull(t.onLeftForeground(8100))
        val s3 = t.onWindowStateChanged(a, "Splash", a, 8400)
        assertTrue(s3 is TrackerEvent.Started)
    }

    @Test
    fun switchingToUnselectedAppWithoutSignalKeepsSamePackageUnarmed() {
        val t = tracker(a) // b is not whitelisted, so its events are never delivered
        val s = t.onWindowStateChanged(a, "Splash", a, 1000) as TrackerEvent.Started
        t.endSession(s.sessionId, EndReason.TIMEOUT, 2000)
        // Unselected app produces no signal at all.
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(b, "BHome", b, 3000))
        // P returns: still treated conservatively as internal/foreground continuation.
        assertEquals(TrackerEvent.None, t.onWindowStateChanged(a, "Main", a, 9000))
        assertFalse(t.onContentChanged(a, a, 9000))
        assertEquals(TrackerEvent.None, t.tryArmFromContent(a, a, 9000))
        assertNull(t.activeSession())
    }

    @Test
    fun tryArmFromContentAcceptsAndRejectsByConditions() {
        val t = tracker(a, b)
        // Root package mismatch / null / non-whitelisted package are rejected.
        assertEquals(TrackerEvent.None, t.tryArmFromContent(a, b, 1000))
        assertEquals(TrackerEvent.None, t.tryArmFromContent(a, null, 1000))
        assertEquals(TrackerEvent.None, t.tryArmFromContent("com.example.c", "com.example.c", 1000))

        // First content event (no previous foreground) arms a session.
        val s1 = t.tryArmFromContent(a, a, 1000)
        assertTrue(s1 is TrackerEvent.Started)
        // Active session: content arming is rejected (handled by onContentChanged instead).
        assertEquals(TrackerEvent.None, t.tryArmFromContent(a, a, 1100))
        assertEquals(TrackerEvent.None, t.tryArmFromContent(b, b, 1100))

        // Launcher leave ends it; debounce blocks re-arm, then content re-arms the same package.
        val ended = t.onLeftForeground(1500)
        assertEquals(EndReason.LEFT_FOREGROUND, ended?.reason)
        assertEquals(TrackerEvent.None, t.tryArmFromContent(a, a, 2200))
        val s2 = t.tryArmFromContent(a, a, 2300)
        assertTrue(s2 is TrackerEvent.Started)

        // Session ends without a leave signal: same-package content is refused.
        t.endSession((s2 as TrackerEvent.Started).sessionId, EndReason.PREVIEW_MATCHED, 2400)
        assertEquals(TrackerEvent.None, t.tryArmFromContent(a, a, 5000))

        // Disabled tracker never arms.
        t.onLeftForeground(5100)
        t.setEnabled(false, 5200)
        assertEquals(TrackerEvent.None, t.tryArmFromContent(a, a, 6000))
        t.setEnabled(true, 6000)
        assertTrue(t.tryArmFromContent(a, a, 6001) is TrackerEvent.Started)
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
