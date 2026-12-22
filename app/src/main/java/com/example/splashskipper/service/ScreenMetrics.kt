package com.example.splashskipper.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import com.example.splashskipper.engine.ScreenInfo

object ScreenMetrics {
    fun current(service: AccessibilityService): ScreenInfo {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val width: Int
        val height: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            width = bounds.width()
            height = bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            width = dm.widthPixels
            height = dm.heightPixels
        }
        return ScreenInfo(width, height, service.resources.displayMetrics.density)
    }
}
