package com.example.splashskipper.engine

import com.example.splashskipper.data.ReasonCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordinatorPoliciesTest {
    private val a = "com.example.a"
    private val b = "com.example.b"

    private fun tracker(pkgs: Set<String> = setOf(a, b), timing: SessionTiming = SessionTiming()): SessionTracker {
        val t = SessionTracker(timing)
        t.updateWhitelist(pkgs, 0L)
        return t
    }

    // ---------------------------------------------------------------- E2: root retry / pending arm

    @Test
    fun pendingArmRetriesThenMatchesWithinWindow() {
        val state = PendingArmState()
        state.begin(a, "SplashActivity", 1000L)
        assertTrue(state.poll(b, 1050L) is PendingArmPoll.Waiting)
        assertTrue(state.poll(null, 1100L) is PendingArmPoll.Waiting)
        val matched = state.poll(a, 1200L)
        assertTrue(matched is PendingArmPoll.Matched)
        val arm = (matched as PendingArmPoll.Matched).arm
        assertEquals(a, arm.packageName)
        assertEquals("SplashActivity", arm.activityClass)
        assertNull(state.current)
        // After a match or expiry polling does nothing.
        assertTrue(state.poll(a, 1300L) is PendingArmPoll.None)
    }

    @Test
    fun pendingArmExpiresSilentlyAfterWindow() {
        // v0.4.2: cold-start PendingArm window is 1500ms (still polled every 100ms).
        assertEquals(1_500L, CoordinatorTiming.ARM_RETRY_WINDOW_MS)
        assertEquals(100L, CoordinatorTiming.ARM_RETRY_INTERVAL_MS)
        val state = PendingArmState()
        val arm = state.begin(a, "SplashActivity", 1000L)
        assertEquals(2500L, arm.deadlineAtMs)
        var now = 1100L
        var waitingPolls = 0
        while (now < 2500L) {
            val poll = state.poll(b, now)
            assertTrue("expected Waiting at $now, got $poll", poll is PendingArmPoll.Waiting)
            waitingPolls++
            now += CoordinatorTiming.ARM_RETRY_INTERVAL_MS
        }
        assertEquals(14, waitingPolls)
        val expired = state.poll(b, 2500L)
        assertTrue(expired is PendingArmPoll.ExpiredSilently)
        assertNull(state.current)
    }

    @Test
    fun rootEmptyThenRetrySuccessWithinWindow() {
        val t = tracker(setOf(a))
        val started = t.onWindowStateChanged(a, "Splash", a, 1000L) as TrackerEvent.Started
        var now = 1000L
        var scans = 0
        var rootReadable = false
        val retriesAt = mutableListOf<Long>()
        while (!rootReadable) {
            val permit = t.tryAcquireScan(started.sessionId, now)
            assertTrue("expected scan permit at $now, got $permit", permit is ScanPermit.Granted)
            scans++
            if (scans == 3) {
                rootReadable = true
            } else {
                // Root empty/mismatched: retry within 1200ms of session start (counts toward scans).
                val delay = RootRetryPolicy.nextRetryDelayMs(t.activeSession()!!.startedAtMs, now)
                assertNotNull(delay)
                now += delay!!
                retriesAt += now
            }
        }
        assertEquals(listOf(1150L, 1300L), retriesAt)
        assertEquals(3, scans)
        assertEquals(3, t.activeSession()!!.scans)
        assertEquals(started.sessionId, t.activeSession()?.id)
    }

    @Test
    fun rootRetryExhaustedWithin1200msEndsSilently() {
        // v0.4.2: in-session root retry window is 1200ms (150ms interval). Delay is bounded by
        // the remaining window so retries never spill past 1200ms.
        assertEquals(1_200L, CoordinatorTiming.ROOT_RETRY_WINDOW_MS)
        assertEquals(150L, CoordinatorTiming.ROOT_RESCAN_DELAY_MS)
        assertEquals(150L, RootRetryPolicy.nextRetryDelayMs(1000L, 1000L))
        assertEquals(150L, RootRetryPolicy.nextRetryDelayMs(1000L, 1150L))
        assertEquals(150L, RootRetryPolicy.nextRetryDelayMs(1000L, 1300L))
        assertEquals(150L, RootRetryPolicy.nextRetryDelayMs(1000L, 1450L))
        assertEquals(150L, RootRetryPolicy.nextRetryDelayMs(1000L, 1600L))
        assertEquals(150L, RootRetryPolicy.nextRetryDelayMs(1000L, 1750L))
        assertEquals(150L, RootRetryPolicy.nextRetryDelayMs(1000L, 1900L))
        assertEquals(150L, RootRetryPolicy.nextRetryDelayMs(1000L, 2050L))
        assertNull(RootRetryPolicy.nextRetryDelayMs(1000L, 2200L))
        assertEquals(100L, RootRetryPolicy.nextRetryDelayMs(1000L, 2100L))
        assertEquals(50L, RootRetryPolicy.nextRetryDelayMs(1000L, 2150L))

        val t = tracker(setOf(a))
        val started = t.onWindowStateChanged(a, "Splash", a, 1000L) as TrackerEvent.Started
        var now = 1000L
        var scans = 0
        while (true) {
            val permit = t.tryAcquireScan(started.sessionId, now)
            assertTrue(permit is ScanPermit.Granted)
            scans++
            val delay = RootRetryPolicy.nextRetryDelayMs(t.activeSession()!!.startedAtMs, now) ?: break
            now += delay
        }
        // Scans at 1000, 1150, 1300, 1450, 1600, 1750, 1900, 2050, 2200.
        assertEquals(9, scans)
        assertEquals(2200L, now)
        assertEquals(9, t.activeSession()!!.scans)
        val ended = t.endSession(started.sessionId, EndReason.TRANSIENT_FAILURE, 2200L)
        assertEquals(EndReason.TRANSIENT_FAILURE, ended?.reason)
        assertNull(t.activeSession())
        // Exhausted root retries end silently: no NO_MATCH record.
        assertNull(TrackerEndRecordPolicy.noMatchReasonCode(EndReason.TRANSIENT_FAILURE))
    }

    // ---------------------------------------------------------------- 1.3: pending arm + content rearm

    @Test
    fun expiredPendingArmDoesNotBlockContentRearmAfterLauncherLeave() {
        val tracker = tracker(setOf(a, b))
        val arm = PendingArmState()
        // User comes from the launcher: rearmAfterBackground = true, lastForeground = null.
        tracker.onLeftForeground(1000L)
        arm.begin(a, "SplashActivity", 1100L)

        var t = 1200L
        while (t < 2600L) {
            assertTrue(arm.poll("com.example.launcher", t) is PendingArmPoll.Waiting)
            t += CoordinatorTiming.ARM_RETRY_INTERVAL_MS
        }
        assertTrue(arm.poll("com.example.launcher", 2600L) is PendingArmPoll.ExpiredSilently)
        // Expiry never called tracker.onWindowStateChanged, so the leave signal is still intact.
        assertFalse(tracker.onContentChanged(a, null, 1750L))

        // The app finally draws its first frame: content-changed with root package A re-arms.
        val started = tracker.tryArmFromContent(a, a, 1800L)
        assertTrue("expected content re-arm after pending arm expiry, got $started", started is TrackerEvent.Started)
        assertEquals(a, tracker.activeSession()?.packageName)
        // Once armed and ended without a NEW leave signal, same-package content is refused again.
        tracker.endSession((started as TrackerEvent.Started).sessionId, EndReason.PREVIEW_MATCHED, 1900L)
        assertEquals(TrackerEvent.None, tracker.tryArmFromContent(a, a, 4000L))
        tracker.onLeftForeground(4500L)
        assertTrue(tracker.tryArmFromContent(a, a, 4600L) is TrackerEvent.Started)
    }

    @Test
    fun expiredPendingArmWithSameForegroundStaysUnarmed() {
        val tracker = tracker(setOf(a))
        val first = tracker.onWindowStateChanged(a, "Splash", a, 1000L) as TrackerEvent.Started
        tracker.endSession(first.sessionId, EndReason.PREVIEW_MATCHED, 1200L)

        // Later an internal window event arrives whose root is not readable yet. PendingArm expires
        // silently and never touches the tracker, so A is still the foreground baseline.
        val arm = PendingArmState()
        arm.begin(a, "MainActivity", 5000L)
        // Still waiting at the old 600ms boundary; v0.4.2 window is 1500ms.
        assertTrue(arm.poll(null, 5600L) is PendingArmPoll.Waiting)
        assertTrue(arm.poll(null, 6500L) is PendingArmPoll.ExpiredSilently)
        assertEquals(TrackerEvent.None, tracker.onWindowStateChanged(a, "MainActivity", a, 5700L))
        assertEquals(TrackerEvent.None, tracker.tryArmFromContent(a, a, 5700L))
        assertNull(tracker.activeSession())
    }

    // ---------------------------------------------------------------- E3: extraction retry + dedupe

    @Test
    fun extractionFailureBacksOffFourTimesThenGivesUp() {
        val retry = ExtractionRetryState()
        val delays = mutableListOf<Long>()
        while (true) {
            val d = retry.nextDelayMs() ?: break
            delays += d
        }
        assertEquals(listOf(150L, 300L, 600L, 600L), delays)
        assertEquals(4, retry.retriesUsed)
        assertNull(retry.nextDelayMs())
        retry.reset()
        assertEquals(0, retry.retriesUsed)
        assertEquals(150L, retry.nextDelayMs())
    }

    @Test
    fun extractionFailureMarksUnsupportedOnlyAfterTwoConsecutiveFailedSessions() {
        val tracker = ExtractionFailureTracker()
        val dedup = UnsupportedPackageDeduper()
        val recorded = mutableListOf<String>()

        fun runFailingSession(pkg: String) {
            // Initial scan + up to 4 bounded retries, each retry consumes a scan permit.
            val retry = ExtractionRetryState()
            val delays = mutableListOf<Long>()
            while (true) {
                val d = retry.nextDelayMs() ?: break
                delays += d
            }
            assertEquals(listOf(150L, 300L, 600L, 600L), delays)
            // Exhausted: report only on the 2nd consecutive failed session, once per process.
            if (tracker.onExtractionFailure(pkg) && dedup.markRecorded(pkg)) recorded += pkg
        }

        // First failed session is tolerated (no record, not marked unsupported).
        runFailingSession(a)
        assertEquals(emptyList<String>(), recorded)
        assertFalse(dedup.isRecorded(a))
        assertEquals(1, tracker.consecutiveFailures(a))

        // Second consecutive failed session reaches the threshold and records exactly once.
        runFailingSession(a)
        assertEquals(listOf(a), recorded)
        assertTrue(dedup.isRecorded(a))
        assertEquals(2, tracker.consecutiveFailures(a))

        // Further failed sessions for the same package never record again (process-lifetime dedupe).
        runFailingSession(a)
        runFailingSession(a)
        assertEquals("repeated failures after the 2nd must not add records", listOf(a), recorded)
        assertFalse(dedup.markRecorded(a))

        // Another package needs its own 2 consecutive failed sessions.
        runFailingSession(b)
        assertEquals(listOf(a), recorded)
        runFailingSession(b)
        assertEquals(listOf(a, b), recorded)
        assertEquals(setOf(a, b), dedup.packages())
        assertEquals(setOf(a, b), tracker.reportedPackages())
    }

    @Test
    fun extractionFailureStreakResetsAfterSuccessfulExtraction() {
        val tracker = ExtractionFailureTracker()
        val c = "com.example.c"
        assertFalse(tracker.onExtractionFailure(c))
        assertEquals(1, tracker.consecutiveFailures(c))
        // A successful extraction between failures resets the streak: transient failure is forgotten.
        tracker.onExtractionSuccess(c)
        assertEquals(0, tracker.consecutiveFailures(c))
        assertFalse("first failure after a success must not mark unsupported", tracker.onExtractionFailure(c))
        // The second consecutive failure after the reset marks it once.
        assertTrue(tracker.onExtractionFailure(c))
        assertEquals(2, tracker.consecutiveFailures(c))
        assertTrue(c in tracker.reportedPackages())
        assertFalse(tracker.onExtractionFailure(c))
    }

    // ---------------------------------------------------------------- E4: record noise

    @Test
    fun onlyMaxScansAndAmbiguousTargetsWriteNoMatchRecords() {
        val silentReasons = listOf(
            EndReason.TIMEOUT,
            EndReason.LEFT_FOREGROUND,
            EndReason.SCREEN_OFF,
            EndReason.INTERRUPTED,
            EndReason.DISABLED,
            EndReason.SERVICE_STOPPED,
            EndReason.WHITELIST_REMOVED,
            EndReason.TRANSIENT_FAILURE,
            EndReason.SAFETY_ABORT,
            EndReason.PREVIEW_MATCHED,
            EndReason.CLICK_ATTEMPTED
        )
        for (reason in silentReasons) {
            assertNull("reason $reason must not record NO_MATCH", TrackerEndRecordPolicy.noMatchReasonCode(reason))
        }
        assertEquals(ReasonCodes.MAX_SCANS_REACHED, TrackerEndRecordPolicy.noMatchReasonCode(EndReason.MAX_SCANS_REACHED))
        assertEquals(ReasonCodes.AMBIGUOUS_TARGETS, TrackerEndRecordPolicy.noMatchReasonCode(EndReason.AMBIGUOUS_TARGETS))

        // End-to-end tracker reasons for timeout / leaving foreground / screen off are all silent.
        val t1 = tracker(setOf(a))
        val s1 = t1.onWindowStateChanged(a, "Splash", a, 1000L) as TrackerEvent.Started
        val timeout = t1.onTimer(s1.sessionId, 8000L)!!
        assertEquals(EndReason.TIMEOUT, timeout.reason)
        assertNull(TrackerEndRecordPolicy.noMatchReasonCode(timeout.reason))

        val t2 = tracker(setOf(a))
        val s2 = t2.onWindowStateChanged(a, "Splash", a, 1000L) as TrackerEvent.Started
        val left = t2.onLeftForeground(1500L)!!
        assertEquals(EndReason.LEFT_FOREGROUND, left.reason)
        assertNull(TrackerEndRecordPolicy.noMatchReasonCode(left.reason))

        val t3 = tracker(setOf(a))
        t3.onWindowStateChanged(a, "Splash", a, 1000L)
        val off = t3.onScreenOff(1500L)!!
        assertEquals(EndReason.SCREEN_OFF, off.reason)
        assertNull(TrackerEndRecordPolicy.noMatchReasonCode(off.reason))
    }

    // ---------------------------------------------------------------- E5: verification + gesture outcomes

    @Test
    fun verificationConfirmsGoneOnlyWhenTargetTreeWasActuallyRead() {
        val original = IntRect(100, 800, 240, 900)
        val same = candidate("rule.skip", CandidateType.STRONG_TEXT, IntRect(102, 801, 241, 899))
        val differentRule = candidate("rule.other", CandidateType.STRONG_TEXT, original)
        val movedFarAway = candidate("rule.skip", CandidateType.STRONG_TEXT, IntRect(400, 1500, 540, 1600))

        // 确认消失
        assertTrue(VerificationPolicy.confirmedGone(true, true, EvalOutcome.NoMatch(NoMatchReason.NO_CANDIDATE), "rule.skip", CandidateType.STRONG_TEXT, original, 8))
        assertTrue(VerificationPolicy.confirmedGone(true, true, EvalOutcome.ClickCandidateFound(differentRule), "rule.skip", CandidateType.STRONG_TEXT, original, 8))
        assertTrue(VerificationPolicy.confirmedGone(true, true, EvalOutcome.ClickCandidateFound(movedFarAway), "rule.skip", CandidateType.STRONG_TEXT, original, 8))

        // 无法确认：root 为空/切包、提取失败、异常、歧义、同候选仍在
        assertFalse(VerificationPolicy.confirmedGone(false, true, EvalOutcome.NoMatch(NoMatchReason.NO_CANDIDATE), "rule.skip", CandidateType.STRONG_TEXT, original, 8))
        assertFalse(VerificationPolicy.confirmedGone(false, false, null, "rule.skip", CandidateType.STRONG_TEXT, original, 8))
        assertFalse(VerificationPolicy.confirmedGone(true, false, null, "rule.skip", CandidateType.STRONG_TEXT, original, 8))
        assertFalse(VerificationPolicy.confirmedGone(true, true, null, "rule.skip", CandidateType.STRONG_TEXT, original, 8))
        assertFalse(VerificationPolicy.confirmedGone(true, true, EvalOutcome.NoMatch(NoMatchReason.AMBIGUOUS_TARGETS), "rule.skip", CandidateType.STRONG_TEXT, original, 8))
        assertFalse(VerificationPolicy.confirmedGone(true, true, EvalOutcome.Abort(AbortReason.TREE_INVALID), "rule.skip", CandidateType.STRONG_TEXT, original, 8))
        assertFalse(VerificationPolicy.confirmedGone(true, true, EvalOutcome.ClickCandidateFound(same), "rule.skip", CandidateType.STRONG_TEXT, original, 8))

        // 容差边界：偏移 8px 内仍视为同一候选（无法确认），9px 视为不同候选
        val shiftedWithin = candidate("rule.skip", CandidateType.STRONG_TEXT, IntRect(108, 800, 248, 900))
        assertFalse(VerificationPolicy.confirmedGone(true, true, EvalOutcome.ClickCandidateFound(shiftedWithin), "rule.skip", CandidateType.STRONG_TEXT, original, 8))
        val shiftedOutside = candidate("rule.skip", CandidateType.STRONG_TEXT, IntRect(109, 800, 249, 900))
        assertTrue(VerificationPolicy.confirmedGone(true, true, EvalOutcome.ClickCandidateFound(shiftedOutside), "rule.skip", CandidateType.STRONG_TEXT, original, 8))
    }

    @Test
    fun gestureOutcomePolicyCoversCompletedCancelledTimeoutRejected() {
        // onCompleted -> 已派发
        assertEquals(GestureOutcome(true, null), GestureOutcomePolicy.resolve(GestureTerminal.COMPLETED))
        // 800ms timeout without callback -> 已派发、结果未知（保持 CLICK_DISPATCHED）
        assertEquals(GestureOutcome(true, null), GestureOutcomePolicy.resolve(GestureTerminal.TIMEOUT))
        // onCancelled -> 未派发，GESTURE_CANCELLED
        assertEquals(GestureOutcome(false, ReasonCodes.GESTURE_CANCELLED), GestureOutcomePolicy.resolve(GestureTerminal.CANCELLED))
        assertEquals(GestureOutcome(false, "GESTURE_CANCELLED"), GestureOutcomePolicy.resolve(GestureTerminal.CANCELLED))
        // dispatchGesture rejected -> 未派发，GESTURE_REJECTED
        assertEquals(GestureOutcome(false, ReasonCodes.GESTURE_REJECTED), GestureOutcomePolicy.resolve(GestureTerminal.REJECTED))
    }

    // ---------------------------------------------------------------- E6: cross-session isolation

    @Test
    fun lateClickResultOfSessionADoesNotClearSessionBSchedule() {
        val t = tracker(setOf(a, b))
        val sessionA = t.onWindowStateChanged(a, "Splash", a, 1000L) as TrackerEvent.Started
        assertTrue(t.tryAcquireScan(sessionA.sessionId, 1000L) is ScanPermit.Granted)
        assertTrue(t.markClickAttempted(sessionA.sessionId, 1050L))

        // Session B starts before A's click outcome arrives (A ends as LEFT_FOREGROUND).
        val switch = t.onWindowStateChanged(b, "BHome", b, 1200L) as TrackerEvent.EndedAndStarted
        assertEquals(sessionA.sessionId, switch.ended.sessionId)
        assertEquals(EndReason.LEFT_FOREGROUND, switch.ended.reason)
        val sessionB = switch.started
        assertTrue(t.tryAcquireScan(sessionB.sessionId, 1200L) is ScanPermit.Granted)

        // A's late click outcome: endSession returns null -> policy says do NOT cancel B's messages.
        val lateEnd = t.endSession(sessionA.sessionId, EndReason.CLICK_ATTEMPTED, 1300L)
        assertNull(lateEnd)
        assertFalse(SessionMessagePolicy.shouldClearPendingMessages(lateEnd))

        // B's active session, scan throttle and deadline are untouched.
        val activeB = t.activeSession()
        assertNotNull(activeB)
        assertEquals(sessionB.sessionId, activeB!!.id)
        assertEquals(1200L, activeB.startedAtMs)
        assertEquals(1200L + 7000L, activeB.deadlineAtMs)
        assertTrue(t.tryAcquireScan(activeB.id, 1350L) is ScanPermit.Granted)
        assertEquals(ScanPermit.Denied(ScanDenyReason.THROTTLED, 150), t.tryAcquireScan(activeB.id, 1350L))
        assertNull(t.onTimer(activeB.id, 8199L))
        assertEquals(EndReason.TIMEOUT, t.onTimer(activeB.id, 8200L)?.reason)

        // A result that really ends the current session returns non-null -> pending messages cleared.
        val t2 = tracker(setOf(a))
        val s = t2.onWindowStateChanged(a, "Splash", a, 1000L) as TrackerEvent.Started
        val realEnd = t2.endSession(s.sessionId, EndReason.AMBIGUOUS_TARGETS, 1100L)
        assertNotNull(realEnd)
        assertTrue(SessionMessagePolicy.shouldClearPendingMessages(realEnd))
        assertFalse(SessionMessagePolicy.shouldClearPendingMessages(null))
    }

    // ---------------------------------------------------------------- E7: scan backoff

    @Test
    fun scanBackoffSequenceCapsAtOneSecondAndResets() {
        val policy = ScanBackoffPolicy()
        assertEquals(listOf(150L, 150L, 300L, 600L, 1000L, 1000L, 1000L), (1..7).map { policy.nextDelayMs() })
        assertEquals(4, policy.currentIndex())
        policy.reset()
        assertEquals(0, policy.currentIndex())
        assertEquals(150L, policy.nextDelayMs())
        assertEquals(150L, policy.nextDelayMs())
        assertEquals(300L, policy.nextDelayMs())
    }

    @Test
    fun staticNoAdPageScansFarFewerThan45TimesIn7Seconds() {
        val timing = SessionTiming(launchWindowMs = 7000L, scanThrottleMs = 150L, maxScans = 45, cooldownMs = 5000L)
        val t = tracker(setOf(a), timing)
        val started = t.onWindowStateChanged(a, "Splash", a, 0L) as TrackerEvent.Started
        val policy = ScanBackoffPolicy()
        val scanTimes = mutableListOf<Long>()
        var now = 0L
        while (true) {
            val permit = t.tryAcquireScan(started.sessionId, now)
            if (permit !is ScanPermit.Granted) break
            scanTimes += now
            val next = maxOf(policy.nextDelayMs(), timing.scanThrottleMs)
            if (now + next >= timing.launchWindowMs) break
            now += next
        }
        assertEquals(listOf(0L, 150L, 300L, 600L, 1200L, 2200L, 3200L, 4200L, 5200L, 6200L), scanTimes)
        assertEquals(10, scanTimes.size)
        assertTrue("backoff must stay well below the 45-scan cap", scanTimes.size < 45 / 2)
        assertTrue(t.activeSession()!!.scans == 10)
        assertEquals(EndReason.TIMEOUT, t.onTimer(started.sessionId, 7000L)?.reason)
    }

    // ---------------------------------------------------------------- E9: click fallback flow

    @Test
    fun actionClickFalseThenStableRescanDispatchesExactlyOneGesture() {
        val t = tracker(setOf(a))
        val started = t.onWindowStateChanged(a, "Splash", a, 1000L) as TrackerEvent.Started
        assertTrue(t.tryAcquireScan(started.sessionId, 1000L) is ScanPermit.Granted)
        val outlet = ClickOutlet.Self(2)
        val bounds = IntRect(100, 800, 240, 900)

        // First scan: ACTION_CLICK planned alone (never an inline gesture).
        val initialPlan = ClickAttemptPlanner.plan(outlet, allowGestureFallback = true, gestureStable = false, phase = ClickPhase.INITIAL)
        assertEquals(listOf(ClickAttemptKind.ACTION_CLICK_SELF), initialPlan)
        assertTrue(t.markClickAttempted(started.sessionId, 1050L))

        // ACTION_CLICK returned false at 1100.
        val failure = ClickFailureCodes.ACTION_CLICK_RETURNED_FALSE
        assertTrue(ClickFallbackPolicy.allowsGestureFallback(failure, outlet, true))
        assertTrue(t.allowGestureFallback(started.sessionId, 1100L))

        // 150ms later the re-confirmation scan runs and finds the same candidate at stable bounds.
        assertTrue(t.tryAcquireScan(started.sessionId, 1250L) is ScanPermit.Granted)
        val stable = ClickFallbackPolicy.isStableConfirmation(
            "rule.skip", CandidateType.STRONG_TEXT, bounds,
            "rule.skip", CandidateType.STRONG_TEXT, IntRect(102, 799, 239, 901), 4
        )
        assertTrue(stable)
        assertTrue(t.markGestureAttempted(started.sessionId, 1250L))
        assertEquals(
            listOf(ClickAttemptKind.GESTURE),
            ClickAttemptPlanner.plan(outlet, allowGestureFallback = true, gestureStable = stable, phase = ClickPhase.GESTURE_DOWNGRADE)
        )

        // Total actions == 2: no third action and no further scans are possible.
        assertEquals(2, t.activeSession()!!.actionAttempts)
        assertFalse(t.markClickAttempted(started.sessionId, 1300L))
        assertFalse(t.markGestureAttempted(started.sessionId, 1300L))
        assertEquals(ScanPermit.Denied(ScanDenyReason.CLICK_ALREADY_ATTEMPTED), t.tryAcquireScan(started.sessionId, 1300L))
        assertFalse(t.onContentChanged(a, a, 1300L))

        // Gesture completes -> session ends as CLICK_ATTEMPTED with the full 5s click cooldown.
        val ended = t.endSession(started.sessionId, EndReason.CLICK_ATTEMPTED, 1350L)
        assertEquals(EndReason.CLICK_ATTEMPTED, ended?.reason)
        assertEquals(5000L, t.cooldownRemainingMs(a, 1350L))
        assertNull(t.activeSession())
    }

    @Test
    fun actionClickFalseThenUnstableRescanGivesUpWithoutGesture() {
        val t = tracker(setOf(a))
        val started = t.onWindowStateChanged(a, "Splash", a, 1000L) as TrackerEvent.Started
        assertTrue(t.tryAcquireScan(started.sessionId, 1000L) is ScanPermit.Granted)
        val outlet = ClickOutlet.Parent(5)
        val bounds = IntRect(100, 800, 240, 900)
        assertEquals(listOf(ClickAttemptKind.ACTION_CLICK_PARENT), ClickAttemptPlanner.plan(outlet, true, false, ClickPhase.INITIAL))
        assertTrue(t.markClickAttempted(started.sessionId, 1050L))
        assertTrue(t.allowGestureFallback(started.sessionId, 1100L))
        assertTrue(t.tryAcquireScan(started.sessionId, 1250L) is ScanPermit.Granted)

        // The re-scan finds the candidate at clearly different bounds -> unstable -> give up.
        val stable = ClickFallbackPolicy.isStableConfirmation(
            "rule.skip", CandidateType.STRONG_TEXT, bounds,
            "rule.skip", CandidateType.STRONG_TEXT, IntRect(140, 800, 280, 900), 4
        )
        assertFalse(stable)
        assertTrue(ClickAttemptPlanner.plan(outlet, true, false, ClickPhase.GESTURE_DOWNGRADE).isEmpty())
        assertEquals(1, t.activeSession()!!.actionAttempts)

        // Give up: CLICK_FAILED(GESTURE_NOT_CONFIRMED) is written and the session ends CLICK_ATTEMPTED.
        val ended = t.endSession(started.sessionId, EndReason.CLICK_ATTEMPTED, 1250L)
        assertEquals(EndReason.CLICK_ATTEMPTED, ended?.reason)
        assertEquals(5000L, t.cooldownRemainingMs(a, 1250L))
        assertNull(t.activeSession())
        assertFalse(t.allowGestureFallback(started.sessionId, 1300L))
        assertFalse(t.markGestureAttempted(started.sessionId, 1300L))
        assertFalse(t.onContentChanged(a, a, 1300L))
    }

    private fun candidate(ruleId: String, type: CandidateType, bounds: IntRect): ClickCandidate =
        ClickCandidate(
            nodeIndex = 2,
            outlet = ClickOutlet.Self(2),
            ruleId = ruleId,
            candidateType = type,
            isWeak = false,
            score = 85,
            bounds = bounds,
            centerX = bounds.centerX,
            centerY = bounds.centerY
        )
}
