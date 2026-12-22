package com.example.splashskipper.service

import com.example.splashskipper.engine.UnsupportedPackageDeduper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Process-local bridge between the UI and the accessibility service.
 * Holds only a WeakReference to the service (never an Activity, node or window).
 */
object ServiceRuntime {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    /** Packages whose node tree could not be read even after bounded retries (process lifetime). */
    private val _unsupportedPackages = MutableStateFlow<Set<String>>(emptySet())
    val unsupportedPackages: StateFlow<Set<String>> = _unsupportedPackages.asStateFlow()

    /** True when the last dynamic package-filter update was not accepted by the system. */
    private val _filterApplyFailed = MutableStateFlow(false)
    val filterApplyFailed: StateFlow<Boolean> = _filterApplyFailed.asStateFlow()

    private val unsupportedDeduper = UnsupportedPackageDeduper()

    @Volatile
    private var serviceRef: WeakReference<SkipAccessibilityService>? = null

    internal fun onConnected(service: SkipAccessibilityService) {
        serviceRef = WeakReference(service)
        _connected.value = true
    }

    internal fun onDisconnected(service: SkipAccessibilityService) {
        if (serviceRef?.get() === service || serviceRef?.get() == null) {
            serviceRef = null
            _connected.value = false
            _filterApplyFailed.value = false
        }
    }

    /**
     * Records a package as unsupported once per process. Returns true only for the first call for
     * that package (the caller then writes a single SAFE_ABORT record).
     */
    @Synchronized
    fun markUnsupportedOnce(packageName: String): Boolean {
        val added = unsupportedDeduper.markRecorded(packageName)
        if (added) _unsupportedPackages.value = unsupportedDeduper.packages()
        return added
    }

    @Synchronized
    fun isUnsupported(packageName: String): Boolean = unsupportedDeduper.isRecorded(packageName)

    fun setFilterApplyFailed(failed: Boolean) {
        _filterApplyFailed.value = failed
    }

    /** Asks the running service to disable itself (the user can re-enable it only in system settings). */
    fun requestDisableSelf(): Boolean {
        val service = serviceRef?.get() ?: return false
        service.disableSelfFromUi()
        return true
    }
}
