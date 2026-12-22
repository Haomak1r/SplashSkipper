package com.example.splashskipper.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.example.splashskipper.SplashSkipperApplication
import com.example.splashskipper.diagnostics.SafeLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Accessibility service entry point.
 *
 * Responsibilities kept deliberately thin:
 * - lifecycle callbacks and registration of ServiceRuntime;
 * - forwarding events and settings to [SkipCoordinator] (cheap, non-blocking);
 * - dynamically updating AccessibilityServiceInfo.packageNames from the whitelist;
 * - cancelling all pending work on interrupt / unbind / destroy.
 *
 * XML config (res/xml/accessibility_service_config.xml) declares:
 * typeWindowStateChanged|typeWindowContentChanged, canRetrieveWindowContent, canPerformGestures,
 * flagReportViewIds, flagIncludeNotImportantViews. No screenshot capability, no overlay, no
 * device admin, no usage stats, no extra permissions.
 */
class SkipAccessibilityService : AccessibilityService() {

    private var coordinator: SkipCoordinator? = null
    private var collectJob: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var screenReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                coordinator?.onScreenOff()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        ServiceRuntime.onConnected(this)
        val container = (application as SplashSkipperApplication).container
        val c = SkipCoordinator(this, container)
        coordinator = c
        collectJob = serviceScope.launch {
            container.settingsRepository.state.collect { settings -> c.onSettingsChanged(settings) }
        }
        registerScreenReceiver()
        SafeLog.d("SkipAccessibilityService", "onServiceConnected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        coordinator?.onAccessibilityEvent(event)
    }

    override fun onInterrupt() {
        SafeLog.d("SkipAccessibilityService", "onInterrupt")
        coordinator?.onInterrupt()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun shutdown() {
        val c = coordinator
        coordinator = null
        collectJob?.cancel()
        collectJob = null
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        c?.stop()
        ServiceRuntime.onDisconnected(this)
    }

    /** Applies the dynamic package filter (whitelist while enabled, a non-existent sentinel otherwise). */
    internal fun updateEventPackages(packages: Array<String>) {
        val action = Runnable {
            runCatching {
                val info = serviceInfo ?: return@Runnable
                info.packageNames = packages
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                setServiceInfo(info)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) action.run() else mainHandler.post(action)
    }

    internal fun disableSelfFromUi() {
        mainHandler.post {
            runCatching { disableSelf() }
        }
    }

    private fun registerScreenReceiver() {
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenReceiverRegistered = true
        }
    }
}
