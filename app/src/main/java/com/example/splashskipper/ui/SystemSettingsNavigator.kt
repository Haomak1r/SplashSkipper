package com.example.splashskipper.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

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

    /**
     * Opens the system "ignore battery optimizations" dialog for this app
     * (ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS). Falls back to the app info page on failure.
     */
    fun requestIgnoreBatteryOptimizations(context: Context): Boolean {
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(direct) }.isSuccess) return true
        return openAppInfo(context)
    }

    /**
     * Best-effort OEM auto-start management pages (MIUI/HyperOS, EMUI/MagicOS/Honor, ColorOS,
     * OriginOS, Samsung, OnePlus, ...). These pages cannot be detected reliably, so several common
     * components are tried in order and the app info page is the final fallback.
     */
    fun openAutoStartSettings(context: Context): Boolean {
        for (component in AUTO_START_COMPONENTS) {
            val intent = Intent()
                .setComponent(component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return openAppInfo(context)
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    fun areNotificationsGranted(context: Context): Boolean =
        runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true)

    private val AUTO_START_COMPONENTS = listOf(
        // Xiaomi / Redmi (MIUI / HyperOS)
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        // Huawei / Honor (EMUI / MagicOS)
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
        ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        // OPPO / OnePlus / realme (ColorOS)
        ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
        ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
        // vivo / iQOO (OriginOS / Funtouch OS)
        ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
        ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
        ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
        // Samsung
        ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
        ComponentName("com.samsung.android.sm_cn", "com.samsung.android.sm.ui.battery.BatteryActivity"),
        // Meizu
        ComponentName("com.meizu.safe", "com.meizu.safe.security.SHOW_APPSEC")
    )
}
