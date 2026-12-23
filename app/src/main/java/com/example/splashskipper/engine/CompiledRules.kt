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

/** Maximum number of user-defined custom texts considered for one app (mirrors CustomTextRules). */
const val MAX_CUSTOM_WEAK_TEXTS = 5

/**
 * Score threshold used when weak labels are allowed (by the rule pack or the user's per-app
 * switch): weak text + clickable self = 50, weak text + clickable parent = 40, weak description +
 * clickable self = 45. Gesture-only weak labels (35/30) stay below 40 and are not clicked.
 */
const val WEAK_TEXT_MIN_SCORE = 40

/**
 * Minimum score for an app that has user-defined weak custom texts: weak text (35) + clickable
 * parent (5) = 40 still passes, while weak gesture-only labels (35) stay below the threshold.
 */
const val CUSTOM_TEXT_MIN_SCORE = 40

/**
 * One user-defined literal compiled as a weak whole-string pattern. [ruleId] is an opaque ordinal
 * ("custom-text-1".."custom-text-5") and never contains the user's text.
 */
data class CustomWeakPattern(val ruleId: String, val pattern: Pattern)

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
    val safeRegions: List<SafeRegion>,
    val strongText: List<Pattern>,
    val weakText: List<Pattern>,
    val descriptions: List<Pattern>,
    val viewIds: List<Pattern>,
    val negativeText: List<String>,
    val excludeText: List<String>,
    val minScore: Int,
    val allowWeakText: Boolean,
    /** Per-app user custom texts (weak rules, see [withCustomTexts]); empty when not configured. */
    val customWeakText: List<CustomWeakPattern> = emptyList()
) {
    val isAppOverride: Boolean get() = packageName != null

    /** True when the normalized point lies inside ANY configured safe region. */
    fun isInSafeRegion(nx: Double, ny: Double): Boolean =
        safeRegions.any { it.containsNormalized(nx, ny) }

    fun timing(): SessionTiming = SessionTiming(
        launchWindowMs = launchWindowMs,
        scanThrottleMs = scanThrottleMs,
        maxScans = maxScans,
        cooldownMs = cooldownMs
    )
}

/**
 * Extends these rules with user-defined custom recognition texts for ONE app. Each literal is
 * normalized with [TextNormalizer] and compiled via RE2/J `Pattern.quote`, so it matches the whole
 * normalized text or contentDescription literally (no regex, no wildcard, no script). Custom
 * patterns are weak rules: the engine marks them `isWeak = true`, so the existing ActionGate
 * requires one preview match before any automatic click. Only when at least one custom text is
 * present the score threshold is lowered (never raised) to [CUSTOM_TEXT_MIN_SCORE] so a weak
 * custom label on a clickable node or its small clickable parent can be recognized; every hard
 * gate (safe region, size limits, dangerous/negative words, sensitive pages) is unchanged.
 */
fun EffectiveRules.withCustomTexts(customTexts: List<String>): EffectiveRules {
    val normalized = customTexts
        .map { TextNormalizer.normalize(it) }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(MAX_CUSTOM_WEAK_TEXTS)
    if (normalized.isEmpty()) return this
    val patterns = normalized.mapIndexed { index, literal ->
        CustomWeakPattern(
            ruleId = "custom-text-${index + 1}",
            pattern = Pattern.compile(Pattern.quote(literal))
        )
    }
    return copy(
        customWeakText = patterns,
        minScore = minOf(minScore, CUSTOM_TEXT_MIN_SCORE)
    )
}

/**
 * Applies the per-app "allow weak text" switch (C). When enabled it only widens which labels are
 * admitted as candidates (the pack's weak patterns "跳过/关闭/×"); every hard gate (safe regions,
 * size limits, dangerous/excluded words, visible/enabled, sensitive pages) is unchanged, and the
 * score threshold is lowered (never raised) to [WEAK_TEXT_MIN_SCORE] so weak labels are reachable
 * at all. Weak candidates still go through the existing preview-confirmation gate.
 */
fun EffectiveRules.withUserWeakText(enabled: Boolean): EffectiveRules {
    if (!enabled) return this
    if (allowWeakText && minScore <= WEAK_TEXT_MIN_SCORE) return this
    return copy(
        allowWeakText = true,
        minScore = minOf(minScore, WEAK_TEXT_MIN_SCORE)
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
            val regionDtos: List<SafeRegionDto> = app?.let { it.safeRegions ?: it.safeRegion?.let(::listOf) }
                ?: pack.safeRegions
                ?: pack.safeRegion?.let { listOf(it) }
                ?: error("rule pack has no safe region")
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
                safeRegions = regionDtos.map { it.toDomain() },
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
