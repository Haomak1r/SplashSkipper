package com.example.splashskipper.diagnostics

import android.util.Log
import com.example.splashskipper.BuildConfig

/**
 * Debug-only logging helper. Only short codes/versions belong here; never node text,
 * contentDescription, descriptions, account data or screen content.
 */
object SafeLog {
    fun d(tag: String, message: String) {
        if (BuildConfig.DEBUG) Log.d(tag, message)
    }

    fun w(tag: String, message: String) {
        if (BuildConfig.DEBUG) Log.w(tag, message)
    }

    fun e(tag: String, message: String) {
        if (BuildConfig.DEBUG) Log.e(tag, message)
    }
}

object Diagnostics {
    const val RULES_ASSET = "rules.json"

    fun ruleSummary(version: String, isFallback: Boolean, errorCount: Int): String {
        val base = if (isFallback) "内置保守回退规则 ($version)" else "规则包 $version"
        return if (errorCount <= 0) base else "$base（校验问题 $errorCount 项）"
    }
}
