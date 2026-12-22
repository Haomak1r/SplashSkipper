package com.example.splashskipper.engine

import com.example.splashskipper.rules.AppOverrideDto
import com.example.splashskipper.rules.RulePackDto
import com.example.splashskipper.rules.SafeRegionDto
import com.google.re2j.Pattern

/** Normalized screen rectangle in 0.0..1.0 coordinates, origin at top-left. */
data class SafeRegion(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double
) {
    fun containsNormalized(nx: Double, ny: Double): Boolean =
        nx >= left && nx <= right && ny >= top && ny <= bottom
}

/**
 * Effective, compiled rules for one package: the global rules merged with an optional app
 * override (app patterns/config are appended/override; global safety keywords are never removed).
 */
data class EffectiveRules(
    val packageName: String?,
    val ruleId: String,
    val launchWindowMs: Long,
    val scanThrottleMs: Long,
    val maxScans: Int,
    val cooldownMs: Long,
    val safeRegion: SafeRegion,
    val strongText: List<Pattern>,
    val weakText: List<Pattern>,
    val descriptions: List<Pattern>,
    val viewIds: List<Pattern>,
    val negativeText: List<String>,
    val excludeText: List<String>,
    val minScore: Int,
    val allowWeakText: Boolean
) {
    val isAppOverride: Boolean get() = packageName != null

    fun timing(): SessionTiming = SessionTiming(
        launchWindowMs = launchWindowMs,
        scanThrottleMs = scanThrottleMs,
        maxScans = maxScans,
        cooldownMs = cooldownMs
    )
}

/** Compiles a validated [RulePackDto] into RE2/J patterns once at load time. */
class CompiledRules private constructor(
    val packVersion: String,
    private val global: EffectiveRules,
    private val perApp: Map<String, EffectiveRules>
) {
    fun forPackage(packageName: String): EffectiveRules = perApp[packageName] ?: global

    fun hasAppOverride(packageName: String): Boolean = perApp.containsKey(packageName)

    fun appOverridePackages(): Set<String> = perApp.keys

    companion object {
        fun compile(pack: RulePackDto): CompiledRules {
            val global = build(pack, null)
            val apps = LinkedHashMap<String, EffectiveRules>()
            for (app in pack.apps) {
                apps[app.packageName] = build(pack, app)
            }
            return CompiledRules(pack.version, global, apps)
        }

        private fun build(pack: RulePackDto, app: AppOverrideDto?): EffectiveRules {
            val regionDto = app?.safeRegion ?: pack.safeRegion
            val ruleId = buildString {
                append("rules@").append(pack.version)
                if (app != null) append("+app:").append(app.packageName)
            }
            return EffectiveRules(
                packageName = app?.packageName,
                ruleId = ruleId,
                launchWindowMs = app?.launchWindowMs ?: pack.launchWindowMs,
                scanThrottleMs = app?.scanThrottleMs ?: pack.scanThrottleMs,
                maxScans = app?.maxScans ?: pack.maxScans,
                cooldownMs = maxOf(app?.cooldownMs ?: pack.cooldownMs, SessionTracker.MIN_CLICK_COOLDOWN_MS),
                safeRegion = regionDto.toDomain(),
                strongText = compilePatterns(pack.strongText + app?.strongText.orEmpty()),
                weakText = compilePatterns(pack.weakText + app?.weakText.orEmpty()),
                descriptions = compilePatterns(pack.descriptions + app?.descriptions.orEmpty()),
                viewIds = compilePatterns(pack.viewIds + app?.viewIds.orEmpty()),
                negativeText = normalizeLiterals(pack.negativeText + app?.negativeText.orEmpty()),
                excludeText = normalizeLiterals(pack.excludeText + app?.excludeText.orEmpty()),
                minScore = app?.minScore ?: pack.minScore,
                allowWeakText = app?.allowWeakText ?: pack.allowWeakText
            )
        }

        private fun compilePatterns(patterns: List<String>): List<Pattern> = patterns.map { Pattern.compile(it) }

        private fun normalizeLiterals(literals: List<String>): List<String> =
            literals.map { TextNormalizer.normalizeKeyword(it) }.filter { it.isNotEmpty() }.distinct()

        private fun SafeRegionDto.toDomain(): SafeRegion = SafeRegion(left, top, right, bottom)
    }
}
