package com.example.splashskipper.rules

import com.example.splashskipper.engine.SessionTracker
import com.example.splashskipper.engine.TextNormalizer
import com.google.re2j.Pattern
import com.google.re2j.PatternSyntaxException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Static JSON rule pack (schemaVersion 1).
 *
 * Rules are data only: pattern strings, literal keyword lists, normalized screen rectangles and
 * bounded numeric values. There is no scripting, URL, shell, reflection or code field, and unknown
 * JSON fields are rejected by strict decoding.
 */
@Serializable
data class SafeRegionDto(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double
)

@Serializable
data class AppOverrideDto(
    val packageName: String,
    val launchWindowMs: Long? = null,
    val scanThrottleMs: Long? = null,
    val maxScans: Int? = null,
    val cooldownMs: Long? = null,
    /** Legacy single safe region; used only when [safeRegions] is absent. */
    val safeRegion: SafeRegionDto? = null,
    /** 1..8 normalized safe regions; takes precedence over legacy [safeRegion] when present. */
    val safeRegions: List<SafeRegionDto>? = null,
    val strongText: List<String> = emptyList(),
    val weakText: List<String> = emptyList(),
    val descriptions: List<String> = emptyList(),
    val viewIds: List<String> = emptyList(),
    val negativeText: List<String> = emptyList(),
    val excludeText: List<String> = emptyList(),
    val minScore: Int? = null,
    val allowWeakText: Boolean? = null
)

@Serializable
data class RulePackDto(
    val schemaVersion: Int,
    val version: String,
    val launchWindowMs: Long,
    val scanThrottleMs: Long,
    val maxScans: Int,
    val cooldownMs: Long = 5000L,
    val minScore: Int,
    val allowWeakText: Boolean,
    /** Legacy single safe region; used only when [safeRegions] is absent. */
    val safeRegion: SafeRegionDto? = null,
    /** 1..8 normalized safe regions; takes precedence over legacy [safeRegion] when present. */
    val safeRegions: List<SafeRegionDto>? = null,
    val strongText: List<String>,
    val weakText: List<String>,
    val descriptions: List<String>,
    val viewIds: List<String>,
    val negativeText: List<String>,
    val excludeText: List<String>,
    val apps: List<AppOverrideDto> = emptyList()
)

object RulePackValidator {
    const val SCHEMA_VERSION = 1
    const val MAX_JSON_CHARS = 100_000
    const val MAX_PATTERNS_PER_LIST = 64
    const val MAX_PATTERN_LENGTH = 128
    const val MAX_APPS = 100
    const val MAX_LITERAL_LENGTH = 32
    const val MAX_LITERALS_PER_LIST = 64
    const val MAX_PACKAGE_NAME_LENGTH = 128
    const val MAX_SAFE_REGIONS = 8

    // Conservative, calibratable initial ranges.
    const val MIN_LAUNCH_WINDOW_MS = 1000L
    const val MAX_LAUNCH_WINDOW_MS = 15000L
    const val MIN_SCAN_THROTTLE_MS = 50L
    const val MAX_SCAN_THROTTLE_MS = 2000L
    const val MIN_MAX_SCANS = 1
    const val MAX_MAX_SCANS = 300
    const val MIN_COOLDOWN_MS = SessionTracker.MIN_CLICK_COOLDOWN_MS
    const val MAX_COOLDOWN_MS = 60_000L
    val MIN_SCORE_RANGE = 0..500

    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
    private val VERSION_REGEX = Regex("^[A-Za-z0-9._-]{1,32}$")

    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        coerceInputValues = false
        explicitNulls = false
    }

    data class Result(val pack: RulePackDto?, val errors: List<String>) {
        val isValid: Boolean get() = pack != null && errors.isEmpty()
    }

    fun parseAndValidate(jsonText: String): Result {
        if (jsonText.isBlank()) return Result(null, listOf("rules json is blank"))
        if (jsonText.length > MAX_JSON_CHARS) return Result(null, listOf("rules json exceeds $MAX_JSON_CHARS chars"))
        val dto = try {
            json.decodeFromString(RulePackDto.serializer(), jsonText)
        } catch (t: Throwable) {
            return Result(null, listOf("json decode failed: ${t.javaClass.simpleName}: ${t.message?.take(160)}"))
        }
        val errors = validate(dto)
        return if (errors.isEmpty()) Result(dto, emptyList()) else Result(null, errors)
    }

    fun validate(dto: RulePackDto): List<String> {
        val errors = ArrayList<String>()
        if (dto.schemaVersion != SCHEMA_VERSION) errors += "schemaVersion must be $SCHEMA_VERSION"
        if (!VERSION_REGEX.matches(dto.version)) errors += "version must match ${VERSION_REGEX.pattern}"
        validateRange("launchWindowMs", dto.launchWindowMs, MIN_LAUNCH_WINDOW_MS, MAX_LAUNCH_WINDOW_MS, errors)
        validateRange("scanThrottleMs", dto.scanThrottleMs, MIN_SCAN_THROTTLE_MS, MAX_SCAN_THROTTLE_MS, errors)
        validateRange("maxScans", dto.maxScans.toLong(), MIN_MAX_SCANS.toLong(), MAX_MAX_SCANS.toLong(), errors)
        validateRange("cooldownMs", dto.cooldownMs, MIN_COOLDOWN_MS, MAX_COOLDOWN_MS, errors)
        if (dto.minScore !in MIN_SCORE_RANGE) errors += "minScore must be in ${MIN_SCORE_RANGE.first}..${MIN_SCORE_RANGE.last}"
        // safeRegions takes precedence when both fields are present; the legacy safeRegion is
        // accepted alone as a one-element list.
        if (dto.safeRegions != null) {
            validateSafeRegions("safeRegions", dto.safeRegions, errors)
        } else if (dto.safeRegion == null) {
            errors += "safeRegion or safeRegions is required"
        }
        dto.safeRegion?.let { validateSafeRegion("safeRegion", it, errors) }
        validatePatterns("strongText", dto.strongText, errors)
        validatePatterns("weakText", dto.weakText, errors)
        validatePatterns("descriptions", dto.descriptions, errors)
        validatePatterns("viewIds", dto.viewIds, errors)
        validateLiterals("negativeText", dto.negativeText, errors)
        validateLiterals("excludeText", dto.excludeText, errors)

        if (dto.apps.size > MAX_APPS) errors += "apps exceeds $MAX_APPS entries"
        val seenPackages = HashSet<String>()
        dto.apps.forEachIndexed { index, app ->
            val p = "apps[$index]"
            if (app.packageName.length > MAX_PACKAGE_NAME_LENGTH || !PACKAGE_NAME_REGEX.matches(app.packageName)) {
                errors += "$p.packageName is not a valid package name"
            }
            if (!seenPackages.add(app.packageName)) errors += "$p.packageName is duplicated"
            app.launchWindowMs?.let { validateRange("$p.launchWindowMs", it, MIN_LAUNCH_WINDOW_MS, MAX_LAUNCH_WINDOW_MS, errors) }
            app.scanThrottleMs?.let { validateRange("$p.scanThrottleMs", it, MIN_SCAN_THROTTLE_MS, MAX_SCAN_THROTTLE_MS, errors) }
            app.maxScans?.let { validateRange("$p.maxScans", it.toLong(), MIN_MAX_SCANS.toLong(), MAX_MAX_SCANS.toLong(), errors) }
            app.cooldownMs?.let { validateRange("$p.cooldownMs", it, MIN_COOLDOWN_MS, MAX_COOLDOWN_MS, errors) }
            app.minScore?.let { if (it !in MIN_SCORE_RANGE) errors += "$p.minScore must be in ${MIN_SCORE_RANGE.first}..${MIN_SCORE_RANGE.last}" }
            app.safeRegions?.let { validateSafeRegions("$p.safeRegions", it, errors) }
            app.safeRegion?.let { validateSafeRegion("$p.safeRegion", it, errors) }
            validatePatterns("$p.strongText", app.strongText, errors)
            validatePatterns("$p.weakText", app.weakText, errors)
            validatePatterns("$p.descriptions", app.descriptions, errors)
            validatePatterns("$p.viewIds", app.viewIds, errors)
            validateLiterals("$p.negativeText", app.negativeText, errors)
            validateLiterals("$p.excludeText", app.excludeText, errors)
        }
        return errors
    }

    private fun validateRange(name: String, value: Long, min: Long, max: Long, errors: MutableList<String>) {
        if (value < min || value > max) errors += "$name=$value out of range $min..$max"
    }

    private fun validateSafeRegions(name: String, regions: List<SafeRegionDto>, errors: MutableList<String>) {
        if (regions.isEmpty()) {
            errors += "$name must contain at least 1 region"
            return
        }
        if (regions.size > MAX_SAFE_REGIONS) {
            errors += "$name exceeds $MAX_SAFE_REGIONS regions"
            return
        }
        regions.forEachIndexed { i, r -> validateSafeRegion("$name[$i]", r, errors) }
    }

    private fun validateSafeRegion(name: String, r: SafeRegionDto, errors: MutableList<String>) {
        val values = listOf(r.left, r.top, r.right, r.bottom)
        if (values.any { it.isNaN() || it.isInfinite() || it < 0.0 || it > 1.0 }) {
            errors += "$name values must be finite and within 0.0..1.0"
            return
        }
        if (r.left >= r.right || r.top >= r.bottom) {
            errors += "$name must satisfy left < right and top < bottom"
            return
        }
        if (r.right - r.left < 0.01 || r.bottom - r.top < 0.01) {
            errors += "$name is too small"
        }
    }

    private fun validatePatterns(name: String, patterns: List<String>, errors: MutableList<String>) {
        if (patterns.size > MAX_PATTERNS_PER_LIST) {
            errors += "$name exceeds $MAX_PATTERNS_PER_LIST patterns"
            return
        }
        patterns.forEachIndexed { i, pattern ->
            val p = "$name[$i]"
            if (pattern.isBlank()) {
                errors += "$p is blank"
                return@forEachIndexed
            }
            if (pattern.length > MAX_PATTERN_LENGTH) {
                errors += "$p exceeds $MAX_PATTERN_LENGTH chars"
                return@forEachIndexed
            }
            if (pattern.any { it.code < 0x20 || it.code == 0x7F }) {
                errors += "$p contains control characters"
                return@forEachIndexed
            }
            // Refuse unbounded wildcards: rules must stay narrow.
            if (pattern.contains(".*") || pattern.contains(".+")) {
                errors += "$p contains an unbounded wildcard (.* or .+)"
                return@forEachIndexed
            }
            try {
                Pattern.compile(pattern)
            } catch (e: PatternSyntaxException) {
                errors += "$p is not a valid RE2 pattern: ${e.message?.take(80)}"
            } catch (e: Throwable) {
                errors += "$p failed to compile: ${e.javaClass.simpleName}"
            }
        }
    }

    private fun validateLiterals(name: String, literals: List<String>, errors: MutableList<String>) {
        if (literals.size > MAX_LITERALS_PER_LIST) {
            errors += "$name exceeds $MAX_LITERALS_PER_LIST entries"
            return
        }
        literals.forEachIndexed { i, literal ->
            val p = "$name[$i]"
            if (literal.isBlank()) {
                errors += "$p is blank"
                return@forEachIndexed
            }
            if (literal.length > MAX_LITERAL_LENGTH) {
                errors += "$p exceeds $MAX_LITERAL_LENGTH chars"
                return@forEachIndexed
            }
            if (literal.any { it.code < 0x20 || it.code == 0x7F }) {
                errors += "$p contains control characters"
                return@forEachIndexed
            }
            if (TextNormalizer.normalizeKeyword(literal).isEmpty()) {
                errors += "$p is empty after normalization"
            }
        }
    }
}

/**
 * Conservative built-in pack used when assets/rules.json is missing, unreadable or invalid.
 * It never enables weak labels and has no app-specific overrides.
 */
object FallbackRulePack {
    fun create(): RulePackDto = RulePackDto(
        schemaVersion = RulePackValidator.SCHEMA_VERSION,
        version = "fallback-1",
        launchWindowMs = 7000L,
        scanThrottleMs = 150L,
        maxScans = 45,
        cooldownMs = SessionTracker.MIN_CLICK_COOLDOWN_MS,
        minScore = 65,
        allowWeakText = false,
        safeRegion = null,
        safeRegions = listOf(
            SafeRegionDto(left = 0.5, top = 0.0, right = 1.0, bottom = 0.3),
            SafeRegionDto(left = 0.5, top = 0.60, right = 1.0, bottom = 0.97)
        ),
        strongText = listOf(
            "^跳过(?:开屏|启动)?广告$",
            "^跳过(?:开屏|启动)?广告\\s*[（(]?\\s*(?:[1-9]|[12][0-9]|30)\\s*(?:s|秒)?\\s*[）)]?$",
            "^跳过\\s*[（(]?\\s*(?:[1-9]|[12][0-9]|30)\\s*(?:s|秒)?\\s*[）)]?$",
            "^[（(]?\\s*(?:[1-9]|[12][0-9]|30)\\s*(?:s|秒)?\\s*[）)]?\\s*跳过(?:广告)?$",
            "^跳过\\s*[•·|｜]\\s*(?:[1-9]|[12][0-9]|30)\\s*(?:s|秒)?$",
            "^跳过(?:广告)?\\s*[>›»→]\\s*$"
        ),
        weakText = emptyList(),
        descriptions = listOf(
            "^跳过(?:开屏|启动)?广告$",
            "^跳过\\s*[（(]?\\s*(?:[1-9]|[12][0-9]|30)\\s*(?:s|秒)?\\s*[）)]?$",
            "^跳过\\s*[•·|｜]\\s*(?:[1-9]|[12][0-9]|30)\\s*(?:s|秒)?$",
            "^跳过(?:广告)?\\s*[>›»→]\\s*$"
        ),
        viewIds = emptyList(),
        negativeText = listOf(
            "下载", "安装", "打开", "登录", "注册", "支付", "购买", "同意", "允许", "授权",
            "领取", "立即体验", "退出", "关闭应用", "download", "install", "login", "sign up",
            "pay", "purchase", "confirm"
        ),
        excludeText = listOf(
            "跳过引导", "跳过教程", "跳过设置", "跳过登录", "跳过注册", "跳过验证", "跳过绑定",
            "跳过实名", "跳过新手", "下一步", "开始使用", "开始体验", "立即体验"
        ),
        apps = emptyList()
    )
}
