package com.example.splashskipper.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionPolicyTest {

    @Test
    fun previewModeOnlyRecordsEvenForStrongCandidates() {
        assertEquals(
            ActionGate.PREVIEW_ONLY,
            ActionGatePolicy.decide(selected = true, autoClick = false, everMatchedInPreview = false, candidateIsWeak = false)
        )
        assertEquals(
            ActionGate.PREVIEW_ONLY,
            ActionGatePolicy.decide(selected = true, autoClick = false, everMatchedInPreview = true, candidateIsWeak = true)
        )
    }

    @Test
    fun unselectedAppNeverClicksOrRecords() {
        assertEquals(
            ActionGate.NOT_SELECTED,
            ActionGatePolicy.decide(selected = false, autoClick = true, everMatchedInPreview = true, candidateIsWeak = false)
        )
    }

    @Test
    fun strongCandidateClicksInAutoModeWithoutPreviewHistory() {
        assertEquals(
            ActionGate.AUTO_CLICK,
            ActionGatePolicy.decide(selected = true, autoClick = true, everMatchedInPreview = false, candidateIsWeak = false)
        )
    }

    @Test
    fun weakCandidateNeedsPreviewMatchBeforeAutoClick() {
        assertEquals(
            ActionGate.WEAK_NEEDS_PREVIEW,
            ActionGatePolicy.decide(selected = true, autoClick = true, everMatchedInPreview = false, candidateIsWeak = true)
        )
        assertEquals(
            ActionGate.AUTO_CLICK,
            ActionGatePolicy.decide(selected = true, autoClick = true, everMatchedInPreview = true, candidateIsWeak = true)
        )
    }

    @Test
    fun initialPlanContainsAtMostOneActionAndNeverDispatchesGestureInline() {
        // A failed ACTION_CLICK is never followed by an inline gesture: the plan has ONE action.
        val self = ClickAttemptPlanner.plan(ClickOutlet.Self(1), allowGestureFallback = true, gestureStable = true)
        assertEquals(listOf(ClickAttemptKind.ACTION_CLICK_SELF), self)

        val parent = ClickAttemptPlanner.plan(ClickOutlet.Parent(2), allowGestureFallback = true, gestureStable = true)
        assertEquals(listOf(ClickAttemptKind.ACTION_CLICK_PARENT), parent)

        val gesture = ClickAttemptPlanner.plan(ClickOutlet.Gesture(3), allowGestureFallback = true, gestureStable = true)
        assertEquals(listOf(ClickAttemptKind.GESTURE), gesture)

        val unstable = ClickAttemptPlanner.plan(ClickOutlet.Self(1), allowGestureFallback = true, gestureStable = false)
        assertEquals(listOf(ClickAttemptKind.ACTION_CLICK_SELF), unstable)

        val gestureDisabled = ClickAttemptPlanner.plan(ClickOutlet.Parent(2), allowGestureFallback = false, gestureStable = true)
        assertEquals(listOf(ClickAttemptKind.ACTION_CLICK_PARENT), gestureDisabled)

        val gestureOnlyWithoutStability = ClickAttemptPlanner.plan(ClickOutlet.Gesture(3), allowGestureFallback = true, gestureStable = false)
        assertTrue(gestureOnlyWithoutStability.isEmpty())

        val gestureDisabledForGestureOutlet = ClickAttemptPlanner.plan(ClickOutlet.Gesture(3), allowGestureFallback = false, gestureStable = true)
        assertTrue(gestureDisabledForGestureOutlet.isEmpty())

        val allPlans = listOf(
            self, parent, gesture, unstable, gestureDisabled,
            gestureOnlyWithoutStability, gestureDisabledForGestureOutlet
        )
        for (plan in allPlans) {
            assertTrue("plan must never exceed ${ClickAttemptPlanner.MAX_ACTIONS_PER_SESSION} actions: $plan", plan.size <= ClickAttemptPlanner.MAX_ACTIONS_PER_SESSION)
            assertTrue("plan must contain at most one action per request: $plan", plan.size <= 1)
            assertEquals("each attempt kind may appear at most once: $plan", plan.size, plan.distinct().size)
        }
        assertEquals(2, ClickAttemptPlanner.MAX_ACTIONS_PER_SESSION)
    }

    @Test
    fun gestureDowngradePhaseOnlyPlansGestureWhenAllowedAndStable() {
        assertEquals(
            listOf(ClickAttemptKind.GESTURE),
            ClickAttemptPlanner.plan(ClickOutlet.Self(1), allowGestureFallback = true, gestureStable = true, phase = ClickPhase.GESTURE_DOWNGRADE)
        )
        assertEquals(
            listOf(ClickAttemptKind.GESTURE),
            ClickAttemptPlanner.plan(ClickOutlet.Parent(2), allowGestureFallback = true, gestureStable = true, phase = ClickPhase.GESTURE_DOWNGRADE)
        )
        assertTrue(
            ClickAttemptPlanner.plan(ClickOutlet.Self(1), allowGestureFallback = true, gestureStable = false, phase = ClickPhase.GESTURE_DOWNGRADE).isEmpty()
        )
        assertTrue(
            ClickAttemptPlanner.plan(ClickOutlet.Self(1), allowGestureFallback = false, gestureStable = true, phase = ClickPhase.GESTURE_DOWNGRADE).isEmpty()
        )
    }

    @Test
    fun gestureFallbackOnlyForFailedActionClickAndWhenEnabled() {
        assertTrue(ClickFallbackPolicy.allowsGestureFallback(ClickFailureCodes.ACTION_CLICK_RETURNED_FALSE, ClickOutlet.Self(1), true))
        assertTrue(ClickFallbackPolicy.allowsGestureFallback(ClickFailureCodes.ACTION_CLICK_RETURNED_FALSE, ClickOutlet.Parent(2), true))
        assertFalse(ClickFallbackPolicy.allowsGestureFallback(ClickFailureCodes.ACTION_CLICK_RETURNED_FALSE, ClickOutlet.Gesture(3), true))
        assertFalse(ClickFallbackPolicy.allowsGestureFallback(ClickFailureCodes.ACTION_CLICK_RETURNED_FALSE, ClickOutlet.Self(1), false))
        assertFalse(ClickFallbackPolicy.allowsGestureFallback(ClickFailureCodes.GESTURE_CANCELLED, ClickOutlet.Self(1), true))
        assertFalse(ClickFallbackPolicy.allowsGestureFallback(ClickFailureCodes.GESTURE_REJECTED, ClickOutlet.Self(1), true))
        assertFalse(ClickFallbackPolicy.allowsGestureFallback(null, ClickOutlet.Self(1), true))
        assertFalse(ClickFallbackPolicy.allowsGestureFallback("NODE_UNAVAILABLE", ClickOutlet.Self(1), true))
    }

    @Test
    fun stableConfirmationRequiresSameRuleTypeAndNearbyBounds() {
        val bounds = IntRect(100, 800, 240, 900)
        assertTrue(
            ClickFallbackPolicy.isStableConfirmation(
                "rule.skip", CandidateType.STRONG_TEXT, bounds,
                "rule.skip", CandidateType.STRONG_TEXT, IntRect(103, 796, 241, 903), tolerancePx = 4
            )
        )
        assertFalse(
            ClickFallbackPolicy.isStableConfirmation(
                "rule.skip", CandidateType.STRONG_TEXT, bounds,
                "rule.other", CandidateType.STRONG_TEXT, bounds, tolerancePx = 4
            )
        )
        assertFalse(
            ClickFallbackPolicy.isStableConfirmation(
                "rule.skip", CandidateType.STRONG_TEXT, bounds,
                "rule.skip", CandidateType.STRONG_DESCRIPTION, bounds, tolerancePx = 4
            )
        )
        assertFalse(
            ClickFallbackPolicy.isStableConfirmation(
                "rule.skip", CandidateType.STRONG_TEXT, bounds,
                "rule.skip", CandidateType.STRONG_TEXT, IntRect(110, 800, 250, 900), tolerancePx = 4
            )
        )
    }
}
