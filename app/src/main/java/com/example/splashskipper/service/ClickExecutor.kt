package com.example.splashskipper.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.engine.ClickAttemptKind
import com.example.splashskipper.engine.ClickAttemptPlanner
import com.example.splashskipper.engine.ClickCandidate
import com.example.splashskipper.engine.ClickOutlet
import com.example.splashskipper.engine.ClickPhase
import com.example.splashskipper.engine.CoordinatorTiming
import com.example.splashskipper.engine.GestureOutcomePolicy
import com.example.splashskipper.engine.GestureSafetyPolicy
import com.example.splashskipper.engine.GestureTerminal
import com.example.splashskipper.engine.IntRect
import com.example.splashskipper.engine.SafeRegion
import com.example.splashskipper.engine.ScreenInfo

enum class ClickMethod {
    ACTION_CLICK_SELF,
    ACTION_CLICK_PARENT,
    GESTURE
}

data class ClickOutcome(
    val dispatched: Boolean,
    val method: ClickMethod?,
    val failureReason: String?,
    val elapsedMs: Long
)

data class ClickRequest(
    val sessionId: Long,
    val packageName: String,
    val candidate: ClickCandidate,
    val nodeRefs: List<AccessibilityNodeInfo>,
    val screen: ScreenInfo,
    val safeRegions: List<SafeRegion>,
    val allowGestureFallback: Boolean,
    val gestureStable: Boolean,
    /** True for the single gesture downgrade after ACTION_CLICK returned false. */
    val gestureOnly: Boolean = false
)

/** Minimal seam so SkipCoordinator can be tested with a fake executor. */
fun interface ClickRunner {
    fun execute(request: ClickRequest, callback: (ClickOutcome) -> Unit)
}

/**
 * Executes at most ONE action per request (verified by ClickAttemptPlanner):
 *   - INITIAL: ACTION_CLICK on the candidate itself or a pre-validated small clickable parent;
 *     a non-clickable candidate becomes a gesture only when fallback is allowed AND bounds were
 *     stable across two scans. A failed ACTION_CLICK is never followed by an inline gesture here:
 *     the coordinator re-scans and re-confirms the candidate first.
 *   - GESTURE_DOWNGRADE (gestureOnly): the single gesture downgrade after a failed ACTION_CLICK.
 *
 * Threading: all execution, internal state (`gestureInFlight` / `gestureToken`), gesture callbacks
 * and the bounded timeout run on [handler]'s looper thread. Neither `performAction` nor
 * `dispatchGesture` requires the main thread, so the coordinator passes its engine Handler here:
 * cross-process Binder calls never block the UI thread, and every state access stays single-threaded.
 *
 * Gesture results are asynchronous: the outcome callback fires once on the handler thread after
 * onCompleted (dispatched), onCancelled (not dispatched, GESTURE_CANCELLED), dispatchGesture
 * rejection (not dispatched, GESTURE_REJECTED) or a bounded [CoordinatorTiming.GESTURE_CALLBACK_TIMEOUT_MS]
 * timeout without any callback (treated as dispatched with unknown result).
 * Nodes are never recycled here; transient references are cleared before dispatching.
 * No loops, no repeated clicks.
 */
class ClickExecutor(
    private val service: AccessibilityService,
    private val handler: Handler = Handler(Looper.getMainLooper())
) : ClickRunner {
    private var gestureInFlight = false
    private var gestureToken = 0L

    override fun execute(request: ClickRequest, callback: (ClickOutcome) -> Unit) {
        if (Looper.myLooper() == handler.looper) {
            executeOnHandler(request, callback)
        } else {
            handler.post { executeOnHandler(request, callback) }
        }
    }

    private fun executeOnHandler(request: ClickRequest, callback: (ClickOutcome) -> Unit) {
        val startedAt = SystemClock.uptimeMillis()
        var finished = false
        var refsReleased = false
        fun releaseOnce() {
            if (!refsReleased) {
                refsReleased = true
                releaseRefs(request.nodeRefs)
            }
        }
        fun finish(outcome: ClickOutcome) {
            if (finished) return
            finished = true
            releaseOnce()
            callback(outcome)
        }
        fun fail(reason: String) {
            finish(ClickOutcome(false, null, reason, SystemClock.uptimeMillis() - startedAt))
        }

        try {
            val candidate = request.candidate
            val phase = if (request.gestureOnly) ClickPhase.GESTURE_DOWNGRADE else ClickPhase.INITIAL
            val plan = ClickAttemptPlanner.plan(
                outlet = candidate.outlet,
                allowGestureFallback = request.allowGestureFallback,
                gestureStable = request.gestureStable,
                phase = phase
            )
            val kind = plan.firstOrNull()
            if (kind == null) {
                fail(ReasonCodes.GESTURE_NOT_CONFIRMED)
                return
            }
            when (kind) {
                ClickAttemptKind.ACTION_CLICK_SELF -> performActionClick(
                    request = request,
                    nodeIndex = candidate.nodeIndex,
                    method = ClickMethod.ACTION_CLICK_SELF,
                    startedAt = startedAt,
                    finish = ::finish
                )
                ClickAttemptKind.ACTION_CLICK_PARENT -> {
                    val outlet = candidate.outlet as? ClickOutlet.Parent
                    performActionClick(
                        request = request,
                        nodeIndex = outlet?.outletNodeIndex ?: candidate.nodeIndex,
                        method = if (outlet != null) ClickMethod.ACTION_CLICK_PARENT else ClickMethod.ACTION_CLICK_SELF,
                        startedAt = startedAt,
                        finish = ::finish
                    )
                }
                ClickAttemptKind.GESTURE -> dispatchGestureTap(
                    request = request,
                    startedAt = startedAt,
                    releaseRefs = ::releaseOnce,
                    finish = ::finish
                )
            }
        } catch (e: Exception) {
            fail(ReasonCodes.CLICK_FAILED)
        }
    }

    private fun performActionClick(
        request: ClickRequest,
        nodeIndex: Int,
        method: ClickMethod,
        startedAt: Long,
        finish: (ClickOutcome) -> Unit
    ) {
        val node = request.nodeRefs.getOrNull(nodeIndex)
        if (node == null) {
            finish(ClickOutcome(false, null, ReasonCodes.NODE_UNAVAILABLE, SystemClock.uptimeMillis() - startedAt))
            return
        }
        val ok = runCatching {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }.getOrDefault(false)
        val elapsed = SystemClock.uptimeMillis() - startedAt
        if (ok) {
            finish(ClickOutcome(true, method, null, elapsed))
        } else {
            finish(ClickOutcome(false, null, ReasonCodes.CLICK_ACTION_RETURNED_FALSE, elapsed))
        }
    }

    /**
     * Dispatches one tap at the verified candidate center. Coordinates are re-checked against the
     * screen bounds and the safe region before dispatch. Calls [finish] asynchronously.
     */
    private fun dispatchGestureTap(
        request: ClickRequest,
        startedAt: Long,
        releaseRefs: () -> Unit,
        finish: (ClickOutcome) -> Unit
    ) {
        fun failNow(reason: String) {
            finish(ClickOutcome(false, null, reason, SystemClock.uptimeMillis() - startedAt))
        }
        if (gestureInFlight) {
            failNow(ReasonCodes.GESTURE_IN_FLIGHT)
            return
        }
        val bounds = request.candidate.bounds
        val screen = request.screen
        if (bounds.width <= 0 || bounds.height <= 0) {
            failNow(ReasonCodes.UNCONFIRMED_CLICK_AREA)
            return
        }
        if (screen.widthPx <= 0 || screen.heightPx <= 0) {
            failNow(ReasonCodes.UNCONFIRMED_CLICK_AREA)
            return
        }
        if (bounds.left < 0 || bounds.top < 0 || bounds.right > screen.widthPx || bounds.bottom > screen.heightPx) {
            failNow(ReasonCodes.UNCONFIRMED_CLICK_AREA)
            return
        }
        val cx = bounds.centerX
        val cy = bounds.centerY
        if (!IntRect(0, 0, screen.widthPx, screen.heightPx).contains(cx, cy)) {
            failNow(ReasonCodes.UNCONFIRMED_CLICK_AREA)
            return
        }
        val nx = cx.toDouble() / screen.widthPx
        val ny = cy.toDouble() / screen.heightPx
        if (request.safeRegions.none { it.containsNormalized(nx, ny) }) {
            failNow(ReasonCodes.UNCONFIRMED_CLICK_AREA)
            return
        }
        if (!GestureSafetyPolicy.isGestureAllowedAt(cx, cy, screen.widthPx, screen.heightPx)) {
            // Bottom system-gesture strip (y > 0.95) or within 2% of the left/right edge: never
            // synthesize a gesture there (would trigger system navigation). Node click outlets are
            // handled before this path and remain available.
            failNow(ReasonCodes.UNCONFIRMED_CLICK_AREA)
            return
        }

        val path = Path().apply { moveTo(cx.toFloat(), cy.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
            .build()

        gestureInFlight = true
        val token = ++gestureToken
        // Node references are no longer needed once the tap coordinates are fixed.
        releaseRefs()

        var settled = false
        var timeoutRunnable: Runnable? = null
        fun settle(terminal: GestureTerminal) {
            if (settled) return
            settled = true
            timeoutRunnable?.let { handler.removeCallbacks(it) }
            if (gestureToken == token) gestureInFlight = false
            val resolved = GestureOutcomePolicy.resolve(terminal)
            finish(
                ClickOutcome(
                    dispatched = resolved.dispatched,
                    method = if (resolved.dispatched) ClickMethod.GESTURE else null,
                    failureReason = resolved.failureReason,
                    elapsedMs = SystemClock.uptimeMillis() - startedAt
                )
            )
        }

        val timeout = Runnable { settle(GestureTerminal.TIMEOUT) }
        timeoutRunnable = timeout
        handler.postDelayed(timeout, CoordinatorTiming.GESTURE_CALLBACK_TIMEOUT_MS)

        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                settle(GestureTerminal.COMPLETED)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                settle(GestureTerminal.CANCELLED)
            }
        }
        val accepted = runCatching { service.dispatchGesture(gesture, callback, handler) }.getOrDefault(false)
        if (!accepted) {
            settle(GestureTerminal.REJECTED)
        }
    }

    private fun releaseRefs(refs: List<AccessibilityNodeInfo>) {
        (refs as? MutableList<AccessibilityNodeInfo>)?.clear()
    }
}
