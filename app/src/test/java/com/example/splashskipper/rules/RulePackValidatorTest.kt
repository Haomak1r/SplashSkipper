package com.example.splashskipper.rules

import com.example.splashskipper.engine.CompiledRules
import com.example.splashskipper.engine.SessionTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RulePackValidatorTest {

    private fun assetJson(): String {
        val candidates = listOf(File("src/main/assets/rules.json"), File("app/src/main/assets/rules.json"))
        return candidates.firstOrNull { it.isFile }?.readText(Charsets.UTF_8)
            ?: error("rules.json not found from ${File(".").absolutePath}")
    }

    private fun validPack(): RulePackDto {
        val result = RulePackValidator.parseAndValidate(assetJson())
        assertTrue("bundled rules.json should be valid: ${result.errors}", result.isValid)
        return result.pack!!
    }

    @Test
    fun bundledRulesAreValidAndCompile() {
        val pack = validPack()
        assertEquals(RulePackValidator.SCHEMA_VERSION, pack.schemaVersion)
        assertEquals("1.0.0", pack.version)
        assertEquals(7000L, pack.launchWindowMs)
        assertEquals(150L, pack.scanThrottleMs)
        assertEquals(45, pack.maxScans)
        assertEquals(5000L, pack.cooldownMs)
        assertFalse(pack.allowWeakText)
        assertEquals(65, pack.minScore)
        assertTrue(pack.apps.any { it.packageName == "com.example.fixture" })
        assertFalse("must not pretend any real third-party app is verified", pack.apps.any { it.packageName != "com.example.fixture" })

        val compiled = CompiledRules.compile(pack)
        val global = compiled.forPackage("com.example.any")
        assertEquals("rules@1.0.0", global.ruleId)
        assertFalse(global.allowWeakText)
        assertEquals(65, global.minScore)
        val fixture = compiled.forPackage("com.example.fixture")
        assertTrue(fixture.isAppOverride)
        assertTrue(fixture.allowWeakText)
        assertEquals(40, fixture.minScore)
        assertTrue(fixture.ruleId.endsWith("+app:com.example.fixture"))
        assertTrue(fixture.weakText.isNotEmpty())
        assertTrue(fixture.viewIds.isNotEmpty())
    }

    @Test
    fun fallbackPackIsValidAndConservative() {
        val fallback = FallbackRulePack.create()
        assertTrue(RulePackValidator.validate(fallback).isEmpty())
        val compiled = CompiledRules.compile(fallback)
        val rules = compiled.forPackage("com.example.whatever")
        assertFalse(rules.allowWeakText)
        assertTrue(rules.weakText.isEmpty())
        assertTrue(rules.viewIds.isEmpty())
        assertEquals(SessionTracker.MIN_CLICK_COOLDOWN_MS, rules.cooldownMs)
        assertTrue(rules.strongText.isNotEmpty())
    }

    @Test
    fun invalidJsonFailsSafely() {
        val broken = RulePackValidator.parseAndValidate("{ not valid json")
        assertNull(broken.pack)
        assertFalse(broken.isValid)
        assertTrue(broken.errors.isNotEmpty())

        val blank = RulePackValidator.parseAndValidate("   ")
        assertNull(blank.pack)

        val huge = RulePackValidator.parseAndValidate("x".repeat(RulePackValidator.MAX_JSON_CHARS + 1))
        assertNull(huge.pack)
        assertTrue(huge.errors.first().contains("exceeds"))
    }

    @Test
    fun unknownFieldsSuchAsScriptsAreRejected() {
        val withScript = assetJson().replaceFirst("{", "{\n  \"script\": \"alert(1)\",")
        val result = RulePackValidator.parseAndValidate(withScript)
        assertNull(result.pack)
        assertFalse(result.isValid)
    }

    @Test
    fun schemaVersionAndNumericRangesAreValidated() {
        val base = validPack()
        assertTrue(RulePackValidator.validate(base.copy(schemaVersion = 2)).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(version = "bad version!")).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(version = "v".repeat(40))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(launchWindowMs = 999)).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(launchWindowMs = 15001)).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(scanThrottleMs = 49)).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(scanThrottleMs = 2001)).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(maxScans = 0)).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(maxScans = 301)).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(cooldownMs = 4999)).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(cooldownMs = 60_001)).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(minScore = -1)).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(minScore = 501)).isNotEmpty())
    }

    @Test
    fun safeRegionIsValidated() {
        val base = validPack()
        assertTrue(RulePackValidator.validate(base.copy(safeRegion = SafeRegionDto(0.6, 0.0, 0.5, 0.3))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(safeRegion = SafeRegionDto(-0.1, 0.0, 1.0, 0.3))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(safeRegion = SafeRegionDto(0.5, 0.0, 1.1, 0.3))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(safeRegion = SafeRegionDto(0.5, 0.3, 1.0, 0.3))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(safeRegion = SafeRegionDto(0.5, 0.0, 0.505, 0.3))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(safeRegion = SafeRegionDto(0.5, 0.0, 1.0, 1.0))).isEmpty())
    }

    @Test
    fun patternsAreValidatedAgainstBadRegexAndWidth() {
        val base = validPack()
        assertTrue(RulePackValidator.validate(base.copy(strongText = listOf("("))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(strongText = listOf(".*跳过.*"))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(strongText = listOf(".+"))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(strongText = listOf("(?=跳过)跳过"))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(strongText = listOf("^跳过$".repeat(60)))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(strongText = listOf(""))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(descriptions = listOf("^跳过\u0007$"))).isNotEmpty())
        val tooMany = List(RulePackValidator.MAX_PATTERNS_PER_LIST + 1) { "^跳过广告$" }
        assertTrue(RulePackValidator.validate(base.copy(viewIds = tooMany)).isNotEmpty())
    }

    @Test
    fun literalListsAreValidated() {
        val base = validPack()
        assertTrue(RulePackValidator.validate(base.copy(negativeText = listOf(" "))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(negativeText = listOf("下载".repeat(20)))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(excludeText = listOf("a".repeat(40)))).isNotEmpty())
        val tooMany = List(RulePackValidator.MAX_LITERALS_PER_LIST + 1) { "下载" }
        assertTrue(RulePackValidator.validate(base.copy(negativeText = tooMany)).isNotEmpty())
    }

    @Test
    fun appOverridesAreValidated() {
        val base = validPack()
        val fixture = base.apps.first()
        assertTrue(RulePackValidator.validate(base.copy(apps = listOf(fixture.copy(packageName = "nodot")))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(apps = listOf(fixture.copy(packageName = "com.1bad.pkg")))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(apps = listOf(fixture.copy(packageName = "com.a b.c")))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(apps = listOf(fixture, fixture))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(apps = listOf(fixture.copy(minScore = 999)))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(apps = listOf(fixture.copy(cooldownMs = 100)))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(apps = listOf(fixture.copy(launchWindowMs = 99999)))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(apps = listOf(fixture.copy(weakText = listOf("("))))).isNotEmpty())
        assertTrue(RulePackValidator.validate(base.copy(apps = listOf(fixture.copy(safeRegion = SafeRegionDto(0.9, 0.0, 0.1, 1.0))))).isNotEmpty())
    }

    @Test
    fun mergedEffectiveRulesKeepGlobalSafetyKeywords() {
        val pack = validPack()
        val compiled = CompiledRules.compile(pack)
        val global = compiled.forPackage("com.example.other")
        val fixture = compiled.forPackage("com.example.fixture")

        // App-level lists are additive; global negative/exclude words are never removed.
        assertEquals(pack.negativeText.size, global.negativeText.size)
        assertTrue(fixture.negativeText.containsAll(global.negativeText))
        assertEquals(pack.excludeText.size, global.excludeText.size)
        assertTrue(fixture.excludeText.containsAll(global.excludeText))
        assertTrue(fixture.excludeText.size > global.excludeText.size)

        // App override timing/safe region fall back to global values when not specified.
        assertEquals(global.timing(), fixture.timing())
        assertEquals(global.safeRegion, fixture.safeRegion)
        assertNotNull(compiled.appOverridePackages())
        assertEquals(setOf("com.example.fixture"), compiled.appOverridePackages())
    }
}
