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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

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
    private var packageReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                coordinator?.onScreenOff()
            }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Installed/removed/changed packages can change the resolved default launcher.
            coordinator?.onPackageStateChanged()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        // Idempotent reconnect: release any previous coordinator/receivers before rebuilding.
        releaseCoordinator()
        ServiceRuntime.setFilterApplyFailed(false)
        val container = (application as SplashSkipperApplication).container
        val c = SkipCoordinator(this, container)
        coordinator = c
        // Never receive unrelated packages before the first settings snapshot arrives.
        updateEventPackages(arrayOf("${packageName}.__no_target__"))
        collectJob = serviceScope.launch {
            container.settingsRepository.state.collect { settings -> c.onSettingsChanged(settings) }
        }
        registerScreenReceiver()
        registerPackageReceiver()
        ServiceRuntime.onConnected(this)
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
        releaseCoordinator()
        ServiceRuntime.onDisconnected(this)
    }

    /** Stops the engine and unregisters receivers; safe to call repeatedly. */
    private fun releaseCoordinator() {
        val c = coordinator
        coordinator = null
        collectJob?.cancel()
        collectJob = null
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        if (packageReceiverRegistered) {
            runCatching { unregisterReceiver(packageReceiver) }
            packageReceiverRegistered = false
        }
        c?.stop()
    }

    /**
     * Applies the dynamic package filter (whitelist + launcher while enabled, a non-existent
     * sentinel otherwise). Returns true only when setServiceInfo succeeded. May be called from the
     * engine thread; the actual update is posted to the main thread and awaited with a short bound.
     */
    internal fun updateEventPackages(packages: Array<String>): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) return applyEventPackages(packages)
        val latch = CountDownLatch(1)
        val ok = AtomicBoolean(false)
        val posted = mainHandler.post {
            ok.set(applyEventPackages(packages))
            latch.countDown()
        }
        if (!posted) return false
        return try {
            if (!latch.await(PACKAGE_UPDATE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) false else ok.get()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    private fun applyEventPackages(packages: Array<String>): Boolean = runCatching {
        val info = serviceInfo ?: return@runCatching false
        info.packageNames = packages
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        setServiceInfo(info)
        true
    }.getOrDefault(false)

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

    private fun registerPackageReceiver() {
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(
                this,
                packageReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            packageReceiverRegistered = true
        }
    }

    private companion object {
        const val PACKAGE_UPDATE_TIMEOUT_MS = 500L
    }
}
