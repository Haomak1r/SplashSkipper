package com.example.splashskipper.rules

import android.content.Context
import com.example.splashskipper.BuildConfig
import com.example.splashskipper.diagnostics.SafeLog
import com.example.splashskipper.engine.CompiledRules

data class LoadedRules(
    val compiled: CompiledRules,
    val pack: RulePackDto,
    val version: String,
    val isFallback: Boolean,
    val errors: List<String>
)

/**
 * Loads the bundled static rules.json, validates schema/patterns and compiles RE2/J patterns once.
 * Any failure (missing asset, invalid JSON, out-of-range numbers, bad regex) falls back to the
 * conservative built-in pack and never crashes.
 */
class RuleRepository(private val context: Context) {

    val loaded: LoadedRules = load()

    val version: String get() = loaded.version
    val isFallback: Boolean get() = loaded.isFallback

    private fun load(): LoadedRules {
        val jsonText = runCatching {
            context.assets.open(RULES_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()
        if (jsonText == null) return fallback(listOf("rules.json missing or unreadable"))

        val result = RulePackValidator.parseAndValidate(jsonText)
        val parsed = result.pack
        if (!result.isValid || parsed == null) {
            return fallback(result.errors.ifEmpty { listOf("invalid rules") })
        }

        var pack = parsed
        if (BuildConfig.DEBUG) pack = injectDebugFixtureOverride(pack)

        val compiled = try {
            CompiledRules.compile(pack)
        } catch (t: Throwable) {
            return fallback(listOf("compile failed: ${t.javaClass.simpleName}"))
        }
        SafeLog.d("RuleRepository", "loaded rules version=${pack.version} debug=${BuildConfig.DEBUG}")
        return LoadedRules(compiled, pack, pack.version, isFallback = false, errors = emptyList())
    }

    private fun fallback(errors: List<String>): LoadedRules {
        val pack = FallbackRulePack.create()
        val compiled = CompiledRules.compile(pack)
        SafeLog.w("RuleRepository", "fallback rules in use (errors=${errors.size})")
        return LoadedRules(compiled, pack, pack.version, isFallback = true, errors = errors)
    }

    /**
     * Debug only: copy the generic com.example.fixture app override onto this app's package so the
     * built-in simulated splash screen (debug source set) can exercise viewId / weak-rule paths.
     * Release builds never add this override.
     */
    private fun injectDebugFixtureOverride(pack: RulePackDto): RulePackDto {
        val selfPkg = context.packageName
        if (pack.apps.any { it.packageName == selfPkg }) return pack
        val template = pack.apps.firstOrNull { it.packageName == FIXTURE_PACKAGE } ?: AppOverrideDto(
            packageName = FIXTURE_PACKAGE,
            allowWeakText = true,
            minScore = 40,
            weakText = listOf("^跳过$", "^关闭$", "^[×✕x]$")
        )
        return pack.copy(apps = pack.apps + template.copy(packageName = selfPkg))
    }

    companion object {
        const val RULES_ASSET = "rules.json"
        const val FIXTURE_PACKAGE = "com.example.fixture"
    }
}
