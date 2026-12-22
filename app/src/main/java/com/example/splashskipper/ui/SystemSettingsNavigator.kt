package com.example.splashskipper.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

enum class SettingsNavResult {
    OPENED_ACCESSIBILITY,
    OPENED_GENERAL_SETTINGS,
    FAILED
}

object SystemSettingsNavigator {
    /**
     * Opens the system accessibility settings. We never try to toggle the service programmatically.
     * Falls back to the general system settings page and reports which one actually opened.
     */
    fun openAccessibilitySettings(context: Context): SettingsNavResult {
        val primary = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching { context.startActivity(primary) }.isSuccess
        if (launched) return SettingsNavResult.OPENED_ACCESSIBILITY
        val fallback = runCatching {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        return if (fallback) SettingsNavResult.OPENED_GENERAL_SETTINGS else SettingsNavResult.FAILED
    }

    /**
     * Opens this app's system "App info" page (where ⋮ → "Allow restricted settings" lives on
     * Android 13+). Returns true only when the settings activity was launched; no permission needed.
     */
    fun openAppInfo(context: Context): Boolean = runCatching {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.isSuccess
}
