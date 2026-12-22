package com.example.splashskipper.engine

/** Result of the pure preview/auto-click policy check (unit-testable without Android). */
enum class ActionGate {
    NOT_SELECTED,
    PREVIEW_ONLY,
    WEAK_NEEDS_PREVIEW,
    AUTO_CLICK
}

object ActionGatePolicy {
    /**
     * Decides whether a matched candidate may be clicked.
     * - App not selected: never runs.
     * - Preview mode (autoClick=false): always PREVIEW_ONLY, even for strong candidates.
     * - Weak labels (bare "跳过/关闭/×" allowed only by an app override) additionally require that
     *   at least one preview match has already been observed for that app.
     */
    fun decide(
        selected: Boolean,
        autoClick: Boolean,
        everMatchedInPreview: Boolean,
        candidateIsWeak: Boolean
    ): ActionGate = when {
        !selected -> ActionGate.NOT_SELECTED
        !autoClick -> ActionGate.PREVIEW_ONLY
        candidateIsWeak && !everMatchedInPreview -> ActionGate.WEAK_NEEDS_PREVIEW
        else -> ActionGate.AUTO_CLICK
    }
}

enum class ClickAttemptKind {
    ACTION_CLICK_SELF,
    ACTION_CLICK_PARENT,
    GESTURE
}

enum class ClickPhase {
    /** First action for this session. ACTION_CLICK failures are re-confirmed by a fresh scan. */
    INITIAL,
    /** The single gesture downgrade after ACTION_CLICK returned false and the candidate was re-confirmed. */
    GESTURE_DOWNGRADE
}

object ClickAttemptPlanner {
    /** Hard upper bound on actions per session: one primary action + at most one gesture downgrade. */
    const val MAX_ACTIONS_PER_SESSION = 2

    /**
     * Builds the action plan for one request (always at most one action; a gesture is never
     * dispatched from stale coordinates):
     *   INITIAL: clickable self/parent -> ACTION_CLICK; non-clickable candidate -> GESTURE only
     *            when gesture fallback is allowed AND bounds were stable across two scans.
     *   GESTURE_DOWNGRADE: GESTURE only, after the coordinator re-scanned and re-confirmed the
     *            same candidate at stable bounds following a failed ACTION_CLICK.
     * Each kind appears at most once and a session never exceeds [MAX_ACTIONS_PER_SESSION] actions.
     */
    fun plan(
        outlet: ClickOutlet,
        allowGestureFallback: Boolean,
        gestureStable: Boolean,
        phase: ClickPhase = ClickPhase.INITIAL
    ): List<ClickAttemptKind> {
        val canGesture = allowGestureFallback && gestureStable
        return when (phase) {
            ClickPhase.INITIAL -> when (outlet) {
                is ClickOutlet.Self -> listOf(ClickAttemptKind.ACTION_CLICK_SELF)
                is ClickOutlet.Parent -> listOf(ClickAttemptKind.ACTION_CLICK_PARENT)
                is ClickOutlet.Gesture -> if (canGesture) listOf(ClickAttemptKind.GESTURE) else emptyList()
            }
            ClickPhase.GESTURE_DOWNGRADE -> if (canGesture) listOf(ClickAttemptKind.GESTURE) else emptyList()
        }
    }
}
