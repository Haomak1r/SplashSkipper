package com.example.splashskipper.service

import android.os.Handler
import android.os.HandlerThread
import android.view.accessibility.AccessibilityNodeInfo
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.engine.CandidateType
import com.example.splashskipper.engine.ClickCandidate
import com.example.splashskipper.engine.ClickOutlet
import com.example.splashskipper.engine.IntRect
import com.example.splashskipper.engine.SafeRegion
import com.example.splashskipper.engine.ScreenInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 1.2: ClickExecutor must execute and deliver its callback on the Handler looper thread it is
 * given (the engine thread in production), never on the caller/main thread unless that IS the
 * handler looper. Uses a plan that fails fast (no service IPC needed) to verify thread affinity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClickExecutorTest {

    @Test
    fun executeAndCallbackRunOnProvidedHandlerLooperThread() {
        val service = Robolectric.buildService(SkipAccessibilityService::class.java).create().get()
        val thread = HandlerThread("ClickExecTest").apply { start() }
        try {
            val handler = Handler(thread.looper)
            val executor = ClickExecutor(service, handler)
            val done = CountDownLatch(1)
            val callbackThread = AtomicReference<String>()
            val outcomeRef = AtomicReference<ClickOutcome?>()
            val callerThread = Thread.currentThread().name

            // Gesture outlet with fallback disabled -> planner returns empty -> immediate failure
            // outcome without touching AccessibilityService IPC.
            val candidate = ClickCandidate(
                nodeIndex = 0,
                outlet = ClickOutlet.Gesture(0),
                ruleId = "rule.test",
                candidateType = CandidateType.STRONG_TEXT,
                isWeak = false,
                score = 80,
                bounds = IntRect(10, 10, 40, 40),
                centerX = 25,
                centerY = 25
            )
            val request = ClickRequest(
                sessionId = 1L,
                packageName = "com.example.a",
                candidate = candidate,
                nodeRefs = ArrayList<AccessibilityNodeInfo>(),
                screen = ScreenInfo(100, 100, 1f),
                safeRegions = listOf(SafeRegion(0.5, 0.0, 1.0, 0.3), SafeRegion(0.5, 0.60, 1.0, 0.97)),
                allowGestureFallback = false,
                gestureStable = true,
                gestureOnly = false
            )

            // Call from the test (main) thread; execution must hop to the provided handler thread.
            executor.execute(request) { outcome ->
                callbackThread.set(Thread.currentThread().name)
                outcomeRef.set(outcome)
                done.countDown()
            }

            assertTrue("callback did not arrive", done.await(3, TimeUnit.SECONDS))
            assertNotNull(callbackThread.get())
            assertTrue(
                "callback should run on ClickExecTest thread, was ${callbackThread.get()}",
                callbackThread.get()!!.contains("ClickExecTest")
            )
            assertNotEquals(callerThread, callbackThread.get())
            val outcome = outcomeRef.get()!!
            assertFalse(outcome.dispatched)
            assertEquals(ReasonCodes.GESTURE_NOT_CONFIRMED, outcome.failureReason)
        } finally {
            thread.quitSafely()
        }
    }
}
