package com.example.splashskipper.engine

import kotlin.math.abs

/** Failure reason codes shared by the pure policies and ClickExecutor / ReasonCodes. */
object ClickFailureCodes {
    const val ACTION_CLICK_RETURNED_FALSE = "CLICK_ACTION_RETURNED_FALSE"
    const val GESTURE_CANCELLED = "GESTURE_CANCELLED"
    const val GESTURE_REJECTED = "GESTURE_REJECTED"
    const val GESTURE_NOT_CONFIRMED = "GESTURE_NOT_CONFIRMED"
}

/** Calibratable timing constants for bounded retries (all in milliseconds). */
object CoordinatorTiming {
    /** v0.4.2: cold-start PendingArm window widened from 600ms to 1500ms (still polls every 100ms). */
    const val ARM_RETRY_WINDOW_MS = 1_500L
    const val ARM_RETRY_INTERVAL_MS = 100L
    /** v0.4.2: in-session root-unavailable retry window widened from 600ms to 1200ms. */
    const val ROOT_RETRY_WINDOW_MS = 1_200L
    const val ROOT_RESCAN_DELAY_MS = 150L
    /** Unchanged: extraction failures retry 150 -> 300 -> 600 -> 600 ms inside one session. */
    val EXTRACTION_RETRY_DELAYS_MS = listOf(150L, 300L, 600L, 600L)
    const val GESTURE_CALLBACK_TIMEOUT_MS = 800L
    const val GESTURE_RECONFIRM_DELAY_MS = 150L
    const val VERIFICATION_DELAY_MS = 600L
    /** Upper bound for a click outcome callback before the coordinator recovers (CALIBRATABLE). */
    const val CLICK_RESULT_WATCHDOG_MS = 3_000L
    val SCAN_BACKOFF_MS = listOf(150L, 150L, 300L, 600L, 1000L)
}

data class PendingArm(
    val packageName: String,
    val activityClass: String?,
    val deadlineAtMs: Long
)

sealed interface PendingArmPoll {
    data object None : PendingArmPoll
    data class Waiting(val arm: PendingArm) : PendingArmPoll
    data class Matched(val arm: PendingArm) : PendingArmPoll
    data class ExpiredSilently(val arm: PendingArm) : PendingArmPoll
}

/**
 * Bounded pending-arm state for the common cold-start race where a window event arrives before
 * rootInActiveWindow has switched to the target package. Matched -> arm the session;
 * ExpiredSilently -> give up without writing any record.
 */
class PendingArmState(
    private val windowMs: Long = CoordinatorTiming.ARM_RETRY_WINDOW_MS
) {
    var current: PendingArm? = null
        private set

    fun begin(packageName: String, activityClass: String?, now: Long): PendingArm {
        val arm = PendingArm(packageName, activityClass, now + windowMs)
        current = arm
        return arm
    }

    fun poll(rootPackageName: String?, now: Long): PendingArmPoll {
        val arm = current ?: return PendingArmPoll.None
        if (rootPackageName == arm.packageName) {
            current = null
            return PendingArmPoll.Matched(arm)
        }
        if (now >= arm.deadlineAtMs) {
            current = null
            return PendingArmPoll.ExpiredSilently(arm)
        }
        return PendingArmPoll.Waiting(arm)
    }

    fun clear() {
        current = null
    }
}

/** Tracks bounded extraction retries inside one session: 150 -> 300 -> 600 -> 600 ms, then give up. */
class ExtractionRetryState(
    private val delaysMs: List<Long> = CoordinatorTiming.EXTRACTION_RETRY_DELAYS_MS
) {
    var retriesUsed: Int = 0
        private set

    fun nextDelayMs(): Long? {
        val delay = delaysMs.getOrNull(retriesUsed) ?: return null
        retriesUsed++
        return delay
    }

    fun reset() {
        retriesUsed = 0
    }
}

/** Process-lifetime, package-level dedupe so repeated node-tree failures only record once. */
class UnsupportedPackageDeduper {
    private val recorded = LinkedHashSet<String>()

    fun markRecorded(packageName: String): Boolean = recorded.add(packageName)

    fun isRecorded(packageName: String): Boolean = packageName in recorded

    fun packages(): Set<String> = recorded.toSet()
}

/**
 * Process-lifetime tracker for "possibly unsupported" apps (v0.4.2, round 10).
 *
 * An app is only reported after [threshold] CONSECUTIVE sessions end with exhausted extraction
 * retries, and at most once per process. Any successful extraction for that package resets its
 * streak, so a single transient timeout/cold-start failure never permanently labels an app as
 * unsupported and never writes a SAFE_ABORT record.
 */
class ExtractionFailureTracker(
    private val threshold: Int = DEFAULT_UNSUPPORTED_FAILURE_THRESHOLD
) {
    init {
        require(threshold >= 1) { "threshold must be >= 1" }
    }

    private val consecutiveFailures = HashMap<String, Int>()
    private val reported = LinkedHashSet<String>()

    /** @return true only the first time [packageName] reaches [threshold] consecutive failures. */
    fun onExtractionFailure(packageName: String): Boolean {
        val count = (consecutiveFailures[packageName] ?: 0) + 1
        consecutiveFailures[packageName] = count
        return if (count >= threshold) reported.add(packageName) else false
    }

    fun onExtractionSuccess(packageName: String) {
        consecutiveFailures.remove(packageName)
    }

    fun consecutiveFailures(packageName: String): Int = consecutiveFailures[packageName] ?: 0

    fun reportedPackages(): Set<String> = reported.toSet()

    companion object {
        const val DEFAULT_UNSUPPORTED_FAILURE_THRESHOLD = 2
    }
}

fun IntRect.nearlyEquals(other: IntRect, tolerancePx: Int): Boolean =
    abs(left - other.left) <= tolerancePx &&
        abs(top - other.top) <= tolerancePx &&
        abs(right - other.right) <= tolerancePx &&
        abs(bottom - other.bottom) <= tolerancePx

/** Post-click verification may only confirm "gone" when the target window was actually inspected. */
object VerificationPolicy {
    const val LATE_VERIFY_TOLERANCE_DP = 8.0

    fun confirmedGone(
        rootPackageMatches: Boolean,
        extractionSucceeded: Boolean,
        outcome: EvalOutcome?,
        ruleId: String,
        candidateType: CandidateType,
        originalBounds: IntRect,
        tolerancePx: Int
    ): Boolean {
        if (!rootPackageMatches || !extractionSucceeded) return false
        return when (outcome) {
            is EvalOutcome.NoMatch -> outcome.reason == NoMatchReason.NO_CANDIDATE
            is EvalOutcome.ClickCandidateFound -> {
                val c = outcome.candidate
                !(c.ruleId == ruleId && c.candidateType == candidateType &&
                    c.bounds.nearlyEquals(originalBounds, tolerancePx))
            }
            is EvalOutcome.Abort -> false
            null -> false
        }
    }
}

/**
 * Extra safety bound for synthetic gesture taps (`dispatchGesture`): never tap in the bottom 5%
 * strip (y > 0.95, system gesture navigation / home indicator area) or within 2% of the left /
 * right screen edge (back gesture zones). Such candidates may still be clicked through the node
 * click outlet (ACTION_CLICK); only the gesture path is restricted.
 */
object GestureSafetyPolicy {
    const val MAX_CENTER_Y_NORMALIZED = 0.95
    const val MIN_HORIZONTAL_EDGE_MARGIN_NORMALIZED = 0.02

    fun isGestureAllowedAt(centerX: Int, centerY: Int, screenWidthPx: Int, screenHeightPx: Int): Boolean {
        if (screenWidthPx <= 0 || screenHeightPx <= 0) return false
        val nx = centerX.toDouble() / screenWidthPx
        val ny = centerY.toDouble() / screenHeightPx
        if (ny > MAX_CENTER_Y_NORMALIZED) return false
        if (nx < MIN_HORIZONTAL_EDGE_MARGIN_NORMALIZED) return false
        if (nx > 1.0 - MIN_HORIZONTAL_EDGE_MARGIN_NORMALIZED) return false
        return true
    }
}

enum class GestureTerminal { COMPLETED, CANCELLED, TIMEOUT, REJECTED }

data class GestureOutcome(val dispatched: Boolean, val failureReason: String?)

object GestureOutcomePolicy {
    /**
     * onCompleted -> dispatched; onCancelled -> not dispatched (GESTURE_CANCELLED);
     * 800ms timeout without callback -> dispatched with unknown result (stays CLICK_DISPATCHED);
     * dispatchGesture rejected -> not dispatched (GESTURE_REJECTED).
     */
    fun resolve(terminal: GestureTerminal): GestureOutcome = when (terminal) {
        GestureTerminal.COMPLETED -> GestureOutcome(dispatched = true, failureReason = null)
        GestureTerminal.CANCELLED -> GestureOutcome(dispatched = false, failureReason = ClickFailureCodes.GESTURE_CANCELLED)
        GestureTerminal.TIMEOUT -> GestureOutcome(dispatched = true, failureReason = null)
        GestureTerminal.REJECTED -> GestureOutcome(dispatched = false, failureReason = ClickFailureCodes.GESTURE_REJECTED)
    }
}

/**
 * Scan backoff when no candidate is found: 150, 150, 300, 600, then 1000ms (capped).
 * Reset on same-package content-changed events and on every new session.
 */
class ScanBackoffPolicy(
    private val delaysMs: List<Long> = CoordinatorTiming.SCAN_BACKOFF_MS
) {
    private var index = 0

    fun reset() {
        index = 0
    }

    fun nextDelayMs(): Long {
        val delay = delaysMs[index.coerceAtMost(delaysMs.lastIndex)]
        if (index < delaysMs.lastIndex) index++
        return delay
    }

    fun currentIndex(): Int = index
}

object ClickFallbackPolicy {
    /** A failed ACTION_CLICK may be followed by at most one gesture attempt after re-confirmation. */
    fun allowsGestureFallback(failureReason: String?, outlet: ClickOutlet, allowGestureFallback: Boolean): Boolean =
        allowGestureFallback &&
            failureReason == ClickFailureCodes.ACTION_CLICK_RETURNED_FALSE &&
            outlet !is ClickOutlet.Gesture

    fun isStableConfirmation(
        previousRuleId: String,
        previousType: CandidateType,
        previousBounds: IntRect,
        currentRuleId: String,
        currentType: CandidateType,
        currentBounds: IntRect,
        tolerancePx: Int
    ): Boolean = previousRuleId == currentRuleId &&
        previousType == currentType &&
        previousBounds.nearlyEquals(currentBounds, tolerancePx)
}

object SessionMessagePolicy {
    /**
     * Pending scan/timeout messages belong to the currently active session. A late result from an
     * older session (endSession returned null) must never cancel the new session's scheduling.
     */
    fun shouldClearPendingMessages(endResult: TrackerEvent.Ended?): Boolean = endResult != null
}

/**
 * Bounded root retry inside the first 1200ms of a session (every 150ms, counts toward scans).
 * Returns null once the retry window is exhausted -> the session ends silently as TRANSIENT_FAILURE.
 */
object RootRetryPolicy {
    fun nextRetryDelayMs(
        sessionStartedAtMs: Long,
        now: Long,
        windowMs: Long = CoordinatorTiming.ROOT_RETRY_WINDOW_MS,
        intervalMs: Long = CoordinatorTiming.ROOT_RESCAN_DELAY_MS
    ): Long? {
        val remaining = sessionStartedAtMs + windowMs - now
        if (remaining <= 0L) return null
        return kotlin.math.min(intervalMs, remaining)
    }
}

/**
 * Record-noise policy for tracker-ended transitions:
 * - only MAX_SCANS_REACHED and AMBIGUOUS_TARGETS write a NO_MATCH record;
 * - TIMEOUT, LEFT_FOREGROUND, SCREEN_OFF, INTERRUPTED, DISABLED, SERVICE_STOPPED, WHITELIST_REMOVED
 *   and TRANSIENT_FAILURE are silent.
 */
object TrackerEndRecordPolicy {
    fun noMatchReasonCode(reason: EndReason): String? = when (reason) {
        EndReason.MAX_SCANS_REACHED -> "MAX_SCANS_REACHED"
        EndReason.AMBIGUOUS_TARGETS -> "AMBIGUOUS_TARGETS"
        else -> null
    }
}
