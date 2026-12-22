package com.example.splashskipper.engine

import org.junit.Assert.assertEquals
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
    fun clickPlanIsOrderedBoundedAndNeverRepeats() {
        val self = ClickAttemptPlanner.plan(ClickOutlet.Self(1), allowGestureFallback = true, gestureStable = true)
        assertEquals(listOf(ClickAttemptKind.ACTION_CLICK_SELF, ClickAttemptKind.GESTURE), self)

        val parent = ClickAttemptPlanner.plan(ClickOutlet.Parent(2), allowGestureFallback = true, gestureStable = true)
        assertEquals(listOf(ClickAttemptKind.ACTION_CLICK_PARENT, ClickAttemptKind.GESTURE), parent)

        val gesture = ClickAttemptPlanner.plan(ClickOutlet.Gesture(3), allowGestureFallback = true, gestureStable = true)
        assertEquals(listOf(ClickAttemptKind.GESTURE), gesture)

        val unstable = ClickAttemptPlanner.plan(ClickOutlet.Self(1), allowGestureFallback = true, gestureStable = false)
        assertEquals(listOf(ClickAttemptKind.ACTION_CLICK_SELF), unstable)

        val gestureDisabled = ClickAttemptPlanner.plan(ClickOutlet.Parent(2), allowGestureFallback = false, gestureStable = true)
        assertEquals(listOf(ClickAttemptKind.ACTION_CLICK_PARENT), gestureDisabled)

        val gestureOnlyWithoutStability = ClickAttemptPlanner.plan(ClickOutlet.Gesture(3), allowGestureFallback = true, gestureStable = false)
        assertTrue(gestureOnlyWithoutStability.isEmpty())

        val allPlans = listOf(self, parent, gesture, unstable, gestureDisabled, gestureOnlyWithoutStability)
        for (plan in allPlans) {
            assertTrue("plan must never exceed ${ClickAttemptPlanner.MAX_ATTEMPTS} attempts: $plan", plan.size <= ClickAttemptPlanner.MAX_ATTEMPTS)
            assertEquals("each attempt kind may appear at most once: $plan", plan.size, plan.distinct().size)
        }
    }
}
