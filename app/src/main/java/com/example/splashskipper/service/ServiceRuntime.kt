package com.example.splashskipper.service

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
        }
    }

    /** Asks the running service to disable itself (the user can re-enable it only in system settings). */
    fun requestDisableSelf(): Boolean {
        val service = serviceRef?.get() ?: return false
        service.disableSelfFromUi()
        return true
    }
}
