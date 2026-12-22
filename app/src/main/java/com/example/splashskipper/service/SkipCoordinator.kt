package com.example.splashskipper.service

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.data.SkipRecord
import com.example.splashskipper.di.AppContainer
import com.example.splashskipper.diagnostics.SafeLog
import com.example.splashskipper.engine.AbortReason
import com.example.splashskipper.engine.ActionGate
import com.example.splashskipper.engine.ActionGatePolicy
import com.example.splashskipper.engine.ActiveSession
import com.example.splashskipper.engine.CandidateType
import com.example.splashskipper.engine.ClickCandidate
import com.example.splashskipper.engine.ClickOutlet
import com.example.splashskipper.engine.EffectiveRules
import com.example.splashskipper.engine.EndReason
import com.example.splashskipper.engine.EngineConfig
import com.example.splashskipper.engine.EvalOutcome
import com.example.splashskipper.engine.IntRect
import com.example.splashskipper.engine.NoMatchReason
import com.example.splashskipper.engine.RuleEngine
import com.example.splashskipper.engine.ScanDenyReason
import com.example.splashskipper.engine.ScanPermit
import com.example.splashskipper.engine.ScreenInfo
import com.example.splashskipper.engine.SessionTracker
import com.example.splashskipper.engine.SessionTiming
import com.example.splashskipper.engine.TimeSource
import com.example.splashskipper.engine.TrackerEvent
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * Single-threaded actor that wires the AccessibilityService to the pure SessionTracker and
 * RuleEngine. All tracker / extraction / evaluation work runs on one background HandlerThread;
 * only event intake (onAccessibilityEvent) and actual click dispatch touch the main thread.
 *
 * No AccessibilityNodeInfo / window / Activity is stored across scans: node references live only
 * inside one scan and are cleared as soon as the candidate is rejected, clicked, or previewed.
 */
class SkipCoordinator(
    private val service: SkipAccessibilityService,
    private val container: AppContainer,
    private val timeSource: TimeSource = TimeSource { SystemClock.uptimeMillis() }
) {
    private data class WindowEventData(val packageName: String, val className: String?)
    private data class ClickOutcomeData(
        val sessionId: Long,
        val packageName: String,
        val candidate: ClickCandidate,
        val outcome: ClickOutcome
    )
    private data class VerificationData(
        val sequence: Long,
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

    private val engineThread = HandlerThread("SplashSkipEngine").apply { start() }
    private val engineHandler: Handler
    private val mainHandler = Handler(Looper.getMainLooper())

    private val tracker = SessionTracker(SessionTiming(), enabled = false)
    private val extractor = NodeExtractor()
    private val clickExecutor = ClickExecutor(service, mainHandler)
    private val ruleEngine = RuleEngine()
    private val engineConfig = EngineConfig()
    private val stopRequested = AtomicBoolean(false)

    // ---- engine-thread-only state ----
    @Volatile
    private var destroyed = false
    private var enabled = false
    private var consentAccepted = false
    private var whitelist: Set<String> = emptySet()
    private var appConfigs: Map<String, AppConfig> = emptyMap()
    private var scanScheduled = false
    private var scanScheduledAtMs = 0L
    private var clickInFlight = false
    private var lastObservation: CandidateObservation? = null
    private var verificationSeq = 0L
    private val outcomeWritten = LinkedHashSet<Long>()

    init {
        engineHandler = Handler(engineThread.looper) { msg ->
            handleMessage(msg)
            true
        }
    }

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

        if (newEnabled != wasEnabled) {
            enabled = newEnabled
            if (!newEnabled) {
                cancelScan()
                cancelVerify()
                engineHandler.removeMessages(MSG_TIMEOUT)
                tracker.updateWhitelist(newWhitelist, now)?.let { handleTrackerEnded(it, now) }
                tracker.setEnabled(false, now)?.let { handleTrackerEnded(it, now) }
                whitelist = newWhitelist
                lastObservation = null
                SafeLog.d("SkipCoordinator", "engine disabled")
            } else {
                whitelist = newWhitelist
                tracker.updateWhitelist(newWhitelist, now)?.let { handleTrackerEnded(it, now) }
                tracker.setEnabled(true, now)
                // Do not arm for an app that is already in the foreground when the engine starts.
                val currentRootPkg = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()
                tracker.primeForeground(currentRootPkg)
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
        val packages: Array<String> =
            if (enabled && consentAccepted && whitelist.isNotEmpty()) {
                whitelist.toTypedArray()
            } else {
                arrayOf("${service.packageName}.__no_target__")
            }
        service.updateEventPackages(packages)
    }

    private fun handleWindowEvent(data: WindowEventData) {
        if (!enabled || !consentAccepted) return
        if (data.packageName !in whitelist) return // event entry re-check, even with packageNames set
        val now = timeSource.nowMs()
        val root = runCatching { service.rootInActiveWindow }.getOrNull()
        val rootPkg = root?.packageName?.toString()
        if (rootPkg != data.packageName) return // rootInActiveWindow must belong to the target package
        val rules = container.ruleRepository.loaded.compiled.forPackage(data.packageName)
        val event = tracker.onWindowStateChanged(
            packageName = data.packageName,
            activityClass = data.className,
            rootPackageName = rootPkg,
            now = now,
            timing = rules.timing()
        )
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
        if (pkg !in whitelist) return
        if (clickInFlight) return
        if (!tracker.onContentChanged(pkg, null, timeSource.nowMs())) return
        scheduleScan(0L)
    }

    private fun handleSessionStarted(started: TrackerEvent.Started) {
        cancelScan()
        cancelVerify()
        engineHandler.removeMessages(MSG_TIMEOUT)
        lastObservation = null
        val timeoutMsg = engineHandler.obtainMessage(MSG_TIMEOUT, started.sessionId)
        engineHandler.sendMessageAtTime(timeoutMsg, started.deadlineAtMs + TIMEOUT_MARGIN_MS)
        SafeLog.d("SkipCoordinator", "session started")
        scheduleScan(0L)
    }

    private fun handleTrackerEnded(ended: TrackerEvent.Ended, now: Long) {
        cancelScan()
        cancelVerify()
        engineHandler.removeMessages(MSG_TIMEOUT)
        lastObservation = null
        val code = when (ended.reason) {
            EndReason.TIMEOUT -> ReasonCodes.WINDOW_EXPIRED
            EndReason.MAX_SCANS_REACHED -> ReasonCodes.MAX_SCANS_REACHED
            EndReason.LEFT_FOREGROUND -> ReasonCodes.LEFT_FOREGROUND
            EndReason.SCREEN_OFF -> ReasonCodes.SCREEN_OFF
            else -> null // click/preview/safety outcomes are recorded explicitly; user stops are not recorded
        }
        if (code != null) recordNoMatchIfNeeded(ended.sessionId, ended.packageName, code, now)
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

    private fun cancelVerify() {
        engineHandler.removeMessages(MSG_VERIFY)
    }

    private fun handleScan() {
        scanScheduled = false
        if (destroyed || !enabled) return
        val active = tracker.activeSession() ?: return
        if (clickInFlight) return
        val now = timeSource.nowMs()
        when (val permit = tracker.tryAcquireScan(active.id, now)) {
            is ScanPermit.Granted -> performScan(active)
            is ScanPermit.Denied -> when (permit.reason) {
                ScanDenyReason.THROTTLED -> scheduleScan(permit.retryAfterMs.coerceAtLeast(1L))
                ScanDenyReason.EXPIRED -> {
                    engineHandler.removeMessages(MSG_TIMEOUT)
                    recordNoMatchIfNeeded(active.id, active.packageName, ReasonCodes.WINDOW_EXPIRED, now)
                }
                ScanDenyReason.MAX_SCANS_REACHED -> {
                    engineHandler.removeMessages(MSG_TIMEOUT)
                    recordNoMatchIfNeeded(active.id, active.packageName, ReasonCodes.MAX_SCANS_REACHED, now)
                }
                else -> Unit
            }
        }
    }

    private fun performScan(session: ActiveSession) {
        val now = timeSource.nowMs()
        val root: AccessibilityNodeInfo? = runCatching { service.rootInActiveWindow }.getOrNull()
        if (root == null) {
            abortSession(session, ReasonCodes.ROOT_UNAVAILABLE, now)
            return
        }
        val rootPkg = root.packageName?.toString()
        if (rootPkg != session.packageName) {
            abortSession(session, ReasonCodes.ROOT_PACKAGE_MISMATCH, now)
            return
        }
        val screen = ScreenMetrics.current(service)
        val extraction = extractor.extract(root, screen)
        if (extraction is ExtractionResult.Failure) {
            SafeLog.d("SkipCoordinator", "extraction failed code=${extraction.reason}")
            abortSession(session, extraction.reason, now)
            return
        }
        val success = extraction as ExtractionResult.Success
        val rules = container.ruleRepository.loaded.compiled.forPackage(session.packageName)
        val outcome: EvalOutcome = try {
            ruleEngine.evaluate(session.packageName, success.snapshot, rules)
        } catch (e: Exception) {
            EvalOutcome.Abort(AbortReason.TREE_INVALID)
        }
        when (outcome) {
            is EvalOutcome.Abort -> {
                success.nodeRefs.clear()
                abortSession(session, reasonCode(outcome.reason), now)
            }
            is EvalOutcome.NoMatch -> {
                success.nodeRefs.clear()
                lastObservation = null
                when (outcome.reason) {
                    NoMatchReason.NO_CANDIDATE -> scheduleNextScan(session)
                    NoMatchReason.AMBIGUOUS_TARGETS -> {
                        // Multiple equal-score candidates: never pick arbitrarily. End this session safely.
                        recordNoMatchIfNeeded(session.id, session.packageName, ReasonCodes.AMBIGUOUS_TARGETS, now)
                        tracker.endSession(session.id, EndReason.SAFETY_ABORT, now)
                        cancelPendingSessionMessages()
                    }
                }
            }
            is EvalOutcome.ClickCandidateFound -> handleCandidate(
                session = session,
                candidate = outcome.candidate,
                refs = success.nodeRefs,
                rules = rules,
                screen = screen,
                now = now
            )
        }
    }

    private fun handleCandidate(
        session: ActiveSession,
        candidate: ClickCandidate,
        refs: ArrayList<AccessibilityNodeInfo>,
        rules: EffectiveRules,
        screen: ScreenInfo,
        now: Long
    ) {
        val appCfg = appConfigs[session.packageName] ?: AppConfig()
        val gate = ActionGatePolicy.decide(
            selected = appCfg.selected,
            autoClick = appCfg.autoClick,
            everMatchedInPreview = appCfg.everMatchedInPreview,
            candidateIsWeak = candidate.isWeak
        )
        if (gate == ActionGate.NOT_SELECTED) {
            refs.clear()
            tracker.endSession(session.id, EndReason.WHITELIST_REMOVED, now)
            cancelPendingSessionMessages()
            return
        }

        val previous = lastObservation
        val stable = previous != null &&
            previous.ruleId == candidate.ruleId &&
            previous.candidateType == candidate.candidateType &&
            nearlyEquals(previous.bounds, candidate.bounds, engineConfig.gestureTolerancePx)
        lastObservation = CandidateObservation(candidate.ruleId, candidate.candidateType, candidate.bounds)

        // Preview mode never clicks. Weak labels additionally require one preview match first.
        if (gate != ActionGate.AUTO_CLICK) {
            refs.clear()
            val reason = if (gate == ActionGate.WEAK_NEEDS_PREVIEW) {
                ReasonCodes.WEAK_RULE_NEEDS_PREVIEW
            } else {
                ReasonCodes.PREVIEW_MODE
            }
            recordPreviewMatchIfNeeded(session, candidate, reason, now)
            // Only a weak-rule preview match unlocks weak auto clicks later (strong rules do not need it).
            if (candidate.isWeak && !appCfg.everMatchedInPreview) {
                appConfigs = appConfigs + (session.packageName to appCfg.copy(everMatchedInPreview = true))
                container.settingsRepository.enqueueMarkPreviewMatched(session.packageName)
            }
            tracker.endSession(session.id, EndReason.PREVIEW_MATCHED, now)
            cancelPendingSessionMessages()
            lastObservation = null
            return
        }

        // Gesture needs two consecutive scans with the same candidate and stable bounds.
        if (candidate.outlet is ClickOutlet.Gesture && !stable) {
            refs.clear()
            scheduleNextScan(session)
            return
        }
        if (clickInFlight) {
            refs.clear()
            return
        }
        if (!tracker.markClickAttempted(session.id, now)) {
            refs.clear()
            return
        }
        clickInFlight = true
        cancelPendingSessionMessages()

        val request = ClickRequest(
            sessionId = session.id,
            packageName = session.packageName,
            candidate = candidate,
            nodeRefs = refs,
            screen = screen,
            safeRegion = rules.safeRegion,
            allowGestureFallback = engineConfig.allowGestureFallback,
            gestureStable = stable
        )
        clickExecutor.execute(request) { outcome ->
            val data = ClickOutcomeData(session.id, session.packageName, candidate, outcome)
            engineHandler.obtainMessage(MSG_CLICK_OUTCOME, data).sendToTarget()
        }
    }

    private fun handleClickOutcome(data: ClickOutcomeData) {
        clickInFlight = false
        if (destroyed) return
        val now = timeSource.nowMs()
        val result = if (data.outcome.dispatched) RecordResult.CLICK_DISPATCHED else RecordResult.CLICK_FAILED
        val reason = if (data.outcome.dispatched) null else (data.outcome.failureReason ?: ReasonCodes.CLICK_FAILED)
        var addedRecordId: Long? = null
        if (outcomeWritten.add(data.sessionId)) {
            pruneOutcomeIds()
            val id = container.recordsRepository.nextRecordId()
            addedRecordId = id
            container.recordsRepository.enqueueAdd(
                SkipRecord(
                    id = id,
                    timestampMs = now,
                    packageName = data.packageName,
                    result = result,
                    ruleId = data.candidate.ruleId,
                    candidateType = data.candidate.candidateType.name,
                    reasonCode = reason
                )
            )
        }
        tracker.endSession(data.sessionId, EndReason.CLICK_ATTEMPTED, now)
        cancelPendingSessionMessages()
        lastObservation = null
        val recordId = addedRecordId
        if (data.outcome.dispatched && recordId != null && enabled && !destroyed) {
            scheduleVerification(data.packageName, recordId, data.candidate)
        }
    }

    private fun scheduleVerification(packageName: String, recordId: Long, candidate: ClickCandidate) {
        cancelVerify()
        val data = VerificationData(
            sequence = ++verificationSeq,
            packageName = packageName,
            recordId = recordId,
            ruleId = candidate.ruleId,
            candidateType = candidate.candidateType,
            bounds = candidate.bounds
        )
        engineHandler.sendMessageDelayed(engineHandler.obtainMessage(MSG_VERIFY, data), VERIFY_DELAY_MS)
    }

    /** One bounded read-only check after a dispatched click. Never clicks, never reschedules. */
    private fun handleVerification(data: VerificationData) {
        if (!enabled) return
        val root = runCatching { service.rootInActiveWindow }.getOrNull()
        val rootPkg = root?.packageName?.toString()
        val gone: Boolean = if (root == null || rootPkg != data.packageName) {
            true // target window is gone (e.g., splash Activity finished)
        } else {
            val screen = ScreenMetrics.current(service)
            when (val extraction = extractor.extract(root, screen)) {
                is ExtractionResult.Failure -> false
                is ExtractionResult.Success -> {
                    val rules = container.ruleRepository.loaded.compiled.forPackage(data.packageName)
                    val outcome = try {
                        ruleEngine.evaluate(data.packageName, extraction.snapshot, rules)
                    } catch (e: Exception) {
                        null
                    }
                    extraction.nodeRefs.clear()
                    val tolerance = max(engineConfig.gestureTolerancePx, (VERIFY_TOLERANCE_DP * screen.density).toInt())
                    when (outcome) {
                        is EvalOutcome.NoMatch -> outcome.reason == NoMatchReason.NO_CANDIDATE
                        is EvalOutcome.ClickCandidateFound -> {
                            val c = outcome.candidate
                            !(c.ruleId == data.ruleId &&
                                c.candidateType == data.candidateType &&
                                nearlyEquals(c.bounds, data.bounds, tolerance))
                        }
                        is EvalOutcome.Abort -> outcome.reason == AbortReason.ROOT_PACKAGE_MISMATCH
                        null -> false
                    }
                }
            }
        }
        if (gone) {
            container.recordsRepository.enqueueUpdateResult(data.recordId, RecordResult.CLICK_VERIFIED_GONE)
        }
    }

    private fun abortSession(session: ActiveSession, code: String, now: Long) {
        if (outcomeWritten.add(session.id)) {
            pruneOutcomeIds()
            val id = container.recordsRepository.nextRecordId()
            container.recordsRepository.enqueueAdd(
                SkipRecord(
                    id = id,
                    timestampMs = now,
                    packageName = session.packageName,
                    result = RecordResult.SAFE_ABORT,
                    ruleId = null,
                    candidateType = null,
                    reasonCode = code
                )
            )
        }
        tracker.endSession(session.id, EndReason.SAFETY_ABORT, now)
        cancelPendingSessionMessages()
        lastObservation = null
    }

    private fun recordPreviewMatchIfNeeded(session: ActiveSession, candidate: ClickCandidate, reason: String, now: Long) {
        if (!outcomeWritten.add(session.id)) return
        pruneOutcomeIds()
        val id = container.recordsRepository.nextRecordId()
        container.recordsRepository.enqueueAdd(
            SkipRecord(
                id = id,
                timestampMs = now,
                packageName = session.packageName,
                result = RecordResult.MATCH_ONLY,
                ruleId = candidate.ruleId,
                candidateType = candidate.candidateType.name,
                reasonCode = reason
            )
        )
    }

    private fun recordNoMatchIfNeeded(sessionId: Long, packageName: String, code: String, now: Long) {
        if (!outcomeWritten.add(sessionId)) return
        pruneOutcomeIds()
        val id = container.recordsRepository.nextRecordId()
        container.recordsRepository.enqueueAdd(
            SkipRecord(
                id = id,
                timestampMs = now,
                packageName = packageName,
                result = RecordResult.NO_MATCH,
                ruleId = null,
                candidateType = null,
                reasonCode = code
            )
        )
    }

    private fun pruneOutcomeIds() {
        while (outcomeWritten.size > MAX_TRACKED_SESSIONS) {
            val first = outcomeWritten.first()
            outcomeWritten.remove(first)
        }
    }

    private fun cancelPendingSessionMessages() {
        cancelScan()
        engineHandler.removeMessages(MSG_TIMEOUT)
    }

    private fun scheduleNextScan(session: ActiveSession) {
        scheduleScan(session.timing.scanThrottleMs.coerceAtLeast(1L))
    }

    private fun handleScreenOff() {
        if (!enabled) {
            tracker.onScreenOff(timeSource.nowMs())
            return
        }
        val now = timeSource.nowMs()
        cancelPendingSessionMessages()
        cancelVerify()
        lastObservation = null
        tracker.onScreenOff(now)?.let { handleTrackerEnded(it, now) }
    }

    private fun handleInterrupt() {
        val now = timeSource.nowMs()
        cancelPendingSessionMessages()
        cancelVerify()
        lastObservation = null
        tracker.onInterrupt(now)?.let { handleTrackerEnded(it, now) }
    }

    private fun stopInternal() {
        if (destroyed) return
        destroyed = true
        engineHandler.removeCallbacksAndMessages(null)
        scanScheduled = false
        clickInFlight = false
        lastObservation = null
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

    private fun nearlyEquals(a: IntRect, b: IntRect, tolerancePx: Int): Boolean =
        kotlin.math.abs(a.left - b.left) <= tolerancePx &&
            kotlin.math.abs(a.top - b.top) <= tolerancePx &&
            kotlin.math.abs(a.right - b.right) <= tolerancePx &&
            kotlin.math.abs(a.bottom - b.bottom) <= tolerancePx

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

        const val TIMEOUT_MARGIN_MS = 5L
        const val VERIFY_DELAY_MS = 600L
        const val VERIFY_TOLERANCE_DP = 8.0
        const val MAX_TRACKED_SESSIONS = 32
    }
}
