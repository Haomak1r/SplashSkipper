package com.example.splashskipper.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.splashskipper.SplashSkipperApplication
import com.example.splashskipper.engine.BootAction
import com.example.splashskipper.engine.BootReceiverPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * BOOT_COMPLETED receiver. The system itself re-binds an enabled AccessibilityService after boot;
 * this receiver only restores the optional keep-alive foreground service (or, when notifications
 * are allowed, posts "清屏未运行，点此重新开启" if the accessibility service is not enabled).
 * The decision itself is the pure [BootReceiverPolicy].
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val container = (appContext as? SplashSkipperApplication)?.container ?: return@launch
                withTimeoutOrNull(SETTINGS_WAIT_MS) {
                    container.settingsRepository.loaded.first { it }
                }
                val settings = container.settingsRepository.state.value
                val accessibilityEnabled = runCatching { AccessibilityStatus.isEnabled(appContext) }
                    .getOrDefault(false)
                val notificationsGranted = runCatching {
                    NotificationManagerCompat.from(appContext).areNotificationsEnabled()
                }.getOrDefault(false)
                when (BootReceiverPolicy.decide(
                    consentAccepted = settings.consentAccepted,
                    masterEnabled = settings.masterEnabled,
                    notificationEnabled = settings.keepAliveNotificationEnabled,
                    accessibilityEnabled = accessibilityEnabled,
                    notificationsGranted = notificationsGranted
                )) {
                    BootAction.START_KEEP_ALIVE -> runCatching {
                        ContextCompat.startForegroundService(
                            appContext,
                            Intent(appContext, KeepAliveService::class.java).setAction(KeepAliveService.ACTION_START)
                        )
                    }
                    BootAction.NOTIFY_NOT_RUNNING -> KeepAliveService.showNotRunningNotification(appContext)
                    BootAction.NONE -> Unit
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val SETTINGS_WAIT_MS = 3_000L
    }
}
