package com.example.splashskipper.engine

/**
 * Pure Kotlin launch-session state machine.
 *
 * Design notes / limitations (important):
 * - The service receives events only for packages listed in AccessibilityServiceInfo.packageNames
 *   (the user whitelist). Transitions through non-whitelisted apps (launcher, other apps) are
 *   invisible to us. Therefore, after a session for package P ends, further window-state events
 *   from P are treated as internal Activity switches and do NOT re-arm a session. A session for P
 *   re-arms only when:
 *     1. another whitelisted package becomes foreground, or
 *     2. the screen was turned off and the user came back (onScreenOff), or
 *     3. the service/master switch was restarted and the app is entered from a non-whitelisted
 *        foreground (lastForegroundPackage is primed to the current foreground on enable).
 *   This is deliberately conservative: in ambiguous cases we prefer missing a skip over clicking
 *   outside the launch window.
 * - We never claim to classify cold vs warm launches perfectly; an app entering the foreground
 *   when lastForegroundPackage differs (or after background reset) always gets the full launch
 *   window. Time source is injected for tests.
 */
fun interface TimeSource {
    fun nowMs(): Long
}

/**
 * All values are calibratable initial values. cooldownMs is clamped to at least
 * [SessionTracker.MIN_CLICK_COOLDOWN_MS] (the "click cooldown >= 5000 ms" requirement).
 */
data class SessionTiming(
    val launchWindowMs: Long = 7000L,
    val scanThrottleMs: Long = 150L,
    val maxScans: Int = 45,
    val cooldownMs: Long = 5000L
) {
    init {
        require(launchWindowMs > 0) { "launchWindowMs must be > 0" }
        require(scanThrottleMs >= 0) { "scanThrottleMs must be >= 0" }
        require(maxScans >= 1) { "maxScans must be >= 1" }
        require(cooldownMs >= 0) { "cooldownMs must be >= 0" }
    }
}

enum class EndReason {
    TIMEOUT,
    MAX_SCANS_REACHED,
    LEFT_FOREGROUND,
    CLICK_ATTEMPTED,
    PREVIEW_MATCHED,
    SAFETY_ABORT,
    WHITELIST_REMOVED,
    DISABLED,
    SERVICE_STOPPED,
    SCREEN_OFF,
    INTERRUPTED
}

enum class ScanDenyReason {
    DISABLED,
    NO_ACTIVE_SESSION,
    SESSION_MISMATCH,
    EXPIRED,
    MAX_SCANS_REACHED,
    THROTTLED,
    CLICK_ALREADY_ATTEMPTED
}

data class ActiveSession(
    val id: Long,
    val packageName: String,
    val activityClass: String?,
    val startedAtMs: Long,
    val deadlineAtMs: Long,
    val timing: SessionTiming,
    var scans: Int = 0,
    var lastScanAtMs: Long = Long.MIN_VALUE,
    var clickAttempted: Boolean = false
)

sealed interface TrackerEvent {
    data class Started(
        val sessionId: Long,
        val packageName: String,
        val deadlineAtMs: Long
    ) : TrackerEvent

    data class Ended(
        val sessionId: Long,
        val packageName: String,
        val reason: EndReason
    ) : TrackerEvent

    data class EndedAndStarted(
        val ended: Ended,
        val started: Started
    ) : TrackerEvent

    data object None : TrackerEvent
}

sealed interface ScanPermit {
    data class Granted(
        val sessionId: Long,
        val packageName: String,
        val scanNumber: Int,
        val isFirstScan: Boolean
    ) : ScanPermit

    data class Denied(
        val reason: ScanDenyReason,
        val retryAfterMs: Long = 0L
    ) : ScanPermit
}

class SessionTracker(
    private val defaultTiming: SessionTiming = SessionTiming(),
    enabled: Boolean = true
) {
    private var enabled: Boolean = enabled
    private val whitelist = LinkedHashSet<String>()
    private val cooldownUntilMs = HashMap<String, Long>()
    private var session: ActiveSession? = null
    private var nextSessionId = 1L
    private var lastForegroundPackage: String? = null
    private var rearmAfterBackground = false

    fun isEnabled(): Boolean = enabled

    fun activeSession(): ActiveSession? = session

    fun whitelistSnapshot(): Set<String> = whitelist.toSet()

    fun updateWhitelist(newWhitelist: Set<String>, now: Long): TrackerEvent.Ended? {
        val removed = whitelist.filter { it !in newWhitelist }
        whitelist.clear()
        whitelist.addAll(newWhitelist)
        for (pkg in removed) cooldownUntilMs.remove(pkg)
        if (lastForegroundPackage in removed) lastForegroundPackage = null
        val active = session
        if (active != null && active.packageName !in whitelist) {
            val ended = endActiveLocked(active, EndReason.WHITELIST_REMOVED, now)
            cooldownUntilMs.remove(active.packageName)
            return ended
        }
        return null
    }

    fun setEnabled(newEnabled: Boolean, now: Long): TrackerEvent.Ended? {
        if (enabled == newEnabled) return null
        enabled = newEnabled
        if (!newEnabled) {
            lastForegroundPackage = null
            rearmAfterBackground = false
            val active = session
            return if (active != null) endActiveLocked(active, EndReason.DISABLED, now) else null
        }
        return null
    }

    /**
     * Sets the foreground baseline without arming a session. Called after service connect or when
     * the engine is enabled, so an app that is already open does not get a session until the user
     * genuinely leaves and comes back.
     */
    fun primeForeground(packageName: String?) {
        if (packageName != null && packageName in whitelist) {
            lastForegroundPackage = packageName
            rearmAfterBackground = false
        }
    }

    fun onWindowStateChanged(
        packageName: String,
        activityClass: String?,
        rootPackageName: String?,
        now: Long,
        timing: SessionTiming = defaultTiming
    ): TrackerEvent {
        if (!enabled) return TrackerEvent.None
        if (packageName !in whitelist) return TrackerEvent.None
        // rootInActiveWindow must belong to the target package.
        if (rootPackageName != packageName) return TrackerEvent.None

        val active = session
        if (active != null) {
            if (active.packageName == packageName) {
                // Internal Activity switch: do not restart, do not extend the window.
                return TrackerEvent.None
            }
            val ended = endActiveLocked(active, EndReason.LEFT_FOREGROUND, now)
            lastForegroundPackage = packageName
            rearmAfterBackground = false
            if (isInCooldown(packageName, now)) return ended
            val started = startSessionLocked(packageName, activityClass, now, timing)
            return TrackerEvent.EndedAndStarted(ended, started)
        }

        val sameForeground = lastForegroundPackage == packageName && !rearmAfterBackground
        lastForegroundPackage = packageName
        rearmAfterBackground = false
        if (sameForeground) return TrackerEvent.None
        if (isInCooldown(packageName, now)) return TrackerEvent.None
        return startSessionLocked(packageName, activityClass, now, timing)
    }

    /**
     * Content-changed events only ask the coordinator to consider a scan; throttling and scan
     * counting happen in [tryAcquireScan].
     */
    fun onContentChanged(packageName: String, rootPackageName: String?, now: Long): Boolean {
        if (!enabled) return false
        if (packageName !in whitelist) return false
        val active = session ?: return false
        if (active.packageName != packageName) return false
        if (rootPackageName != null && rootPackageName != packageName) return false
        if (active.clickAttempted) return false
        if (now >= active.deadlineAtMs) return false
        return true
    }

    fun tryAcquireScan(sessionId: Long, now: Long): ScanPermit {
        if (!enabled) return ScanPermit.Denied(ScanDenyReason.DISABLED)
        val active = session ?: return ScanPermit.Denied(ScanDenyReason.NO_ACTIVE_SESSION)
        if (active.id != sessionId) return ScanPermit.Denied(ScanDenyReason.SESSION_MISMATCH)
        if (now >= active.deadlineAtMs) {
            endActiveLocked(active, EndReason.TIMEOUT, now)
            return ScanPermit.Denied(ScanDenyReason.EXPIRED)
        }
        if (active.clickAttempted) return ScanPermit.Denied(ScanDenyReason.CLICK_ALREADY_ATTEMPTED)
        if (active.scans >= active.timing.maxScans) {
            endActiveLocked(active, EndReason.MAX_SCANS_REACHED, now)
            return ScanPermit.Denied(ScanDenyReason.MAX_SCANS_REACHED)
        }
        if (active.scans > 0) {
            val throttle = active.timing.scanThrottleMs
            if (now < active.lastScanAtMs) {
                // Out-of-order / non-monotonic timestamp: behave as throttled instead of crashing.
                return ScanPermit.Denied(ScanDenyReason.THROTTLED, retryAfterMs = throttle)
            }
            val elapsed = now - active.lastScanAtMs
            if (elapsed < throttle) {
                return ScanPermit.Denied(ScanDenyReason.THROTTLED, retryAfterMs = throttle - elapsed)
            }
        }
        active.scans += 1
        active.lastScanAtMs = now
        return ScanPermit.Granted(
            sessionId = active.id,
            packageName = active.packageName,
            scanNumber = active.scans,
            isFirstScan = active.scans == 1
        )
    }

    /** Marks the single click attempt for this session. Returns false if not allowed. */
    fun markClickAttempted(sessionId: Long, now: Long): Boolean {
        if (!enabled) return false
        val active = session ?: return false
        if (active.id != sessionId || active.clickAttempted) return false
        if (now >= active.deadlineAtMs) {
            endActiveLocked(active, EndReason.TIMEOUT, now)
            return false
        }
        active.clickAttempted = true
        return true
    }

    fun endSession(sessionId: Long, reason: EndReason, now: Long): TrackerEvent.Ended? {
        val active = session ?: return null
        if (active.id != sessionId) return null
        return endActiveLocked(active, reason, now)
    }

    /** Called by the session timeout runnable. Returns Ended only when the window has elapsed. */
    fun onTimer(sessionId: Long, now: Long): TrackerEvent.Ended? {
        val active = session ?: return null
        if (active.id != sessionId) return null
        if (now < active.deadlineAtMs) return null
        return endActiveLocked(active, EndReason.TIMEOUT, now)
    }

    /**
     * Screen off is a reliable "the user left the app" signal. It ends any active session and lets
     * the next foreground window event arm a new session even for the same package.
     */
    fun onScreenOff(now: Long): TrackerEvent.Ended? {
        rearmAfterBackground = true
        val active = session ?: return null
        return endActiveLocked(active, EndReason.SCREEN_OFF, now)
    }

    fun onInterrupt(now: Long): TrackerEvent.Ended? {
        val active = session ?: return null
        return endActiveLocked(active, EndReason.INTERRUPTED, now)
    }

    fun onServiceStopped(now: Long): TrackerEvent.Ended? {
        val active = session
        val ended = if (active != null) endActiveLocked(active, EndReason.SERVICE_STOPPED, now) else null
        session = null
        lastForegroundPackage = null
        rearmAfterBackground = false
        cooldownUntilMs.clear()
        return ended
    }

    /** Test/diagnostic helper: remaining cooldown for a package at [now]. */
    fun cooldownRemainingMs(packageName: String, now: Long): Long {
        val until = cooldownUntilMs[packageName] ?: return 0L
        return (until - now).coerceAtLeast(0L)
    }

    private fun isInCooldown(packageName: String, now: Long): Boolean {
        val until = cooldownUntilMs[packageName] ?: return false
        return now < until
    }

    private fun startSessionLocked(
        packageName: String,
        activityClass: String?,
        now: Long,
        timing: SessionTiming
    ): TrackerEvent.Started {
        val id = nextSessionId++
        val deadline = now + timing.launchWindowMs
        session = ActiveSession(
            id = id,
            packageName = packageName,
            activityClass = activityClass,
            startedAtMs = now,
            deadlineAtMs = deadline,
            timing = timing
        )
        return TrackerEvent.Started(id, packageName, deadline)
    }

    private fun endActiveLocked(active: ActiveSession, reason: EndReason, now: Long): TrackerEvent.Ended {
        if (session === active) session = null
        val cooldown = maxOf(active.timing.cooldownMs, MIN_CLICK_COOLDOWN_MS)
        val until = now + cooldown
        val existing = cooldownUntilMs[active.packageName]
        if (existing == null || until > existing) {
            cooldownUntilMs[active.packageName] = until
        }
        return TrackerEvent.Ended(active.id, active.packageName, reason)
    }

    companion object {
        /** Click / post-session cooldown lower bound (initial value, calibratable). */
        const val MIN_CLICK_COOLDOWN_MS = 5000L
    }
}
