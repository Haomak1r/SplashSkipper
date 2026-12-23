package com.example.splashskipper.service

import android.accessibilityservice.AccessibilityService
import com.example.splashskipper.data.AppListRepository
import com.example.splashskipper.engine.SafeRegion
import com.example.splashskipper.engine.ScreenInfo

/**
 * Result of reading the active window root once. [Rooted.screen] and [Rooted.extraction] come
 * from the same root read so package checks and evaluation never observe two different windows.
 */
internal sealed interface GatewayScan {
    data object NoRoot : GatewayScan

    data class Rooted(
        val rootPackageName: String?,
        val screen: ScreenInfo,
        val extraction: ExtractionResult
    ) : GatewayScan
}

/**
 * Thin seam between [SkipCoordinator] and the Android AccessibilityService / PackageManager.
 * Production uses [AndroidCoordinatorGateway]; JVM/Robolectric tests inject a deterministic fake
 * to drive the real coordinator actor without real accessibility nodes or a real launcher.
 */
internal interface CoordinatorGateway {
    val servicePackageName: String

    /** Package of the current active window root, or null when unavailable. */
    val rootPackageName: String?

    /**
     * Reads `rootInActiveWindow` once and extracts a UI snapshot pruned to the given [safeRegions]
     * (from the current session's EffectiveRules) plus sensitive controls anywhere on screen.
     */
    fun scanRoot(safeRegions: List<SafeRegion>): GatewayScan

    /** Applies the dynamic event package filter; returns true only when the system accepted it. */
    fun updateEventPackages(packages: Array<String>): Boolean

    /** Resolves the default launcher package (used only as a "user left the app" signal). */
    fun defaultLauncherPackage(): String?

    /** Resolves the display label of a whitelisted app for user-facing feedback; null on failure. */
    fun resolveAppLabel(packageName: String): String?

    /**
     * Performs the single system BACK global action used by the optional accidental-jump guard.
     * Returns true only when the accessibility service accepted the action.
     */
    fun performGlobalBack(): Boolean
}

internal class AndroidCoordinatorGateway(
    private val service: SkipAccessibilityService,
    private val appListRepository: AppListRepository,
    private val extractor: NodeExtractor = NodeExtractor()
) : CoordinatorGateway {
    override val servicePackageName: String
        get() = service.packageName

    override val rootPackageName: String?
        get() = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()

    override fun scanRoot(safeRegions: List<SafeRegion>): GatewayScan {
        val root = runCatching { service.rootInActiveWindow }.getOrNull() ?: return GatewayScan.NoRoot
        val screen = ScreenMetrics.current(service)
        val extraction = extractor.extract(root, screen, safeRegions)
        return GatewayScan.Rooted(
            rootPackageName = root.packageName?.toString(),
            screen = screen,
            extraction = extraction
        )
    }

    override fun updateEventPackages(packages: Array<String>): Boolean =
        service.updateEventPackages(packages)

    override fun defaultLauncherPackage(): String? =
        appListRepository.defaultLauncherPackage()

    override fun resolveAppLabel(packageName: String): String? = runCatching {
        val pm = service.packageManager
        @Suppress("DEPRECATION")
        val appInfo = pm.getApplicationInfo(packageName, 0)
        pm.getApplicationLabel(appInfo).toString().trim().take(64)
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    override fun performGlobalBack(): Boolean = runCatching {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }.getOrDefault(false)
}
