package com.example.splashskipper.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import com.example.splashskipper.BuildConfig

data class LaunchableApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    /** True only for the debug build's built-in simulated splash screen (never a third-party app). */
    val isDebugFixture: Boolean = false
)

/**
 * Queries launchable apps using an explicit MAIN/LAUNCHER intent. The matching <queries> entry in
 * AndroidManifest.xml makes these packages visible without QUERY_ALL_PACKAGES.
 */
class AppListRepository(private val context: Context) {

    fun loadLaunchableApps(): List<LaunchableApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        val map = LinkedHashMap<String, LaunchableApp>()
        for (ri in resolved) {
            val appInfo = ri.activityInfo?.applicationInfo ?: continue
            val pkg = appInfo.packageName ?: continue
            if (pkg == context.packageName) continue
            if (map.containsKey(pkg)) continue
            val label = runCatching { ri.loadLabel(pm)?.toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() }?.take(64) ?: pkg
            val icon = runCatching { appInfo.loadIcon(pm) }.getOrNull()
            map[pkg] = LaunchableApp(pkg, label, icon)
        }
        if (BuildConfig.DEBUG) {
            // Debug-only entry so the developer can verify preview/click on the built-in fixture.
            map[context.packageName] = LaunchableApp(
                packageName = context.packageName,
                label = "模拟开屏广告（Debug 测试页）",
                icon = null,
                isDebugFixture = true
            )
        }
        return map.values.sortedWith(
            compareBy<LaunchableApp> { !it.isDebugFixture }.thenBy { it.label.lowercase() }
        )
    }

    fun debugFixtureIntent(): Intent = Intent().apply {
        component = ComponentName(context.packageName, "com.example.splashskipper.debug.FixtureActivity")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
