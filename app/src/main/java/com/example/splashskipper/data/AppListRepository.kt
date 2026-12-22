package com.example.splashskipper.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.example.splashskipper.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lightweight launchable-app entry. Icons are intentionally NOT held here:
 * loading Drawables for every installed app up front was slow and decoding them on the main
 * thread during scrolling caused jank. Icons are fetched lazily and cached by [AppIconLoader].
 */
data class LaunchableApp(
    val packageName: String,
    val label: String,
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
            map[pkg] = LaunchableApp(pkg, label)
        }
        if (BuildConfig.DEBUG) {
            // Debug-only entry so the developer can verify preview/click on the built-in fixture.
            map[context.packageName] = LaunchableApp(
                packageName = context.packageName,
                label = "模拟开屏广告（Debug 测试页）",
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

    /**
     * Resolves the default launcher package via the MAIN + HOME intent declared in <queries>.
     * The launcher package is only used as a "user left the app" signal; its content is never
     * read. Returns null when the launcher cannot be resolved.
     */
    fun defaultLauncherPackage(): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = runCatching {
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull() ?: return null
        return resolved.activityInfo?.packageName?.takeIf { it.isNotBlank() }
    }
}

/**
 * Asynchronous, bounded icon cache. All bitmap decoding happens on Dispatchers.IO and results are
 * cached in an LruCache so scrolling never blocks the main thread and revisiting rows is instant.
 */
class AppIconLoader(context: Context) {
    private val appContext = context.applicationContext
    private val cache = LruCache<String, ImageBitmap>(MAX_CACHED_ICONS)

    private fun cacheKey(packageName: String, sizePx: Int): String = "$packageName@$sizePx"

    fun peek(packageName: String, sizePx: Int = ICON_SIZE_PX): ImageBitmap? =
        cache.get(cacheKey(packageName, sizePx))

    suspend fun load(packageName: String, sizePx: Int = ICON_SIZE_PX): ImageBitmap? {
        val key = cacheKey(packageName, sizePx)
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(key)?.let { return@withContext it }
            val bitmap: Bitmap? = runCatching {
                val drawable = appContext.packageManager.getApplicationIcon(packageName)
                drawable.toBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            }.getOrNull()
            bitmap?.let { bmp -> bmp.asImageBitmap().also { cache.put(key, it) } }
        }
    }

    companion object {
        private const val MAX_CACHED_ICONS = 160
        private const val ICON_SIZE_PX = 128
    }
}
