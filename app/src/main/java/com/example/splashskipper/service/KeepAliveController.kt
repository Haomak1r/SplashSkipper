package com.example.splashskipper.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.engine.KeepAlivePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Process-local controller reacting to settings + accessibility connection changes.
 * - starts KeepAliveService when consent + master + keep-alive toggle are on and the accessibility
 *   service is connected;
 * - stops it when any flag turns off (master off, consent withdrawn, toggle off) or when a
 *   previously connected accessibility service disconnects.
 * A foreground service started by [BootReceiver] before the first connection is left alone while
 * connected stays false, so it is not immediately stopped during boot.
 */
class KeepAliveController(
    private val context: Context,
    scope: CoroutineScope,
    settingsFlow: Flow<AppSettings>,
    connectedFlow: Flow<Boolean>
) {
    private var started = false
    private var previousConnected = false

    init {
        scope.launch {
            combine(settingsFlow, connectedFlow) { settings, connected -> settings to connected }
                .collect { (settings, connected) -> onState(settings, connected) }
        }
    }

    private fun onState(settings: AppSettings, connected: Boolean) {
        val flagsEnabled = KeepAlivePolicy.flagsEnabled(
            consentAccepted = settings.consentAccepted,
            masterEnabled = settings.masterEnabled,
            notificationEnabled = settings.keepAliveNotificationEnabled
        )
        val shouldRun = KeepAlivePolicy.shouldRun(
            consentAccepted = settings.consentAccepted,
            masterEnabled = settings.masterEnabled,
            notificationEnabled = settings.keepAliveNotificationEnabled,
            connected = connected
        )
        if (shouldRun && !started) {
            start()
            started = true
        } else if (started && (!flagsEnabled || (previousConnected && !connected))) {
            stop()
            started = false
        }
        previousConnected = connected
    }

    private fun start() {
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, KeepAliveService::class.java).setAction(KeepAliveService.ACTION_START)
            )
        }
    }

    private fun stop() {
        runCatching { context.stopService(Intent(context, KeepAliveService::class.java)) }
    }
}
