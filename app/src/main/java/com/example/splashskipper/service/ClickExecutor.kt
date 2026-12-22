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
    val safeRegion: SafeRegion,
    val allowGestureFallback: Boolean,
    val gestureStable: Boolean
)

/**
 * Executes at most one click attempt for a verified candidate:
 *   1. ACTION_CLICK on the candidate itself (when clickable);
 *   2. or ACTION_CLICK on a pre-validated small clickable parent (<= 3 levels, size/safe-area checked);
 *   3. gesture at the verified candidate center only when no clickable outlet is available
 *      (or as the single safe downgrade when ACTION_CLICK returns false).
 * Nodes are never recycled here; transient references are cleared in [finish].
 * All methods run on the main thread (dispatchGesture callback semantics); the executor itself
 * guards against overlapping gestures. No loops, no repeated clicks.
 */
class ClickExecutor(
    private val service: AccessibilityService,
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
) {
    private sealed interface Attempt {
        data class Action(val method: ClickMethod, val nodeIndex: Int) : Attempt
        data object Gesture : Attempt
    }

    private var gestureInFlight = false

    fun execute(request: ClickRequest, callback: (ClickOutcome) -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            executeOnMain(request, callback)
        } else {
            mainHandler.post { executeOnMain(request, callback) }
        }
    }

    private fun executeOnMain(request: ClickRequest, callback: (ClickOutcome) -> Unit) {
        val startedAt = SystemClock.uptimeMillis()
        var finished = false
        fun finish(outcome: ClickOutcome) {
            if (finished) return
            finished = true
            releaseRefs(request.nodeRefs)
            callback(outcome)
        }

        try {
            val refs = request.nodeRefs
            val candidate = request.candidate
            val plan = ClickAttemptPlanner.plan(candidate.outlet, request.allowGestureFallback, request.gestureStable)
            if (plan.isEmpty()) {
                finish(failed(ReasonCodes.GESTURE_NOT_CONFIRMED, startedAt))
                return
            }
            val attempts = plan.map { kind ->
                when (kind) {
                    ClickAttemptKind.ACTION_CLICK_SELF ->
                        Attempt.Action(ClickMethod.ACTION_CLICK_SELF, candidate.nodeIndex)
                    ClickAttemptKind.ACTION_CLICK_PARENT -> {
                        val outlet = candidate.outlet as? ClickOutlet.Parent
                        if (outlet != null) {
                            Attempt.Action(ClickMethod.ACTION_CLICK_PARENT, outlet.outletNodeIndex)
                        } else {
                            Attempt.Action(ClickMethod.ACTION_CLICK_SELF, candidate.nodeIndex)
                        }
                    }
                    ClickAttemptKind.GESTURE -> Attempt.Gesture
                }
            }

            var lastFailure: String? = null
            // Each attempt is tried at most once, in order; the first dispatched action ends the chain.
            for (attempt in attempts) {
                when (attempt) {
                    is Attempt.Action -> {
                        val node = refs.getOrNull(attempt.nodeIndex)
                        if (node == null) {
                            lastFailure = ReasonCodes.NODE_UNAVAILABLE
                            continue
                        }
                        val ok = runCatching {
                            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        }.getOrDefault(false)
                        if (ok) {
                            finish(ClickOutcome(true, attempt.method, null, SystemClock.uptimeMillis() - startedAt))
                            return
                        }
                        lastFailure = ReasonCodes.CLICK_ACTION_RETURNED_FALSE
                    }
                    Attempt.Gesture -> {
                        val failure = dispatchGestureTap(request)
                        if (failure == null) {
                            finish(ClickOutcome(true, ClickMethod.GESTURE, null, SystemClock.uptimeMillis() - startedAt))
                            return
                        }
                        lastFailure = failure
                    }
                }
            }
            finish(ClickOutcome(false, null, lastFailure ?: ReasonCodes.CLICK_FAILED, SystemClock.uptimeMillis() - startedAt))
        } catch (e: Exception) {
            finish(ClickOutcome(false, null, ReasonCodes.CLICK_FAILED, SystemClock.uptimeMillis() - startedAt))
        }
    }

    /**
     * Returns null when the gesture was accepted by the system, otherwise a failure reason code.
     * Coordinates are re-checked against screen bounds and the safe region before dispatch.
     */
    private fun dispatchGestureTap(request: ClickRequest): String? {
        if (gestureInFlight) return ReasonCodes.GESTURE_IN_FLIGHT
        val bounds = request.candidate.bounds
        val screen = request.screen
        if (bounds.width <= 0 || bounds.height <= 0) return ReasonCodes.UNCONFIRMED_CLICK_AREA
        if (screen.widthPx <= 0 || screen.heightPx <= 0) return ReasonCodes.UNCONFIRMED_CLICK_AREA
        if (bounds.left < 0 || bounds.top < 0 || bounds.right > screen.widthPx || bounds.bottom > screen.heightPx) {
            return ReasonCodes.UNCONFIRMED_CLICK_AREA
        }
        val cx = bounds.centerX
        val cy = bounds.centerY
        if (!IntRect(0, 0, screen.widthPx, screen.heightPx).contains(cx, cy)) {
            return ReasonCodes.UNCONFIRMED_CLICK_AREA
        }
        val nx = cx.toDouble() / screen.widthPx
        val ny = cy.toDouble() / screen.heightPx
        if (!request.safeRegion.containsNormalized(nx, ny)) return ReasonCodes.UNCONFIRMED_CLICK_AREA

        val path = Path().apply { moveTo(cx.toFloat(), cy.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
            .build()
        gestureInFlight = true
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                gestureInFlight = false
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                gestureInFlight = false
            }
        }
        val accepted = runCatching { service.dispatchGesture(gesture, callback, mainHandler) }.getOrDefault(false)
        if (!accepted) {
            gestureInFlight = false
            return ReasonCodes.GESTURE_REJECTED
        }
        return null
    }

    private fun releaseRefs(refs: List<AccessibilityNodeInfo>) {
        (refs as? MutableList<AccessibilityNodeInfo>)?.clear()
    }

    private fun failed(reason: String, startedAt: Long): ClickOutcome =
        ClickOutcome(false, null, reason, SystemClock.uptimeMillis() - startedAt)
}
