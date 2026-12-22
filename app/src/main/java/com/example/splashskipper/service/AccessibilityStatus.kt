package com.example.splashskipper.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.view.accessibility.AccessibilityManager
import com.example.splashskipper.data.AppSettings

enum class ServiceStatus {
    NOT_AUTHORIZED,
    /** Neutral transient state right after returning from system settings (F4, ~1.5s window). */
    CONFIRMING,
    AUTHORIZED_NOT_RUNNING,
    RUNNING
}

object AccessibilityStatus {
    /**
     * True when the system lists our service in the enabled accessibility services.
     * Combined with [ServiceRuntime.connected] this distinguishes "enabled but not running".
     */
    fun isEnabled(context: Context): Boolean {
        val expected = ComponentName(context, SkipAccessibilityService::class.java)
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        val enabled = runCatching {
            am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        }.getOrDefault(emptyList())
        val expectedFull = "${expected.packageName}/${expected.className}"
        return enabled.any { info ->
            val serviceInfo = info.resolveInfo?.serviceInfo
            if (serviceInfo != null &&
                serviceInfo.packageName == expected.packageName &&
                serviceInfo.name == expected.className
            ) return@any true
            normalizeId(info.id) == expectedFull
        }
    }

    private fun normalizeId(id: String?): String? {
        if (id.isNullOrBlank()) return null
        val slash = id.indexOf('/')
        if (slash <= 0 || slash == id.length - 1) return null
        val pkg = id.substring(0, slash)
        val cls = id.substring(slash + 1)
        val full = if (cls.startsWith(".")) pkg + cls else cls
        return "$pkg/$full"
    }
}

fun computeServiceStatus(
    settings: AppSettings,
    accessibilityEnabled: Boolean,
    connected: Boolean,
    confirming: Boolean = false
): ServiceStatus = when {
    !settings.consentAccepted -> ServiceStatus.NOT_AUTHORIZED
    connected -> ServiceStatus.RUNNING
    !accessibilityEnabled -> ServiceStatus.NOT_AUTHORIZED
    confirming -> ServiceStatus.CONFIRMING
    else -> ServiceStatus.AUTHORIZED_NOT_RUNNING
}
