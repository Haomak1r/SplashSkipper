package com.example.splashskipper.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

object SystemSettingsNavigator {
    /** Opens the system accessibility settings. We never try to toggle the service programmatically. */
    fun openAccessibilitySettings(context: Context) {
        val primary = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching { context.startActivity(primary) }.isSuccess
        if (!launched) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    /** Opens this app's system "App info" page (where "Allow restricted settings" lives on Android 13+). */
    fun openAppDetails(context: Context) {
        runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}
