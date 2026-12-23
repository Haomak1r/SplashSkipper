package com.example.splashskipper.service

import android.view.accessibility.AccessibilityEvent
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.di.AppContainer
import com.example.splashskipper.engine.CoordinatorTiming
import com.example.splashskipper.engine.IntRect
import com.example.splashskipper.engine.NearMissGate
import com.example.splashskipper.engine.NodeClass
import com.example.splashskipper.engine.SafeRegion
import com.example.splashskipper.engine.ScreenInfo
import com.example.splashskipper.engine.TimeSource
import com.example.splashskipper.engine.UiNode
import com.example.splashskipper.engine.UiSnapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowToast
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Integration tests that drive the real [SkipCoordinator] actor (Robolectric + real HandlerThread)
 * with an injectable fake [CoordinatorGateway] and fake [ClickRunner].
 *
 * Covers:
 *  - 1.1 click result watchdog: callback never arrives -> engine recovers, one record is written,
 *    a later session can scan and click normally;
 *  - 1.3 pending arm expiry -> later content-changed event rearms via tryArmFromContent;
 *  - 1.3 launcher window events never read the root, never scan, never write records.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class SkipCoordinatorTest {
    private val target = "com.example.target"
    private val launcher = "com.example.launcher"
    private val nowRef = AtomicLong(1_000L)
    private val wallTime = 1_735_000_000_000L
    private val containerSeq = AtomicInteger(0)

    private var container: AppContainer? = null
    private var coordinator: SkipCoordinator? = null

    @After
    fun tearDown() {
        coordinator?.stop()
        coordinator = null
        ServiceRuntime.setFilterApplyFailed(false)
    }

    private fun waitUntil(timeoutMs: Long = 10_000L, description: String = "condition", condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(10L)
        }
        fail("Timed out after ${timeoutMs}ms waiting for: $description")
    }

    /**
     * Deterministic engine-handler barrier. `handlePackageStateChanged` is queued behind every
     * message already posted to the single-threaded engine loop and applies service info through
     * [FakeGateway.updateEventPackages], so observing `gateway.applied.size` grow proves the
     * preceding scan / click-outcome / arm handler finished (including any delayed rescan or
     * verification it scheduled). Always call this before advancing Robolectric's paused clock;
     * otherwise a delayed message registered after the single clock advance would stay in the
     * future and the wait below would time out under load (round 9 B).
     */
    private fun awaitEngineIdle(gateway: FakeGateway, c: SkipCoordinator) {
        val before = gateway.applied.size
        c.onPackageStateChanged()
        waitUntil(description = "engine handler barrier") { gateway.applied.size > before }
    }

    /**
     * Deterministically waits for the Nth click request. In addition to the real-time deadline it
     * pumps the paused Robolectric clock in small steps and re-sends a content-changed event for
     * [target], so a throttled rescan is released even if its delayed message was registered
     * against a clock value that drifted from the injected TimeSource. Replaces bare
     * `waitUntil { runner.requests.size == ... }` assertions (round 9 B).
     */
    private fun awaitClickRequests(
        runner: FakeClickRunner,
        expected: Int,
        target: String,
        description: String,
        timeoutMs: Long = 10_000L,
        stepMs: Long = 50L,
        maxPumpMs: Long = 2_000L
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var pumpedMs = 0L
        var lastPumpAt = 0L
        while (System.currentTimeMillis() < deadline) {
            if (runner.requests.size >= expected) return
            val wallNow = System.currentTimeMillis()
            if (pumpedMs < maxPumpMs && wallNow - lastPumpAt >= 10L) {
                nowRef.addAndGet(stepMs)
                ShadowSystemClock.advanceBy(Duration.ofMillis(stepMs))
                sendContent(target)
                pumpedMs += stepMs
                lastPumpAt = wallNow
            }
            Thread.sleep(5L)
        }
        fail(
            "Timed out after ${timeoutMs}ms waiting for $description " +
                "(expected $expected requests, got ${runner.requests.size})"
        )
    }

    private fun settingsFor(vararg packages: String): AppSettings = AppSettings(
        consentAccepted = true,
        consentVersion = 2,
        masterEnabled = true,
        apps = packages.associateWith { AppConfig(selected = true, autoClick = true, everMatchedInPreview = true) }
    )

    private fun newCoordinator(
        gateway: FakeGateway,
        runner: FakeClickRunner,
        watchdogMs: Long = 250L,
        feedbackNotifier: SkipFeedbackNotifier? = null
    ): SkipCoordinator {
        // Unique DataStore file per test: DataStore forbids two active instances on one file in
        // the same JVM, and Robolectric tests share a process.
        val appContainer = AppContainer(
            RuntimeEnvironment.getApplication(),
            "splash_skipper_test_${containerSeq.incrementAndGet()}"
        )
        container = appContainer
        return SkipCoordinator(
            container = appContainer,
            gateway = gateway,
            timeSource = TimeSource { nowRef.get() },
            wallClock = { wallTime },
            clickWatchdogMs = watchdogMs,
            clickRunnerFactory = { runner },
            feedbackNotifier = feedbackNotifier
        ).also { coordinator = it }
    }

    private fun buildSnapshot(
        pkg: String = target,
        buttonText: String = "跳过广告",
        includeButton: Boolean = true
    ): UiSnapshot {
        val screen = ScreenInfo(widthPx = 1080, heightPx = 2400, density = 3.0f)
        val root = UiNode(
            index = 0,
            parentIndex = null,
            childIndices = if (includeButton) listOf(1) else emptyList(),
            depth = 0,
            packageName = pkg,
            className = "android.widget.FrameLayout",
            nodeClass = NodeClass.CONTAINER,
            text = "",
            description = "",
            viewId = "",
            visibleToUser = true,
            enabled = true,
            clickable = false,
            editable = false,
            password = false,
            bounds = IntRect(0, 0, 1080, 2400),
            isRoot = true
        )
        val nodes = ArrayList<UiNode>()
        nodes.add(root)
        if (includeButton) {
            nodes.add(
                UiNode(
                    index = 1,
                    parentIndex = 0,
                    childIndices = emptyList(),
                    depth = 1,
                    packageName = pkg,
                    className = "android.widget.Button",
                    nodeClass = NodeClass.BUTTON,
                    text = buttonText,
                    description = "",
                    viewId = "",
                    visibleToUser = true,
                    enabled = true,
                    clickable = true,
                    editable = false,
                    password = false,
                    bounds = IntRect(820, 120, 1040, 240)
                )
            )
        }
        return UiSnapshot(rootPackage = pkg, screen = screen, nodes = nodes)
    }

    private fun skipSnapshot(pkg: String = target): UiSnapshot = buildSnapshot(pkg)

    private fun rootedScan(
        pkg: String = target,
        snapshot: UiSnapshot = skipSnapshot(pkg),
        truncated: Boolean = false
    ): GatewayScan = GatewayScan.Rooted(
        rootPackageName = pkg,
        screen = snapshot.screen,
        extraction = ExtractionResult.Success(snapshot, ArrayList(), truncated = truncated)
    )

    /**
     * Pumps the coordinator TimeSource and Robolectric's paused clock together until the gateway
     * has been asked to scan [expected] times. Used to drive the bounded 150/300/600/600ms
     * extraction-failure retries and the 150ms root retries without relying on real sleeps.
     */
    private fun pumpScans(
        gateway: FakeGateway,
        expected: Int,
        stepMs: Long = 50L,
        timeoutMs: Long = 10_000L
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (gateway.scanRootCalls.get() < expected && System.currentTimeMillis() < deadline) {
            nowRef.addAndGet(stepMs)
            ShadowSystemClock.advanceBy(Duration.ofMillis(stepMs))
            Thread.sleep(5L)
        }
        waitUntil(timeoutMs = timeoutMs, description = "scan calls >= $expected") {
            gateway.scanRootCalls.get() >= expected
        }
    }

    /** Advances both clocks together (no pending delayed messages should be due meanwhile). */
    private fun advanceBothClocks(ms: Long) {
        nowRef.addAndGet(ms)
        ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
    }

    private fun idleMainLooper() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun sendWindow(pkg: String, className: String? = "SplashActivity") {
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        @Suppress("DEPRECATION")
        event.packageName = pkg
        @Suppress("DEPRECATION")
        event.className = className
        coordinator!!.onAccessibilityEvent(event)
    }

    private fun sendContent(pkg: String) {
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        @Suppress("DEPRECATION")
        event.packageName = pkg
        coordinator!!.onAccessibilityEvent(event)
    }

    @Test
    fun clickOutcomeWatchdogRecoversEngineAndAllowsNextSession() {
        val gateway = FakeGateway().apply { launcherPkg = launcher; rootPkg = null }
        val runner = FakeClickRunner()
        // First click: the executor accepts the request but its callback NEVER arrives.
        runner.responder = { _, _ -> }
        val c = newCoordinator(gateway, runner, watchdogMs = 250L)

        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "engine settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        assertTrue(gateway.applied.last().containsAll(listOf(target, launcher)))

        gateway.rootPkg = target
        gateway.scan = rootedScan()
        sendWindow(target, "SplashActivity")
        awaitClickRequests(runner, 1, target, "first click request")
        assertEquals(target, runner.requests[0].packageName)
        assertEquals(false, runner.requests[0].gestureOnly)

        val repo = container!!.recordsRepository
        val recordsBeforeWatchdog = repo.state.value.records
        assertTrue(
            "no failure record should exist before the watchdog fires",
            recordsBeforeWatchdog.none { it.reasonCode == ReasonCodes.CLICK_RESULT_UNKNOWN }
        )

        // Advance Robolectric's paused clock past the 250ms delayed watchdog message.
        ShadowSystemClock.advanceBy(Duration.ofMillis(300L))
        // Watchdog fires: one CLICK_FAILED(CLICK_RESULT_UNKNOWN) record, session ends.
        waitUntil(description = "watchdog CLICK_RESULT_UNKNOWN record") {
            repo.state.value.records.any { it.reasonCode == ReasonCodes.CLICK_RESULT_UNKNOWN }
        }
        val failure = repo.state.value.records.first { it.reasonCode == ReasonCodes.CLICK_RESULT_UNKNOWN }
        assertEquals(RecordResult.CLICK_FAILED, failure.result)
        assertEquals(target, failure.packageName)
        assertEquals(wallTime, failure.timestampMs)
        assertNotNull(failure.ruleId)
        assertEquals("STRONG_TEXT", failure.candidateType)
        assertEquals(1, repo.state.value.records.size)

        // Advance controllable session time past the click cooldown (5s) and answer the next click.
        nowRef.addAndGet(5_001L)
        runner.responder = { _, callback ->
            callback(
                ClickOutcome(
                    dispatched = true,
                    method = ClickMethod.ACTION_CLICK_SELF,
                    failureReason = null,
                    elapsedMs = 1L
                )
            )
        }
        sendWindow(launcher, "LauncherActivity")
        sendWindow(target, "SplashActivity")
        awaitClickRequests(runner, 2, target, "second session click request")
        assertEquals(target, runner.requests[1].packageName)

        waitUntil(description = "second click dispatched record") {
            repo.state.value.records.any { it.result == RecordResult.CLICK_DISPATCHED && it.packageName == target }
        }
        val records = repo.state.value.records
        assertEquals(2, records.size)
        assertEquals(1, records.count { it.reasonCode == ReasonCodes.CLICK_RESULT_UNKNOWN })
        assertEquals(1, records.count { it.result == RecordResult.CLICK_DISPATCHED })
    }

    @Test
    fun pendingArmExpiresSilentlyAndLaterContentEventRearms() {
        val gateway = FakeGateway().apply { launcherPkg = launcher; rootPkg = launcher }
        val runner = FakeClickRunner().apply {
            responder = { _, callback ->
                callback(ClickOutcome(true, ClickMethod.ACTION_CLICK_SELF, null, 1L))
            }
        }
        val c = newCoordinator(gateway, runner, watchdogMs = 250L)
        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "engine enabled while root is launcher") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }

        // Cold start race: target window event arrives while root is still the launcher.
        gateway.rootPkg = launcher
        gateway.scan = GatewayScan.NoRoot
        sendWindow(target, "SplashActivity")
        Thread.sleep(120L) // let the engine process the window event and arm PendingArm

        // Advance both the coordinator time source and Robolectric's paused clock in 100ms steps
        // so every PendingArm re-check tick runs until the 1500ms window (v0.4.2) expires silently.
        val armSteps = (CoordinatorTiming.ARM_RETRY_WINDOW_MS / CoordinatorTiming.ARM_RETRY_INTERVAL_MS).toInt() + 1
        repeat(armSteps) {
            nowRef.addAndGet(CoordinatorTiming.ARM_RETRY_INTERVAL_MS)
            ShadowSystemClock.advanceBy(Duration.ofMillis(CoordinatorTiming.ARM_RETRY_INTERVAL_MS))
            Thread.sleep(40L)
        }
        assertTrue("pending arm expiry must not click", runner.requests.isEmpty())
        assertTrue("pending arm expiry must be silent (no records)", container!!.recordsRepository.state.value.records.isEmpty())

        // Root finally becomes the target; the same-package content-changed event re-arms the
        // session through tryArmFromContent (the leave signal / null baseline was never consumed).
        gateway.rootPkg = target
        gateway.scan = rootedScan()
        sendContent(target)
        awaitClickRequests(runner, 1, target, "content rearm click request")
        waitUntil(description = "click dispatched record") {
            container!!.recordsRepository.state.value.records.any { it.result == RecordResult.CLICK_DISPATCHED }
        }
        val record = container!!.recordsRepository.state.value.records.single()
        assertEquals(target, record.packageName)
        assertEquals(RecordResult.CLICK_DISPATCHED, record.result)
    }

    @Test
    fun launcherWindowEventsNeverReadRootScanOrWriteRecords() {
        // Root is set to the target package on purpose: the launcher branch must return before any
        // root read, proving it only consumes the window-switch event as a leave signal.
        val gateway = FakeGateway().apply { launcherPkg = launcher; rootPkg = target; scan = rootedScan() }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "engine settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.resetCounters()

        sendWindow(launcher, "LauncherActivity")
        waitUntil(description = "first launcher event processed") { gateway.rootReads.get() >= 0 && runner.requests.isEmpty() }
        Thread.sleep(150L)
        sendWindow(launcher, "FolderActivity")
        Thread.sleep(150L)
        sendWindow(launcher, "SearchActivity")
        Thread.sleep(150L)

        assertEquals("launcher events must not read rootInActiveWindow", 0, gateway.rootPackageReads.get())
        assertEquals("launcher events must not scan/extract", 0, gateway.scanRootCalls.get())
        assertTrue(runner.requests.isEmpty())
        assertTrue(container!!.recordsRepository.state.value.records.isEmpty())
    }

    @Test
    fun filterApplyFailureFlagIsSetAndClearsOnNextSuccessfulApply() {
        val gateway = FakeGateway().apply { launcherPkg = launcher; acceptPackages = false }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)

        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "failed filter apply reported to ServiceRuntime") {
            gateway.applied.isNotEmpty() && ServiceRuntime.filterApplyFailed.value
        }
        assertTrue(gateway.applied.last().contains(target))

        // Next successful apply (e.g. after user re-enables the service) clears the UI hint flag.
        gateway.acceptPackages = true
        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "successful filter apply clears flag") {
            gateway.applied.size >= 2 && !ServiceRuntime.filterApplyFailed.value
        }
        assertFalse(ServiceRuntime.filterApplyFailed.value)
    }

    // ---------------------------------------------------------------- A: skip feedback Toast

    @Test
    fun previewToastUsesResolvedAppLabelAndCanBeDisabled() {
        ShadowToast.reset()
        val gateway = FakeGateway().apply {
            launcherPkg = launcher
            labels[target] = "示例应用"
        }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)
        val previewSettings = AppSettings(
            consentAccepted = true,
            consentVersion = 2,
            masterEnabled = true,
            skipToastEnabled = true,
            apps = mapOf(target to AppConfig(selected = true, autoClick = false, everMatchedInPreview = false))
        )
        c.onSettingsChanged(previewSettings)
        waitUntil(description = "preview settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        gateway.scan = rootedScan()
        sendWindow(target, "SplashActivity")
        val repo = container!!.recordsRepository
        waitUntil(description = "preview MATCH_ONLY record") {
            repo.state.value.records.any { it.result == RecordResult.MATCH_ONLY && it.reasonCode == ReasonCodes.PREVIEW_MODE }
        }
        idleMainLooper()
        assertEquals("已识别到「示例应用」的跳过按钮（仅识别，未点击）", ShadowToast.getTextOfLatestToast())
        assertEquals(1, ShadowToast.shownToastCount())

        // Turn the feedback setting off: the next preview session records but shows no Toast.
        ShadowToast.reset()
        val appliedBefore = gateway.applied.size
        c.onSettingsChanged(previewSettings.copy(skipToastEnabled = false))
        waitUntil(description = "settings with toast disabled applied") { gateway.applied.size > appliedBefore }
        nowRef.addAndGet(901L) // pass the 800ms non-click re-entry debounce
        sendWindow(launcher, "LauncherActivity")
        sendWindow(target, "SplashActivity")
        waitUntil(description = "second preview record") {
            repo.state.value.records.count { it.result == RecordResult.MATCH_ONLY } == 2
        }
        idleMainLooper()
        assertEquals("toast must stay silent when skipToastEnabled=false", 0, ShadowToast.shownToastCount())
    }

    @Test
    fun verifiedGoneShowsSkipToastButDispatchedAloneDoesNot() {
        ShadowToast.reset()
        val gateway = FakeGateway().apply {
            launcherPkg = launcher
            labels[target] = "示例应用"
        }
        val runner = FakeClickRunner().apply {
            responder = { _, callback ->
                callback(ClickOutcome(true, ClickMethod.ACTION_CLICK_SELF, null, 1L))
            }
        }
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "auto settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        gateway.scan = rootedScan()
        sendWindow(target, "SplashActivity")
        awaitClickRequests(runner, 1, target, "click request")
        val repo = container!!.recordsRepository
        waitUntil(description = "CLICK_DISPATCHED record") {
            repo.state.value.records.any { it.result == RecordResult.CLICK_DISPATCHED }
        }
        idleMainLooper()
        assertEquals("CLICK_DISPATCHED alone must not toast", 0, ShadowToast.shownToastCount())
        // The record is written before scheduleVerification() runs in the same handler message;
        // fence the engine loop so the delayed verification is registered before advancing time.
        awaitEngineIdle(gateway, c)

        // Verification runs 600ms after dispatch; the page now has no skip button anymore.
        val gone = buildSnapshot(target, includeButton = false)
        gateway.scan = rootedScan(target, gone)
        ShadowSystemClock.advanceBy(Duration.ofMillis(650L))
        waitUntil(description = "record upgraded to CLICK_VERIFIED_GONE") {
            repo.state.value.records.any { it.result == RecordResult.CLICK_VERIFIED_GONE }
        }
        idleMainLooper()
        assertEquals(1, ShadowToast.shownToastCount())
        assertEquals("已跳过「示例应用」的开屏广告", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun weakRulePreviewShowsConfirmationToast() {
        ShadowToast.reset()
        // In Debug unit tests RuleRepository injects the fixture weak-rule override for this package.
        val weakPkg = RuntimeEnvironment.getApplication().packageName
        val gateway = FakeGateway().apply {
            launcherPkg = launcher
            labels[weakPkg] = "自测应用"
        }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(
            AppSettings(
                consentAccepted = true,
                consentVersion = 2,
                masterEnabled = true,
                skipToastEnabled = true,
                apps = mapOf(weakPkg to AppConfig(selected = true, autoClick = true, everMatchedInPreview = false))
            )
        )
        waitUntil(description = "weak-rule settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(weakPkg)
        }
        gateway.rootPkg = weakPkg
        gateway.scan = rootedScan(weakPkg, buildSnapshot(weakPkg, buttonText = "跳过"))
        sendWindow(weakPkg, "SplashActivity")
        waitUntil(description = "WEAK_RULE_NEEDS_PREVIEW record") {
            container!!.recordsRepository.state.value.records.any { it.reasonCode == ReasonCodes.WEAK_RULE_NEEDS_PREVIEW }
        }
        idleMainLooper()
        assertEquals(
            "已识别到「自测应用」的跳过按钮，确认记录后可开启自动点击",
            ShadowToast.getTextOfLatestToast()
        )
    }

    // ---------------------------------------------------------------- 4.B per-app custom texts

    @Test
    fun customTextWeakRuleNeedsPreviewThenClicksWithOpaqueRuleId() {
        // Keep rootPkg null while settings are applied so the foreground baseline is not primed to target.
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner().apply {
            responder = { _, callback ->
                callback(ClickOutcome(true, ClickMethod.ACTION_CLICK_SELF, null, 1L))
            }
        }
        val c = newCoordinator(gateway, runner)
        val customSettings = AppSettings(
            consentAccepted = true,
            consentVersion = 2,
            masterEnabled = true,
            apps = mapOf(
                target to AppConfig(
                    selected = true,
                    autoClick = true,
                    everMatchedInPreview = false,
                    customTexts = listOf("免广告")
                )
            )
        )
        c.onSettingsChanged(customSettings)
        waitUntil(description = "custom text settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        gateway.scan = rootedScan(target, buildSnapshot(target, buttonText = "免广告"))
        sendWindow(target, "SplashActivity")
        val repo = container!!.recordsRepository
        waitUntil(description = "custom weak rule preview record") {
            repo.state.value.records.any { it.result == RecordResult.MATCH_ONLY && it.packageName == target }
        }
        val preview = repo.state.value.records.first { it.result == RecordResult.MATCH_ONLY && it.packageName == target }
        assertEquals(ReasonCodes.WEAK_RULE_NEEDS_PREVIEW, preview.reasonCode)
        assertEquals("WEAK_TEXT", preview.candidateType)
        assertEquals("custom-text-1", preview.ruleId)
        assertFalse("record ruleId must not contain the user's raw text", preview.ruleId!!.contains("免广告"))
        assertTrue("weak custom rule must not click before a preview match", runner.requests.isEmpty())

        // After the preview match unlocked weak auto clicks, the next session clicks the parent button.
        nowRef.addAndGet(901L) // pass the 800ms non-click re-entry debounce
        sendWindow(launcher, "LauncherActivity")
        sendWindow(target, "SplashActivity")
        awaitClickRequests(runner, 1, target, "custom weak rule click request")
        val request = runner.requests[0]
        assertEquals(target, request.packageName)
        assertEquals("custom-text-1", request.candidate.ruleId)
        assertEquals("WEAK_TEXT", request.candidate.candidateType.name)
        assertTrue(request.candidate.isWeak)
        waitUntil(description = "custom weak rule dispatched record") {
            repo.state.value.records.any { it.result == RecordResult.CLICK_DISPATCHED && it.packageName == target }
        }
        val dispatched = repo.state.value.records.first { it.result == RecordResult.CLICK_DISPATCHED && it.packageName == target }
        assertEquals("custom-text-1", dispatched.ruleId)
        assertEquals("WEAK_TEXT", dispatched.candidateType)
    }

    @Test
    fun customTextForOneAppDoesNotMatchAnotherApp() {
        val other = "com.example.other"
        // Keep rootPkg null while settings are applied so the foreground baseline is not primed to other.
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner().apply {
            responder = { _, callback ->
                callback(ClickOutcome(true, ClickMethod.ACTION_CLICK_SELF, null, 1L))
            }
        }
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(
            AppSettings(
                consentAccepted = true,
                consentVersion = 2,
                masterEnabled = true,
                apps = mapOf(
                    target to AppConfig(selected = true, autoClick = true, everMatchedInPreview = true, customTexts = listOf("免广告")),
                    other to AppConfig(selected = true, autoClick = true, everMatchedInPreview = true)
                )
            )
        )
        waitUntil(description = "settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().containsAll(listOf(target, other, launcher))
        }
        gateway.rootPkg = other
        gateway.scan = rootedScan(other, buildSnapshot(other, buttonText = "免广告"))
        gateway.resetCounters()
        sendWindow(other, "SplashActivity")
        waitUntil(description = "other app scanned once") { gateway.scanRootCalls.get() >= 1 }
        Thread.sleep(150L)
        assertTrue("custom text configured for another app must not click", runner.requests.isEmpty())
        assertTrue("custom text configured for another app must not match", container!!.recordsRepository.state.value.records.isEmpty())
    }

    // ---------------------------------------------------------------- B near-miss diagnostics

    private fun nodeSnapshot(vararg buttons: Pair<String, IntRect>, pkg: String = target): UiSnapshot {
        val screen = ScreenInfo(widthPx = 1080, heightPx = 2400, density = 3.0f)
        val root = UiNode(
            index = 0, parentIndex = null, childIndices = buttons.indices.map { it + 1 }, depth = 0,
            packageName = pkg, className = "android.widget.FrameLayout", nodeClass = NodeClass.CONTAINER,
            text = "", description = "", viewId = "", visibleToUser = true, enabled = true,
            clickable = false, editable = false, password = false,
            bounds = IntRect(0, 0, 1080, 2400), isRoot = true
        )
        val nodes = ArrayList<UiNode>()
        nodes.add(root)
        buttons.forEachIndexed { i, (text, bounds) ->
            nodes.add(
                UiNode(
                    index = i + 1, parentIndex = 0, childIndices = emptyList(), depth = 1,
                    packageName = pkg, className = "android.widget.Button", nodeClass = NodeClass.BUTTON,
                    text = text, description = "", viewId = "", visibleToUser = true, enabled = true,
                    clickable = true, editable = false, password = false, bounds = bounds
                )
            )
        }
        return UiSnapshot(rootPackage = pkg, screen = screen, nodes = nodes)
    }

    @Test
    fun nearMissDiagnosticIsWrittenOnceOnTimeoutWithoutScreenText() {
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "engine settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        gateway.scan = rootedScan(target, buildSnapshot(target, buttonText = "跳过"))
        sendWindow(target, "SplashActivity")
        waitUntil(description = "first scan evaluated") { gateway.scanRootCalls.get() >= 1 }
        awaitEngineIdle(gateway, c)
        assertTrue("weak label must not click with global rules", runner.requests.isEmpty())
        assertTrue("diagnostic is deferred until the session ends", container!!.recordsRepository.state.value.records.isEmpty())

        nowRef.addAndGet(7_005L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(7_100L))
        val repo = container!!.recordsRepository
        waitUntil(description = "WEAK_TEXT_SEEN diagnostic record") {
            repo.state.value.records.any { it.result == RecordResult.NO_MATCH && it.reasonCode == ReasonCodes.WEAK_TEXT_SEEN }
        }
        awaitEngineIdle(gateway, c)
        val records = repo.state.value.records
        assertEquals(1, records.size)
        val record = records.single()
        assertEquals(RecordResult.NO_MATCH, record.result)
        assertEquals(ReasonCodes.WEAK_TEXT_SEEN, record.reasonCode)
        assertEquals("WEAK_TEXT", record.candidateType)
        assertEquals("右上", record.region)
        assertEquals(target, record.packageName)
        assertEquals(null, record.ruleId)
        // No screen text can appear in any stored field.
        val storedFields = listOf(
            record.packageName, record.candidateType.orEmpty(), record.reasonCode.orEmpty(),
            record.region.orEmpty(), record.ruleId.orEmpty()
        )
        for (field in storedFields) {
            assertFalse("record must not contain button text: $field", field.contains("跳过"))
            assertFalse("record must not contain button text: $field", field.contains("关闭"))
        }
    }

    @Test
    fun nearMissDiagnosticIsSkippedWhenRealCandidateIsHandledLater() {
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner().apply {
            responder = { _, callback ->
                callback(ClickOutcome(true, ClickMethod.ACTION_CLICK_SELF, null, 1L))
            }
        }
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "engine settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        gateway.scan = rootedScan(target, buildSnapshot(target, buttonText = "跳过"))
        sendWindow(target, "SplashActivity")
        waitUntil(description = "near-miss scan") { gateway.scanRootCalls.get() >= 1 }
        // Fence the engine loop first: the first weak scan must finish evaluating and register its
        // throttled rescan before the paused clock is advanced (otherwise the rescan is scheduled
        // against the already-advanced clock and this test used to time out under load).
        awaitEngineIdle(gateway, c)
        assertTrue(runner.requests.isEmpty())

        // The real strong skip button appears later in the same session (past the 150ms scan throttle).
        nowRef.addAndGet(200L)
        gateway.scan = rootedScan(target, buildSnapshot(target, buttonText = "跳过广告"))
        ShadowSystemClock.advanceBy(Duration.ofMillis(200L))
        sendContent(target)
        awaitClickRequests(runner, 1, target, "strong candidate click request")
        val repo = container!!.recordsRepository
        waitUntil(description = "CLICK_DISPATCHED record") {
            repo.state.value.records.any { it.result == RecordResult.CLICK_DISPATCHED }
        }
        awaitEngineIdle(gateway, c)
        // Advance well past the launch window: no diagnostic record is added.
        nowRef.addAndGet(8_000L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(8_100L))
        awaitEngineIdle(gateway, c)
        val records = repo.state.value.records
        assertEquals(1, records.size)
        assertEquals(RecordResult.CLICK_DISPATCHED, records.single().result)
        assertTrue(records.none { it.result == RecordResult.NO_MATCH })
    }

    @Test
    fun plainTimeoutWithoutNearMissStaysSilent() {
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "engine settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        gateway.scan = rootedScan(target, buildSnapshot(target, includeButton = false))
        sendWindow(target, "SplashActivity")
        waitUntil(description = "first scan") { gateway.scanRootCalls.get() >= 1 }
        awaitEngineIdle(gateway, c)
        nowRef.addAndGet(7_005L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(7_100L))
        awaitEngineIdle(gateway, c)
        assertTrue(container!!.recordsRepository.state.value.records.isEmpty())
    }

    @Test
    fun multipleNearMissesInOneSessionWriteSingleHighestPriorityRecord() {
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "engine settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        // Strong skip button outside both safe regions (left-top) + weak "跳过" inside top-right.
        gateway.scan = rootedScan(
            target,
            nodeSnapshot(
                "跳过广告" to IntRect(100, 120, 260, 190),
                "跳过" to IntRect(820, 120, 1040, 240)
            )
        )
        sendWindow(target, "SplashActivity")
        waitUntil(description = "scan evaluated") { gateway.scanRootCalls.get() >= 1 }
        awaitEngineIdle(gateway, c)
        nowRef.addAndGet(7_005L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(7_100L))
        val repo = container!!.recordsRepository
        waitUntil(description = "diagnostic record") {
            repo.state.value.records.any { it.result == RecordResult.NO_MATCH }
        }
        awaitEngineIdle(gateway, c)
        val records = repo.state.value.records
        assertEquals(1, records.size)
        val record = records.single()
        assertEquals(ReasonCodes.NEAR_MISS_OUTSIDE_REGION, record.reasonCode)
        assertEquals("STRONG_TEXT", record.candidateType)
        assertEquals("左上", record.region)
        assertTrue(runner.requests.isEmpty())
    }

    @Test
    fun everyNearMissGateMapsToItsPersistedDiagnosticReasonCode() {
        assertEquals(ReasonCodes.NEAR_MISS_OUTSIDE_REGION, nearMissDiagnosticReasonCode(NearMissGate.OUTSIDE_REGION))
        assertEquals(ReasonCodes.NEAR_MISS_TOO_LARGE, nearMissDiagnosticReasonCode(NearMissGate.TOO_LARGE))
        assertEquals(ReasonCodes.NEAR_MISS_TOO_SMALL, nearMissDiagnosticReasonCode(NearMissGate.TOO_SMALL))
        assertEquals(ReasonCodes.NEAR_MISS_DANGEROUS_CONTEXT, nearMissDiagnosticReasonCode(NearMissGate.DANGEROUS_CONTEXT))
        assertEquals(ReasonCodes.WEAK_TEXT_SEEN, nearMissDiagnosticReasonCode(NearMissGate.WEAK_TEXT_DISABLED))
        assertEquals(null, nearMissDiagnosticReasonCode(NearMissGate.INVISIBLE_OR_DISABLED))
        assertEquals(null, nearMissDiagnosticReasonCode(NearMissGate.WRONG_PACKAGE))
    }

    // ---------------------------------------------------------------- Round 10: region-pruned extraction

    @Test
    fun scanRootReceivesSessionSafeRegionsAndTruncatedSuccessIsEvaluatedNormally() {
        val gateway = FakeGateway().apply { launcherPkg = launcher; rootPkg = null }
        val runner = FakeClickRunner().apply {
            responder = { _, callback ->
                callback(ClickOutcome(true, ClickMethod.ACTION_CLICK_SELF, null, 1L))
            }
        }
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(settingsFor(target))
        waitUntil(description = "engine settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        gateway.scan = rootedScan(target, truncated = true)
        sendWindow(target, "SplashActivity")
        awaitClickRequests(runner, 1, target, "truncated snapshot click request")
        val repo = container!!.recordsRepository
        waitUntil(description = "CLICK_DISPATCHED from truncated snapshot") {
            repo.state.value.records.any { it.result == RecordResult.CLICK_DISPATCHED && it.packageName == target }
        }
        awaitEngineIdle(gateway, c)

        // The current session's EffectiveRules safeRegions are passed to every scan.
        val expectedRegions = listOf(
            SafeRegion(left = 0.5, top = 0.0, right = 1.0, bottom = 0.3),
            SafeRegion(left = 0.5, top = 0.6, right = 1.0, bottom = 0.97)
        )
        assertTrue("scanRoot must be called with safe regions", gateway.safeRegionCalls.isNotEmpty())
        assertEquals(expectedRegions, gateway.safeRegionCalls.first())

        // A truncated Success is a normal evaluation: it clicks, never writes SAFE_ABORT and never
        // marks the package "possibly unsupported".
        assertTrue(repo.state.value.records.none { it.result == RecordResult.SAFE_ABORT })
        assertEquals(1, repo.state.value.records.size)
        assertEquals(RecordResult.CLICK_DISPATCHED, repo.state.value.records.single().result)
        assertFalse(ServiceRuntime.isUnsupported(target))
    }

    @Test
    fun twoConsecutiveExtractionFailureSessionsMarkUnsupportedAndWriteOneSafeAbort() {
        val failPkg = "com.example.extractfail"
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(settingsFor(failPkg))
        waitUntil(description = "extraction failure settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(failPkg)
        }
        gateway.rootPkg = failPkg
        gateway.scan = GatewayScan.Rooted(
            rootPackageName = failPkg,
            screen = ScreenInfo(widthPx = 1080, heightPx = 2400, density = 3.0f),
            extraction = ExtractionResult.Failure(NodeExtractor.REASON_EXCEPTION)
        )
        val repo = container!!.recordsRepository

        // Session 1: initial scan + 4 retries (150/300/600/600ms) then SAFETY_ABORT silently.
        sendWindow(failPkg, "SplashActivity")
        pumpScans(gateway, expected = 5)
        awaitEngineIdle(gateway, c)
        assertEquals(5, gateway.scanRootCalls.get())
        assertTrue("a single failed session must not write a record", repo.state.value.records.isEmpty())
        assertFalse("a single failed session must not mark the app unsupported", ServiceRuntime.isUnsupported(failPkg))

        // Session 2 (after the 800ms re-entry debounce): 2nd consecutive failure marks unsupported
        // and writes exactly one SAFE_ABORT record with the extraction failure reason code.
        advanceBothClocks(900L)
        sendWindow(launcher, "LauncherActivity")
        sendWindow(failPkg, "SplashActivity")
        pumpScans(gateway, expected = 10)
        awaitEngineIdle(gateway, c)
        waitUntil(description = "SAFE_ABORT record after 2 consecutive failed sessions") {
            repo.state.value.records.any { it.result == RecordResult.SAFE_ABORT && it.packageName == failPkg }
        }
        assertTrue(ServiceRuntime.isUnsupported(failPkg))
        assertTrue(failPkg in ServiceRuntime.unsupportedPackages.value)
        val records = repo.state.value.records
        assertEquals(1, records.size)
        val record = records.single()
        assertEquals(failPkg, record.packageName)
        assertEquals(RecordResult.SAFE_ABORT, record.result)
        assertEquals(NodeExtractor.REASON_EXCEPTION, record.reasonCode)
        assertTrue(runner.requests.isEmpty())
    }

    // ---------------------------------------------------------------- C per-app weak text switch

    @Test
    fun appAllowWeakTextNeedsOnePreviewMatchThenClicksBareSkipLabel() {
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner().apply {
            responder = { _, callback ->
                callback(ClickOutcome(true, ClickMethod.ACTION_CLICK_SELF, null, 1L))
            }
        }
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(
            AppSettings(
                consentAccepted = true,
                consentVersion = 2,
                masterEnabled = true,
                apps = mapOf(
                    target to AppConfig(
                        selected = true,
                        autoClick = true,
                        everMatchedInPreview = false,
                        allowWeakText = true
                    )
                )
            )
        )
        waitUntil(description = "weak settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        gateway.scan = rootedScan(target, buildSnapshot(target, buttonText = "跳过"))
        sendWindow(target, "SplashActivity")
        val repo = container!!.recordsRepository
        waitUntil(description = "weak preview record") {
            repo.state.value.records.any { it.result == RecordResult.MATCH_ONLY && it.packageName == target }
        }
        val preview = repo.state.value.records.first { it.result == RecordResult.MATCH_ONLY }
        assertEquals(ReasonCodes.WEAK_RULE_NEEDS_PREVIEW, preview.reasonCode)
        assertEquals("WEAK_TEXT", preview.candidateType)
        assertTrue("weak label must not click before a preview match", runner.requests.isEmpty())

        // Next launch after the preview confirmation: the same bare "跳过" is clicked.
        nowRef.addAndGet(901L)
        sendWindow(launcher, "LauncherActivity")
        sendWindow(target, "SplashActivity")
        awaitClickRequests(runner, 1, target, "weak click request")
        val request = runner.requests[0]
        assertEquals("WEAK_TEXT", request.candidate.candidateType.name)
        assertTrue(request.candidate.isWeak)
        assertEquals(50, request.candidate.score)
        waitUntil(description = "weak click dispatched record") {
            repo.state.value.records.any { it.result == RecordResult.CLICK_DISPATCHED && it.packageName == target }
        }
    }

    @Test
    fun appAllowWeakTextOffDoesNotMatchBareSkipLabel() {
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(
            AppSettings(
                consentAccepted = true,
                consentVersion = 2,
                masterEnabled = true,
                apps = mapOf(
                    target to AppConfig(
                        selected = true,
                        autoClick = true,
                        everMatchedInPreview = true,
                        allowWeakText = false
                    )
                )
            )
        )
        waitUntil(description = "settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        gateway.scan = rootedScan(target, buildSnapshot(target, buttonText = "跳过"))
        sendWindow(target, "SplashActivity")
        waitUntil(description = "scan evaluated") { gateway.scanRootCalls.get() >= 1 }
        awaitEngineIdle(gateway, c)
        assertTrue("bare 跳过 must not match when weak switch is off", runner.requests.isEmpty())

        // Session end records only the privacy-safe weak-text diagnostic, never a click.
        nowRef.addAndGet(7_005L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(7_100L))
        val repo = container!!.recordsRepository
        waitUntil(description = "WEAK_TEXT_SEEN diagnostic") {
            repo.state.value.records.any { it.reasonCode == ReasonCodes.WEAK_TEXT_SEEN }
        }
        awaitEngineIdle(gateway, c)
        assertTrue(repo.state.value.records.none { it.result == RecordResult.CLICK_DISPATCHED })
        assertTrue(runner.requests.isEmpty())
    }

    // ---------------------------------------------------------------- D accidental-jump guard

    private fun accidentalGuardSettings(enabled: Boolean): AppSettings = AppSettings(
        consentAccepted = true,
        consentVersion = 3,
        masterEnabled = true,
        accidentalJumpGuardEnabled = enabled,
        apps = mapOf(target to AppConfig(selected = true, autoClick = true, everMatchedInPreview = true))
    )

    @Test
    fun accidentalJumpGuardRevertsLandingPageAndRecordsJumpReverted() {
        val browser = "com.android.chrome"
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(accidentalGuardSettings(enabled = true))
        waitUntil(description = "guard settings applied") {
            gateway.applied.isNotEmpty() && gateway.applied.last().contains(target)
        }
        gateway.rootPkg = target
        gateway.scan = rootedScan(target, buildSnapshot(target, includeButton = false))
        sendWindow(target, "SplashActivity")
        waitUntil(description = "first scan") { gateway.scanRootCalls.get() >= 1 }
        // Ensure the first no-match scan registered its throttled rescan before advancing time.
        awaitEngineIdle(gateway, c)

        // Ad accidentally jumps to the browser during the launch window.
        gateway.rootPkg = browser
        gateway.scan = rootedScan(browser, buildSnapshot(browser, includeButton = false))
        nowRef.addAndGet(200L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(200L))
        val repo = container!!.recordsRepository
        waitUntil(description = "BACK action called once") { gateway.backCalls.get() == 1 }
        waitUntil(description = "JUMP_REVERTED record") {
            repo.state.value.records.any { it.result == RecordResult.JUMP_REVERTED }
        }
        val record = repo.state.value.records.single()
        assertEquals(RecordResult.JUMP_REVERTED, record.result)
        assertEquals(target, record.packageName)
        assertEquals(browser, record.targetPackage)
        assertEquals(null, record.reasonCode)
        assertTrue(runner.requests.isEmpty())

        // Per-app reverted statistics increment for the protected source app.
        waitUntil(description = "per-app reverted stats") {
            repo.state.value.perAppStats[target]?.totalReverted == 1L
        }
        val stat = repo.state.value.perAppStats.getValue(target)
        assertEquals(1, stat.todayReverted)
        assertEquals(1L, stat.totalReverted)
        assertEquals(0L, stat.totalVerified)

        // No further BACK press in the same session/afterwards.
        nowRef.addAndGet(500L)
        sendContent(target)
        awaitEngineIdle(gateway, c)
        assertEquals(1, gateway.backCalls.get())
        assertEquals(1, repo.state.value.records.size)
    }

    @Test
    fun accidentalJumpGuardIsOffByDefaultAndDoesNotPressBack() {
        val browser = "com.android.chrome"
        val gateway = FakeGateway().apply { launcherPkg = launcher }
        val runner = FakeClickRunner()
        val c = newCoordinator(gateway, runner)
        c.onSettingsChanged(accidentalGuardSettings(enabled = false))
        waitUntil(description = "guard settings applied") { gateway.applied.isNotEmpty() }
        gateway.rootPkg = target
        gateway.scan = rootedScan(target, buildSnapshot(target, includeButton = false))
        sendWindow(target, "SplashActivity")
        waitUntil(description = "first scan") { gateway.scanRootCalls.get() >= 1 }
        awaitEngineIdle(gateway, c)

        gateway.rootPkg = browser
        gateway.scan = rootedScan(browser, buildSnapshot(browser, includeButton = false))
        nowRef.addAndGet(200L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(200L))
        waitUntil(description = "second scan evaluated") { gateway.scanRootCalls.get() >= 2 }
        awaitEngineIdle(gateway, c)
        assertEquals(0, gateway.backCalls.get())
        assertTrue(container!!.recordsRepository.state.value.records.none { it.result == RecordResult.JUMP_REVERTED })
        assertTrue(container!!.recordsRepository.state.value.perAppStats.isEmpty())
    }

    private class FakeGateway : CoordinatorGateway {
        override val servicePackageName: String = "com.example.splashskipper"

        @Volatile
        var rootPkg: String? = null

        @Volatile
        var scan: GatewayScan = GatewayScan.NoRoot

        @Volatile
        var launcherPkg: String? = null

        @Volatile
        var acceptPackages: Boolean = true

        val labels = java.util.concurrent.ConcurrentHashMap<String, String>()
        val applied = CopyOnWriteArrayList<List<String>>()
        val safeRegionCalls = CopyOnWriteArrayList<List<SafeRegion>>()
        val rootReads = AtomicInteger(0)
        val rootPackageReads = AtomicInteger(0)
        val scanRootCalls = AtomicInteger(0)
        val backCalls = AtomicInteger(0)

        @Volatile
        var backResult: Boolean = true

        override val rootPackageName: String?
            get() {
                rootReads.incrementAndGet()
                rootPackageReads.incrementAndGet()
                return rootPkg
            }

        override fun scanRoot(safeRegions: List<SafeRegion>): GatewayScan {
            scanRootCalls.incrementAndGet()
            safeRegionCalls.add(safeRegions)
            return scan
        }

        override fun updateEventPackages(packages: Array<String>): Boolean {
            applied.add(packages.toList())
            return acceptPackages
        }

        override fun defaultLauncherPackage(): String? = launcherPkg

        override fun resolveAppLabel(packageName: String): String? = labels[packageName]

        override fun performGlobalBack(): Boolean {
            backCalls.incrementAndGet()
            return backResult
        }

        fun resetCounters() {
            rootReads.set(0)
            rootPackageReads.set(0)
            scanRootCalls.set(0)
            backCalls.set(0)
            applied.clear()
            safeRegionCalls.clear()
        }
    }

    private class FakeClickRunner : ClickRunner {
        val requests = CopyOnWriteArrayList<ClickRequest>()

        @Volatile
        var responder: (ClickRequest, (ClickOutcome) -> Unit) -> Unit = { _, _ -> }

        override fun execute(request: ClickRequest, callback: (ClickOutcome) -> Unit) {
            requests.add(request)
            responder(request, callback)
        }
    }
}
