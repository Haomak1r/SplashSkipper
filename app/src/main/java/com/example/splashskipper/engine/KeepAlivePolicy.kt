package com.example.splashskipper.engine

/**
 * Pure decision for the optional foreground keep-alive service.
 *
 * The accessibility service itself is re-bound by the system after boot and restarted when the
 * process is killed; the foreground service only raises process priority on aggressive OEM ROMs.
 * It runs only when consent is accepted, the master switch is on, the in-app keep-alive
 * notification toggle is on, and the accessibility service is connected.
 */
object KeepAlivePolicy {
    fun shouldRun(
        consentAccepted: Boolean,
        masterEnabled: Boolean,
        notificationEnabled: Boolean,
        connected: Boolean
    ): Boolean = consentAccepted && masterEnabled && notificationEnabled && connected

    fun flagsEnabled(
        consentAccepted: Boolean,
        masterEnabled: Boolean,
        notificationEnabled: Boolean
    ): Boolean = consentAccepted && masterEnabled && notificationEnabled

    /**
     * At boot the accessibility service may not be connected yet (it reconnects asynchronously),
     * so boot only requires the system to list it as enabled.
     */
    fun shouldStartAtBoot(
        consentAccepted: Boolean,
        masterEnabled: Boolean,
        notificationEnabled: Boolean,
        accessibilityEnabled: Boolean
    ): Boolean = consentAccepted && masterEnabled && notificationEnabled && accessibilityEnabled

    /** Permission for background FGS start on Android 12+: swallow and do not retry on failure. */
    fun shouldRestartOnTaskRemoved(
        consentAccepted: Boolean,
        masterEnabled: Boolean,
        notificationEnabled: Boolean
    ): Boolean = flagsEnabled(consentAccepted, masterEnabled, notificationEnabled)
}

enum class BootAction {
    NONE,
    START_KEEP_ALIVE,
    NOTIFY_NOT_RUNNING
}

/** Pure boot-receiver decision: start FGS, show the "清屏未运行，点此重新开启" notice, or do nothing. */
object BootReceiverPolicy {
    fun decide(
        consentAccepted: Boolean,
        masterEnabled: Boolean,
        notificationEnabled: Boolean,
        accessibilityEnabled: Boolean,
        notificationsGranted: Boolean
    ): BootAction = when {
        !consentAccepted || !masterEnabled || !notificationEnabled -> BootAction.NONE
        accessibilityEnabled -> BootAction.START_KEEP_ALIVE
        notificationsGranted -> BootAction.NOTIFY_NOT_RUNNING
        else -> BootAction.NONE
    }
}

/**
 * Throttles keep-alive notification text updates to at most once per [minIntervalMs] (>= 1s).
 */
class NotificationUpdateThrottle(private val minIntervalMs: Long = 1_000L) {
    init {
        require(minIntervalMs >= 1_000L) { "notification throttle must be >= 1000ms" }
    }

    private var lastUpdateAtMs: Long? = null

    fun shouldUpdate(nowMs: Long): Boolean {
        val last = lastUpdateAtMs
        if (last != null && nowMs - last < minIntervalMs) return false
        lastUpdateAtMs = nowMs
        return true
    }
}
