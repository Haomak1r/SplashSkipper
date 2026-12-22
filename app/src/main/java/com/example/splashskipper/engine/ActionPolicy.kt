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

object ClickAttemptPlanner {
    const val MAX_ATTEMPTS = 2

    /**
     * Builds the single-attempt chain in the required order:
     *   1. ACTION_CLICK on the clickable candidate itself, or
     *   2. ACTION_CLICK on a pre-validated clickable parent, or
     *   3. gesture on the verified candidate center.
     * A failed ACTION_CLICK may be followed by at most one safe downgrade to a gesture.
     * Each kind appears at most once and the chain never exceeds [MAX_ATTEMPTS] actions, so a
     * failed click can never turn into a retry loop.
     */
    fun plan(
        outlet: ClickOutlet,
        allowGestureFallback: Boolean,
        gestureStable: Boolean
    ): List<ClickAttemptKind> {
        val canGesture = allowGestureFallback && gestureStable
        return when (outlet) {
            is ClickOutlet.Self -> buildList {
                add(ClickAttemptKind.ACTION_CLICK_SELF)
                if (canGesture) add(ClickAttemptKind.GESTURE)
            }
            is ClickOutlet.Parent -> buildList {
                add(ClickAttemptKind.ACTION_CLICK_PARENT)
                if (canGesture) add(ClickAttemptKind.GESTURE)
            }
            is ClickOutlet.Gesture -> if (canGesture) listOf(ClickAttemptKind.GESTURE) else emptyList()
        }
    }
}
