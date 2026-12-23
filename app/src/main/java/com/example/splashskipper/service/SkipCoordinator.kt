package com.example.splashskipper.service

import android.os.Handler
import android.os.HandlerThread
import android.os.Message
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.RecordFactory
import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.di.AppContainer
import com.example.splashskipper.diagnostics.SafeLog
import com.example.splashskipper.engine.AbortReason
import com.example.splashskipper.engine.AccidentalJumpPolicy
import com.example.splashskipper.engine.ActionGate
import com.example.splashskipper.engine.ActionGatePolicy
import com.example.splashskipper.engine.ActiveSession
import com.example.splashskipper.engine.CandidateType
import com.example.splashskipper.engine.ClickCandidate
import com.example.splashskipper.engine.ClickFallbackPolicy
import com.example.splashskipper.engine.ClickOutlet
import com.example.splashskipper.engine.CoordinatorTiming
import com.example.splashskipper.engine.EffectiveRules
import com.example.splashskipper.engine.EndReason
import com.example.splashskipper.engine.EngineConfig
import com.example.splashskipper.engine.EvalOutcome
import com.example.splashskipper.engine.ExtractionRetryState
import com.example.splashskipper.engine.IntRect
import com.example.splashskipper.engine.NearMiss
import com.example.splashskipper.engine.NearMissGate
import com.example.splashskipper.engine.NoMatchReason
import com.example.splashskipper.engine.PendingArmPoll
import com.example.splashskipper.engine.PendingArmState
import com.example.splashskipper.engine.RootRetryPolicy
import com.example.splashskipper.engine.RuleEngine
import com.example.splashskipper.engine.ScanBackoffPolicy
import com.example.splashskipper.engine.ScanDenyReason
import com.example.splashskipper.engine.ScanPermit
import com.example.splashskipper.engine.ScreenInfo
import com.example.splashskipper.engine.SkipToastPolicy
import com.example.splashskipper.engine.SessionMessagePolicy
import com.example.splashskipper.engine.SessionTracker
import com.example.splashskipper.engine.SessionTiming
import com.example.splashskipper.engine.TimeSource
import com.example.splashskipper.engine.TrackerEndRecordPolicy
import com.example.splashskipper.engine.TrackerEvent
import com.example.splashskipper.engine.VerificationPolicy
import com.example.splashskipper.engine.withCustomTexts
import com.example.splashskipper.engine.withUserWeakText
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Maps a near-miss gate to the persisted diagnostic reason code (NO_MATCH). Nodes of other
 * packages and invisible/disabled nodes are not something the user could see or click, so they
 * produce no persisted diagnostic record.
 */
internal fun nearMissDiagnosticReasonCode(gate: NearMissGate): String? = when (gate) {
    NearMissGate.OUTSIDE_REGION -> ReasonCodes.NEAR_MISS_OUTSIDE_REGION
    NearMissGate.TOO_LARGE -> ReasonCodes.NEAR_MISS_TOO_LARGE
    NearMissGate.TOO_SMALL -> ReasonCodes.NEAR_MISS_TOO_SMALL
    NearMissGate.DANGEROUS_CONTEXT -> ReasonCodes.NEAR_MISS_DANGEROUS_CONTEXT
    NearMissGate.WEAK_TEXT_DISABLED -> ReasonCodes.WEAK_TEXT_SEEN
    NearMissGate.INVISIBLE_OR_DISABLED, NearMissGate.WRONG_PACKAGE -> null
}

/**
 * Single-threaded actor that wires the AccessibilityService to the pure SessionTracker and
 * RuleEngine. All tracker / extraction / evaluation work, click execution (including the
 * cross-process ACTION_CLICK / dispatchGesture calls) and gesture callbacks run on one background
 * engine HandlerThread; the main thread only receives accessibility events from the system.
 *
 * A bounded watchdog ([clickWatchdogMs], default ~3s) guarantees the engine can never stall in
 * `clickInFlight`: if no click outcome arrives, the watchdog clears the in-flight state, ends the
 * session and writes one CLICK_FAILED(CLICK_RESULT_UNKNOWN) record.
 *
 * No AccessibilityNodeInfo / window / Activity is stored across scans: node references live only
 * inside one scan and are cleared as soon as the candidate is rejected, clicked, or previewed.
 *
 * Records always use wall-clock time (RecordFactory) and are written exactly once per session.
 */
class SkipCoordinator internal constructor(
    private val container: AppContainer,
    private val gateway: CoordinatorGateway,
    private val timeSource: TimeSource,
    private val wallClock: () -> Long,
    private val clickWatchdogMs: Long,
    clickRunnerFactory: (Handler) -> ClickRunner,
    feedbackNotifier: SkipFeedbackNotifier? = null
) {
    constructor(
        service: SkipAccessibilityService,
        container: AppContainer,
        timeSource: TimeSource = TimeSource { SystemClock.uptimeMillis() },
        wallClock: () -> Long = System::currentTimeMillis
    ) : this(
        container = container,
        gateway = AndroidCoordinatorGateway(service, container.appListRepository),
        timeSource = timeSource,
        wallClock = wallClock,
        clickWatchdogMs = CoordinatorTiming.CLICK_RESULT_WATCHDOG_MS,
        clickRunnerFactory = { handler -> ClickExecutor(service, handler) },
        feedbackNotifier = AndroidSkipToastNotifier(service)
    )

    private data class WindowEventData(val packageName: String, val className: String?)
    private data class ClickOutcomeData(
        val sessionId: Long,
        val packageName: String,
        val candidate: ClickCandidate,
        val outcome: ClickOutcome,
        val gestureFallback: Boolean = false,
        val clickToken: Long = 0L
    )
    private data class InFlightClick(
        val token: Long,
        val sessionId: Long,
        val packageName: String,
        val ruleId: String?,
        val candidateType: CandidateType?,
        val gestureFallback: Boolean
    )
    private data class WatchdogData(val token: Long, val sessionId: Long)
    private data class VerificationData(
        val sessionId: Long,
        val packageName: String,
        val recordId: Long,
        val ruleId: String,
        val candidateType: CandidateType,
        val bounds: IntRect
    )
    private data class CandidateObservation(
        val ruleId: String,
        val candidateType: CandidateType,
        val bounds: IntRect
    )
    private data class PendingGesture(
        val sessionId: Long,
        val packageName: String,
        val ruleId: String,
        val candidateType: CandidateType,
        val bounds: IntRect
    )
    private data class PendingNearMiss(val sessionId: Long, val nearMiss: NearMiss)

    private val engineThread = HandlerThread("SplashSkipEngine").apply { start() }
    private val engineHandler: Handler = Handler(engineThread.looper) { msg ->
        handleMessage(msg)
        true
    }
    private val clickRunner: ClickRunner = clickRunnerFactory(engineHandler)
    private val feedbackNotifier: SkipFeedbackNotifier =
        feedbackNotifier ?: AndroidSkipToastNotifier(container.appContext)

    private val tracker = SessionTracker(SessionTiming(), enabled = false)
    private val ruleEngine = RuleEngine()
    private val engineConfig = EngineConfig()
    private val recordFactory = RecordFactory(
        wallClock = wallClock,
        idProvider = { container.recordsRepository.nextRecordId() }
    )
    private val stopRequested = AtomicBoolean(false)

    // ---- engine-thread-only state ----
    @Volatile
    private var destroyed = false
    private var enabled = false
    private var consentAccepted = false
    private var whitelist: Set<String> = emptySet()
    private var appConfigs: Map<String, AppConfig> = emptyMap()
    private var skipToastEnabled: Boolean = true
    private var accidentalJumpGuardEnabled: Boolean = false
    private var scanScheduled = false
    private var scanScheduledAtMs = 0L
    private var clickInFlight = false
    private var inFlightClick: InFlightClick? = null
    private var clickTokenSeq = 0L
    private var lastObservation: CandidateObservation? = null
    private var pendingGesture: PendingGesture? = null
    /** Highest-priority near miss seen in the current session; written once at session end. */
    private var pendingNearMiss: PendingNearMiss? = null
    private var launcherPackage: String? = null
    private val pendingArm = PendingArmState()
    private val extractionRetry = ExtractionRetryState()
    private val scanBackoff = ScanBackoffPolicy()
    private val outcomeWritten = LinkedHashSet<Long>()

    // ------------------------------------------------------------------ entry points (any thread)

    fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (destroyed) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return
        val pkg = event.packageName?.toString() ?: return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val data = WindowEventData(pkg, event.className?.toString())
            engineHandler.obtainMessage(MSG_WINDOW, data).sendToTarget()
        } else {
            // Coalesce content-changed storms into one pending check.
            engineHandler.removeMessages(MSG_CONTENT)
            engineHandler.obtainMessage(MSG_CONTENT, pkg).sendToTarget()
        }
    }

    fun onSettingsChanged(settings: AppSettings) {
        if (destroyed) return
        engineHandler.removeMessages(MSG_SETTINGS)
        engineHandler.obtainMessage(MSG_SETTINGS, settings).sendToTarget()
    }

    fun onScreenOff() {
        if (destroyed) return
        engineHandler.obtainMessage(MSG_SCREEN_OFF).sendToTarget()
    }

    fun onInterrupt() {
        if (destroyed) return
        engineHandler.obtainMessage(MSG_INTERRUPT).sendToTarget()
    }

    /** Called when packages are installed/removed/changed so the dynamic filter can be refreshed. */
    fun onPackageStateChanged() {
        if (destroyed) return
        engineHandler.obtainMessage(MSG_PACKAGE_CHANGED).sendToTarget()
    }

    /** Stops the engine; called from the service on unbind/destroy. Idempotent. */
    fun stop() {
        if (!stopRequested.compareAndSet(false, true)) return
        engineHandler.post { stopInternal() }
        engineThread.quitSafely()
    }

    // ------------------------------------------------------------------ engine thread

    private fun handleMessage(msg: Message) {
        if (destroyed) return
        when (msg.what) {
            MSG_WINDOW -> (msg.obj as? WindowEventData)?.let { handleWindowEvent(it) }
            MSG_CONTENT -> (msg.obj as? String)?.let { handleContentEvent(it) }
            MSG_SCAN -> handleScan()
            MSG_TIMEOUT -> (msg.obj as? Long)?.let { handleTimeout(it) }
            MSG_SETTINGS -> (msg.obj as? AppSettings)?.let { handleSettings(it) }
            MSG_CLICK_OUTCOME -> (msg.obj as? ClickOutcomeData)?.let { handleClickOutcome(it) }
            MSG_VERIFY -> (msg.obj as? VerificationData)?.let { handleVerification(it) }
            MSG_SCREEN_OFF -> handleScreenOff()
            MSG_INTERRUPT -> handleInterrupt()
            MSG_STOP -> stopInternal()
            MSG_PENDING_ARM -> handlePendingArmTick()
            MSG_PACKAGE_CHANGED -> handlePackageStateChanged()
            MSG_CLICK_WATCHDOG -> (msg.obj as? WatchdogData)?.let { handleClickWatchdog(it) }
        }
    }

    private fun handleSettings(settings: AppSettings) {
        if (destroyed) return
        val now = timeSource.nowMs()
        val newWhitelist = settings.whitelist
        val newEnabled = settings.consentAccepted && settings.masterEnabled
        val wasEnabled = enabled
        consentAccepted = settings.consentAccepted
        appConfigs = settings.apps
        skipToastEnabled = settings.skipToastEnabled
        accidentalJumpGuardEnabled = settings.accidentalJumpGuardEnabled

        if (newEnabled != wasEnabled) {
            enabled = newEnabled
            if (!newEnabled) {
                pendingArm.clear()
                engineHandler.removeMessages(MSG_PENDING_ARM)
                cancelScan()
                tracker.updateWhitelist(newWhitelist, now)?.let { handleTrackerEnded(it, now) }
                tracker.setEnabled(false, now)?.let { handleTrackerEnded(it, now) }
                whitelist = newWhitelist
                if (tracker.activeSession() == null) lastObservation = null
                SafeLog.d("SkipCoordinator", "engine disabled")
            } else {
                whitelist = newWhitelist
                tracker.updateWhitelist(newWhitelist, now)?.let { handleTrackerEnded(it, now) }
                tracker.setEnabled(true, now)
                // Do not arm for an app that is already in the foreground when the engine starts.
                tracker.primeForeground(gateway.rootPackageName)
                SafeLog.d("SkipCoordinator", "engine enabled")
            }
        }

        if (newWhitelist != whitelist) {
            whitelist = newWhitelist
            if (enabled) {
                tracker.updateWhitelist(newWhitelist, now)?.let { handleTrackerEnded(it, now) }
            }
        }
        applyServiceInfo()
    }

    private fun applyServiceInfo() {
        // Re-resolve the default launcher on every apply (settings change / package change) so a
        // changed default launcher is picked up. The launcher is only a "user left the app" signal.
        launcherPackage = runCatching { gateway.defaultLauncherPackage() }.getOrNull()
        val packages: Array<String> =
            if (enabled && consentAccepted && whitelist.isNotEmpty()) {
                val set = LinkedHashSet<String>(whitelist)
                launcherPackage?.let { set.add(it) }
                set.toTypedArray()
            } else {
                arrayOf("${gateway.servicePackageName}.__no_target__")
            }
        val applied = gateway.updateEventPackages(packages)
        ServiceRuntime.setFilterApplyFailed(!applied)
    }

    private fun handlePackageStateChanged() {
        if (destroyed) return
        applyServiceInfo()
    }

    private fun handleWindowEvent(data: WindowEventData) {
        if (!enabled || !consentAccepted) return
        val now = timeSource.nowMs()
        if (data.packageName == launcherPackage) {
            // Default launcher became foreground: the user left the app. Use it ONLY as a leave
            // signal; never read rootInActiveWindow, extract nodes, match rules or write records.
            pendingArm.clear()
            engineHandler.removeMessages(MSG_PENDING_ARM)
            tracker.onLeftForeground(now)?.let { handleTrackerEnded(it, now) }
            return
        }
        if (data.packageName !in whitelist) return // event entry re-check, even with packageNames set
        val rootPkg = gateway.rootPackageName
        if (rootPkg != data.packageName) {
            // Cold-start race: the window event can arrive before rootInActiveWindow has switched.
            // Re-check the root package every 100ms for at most 600ms; expire silently otherwise.
            if (pendingArm.current?.packageName != data.packageName) {
                pendingArm.begin(data.packageName, data.className, now)
                engineHandler.removeMessages(MSG_PENDING_ARM)
                engineHandler.sendMessageDelayed(
                    engineHandler.obtainMessage(MSG_PENDING_ARM),
                    CoordinatorTiming.ARM_RETRY_INTERVAL_MS
                )
            }
            return
        }
        pendingArm.clear()
        engineHandler.removeMessages(MSG_PENDING_ARM)
        val rules = container.ruleRepository.loaded.compiled.forPackage(data.packageName)
        dispatchTrackerEvent(
            tracker.onWindowStateChanged(
                packageName = data.packageName,
                activityClass = data.className,
                rootPackageName = rootPkg,
                now = now,
                timing = rules.timing()
            ),
            now
        )
    }

    private fun handlePendingArmTick() {
        if (destroyed) return
        if (!enabled || !consentAccepted) {
            pendingArm.clear()
            return
        }
        val now = timeSource.nowMs()
        val rootPkg = gateway.rootPackageName
        when (val poll = pendingArm.poll(rootPkg, now)) {
            PendingArmPoll.None -> Unit
            is PendingArmPoll.Waiting -> {
                engineHandler.removeMessages(MSG_PENDING_ARM)
                engineHandler.sendMessageDelayed(
                    engineHandler.obtainMessage(MSG_PENDING_ARM),
                    CoordinatorTiming.ARM_RETRY_INTERVAL_MS
                )
            }
            is PendingArmPoll.Matched -> {
                val arm = poll.arm
                if (arm.packageName !in whitelist || arm.packageName == launcherPackage) return
                val rules = container.ruleRepository.loaded.compiled.forPackage(arm.packageName)
                dispatchTrackerEvent(
                    tracker.onWindowStateChanged(
                        packageName = arm.packageName,
                        activityClass = arm.activityClass,
                        rootPackageName = rootPkg,
                        now = now,
                        timing = rules.timing()
                    ),
                    now
                )
            }
            is PendingArmPoll.ExpiredSilently -> {
                SafeLog.d("SkipCoordinator", "pending arm expired silently")
            }
        }
    }

    private fun dispatchTrackerEvent(event: TrackerEvent, now: Long) {
        when (event) {
            is TrackerEvent.Started -> handleSessionStarted(event)
            is TrackerEvent.Ended -> handleTrackerEnded(event, now)
            is TrackerEvent.EndedAndStarted -> {
                handleTrackerEnded(event.ended, now)
                handleSessionStarted(event.started)
            }
            TrackerEvent.None -> Unit
        }
    }

    private fun handleContentEvent(pkg: String) {
        if (!enabled) return
        // Never read launcher content, even if the launcher package was explicitly selected.
        if (pkg == launcherPackage) return
        if (pkg !in whitelist) return
        if (clickInFlight) return
        val now = timeSource.nowMs()
        if (tracker.onContentChanged(pkg, null, now)) {
            // Same-package content change while a session is active resets the scan backoff.
            scanBackoff.reset()
            scheduleScan(0L)
            return
        }
        // No active session for this package: content can arm a session only when the root
        // actually belongs to the whitelisted target and the tracker accepts the re-entry
        // (different foreground, or after a launcher leave signal; same foreground is refused).
        val rootPkg = gateway.rootPackageName
        if (rootPkg != pkg) return
        val rules = container.ruleRepository.loaded.compiled.forPackage(pkg)
        dispatchTrackerEvent(tracker.tryArmFromContent(pkg, rootPkg, now, rules.timing()), now)
    }

    private fun handleSessionStarted(started: TrackerEvent.Started) {
        pendingArm.clear()
        engineHandler.removeMessages(MSG_PENDING_ARM)
        cancelScan()
        engineHandler.removeMessages(MSG_TIMEOUT)
        lastObservation = null
        pendingGesture = null
        pendingNearMiss = null
        extractionRetry.reset()
        scanBackoff.reset()
        val timeoutMsg = engineHandler.obtainMessage(MSG_TIMEOUT, started.sessionId)
        engineHandler.sendMessageAtTime(timeoutMsg, started.deadlineAtMs + TIMEOUT_MARGIN_MS)
        SafeLog.d("SkipCoordinator", "session started")
        scheduleScan(0L)
    }

    private fun handleTrackerEnded(ended: TrackerEvent.Ended, now: Long) {
        val nearMiss = pendingNearMiss?.takeIf { it.sessionId == ended.sessionId }?.nearMiss
        val gesture = pendingGesture?.takeIf { it.sessionId == ended.sessionId }
        if (gesture != null) pendingGesture = null
        val active = tracker.activeSession()
        val hasNewerSession = active != null && active.id != ended.sessionId
        if (!hasNewerSession) {
            cancelScan()
            engineHandler.removeMessages(MSG_TIMEOUT)
            lastObservation = null
            extractionRetry.reset()
            scanBackoff.reset()
        }
        // A session waiting for gesture re-confirmation that ends for any other reason is finalized
        // once as CLICK_FAILED(GESTURE_NOT_CONFIRMED); this also marks the outcome as written so
        // the NO_MATCH branches below cannot add a second record for the same session.
        if (gesture != null) {
            recordClickFailedIfNeeded(
                sessionId = ended.sessionId,
                packageName = ended.packageName,
                ruleId = gesture.ruleId,
                candidateType = gesture.candidateType,
                reasonCode = ReasonCodes.GESTURE_NOT_CONFIRMED
            )
        }
        // A session that ends in TIMEOUT / MAX_SCANS_REACHED / LEFT_FOREGROUND / SCREEN_OFF without
        // any result record may write ONE privacy-safe near-miss diagnostic (never screen text).
        // Without a near miss the A3 noise rules stay unchanged: only MAX_SCANS_REACHED writes
        // NO_MATCH(MAX_SCANS_REACHED); plain timeouts and the other ends stay silent.
        if (ended.reason in DIAGNOSTIC_END_REASONS &&
            recordNearMissDiagnosticIfNeeded(ended.sessionId, ended.packageName, nearMiss)
        ) {
            // Diagnostic written instead of the generic NO_MATCH code.
        } else {
            TrackerEndRecordPolicy.noMatchReasonCode(ended.reason)?.let { code ->
                recordNoMatchIfNeeded(ended.sessionId, ended.packageName, code)
            }
        }
        if (pendingNearMiss?.sessionId == ended.sessionId) pendingNearMiss = null
    }

    private fun handleTimeout(sessionId: Long) {
        if (!enabled) return
        val now = timeSource.nowMs()
        val ended = tracker.onTimer(sessionId, now)
        if (ended != null) {
            handleTrackerEnded(ended, now)
            return
        }
        val active = tracker.activeSession()
        if (active != null && active.id == sessionId) {
            // Fired slightly early: re-arm for the remaining window.
            val remaining = (active.deadlineAtMs - now).coerceAtLeast(1L)
            engineHandler.removeMessages(MSG_TIMEOUT)
            engineHandler.sendMessageAtTime(
                engineHandler.obtainMessage(MSG_TIMEOUT, sessionId),
                now + remaining + TIMEOUT_MARGIN_MS
            )
        }
    }

    private fun scheduleScan(delayMs: Long) {
        if (destroyed) return
        val safeDelay = delayMs.coerceAtLeast(0L)
        val now = timeSource.nowMs()
        val target = now + safeDelay
        if (scanScheduled && scanScheduledAtMs <= target) return // keep earlier pending scan
        engineHandler.removeMessages(MSG_SCAN)
        scanScheduled = true
        scanScheduledAtMs = target
        engineHandler.sendMessageDelayed(engineHandler.obtainMessage(MSG_SCAN), safeDelay)
    }

    private fun cancelScan() {
        scanScheduled = false
        engineHandler.removeMessages(MSG_SCAN)
    }

    /** Clears working state that belongs to the session that just ended (never a newer session). */
    private fun clearSessionState() {
        cancelScan()
        engineHandler.removeMessages(MSG_TIMEOUT)
        lastObservation = null
        pendingGesture = null
        pendingNearMiss = null
        extractionRetry.reset()
        scanBackoff.reset()
    }

    /**
     * Ends-of-session cleanup that respects SessionMessagePolicy: a late result from an older
     * session must not cancel scheduling or state of a newer active session. When there is no
     * newer active session, clearing the (already dead) session's pending messages is safe.
     */
    private fun clearSessionStateIfNoNewerSession(ended: TrackerEvent.Ended?) {
        val active = tracker.activeSession()
        if (SessionMessagePolicy.shouldClearPendingMessages(ended) || active == null) {
            clearSessionState()
        }
    }

    private fun handleScan() {
        scanScheduled = false
        if (destroyed || !enabled) return
        val active = tracker.activeSession() ?: return
        if (clickInFlight) {
            scheduleScan(CoordinatorTiming.ROOT_RESCAN_DELAY_MS)
            return
        }
        val now = timeSource.nowMs()
        when (val permit = tracker.tryAcquireScan(active.id, now)) {
            is ScanPermit.Granted -> performScan(active)
            is ScanPermit.Denied -> when (permit.reason) {
                ScanDenyReason.THROTTLED -> scheduleScan(permit.retryAfterMs.coerceAtLeast(1L))
                ScanDenyReason.EXPIRED -> {
                    engineHandler.removeMessages(MSG_TIMEOUT)
                    val gesture = pendingGesture?.takeIf { it.sessionId == active.id }
                    val nearMiss = pendingNearMiss?.takeIf { it.sessionId == active.id }?.nearMiss
                    if (gesture != null) {
                        finalizeGestureFailure(gesture, ReasonCodes.GESTURE_NOT_CONFIRMED, now)
                    } else {
                        // Plain window timeout is silent unless a near miss was seen (one diagnostic).
                        recordNearMissDiagnosticIfNeeded(active.id, active.packageName, nearMiss)
                        clearSessionStateIfNoNewerSession(null)
                    }
                }
                ScanDenyReason.MAX_SCANS_REACHED -> {
                    engineHandler.removeMessages(MSG_TIMEOUT)
                    val gesture = pendingGesture?.takeIf { it.sessionId == active.id }
                    val nearMiss = pendingNearMiss?.takeIf { it.sessionId == active.id }?.nearMiss
                    if (gesture != null) {
                        finalizeGestureFailure(gesture, ReasonCodes.GESTURE_NOT_CONFIRMED, now)
                    } else {
                        if (!recordNearMissDiagnosticIfNeeded(active.id, active.packageName, nearMiss)) {
                            recordNoMatchIfNeeded(active.id, active.packageName, ReasonCodes.MAX_SCANS_REACHED)
                        }
                        clearSessionStateIfNoNewerSession(null)
                    }
                }
                else -> Unit
            }
        }
    }

    private fun performScan(session: ActiveSession) {
        val now = timeSource.nowMs()
        val gesture = pendingGesture?.takeIf { it.sessionId == session.id }
        val rules = rulesFor(session.packageName)
        // v0.4.2: prune extraction to this session's safe regions (+8% margin) plus sensitive
        // controls anywhere, so large app trees no longer hit the old hard node/time budget.
        val scan = gateway.scanRoot(rules.safeRegions)
        val rooted = scan as? GatewayScan.Rooted
        // Optional experimental accidental-jump guard: during the launch window, if the root
        // switched to a common ad landing page (browser / app store / shopping / short video),
        // press BACK once and end the session with JUMP_REVERTED.
        if (rooted != null &&
            accidentalJumpGuardEnabled &&
            rooted.rootPackageName != null &&
            rooted.rootPackageName != session.packageName &&
            AccidentalJumpPolicy.isWithinWindow(session.startedAtMs, now, session.timing.launchWindowMs) &&
            AccidentalJumpPolicy.isCandidate(
                rootPackage = rooted.rootPackageName,
                targetPackage = session.packageName,
                ownPackage = gateway.servicePackageName,
                defaultLauncherPackage = launcherPackage
            )
        ) {
            (rooted.extraction as? ExtractionResult.Success)?.nodeRefs?.clear()
            handleAccidentalJump(session, rooted.rootPackageName, now)
            return
        }
        if (rooted == null || rooted.rootPackageName != session.packageName) {
            if (gesture != null) {
                finalizeGestureFailure(gesture, ReasonCodes.GESTURE_NOT_CONFIRMED, now)
                return
            }
            val retryDelay = RootRetryPolicy.nextRetryDelayMs(session.startedAtMs, now)
            if (retryDelay != null) {
                // Root may not be ready yet during a cold start: retry every 150ms within 1200ms.
                scheduleScan(retryDelay)
                return
            }
            SafeLog.d(
                "SkipCoordinator",
                "root unavailable/mismatch, ending silently code=" +
                    if (rooted == null) ReasonCodes.ROOT_UNAVAILABLE else ReasonCodes.ROOT_PACKAGE_MISMATCH
            )
            val ended = tracker.endSession(session.id, EndReason.TRANSIENT_FAILURE, now)
            clearSessionStateIfNoNewerSession(ended)
            return
        }
        val screen = rooted.screen
        val extraction = rooted.extraction
        if (extraction is ExtractionResult.Failure) {
            SafeLog.d("SkipCoordinator", "extraction failed code=${extraction.reason}")
            if (gesture != null) {
                finalizeGestureFailure(gesture, ReasonCodes.GESTURE_NOT_CONFIRMED, now)
                return
            }
            val delay = extractionRetry.nextDelayMs()
            if (delay != null) {
                scheduleScan(delay)
                return
            }
            // Retry budget exhausted. v0.4.2: one transient failure is tolerated silently; only
            // 2 consecutive failed sessions mark the package "possibly unsupported" (process-lifetime
            // dedupe) and write at most one SAFE_ABORT record for it.
            val newlyMarkedUnsupported = ServiceRuntime.recordExtractionFailure(session.packageName)
            if (newlyMarkedUnsupported && outcomeWritten.add(session.id)) {
                pruneOutcomeIds()
                writeRecord(
                    packageName = session.packageName,
                    result = RecordResult.SAFE_ABORT,
                    reasonCode = extraction.reason
                )
            }
            val ended = tracker.endSession(session.id, EndReason.SAFETY_ABORT, now)
            clearSessionStateIfNoNewerSession(ended)
            return
        }
        extractionRetry.reset()
        val success = extraction as ExtractionResult.Success
        ServiceRuntime.recordExtractionSuccess(session.packageName)
        if (success.truncated) {
            // Soft budget hit: the partial snapshot is still evaluated normally. Debug short code
            // only; never a record and never an "unsupported" mark.
            SafeLog.d("SkipCoordinator", NodeExtractor.CODE_TRUNCATED)
        }
        val outcome: EvalOutcome = try {
            ruleEngine.evaluate(session.packageName, success.snapshot, rules)
        } catch (e: Exception) {
            EvalOutcome.Abort(AbortReason.TREE_INVALID)
        }
        when (outcome) {
            is EvalOutcome.Abort -> {
                success.nodeRefs.clear()
                if (gesture != null) {
                    finalizeGestureFailure(gesture, ReasonCodes.GESTURE_NOT_CONFIRMED, now)
                } else {
                    abortSession(session, reasonCode(outcome.reason), now)
                }
            }
            is EvalOutcome.NoMatch -> {
                success.nodeRefs.clear()
                lastObservation = null
                outcome.nearMiss?.let { nearMiss ->
                    val current = pendingNearMiss
                    if (current == null || current.sessionId != session.id || nearMiss.priority > current.nearMiss.priority) {
                        pendingNearMiss = PendingNearMiss(session.id, nearMiss)
                    }
                }
                when (outcome.reason) {
                    NoMatchReason.NO_CANDIDATE -> {
                        if (gesture != null) {
                            finalizeGestureFailure(gesture, ReasonCodes.GESTURE_NOT_CONFIRMED, now)
                        } else {
                            scheduleScanAfterNoMatch(session)
                        }
                    }
                    NoMatchReason.AMBIGUOUS_TARGETS -> {
                        if (gesture != null) {
                            finalizeGestureFailure(gesture, ReasonCodes.GESTURE_NOT_CONFIRMED, now)
                        } else {
                            // Multiple equal-score candidates: never pick arbitrarily.
                            val ended = tracker.endSession(session.id, EndReason.AMBIGUOUS_TARGETS, now)
                            if (ended != null) handleTrackerEnded(ended, now)
                        }
                    }
                }
            }
            is EvalOutcome.ClickCandidateFound -> handleCandidate(
                session = session,
                candidate = outcome.candidate,
                refs = success.nodeRefs,
                rules = rules,
                screen = screen,
                now = now,
                gesture = gesture
            )
        }
    }

    private fun handleCandidate(
        session: ActiveSession,
        candidate: ClickCandidate,
        refs: ArrayList<AccessibilityNodeInfo>,
        rules: EffectiveRules,
        screen: ScreenInfo,
        now: Long,
        gesture: PendingGesture?
    ) {
        val appCfg = appConfigs[session.packageName] ?: AppConfig()
        // A real candidate ends the near-miss diagnostic for this session; its own outcome record
        // (preview match / click / failure) is written instead and takes precedence via outcomeWritten.
        pendingNearMiss = null
        val gate = ActionGatePolicy.decide(
            selected = appCfg.selected,
            autoClick = appCfg.autoClick,
            everMatchedInPreview = appCfg.everMatchedInPreview,
            candidateIsWeak = candidate.isWeak
        )
        if (gate == ActionGate.NOT_SELECTED) {
            refs.clear()
            val ended = tracker.endSession(session.id, EndReason.WHITELIST_REMOVED, now)
            clearSessionStateIfNoNewerSession(ended)
            return
        }

        if (gesture != null) {
            handleGestureReconfirm(session, gesture, candidate, gate, refs, rules, screen, now)
            return
        }

        val previous = lastObservation
        val stable = previous != null && ClickFallbackPolicy.isStableConfirmation(
            previousRuleId = previous.ruleId,
            previousType = previous.candidateType,
            previousBounds = previous.bounds,
            currentRuleId = candidate.ruleId,
            currentType = candidate.candidateType,
            currentBounds = candidate.bounds,
            tolerancePx = engineConfig.gestureTolerancePx
        )
        lastObservation = CandidateObservation(candidate.ruleId, candidate.candidateType, candidate.bounds)

        // Preview mode never clicks. Weak labels additionally require one preview match first.
        if (gate != ActionGate.AUTO_CLICK) {
            refs.clear()
            val reason = if (gate == ActionGate.WEAK_NEEDS_PREVIEW) {
                ReasonCodes.WEAK_RULE_NEEDS_PREVIEW
            } else {
                ReasonCodes.PREVIEW_MODE
            }
            val wrotePreviewRecord = recordPreviewMatchIfNeeded(session, candidate, reason)
            if (wrotePreviewRecord) {
                maybeShowToast(session.packageName, RecordResult.MATCH_ONLY, reason)
            }
            // Only a weak-rule preview match unlocks weak auto clicks later (strong rules do not need it).
            if (candidate.isWeak && !appCfg.everMatchedInPreview) {
                appConfigs = appConfigs + (session.packageName to appCfg.copy(everMatchedInPreview = true))
                container.settingsRepository.enqueueMarkPreviewMatched(session.packageName)
            }
            val ended = tracker.endSession(session.id, EndReason.PREVIEW_MATCHED, now)
            clearSessionStateIfNoNewerSession(ended)
            return
        }

        // Gesture needs two consecutive scans with the same candidate and stable bounds.
        if (candidate.outlet is ClickOutlet.Gesture && !stable) {
            refs.clear()
            scheduleScan(CoordinatorTiming.GESTURE_RECONFIRM_DELAY_MS)
            return
        }
        if (clickInFlight) {
            refs.clear()
            scheduleScan(CoordinatorTiming.GESTURE_RECONFIRM_DELAY_MS)
            return
        }
        if (!tracker.markClickAttempted(session.id, now)) {
            refs.clear()
            return
        }
        cancelScan()

        val request = ClickRequest(
            sessionId = session.id,
            packageName = session.packageName,
            candidate = candidate,
            nodeRefs = refs,
            screen = screen,
            safeRegions = rules.safeRegions,
            allowGestureFallback = engineConfig.allowGestureFallback,
            gestureStable = stable,
            gestureOnly = false
        )
        startClick(
            sessionId = session.id,
            packageName = session.packageName,
            candidate = candidate,
            gestureFallback = false,
            request = request
        )
    }

    /**
     * After ACTION_CLICK returned false, only a fresh scan that finds the same rule/candidate type
     * at nearly the same bounds may dispatch the single gesture downgrade at fresh coordinates.
     */
    private fun handleGestureReconfirm(
        session: ActiveSession,
        gesture: PendingGesture,
        candidate: ClickCandidate,
        gate: ActionGate,
        refs: ArrayList<AccessibilityNodeInfo>,
        rules: EffectiveRules,
        screen: ScreenInfo,
        now: Long
    ) {
        if (gate != ActionGate.AUTO_CLICK) {
            refs.clear()
            finalizeGestureFailure(gesture, ReasonCodes.GESTURE_NOT_CONFIRMED, now)
            return
        }
        val confirmed = ClickFallbackPolicy.isStableConfirmation(
            previousRuleId = gesture.ruleId,
            previousType = gesture.candidateType,
            previousBounds = gesture.bounds,
            currentRuleId = candidate.ruleId,
            currentType = candidate.candidateType,
            currentBounds = candidate.bounds,
            tolerancePx = engineConfig.gestureTolerancePx
        )
        if (!confirmed) {
            refs.clear()
            finalizeGestureFailure(gesture, ReasonCodes.GESTURE_NOT_CONFIRMED, now)
            return
        }
        if (clickInFlight) {
            refs.clear()
            scheduleScan(CoordinatorTiming.GESTURE_RECONFIRM_DELAY_MS)
            return
        }
        if (!tracker.markGestureAttempted(session.id, now)) {
            refs.clear()
            finalizeGestureFailure(gesture, ReasonCodes.GESTURE_NOT_CONFIRMED, now)
            return
        }
        pendingGesture = null
        lastObservation = null
        cancelScan()
        val request = ClickRequest(
            sessionId = session.id,
            packageName = session.packageName,
            candidate = candidate,
            nodeRefs = refs,
            screen = screen,
            safeRegions = rules.safeRegions,
            allowGestureFallback = engineConfig.allowGestureFallback,
            gestureStable = true,
            gestureOnly = true
        )
        startClick(
            sessionId = session.id,
            packageName = session.packageName,
            candidate = candidate,
            gestureFallback = true,
            request = request
        )
    }

    private fun finalizeGestureFailure(gesture: PendingGesture, code: String, now: Long) {
        if (pendingGesture === gesture) pendingGesture = null
        recordClickFailedIfNeeded(
            sessionId = gesture.sessionId,
            packageName = gesture.packageName,
            ruleId = gesture.ruleId,
            candidateType = gesture.candidateType,
            reasonCode = code
        )
        val ended = tracker.endSession(gesture.sessionId, EndReason.CLICK_ATTEMPTED, now)
        clearSessionStateIfNoNewerSession(ended)
        SafeLog.d("SkipCoordinator", "gesture fallback failed code=$code")
    }

    /**
     * Starts one click action on the engine thread and arms a bounded result watchdog. The
     * executor callback normally arrives via MSG_CLICK_OUTCOME; if it never arrives (executor
     * exception, blocked callback path, lost message), [handleClickWatchdog] resets the in-flight
     * state, ends the session and writes one CLICK_FAILED(CLICK_RESULT_UNKNOWN) record.
     */
    private fun startClick(
        sessionId: Long,
        packageName: String,
        candidate: ClickCandidate,
        gestureFallback: Boolean,
        request: ClickRequest
    ) {
        clickInFlight = true
        val token = ++clickTokenSeq
        inFlightClick = InFlightClick(
            token = token,
            sessionId = sessionId,
            packageName = packageName,
            ruleId = candidate.ruleId,
            candidateType = candidate.candidateType,
            gestureFallback = gestureFallback
        )
        engineHandler.removeMessages(MSG_CLICK_WATCHDOG)
        engineHandler.sendMessageDelayed(
            engineHandler.obtainMessage(MSG_CLICK_WATCHDOG, WatchdogData(token, sessionId)),
            clickWatchdogMs.coerceAtLeast(1L)
        )
        try {
            clickRunner.execute(request) { outcome ->
                val data = ClickOutcomeData(sessionId, packageName, candidate, outcome, gestureFallback, token)
                engineHandler.obtainMessage(MSG_CLICK_OUTCOME, data).sendToTarget()
            }
        } catch (t: Throwable) {
            // A throwing executor must never kill the engine thread; surface a normal failure.
            val data = ClickOutcomeData(
                sessionId = sessionId,
                packageName = packageName,
                candidate = candidate,
                outcome = ClickOutcome(
                    dispatched = false,
                    method = null,
                    failureReason = ReasonCodes.CLICK_FAILED,
                    elapsedMs = 0L
                ),
                gestureFallback = gestureFallback,
                clickToken = token
            )
            engineHandler.obtainMessage(MSG_CLICK_OUTCOME, data).sendToTarget()
        }
    }

    private fun handleClickWatchdog(data: WatchdogData) {
        val inFlight = inFlightClick
        if (!clickInFlight || inFlight == null || inFlight.token != data.token || inFlight.sessionId != data.sessionId) {
            return
        }
        clickInFlight = false
        inFlightClick = null
        val now = timeSource.nowMs()
        SafeLog.d("SkipCoordinator", "click result watchdog fired")
        if (outcomeWritten.add(inFlight.sessionId)) {
            pruneOutcomeIds()
            writeRecord(
                packageName = inFlight.packageName,
                result = RecordResult.CLICK_FAILED,
                ruleId = inFlight.ruleId,
                candidateType = inFlight.candidateType?.name,
                reasonCode = ReasonCodes.CLICK_RESULT_UNKNOWN
            )
        }
        val ended = tracker.endSession(inFlight.sessionId, EndReason.CLICK_ATTEMPTED, now)
        clearSessionStateIfNoNewerSession(ended)
    }

    /** Late/duplicate outcome for a click already finalized by the watchdog or a previous outcome. */
    private fun handleStaleClickOutcome(data: ClickOutcomeData) {
        val failure = data.outcome.failureReason ?: ReasonCodes.CLICK_FAILED
        if (data.outcome.dispatched) {
            val recordId = writeClickOutcomeRecord(data, RecordResult.CLICK_DISPATCHED, null)
            if (recordId != null && enabled && !destroyed) {
                scheduleVerification(data.sessionId, data.packageName, recordId, data.candidate)
            }
        } else {
            writeClickOutcomeRecord(data, RecordResult.CLICK_FAILED, failure)
        }
        SafeLog.d("SkipCoordinator", "stale click outcome ignored for scheduling")
    }

    private fun handleClickOutcome(data: ClickOutcomeData) {
        if (destroyed) return
        val inFlight = inFlightClick
        if (!clickInFlight || inFlight == null || inFlight.token != data.clickToken) {
            handleStaleClickOutcome(data)
            return
        }
        clickInFlight = false
        inFlightClick = null
        engineHandler.removeMessages(MSG_CLICK_WATCHDOG)
        val now = timeSource.nowMs()
        val failure = data.outcome.failureReason ?: ReasonCodes.CLICK_FAILED

        if (data.gestureFallback) {
            // Second and final action of the session: always finalize.
            val result = if (data.outcome.dispatched) RecordResult.CLICK_DISPATCHED else RecordResult.CLICK_FAILED
            val reason = if (data.outcome.dispatched) null else failure
            val recordId = writeClickOutcomeRecord(data, result, reason)
            val ended = tracker.endSession(data.sessionId, EndReason.CLICK_ATTEMPTED, now)
            clearSessionStateIfNoNewerSession(ended)
            if (data.outcome.dispatched && recordId != null && enabled && !destroyed) {
                scheduleVerification(data.sessionId, data.packageName, recordId, data.candidate)
            }
            return
        }

        if (data.outcome.dispatched) {
            val recordId = writeClickOutcomeRecord(data, RecordResult.CLICK_DISPATCHED, null)
            val ended = tracker.endSession(data.sessionId, EndReason.CLICK_ATTEMPTED, now)
            clearSessionStateIfNoNewerSession(ended)
            if (recordId != null && enabled && !destroyed) {
                scheduleVerification(data.sessionId, data.packageName, recordId, data.candidate)
            }
            return
        }

        // Primary action failed. Only a failed ACTION_CLICK (never a failed gesture) may downgrade
        // to one gesture after the candidate is re-confirmed by a fresh scan.
        val canFallback = ClickFallbackPolicy.allowsGestureFallback(
            failureReason = failure,
            outlet = data.candidate.outlet,
            allowGestureFallback = engineConfig.allowGestureFallback
        )
        if (canFallback && tracker.allowGestureFallback(data.sessionId, now)) {
            pendingGesture = PendingGesture(
                sessionId = data.sessionId,
                packageName = data.packageName,
                ruleId = data.candidate.ruleId,
                candidateType = data.candidate.candidateType,
                bounds = data.candidate.bounds
            )
            lastObservation = null
            cancelScan()
            scheduleScan(CoordinatorTiming.GESTURE_RECONFIRM_DELAY_MS)
            SafeLog.d("SkipCoordinator", "click returned false, reconfirming for single gesture downgrade")
            return
        }

        writeClickOutcomeRecord(data, RecordResult.CLICK_FAILED, failure)
        val ended = tracker.endSession(data.sessionId, EndReason.CLICK_ATTEMPTED, now)
        clearSessionStateIfNoNewerSession(ended)
    }

    private fun scheduleVerification(sessionId: Long, packageName: String, recordId: Long, candidate: ClickCandidate) {
        // Verification messages are independent per click (identified by recordId/sessionId) and
        // never cancel each other or a newer session's scheduling.
        val data = VerificationData(
            sessionId = sessionId,
            packageName = packageName,
            recordId = recordId,
            ruleId = candidate.ruleId,
            candidateType = candidate.candidateType,
            bounds = candidate.bounds
        )
        engineHandler.sendMessageDelayed(
            engineHandler.obtainMessage(MSG_VERIFY, data),
            CoordinatorTiming.VERIFICATION_DELAY_MS
        )
    }

    /**
     * One bounded read-only check after a dispatched click. Never clicks, never reschedules, never
     * touches session state. "Confirmed gone" requires that the target package's root was actually
     * read and evaluated; a missing/unreadable root never counts as success.
     */
    private fun handleVerification(data: VerificationData) {
        if (!enabled || destroyed) return
        val rules = rulesFor(data.packageName)
        val scan = gateway.scanRoot(rules.safeRegions)
        var rootMatches = false
        var extractionSucceeded = false
        var outcome: EvalOutcome? = null
        var tolerancePx = engineConfig.gestureTolerancePx
        if (scan is GatewayScan.Rooted) {
            rootMatches = scan.rootPackageName == data.packageName
            if (rootMatches) {
                tolerancePx = maxOf(
                    engineConfig.gestureTolerancePx,
                    (VerificationPolicy.LATE_VERIFY_TOLERANCE_DP * scan.screen.density).toInt()
                )
                when (val extraction = scan.extraction) {
                    is ExtractionResult.Failure -> extractionSucceeded = false
                    is ExtractionResult.Success -> {
                        extractionSucceeded = true
                        outcome = try {
                            ruleEngine.evaluate(data.packageName, extraction.snapshot, rules)
                        } catch (e: Exception) {
                            null
                        }
                        extraction.nodeRefs.clear()
                    }
                }
            } else {
                // Root belongs to another package: never evaluate it, but release transient refs.
                (scan.extraction as? ExtractionResult.Success)?.nodeRefs?.clear()
            }
        }
        val gone = VerificationPolicy.confirmedGone(
            rootPackageMatches = rootMatches,
            extractionSucceeded = extractionSucceeded,
            outcome = outcome,
            ruleId = data.ruleId,
            candidateType = data.candidateType,
            originalBounds = data.bounds,
            tolerancePx = tolerancePx
        )
        if (gone) {
            container.recordsRepository.enqueueUpdateResult(data.recordId, RecordResult.CLICK_VERIFIED_GONE)
            maybeShowToast(data.packageName, RecordResult.CLICK_VERIFIED_GONE, null)
        }
    }

    /**
     * Optional short system Toast (A). Only the app label (resolved via PackageManager for
     * whitelisted packages, falling back to the package name) and the outcome are shown; never
     * any screen text. Failures/no-match stay silent.
     */
    /**
     * Effective rules for one package: the static compiled pack extended with that app's
     * user-defined settings only — the per-app weak-label switch (allowWeakText = pack allows ||
     * app setting allows, never applied to any other package) and custom texts (weak literal
     * rules). Hard gates and the preview-confirmation requirement are unchanged.
     */
    private fun rulesFor(packageName: String): EffectiveRules {
        val base = container.ruleRepository.loaded.compiled.forPackage(packageName)
        val cfg = appConfigs[packageName]
        val withWeak = base.withUserWeakText(cfg?.allowWeakText == true)
        val customTexts = cfg?.customTexts.orEmpty()
        return if (customTexts.isEmpty()) withWeak else withWeak.withCustomTexts(customTexts)
    }

    private fun maybeShowToast(packageName: String, result: RecordResult, reasonCode: String?) {
        if (!skipToastEnabled) return
        val appName = if (packageName in whitelist) {
            runCatching { gateway.resolveAppLabel(packageName) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: packageName
        } else {
            packageName
        }
        val message = SkipToastPolicy.messageFor(result, reasonCode, appName) ?: return
        runCatching { feedbackNotifier.showToast(message) }
    }

    /**
     * Performs the single system BACK action for an accidental jump to [landingPackage]. Counts
     * toward the per-session action budget (at most once per session) and writes exactly one
     * record: JUMP_REVERTED on success (increments the source app's reverted counters), or
     * CLICK_FAILED when the system rejected the BACK action.
     */
    private fun handleAccidentalJump(session: ActiveSession, landingPackage: String, now: Long) {
        if (pendingGesture?.sessionId == session.id) pendingGesture = null
        if (!tracker.markJumpRevertAttempted(session.id, now)) {
            val ended = tracker.endSession(session.id, EndReason.TRANSIENT_FAILURE, now)
            clearSessionStateIfNoNewerSession(ended)
            return
        }
        cancelScan()
        engineHandler.removeMessages(MSG_TIMEOUT)
        pendingNearMiss = null
        lastObservation = null
        val performed = runCatching { gateway.performGlobalBack() }.getOrDefault(false)
        if (outcomeWritten.add(session.id)) {
            pruneOutcomeIds()
            if (performed) {
                writeRecord(
                    packageName = session.packageName,
                    result = RecordResult.JUMP_REVERTED,
                    targetPackage = landingPackage
                )
            } else {
                writeRecord(
                    packageName = session.packageName,
                    result = RecordResult.CLICK_FAILED,
                    reasonCode = ReasonCodes.CLICK_FAILED,
                    targetPackage = landingPackage
                )
            }
        }
        SafeLog.d("SkipCoordinator", if (performed) "accidental jump reverted" else "accidental jump back failed")
        val ended = tracker.endSession(session.id, EndReason.CLICK_ATTEMPTED, now)
        clearSessionStateIfNoNewerSession(ended)
    }

    private fun abortSession(session: ActiveSession, code: String, now: Long) {
        pendingNearMiss = null
        if (outcomeWritten.add(session.id)) {
            pruneOutcomeIds()
            writeRecord(
                packageName = session.packageName,
                result = RecordResult.SAFE_ABORT,
                reasonCode = code
            )
        }
        val ended = tracker.endSession(session.id, EndReason.SAFETY_ABORT, now)
        clearSessionStateIfNoNewerSession(ended)
    }

    private fun writeRecord(
        packageName: String,
        result: RecordResult,
        ruleId: String? = null,
        candidateType: String? = null,
        reasonCode: String? = null,
        region: String? = null,
        targetPackage: String? = null
    ): Long {
        val record = recordFactory.create(
            packageName = packageName,
            result = result,
            ruleId = ruleId,
            candidateType = candidateType,
            reasonCode = reasonCode,
            region = region,
            targetPackage = targetPackage
        )
        container.recordsRepository.enqueueAdd(record)
        return record.id
    }

    private fun writeClickOutcomeRecord(data: ClickOutcomeData, result: RecordResult, reason: String?): Long? {
        if (!outcomeWritten.add(data.sessionId)) return null
        pruneOutcomeIds()
        return writeRecord(
            packageName = data.packageName,
            result = result,
            ruleId = data.candidate.ruleId,
            candidateType = data.candidate.candidateType.name,
            reasonCode = reason
        )
    }

    private fun recordClickFailedIfNeeded(
        sessionId: Long,
        packageName: String,
        ruleId: String?,
        candidateType: CandidateType?,
        reasonCode: String
    ) {
        if (!outcomeWritten.add(sessionId)) return
        pruneOutcomeIds()
        writeRecord(
            packageName = packageName,
            result = RecordResult.CLICK_FAILED,
            ruleId = ruleId,
            candidateType = candidateType?.name,
            reasonCode = reasonCode
        )
    }

    private fun recordPreviewMatchIfNeeded(session: ActiveSession, candidate: ClickCandidate, reason: String): Boolean {
        if (!outcomeWritten.add(session.id)) return false
        pruneOutcomeIds()
        writeRecord(
            packageName = session.packageName,
            result = RecordResult.MATCH_ONLY,
            ruleId = candidate.ruleId,
            candidateType = candidate.candidateType.name,
            reasonCode = reason
        )
        return true
    }

    private fun recordNoMatchIfNeeded(sessionId: Long, packageName: String, code: String) {
        if (!outcomeWritten.add(sessionId)) return
        pruneOutcomeIds()
        writeRecord(
            packageName = packageName,
            result = RecordResult.NO_MATCH,
            reasonCode = code
        )
    }

    /**
     * Writes at most one NO_MATCH diagnostic record per session (via [outcomeWritten]) when a
     * skip-like candidate was rejected by a hard gate. Only the gate code, candidate type and
     * 3x3 grid cell are stored — never any screen text. Returns true when a record was written.
     */
    private fun recordNearMissDiagnosticIfNeeded(sessionId: Long, packageName: String, nearMiss: NearMiss?): Boolean {
        if (nearMiss == null) return false
        val code = nearMissReasonCode(nearMiss.gate) ?: return false
        if (!outcomeWritten.add(sessionId)) return false
        pruneOutcomeIds()
        writeRecord(
            packageName = packageName,
            result = RecordResult.NO_MATCH,
            candidateType = nearMiss.candidateType.name,
            reasonCode = code,
            region = nearMiss.region
        )
        return true
    }

    private fun nearMissReasonCode(gate: NearMissGate): String? = nearMissDiagnosticReasonCode(gate)

    private fun pruneOutcomeIds() {
        while (outcomeWritten.size > MAX_TRACKED_SESSIONS) {
            val first = outcomeWritten.first()
            outcomeWritten.remove(first)
        }
    }

    private fun scheduleScanAfterNoMatch(session: ActiveSession) {
        val backoff = scanBackoff.nextDelayMs()
        scheduleScan(maxOf(backoff, session.timing.scanThrottleMs))
    }

    private fun handleScreenOff() {
        val now = timeSource.nowMs()
        pendingArm.clear()
        engineHandler.removeMessages(MSG_PENDING_ARM)
        tracker.onScreenOff(now)?.let { handleTrackerEnded(it, now) }
    }

    private fun handleInterrupt() {
        val now = timeSource.nowMs()
        pendingArm.clear()
        engineHandler.removeMessages(MSG_PENDING_ARM)
        tracker.onInterrupt(now)?.let { handleTrackerEnded(it, now) }
    }

    private fun stopInternal() {
        if (destroyed) return
        destroyed = true
        engineHandler.removeCallbacksAndMessages(null)
        scanScheduled = false
        clickInFlight = false
        inFlightClick = null
        lastObservation = null
        pendingGesture = null
        pendingNearMiss = null
        pendingArm.clear()
        tracker.onServiceStopped(timeSource.nowMs())
    }

    private fun reasonCode(reason: AbortReason): String = when (reason) {
        AbortReason.ROOT_PACKAGE_MISMATCH -> ReasonCodes.ROOT_PACKAGE_MISMATCH
        AbortReason.TREE_INVALID -> ReasonCodes.TREE_INVALID
        AbortReason.SENSITIVE_PAGE_PASSWORD -> ReasonCodes.SENSITIVE_PAGE_PASSWORD
        AbortReason.SENSITIVE_PAGE_AUTH -> ReasonCodes.SENSITIVE_PAGE_AUTH
        AbortReason.ONLY_FULLSCREEN_CLICKABLE -> ReasonCodes.ONLY_FULLSCREEN_CLICKABLE
        AbortReason.UNCONFIRMED_CLICK_AREA -> ReasonCodes.UNCONFIRMED_CLICK_AREA
    }

    private companion object {
        const val MSG_WINDOW = 1
        const val MSG_CONTENT = 2
        const val MSG_SCAN = 3
        const val MSG_TIMEOUT = 4
        const val MSG_SETTINGS = 5
        const val MSG_CLICK_OUTCOME = 6
        const val MSG_VERIFY = 7
        const val MSG_SCREEN_OFF = 8
        const val MSG_INTERRUPT = 9
        const val MSG_STOP = 10
        const val MSG_PENDING_ARM = 11
        const val MSG_PACKAGE_CHANGED = 12
        const val MSG_CLICK_WATCHDOG = 13

        const val TIMEOUT_MARGIN_MS = 5L
        const val MAX_TRACKED_SESSIONS = 32

        /** Session end reasons that may persist one near-miss diagnostic when nothing else was recorded. */
        val DIAGNOSTIC_END_REASONS = setOf(
            EndReason.TIMEOUT,
            EndReason.MAX_SCANS_REACHED,
            EndReason.LEFT_FOREGROUND,
            EndReason.SCREEN_OFF
        )
    }
}
