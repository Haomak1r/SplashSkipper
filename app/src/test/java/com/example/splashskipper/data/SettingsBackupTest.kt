package com.example.splashskipper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SettingsBackupTest {

    private fun appJson(
        selected: Boolean = true,
        autoClick: Boolean = false,
        everMatched: Boolean = false,
        customTexts: String = "[]"
    ): String = """{"selected":$selected,"autoClick":$autoClick,"everMatchedInPreview":$everMatched,"customTexts":$customTexts}"""

    private fun backupJson(
        format: String = SettingsBackup.FORMAT,
        version: String = "1",
        master: String = "true",
        toast: String = "true",
        appsJson: String = """{"com.example.a":${appJson(selected = true, autoClick = true, everMatched = true, customTexts = """["免广告","VIP"]""")}}"""
    ): String = """{"format":"$format","version":$version,"masterEnabled":$master,"skipToastEnabled":$toast,"apps":$appsJson}"""

    private fun assertInvalid(json: String, label: String = json.take(80)) {
        val result = SettingsBackup.parse(json)
        assertTrue("expected Invalid for: $label, got $result", result is BackupParseResult.Invalid)
    }

    @Test
    fun roundTripPreservesSettingsAndNeverExportsConsentOrRecords() {
        val original = AppSettings(
            consentAccepted = true,
            consentVersion = 2,
            consentAcceptedAtMs = 12_345L,
            onboardingDismissed = true,
            serviceSetupAcknowledged = true,
            masterEnabled = true,
            skipToastEnabled = false,
            apps = mapOf(
                "com.example.a" to AppConfig(
                    selected = true,
                    autoClick = true,
                    everMatchedInPreview = true,
                    customTexts = listOf("免广告", "VIP")
                ),
                "com.example.b" to AppConfig(
                    selected = false,
                    autoClick = false,
                    everMatchedInPreview = true,
                    customTexts = listOf("仅识别")
                ),
                "com.example.gone" to AppConfig(
                    selected = true,
                    autoClick = false,
                    everMatchedInPreview = false,
                    customTexts = listOf("限时")
                )
            ),
            ruleVersion = "1.0.0"
        )
        val json = SettingsBackup.toJson(original)
        assertTrue(json.contains("\"format\": \"${SettingsBackup.FORMAT}\""))
        assertTrue(json.contains("\"version\": ${SettingsBackup.VERSION}"))
        assertTrue(json.contains("\"masterEnabled\": true"))
        assertTrue(json.contains("\"skipToastEnabled\": false"))
        // Consent state, onboarding/rule metadata and records are never exported.
        assertFalse(json.contains("consent", ignoreCase = true))
        assertFalse(json.contains("ruleVersion"))
        assertFalse(json.contains("records", ignoreCase = true))
        assertFalse(json.contains("onboarding"))

        val parsed = SettingsBackup.parse(json)
        assertTrue(parsed is BackupParseResult.Valid)
        val backup = (parsed as BackupParseResult.Valid).backup
        assertTrue(backup.masterEnabled)
        assertFalse(backup.skipToastEnabled)
        assertEquals(3, backup.appCount)
        assertEquals(2, backup.selectedCount)
        assertEquals(1, backup.autoClickCount)
        assertEquals(setOf("com.example.a", "com.example.b", "com.example.gone"), backup.apps.keys)

        val a = backup.apps.getValue("com.example.a")
        assertTrue(a.selected)
        assertTrue(a.autoClick)
        assertFalse("everMatchedInPreview must always reset on import", a.everMatchedInPreview)
        assertEquals(listOf("免广告", "VIP"), a.customTexts)

        val b = backup.apps.getValue("com.example.b")
        assertFalse(b.selected)
        assertFalse(b.autoClick)
        assertFalse(b.everMatchedInPreview)
        assertEquals(listOf("仅识别"), b.customTexts)

        val gone = backup.apps.getValue("com.example.gone")
        assertTrue(gone.selected)
        assertFalse(gone.everMatchedInPreview)
        assertEquals(listOf("限时"), gone.customTexts)
    }

    @Test
    fun allowWeakTextIsExportedImportedAndOptionalForOlderBackups() {
        val settings = AppSettings(
            masterEnabled = true,
            apps = mapOf(
                "com.example.a" to AppConfig(selected = true, autoClick = false, allowWeakText = true),
                "com.example.b" to AppConfig(selected = true, autoClick = true, allowWeakText = false)
            )
        )
        val json = SettingsBackup.toJson(settings)
        assertTrue(json.contains("\"allowWeakText\": true"))
        assertTrue(json.contains("\"allowWeakText\": false"))
        val parsed = SettingsBackup.parse(json)
        assertTrue(parsed is BackupParseResult.Valid)
        val backup = (parsed as BackupParseResult.Valid).backup
        assertTrue(backup.apps.getValue("com.example.a").allowWeakText)
        assertFalse(backup.apps.getValue("com.example.b").allowWeakText)
        assertFalse(backup.apps.getValue("com.example.a").everMatchedInPreview)

        // Older files without the optional field stay valid and import as false.
        val legacy = backupJson(appsJson = """{"com.example.a":${appJson()}}""")
        val legacyParsed = SettingsBackup.parse(legacy)
        assertTrue(legacyParsed is BackupParseResult.Valid)
        assertFalse((legacyParsed as BackupParseResult.Valid).backup.apps.getValue("com.example.a").allowWeakText)

        // Wrong type is rejected; unknown extra keys are still rejected.
        assertInvalid(backupJson(appsJson = """{"com.example.a":{"selected":true,"autoClick":false,"everMatchedInPreview":false,"customTexts":[],"allowWeakText":"yes"}}"""))
        assertInvalid(backupJson(appsJson = """{"com.example.a":{"selected":true,"autoClick":false,"everMatchedInPreview":false,"customTexts":[],"allowWeakText":1}}"""))
        assertInvalid(backupJson(appsJson = """{"com.example.a":{"selected":true,"autoClick":false,"everMatchedInPreview":false,"customTexts":[],"allowWeakText":false,"extra":true}}"""))
    }

    @Test
    fun emptyAppsUninstalledPackagesAndTrimmedTextsAreAccepted() {
        val empty = SettingsBackup.toJson(AppSettings(masterEnabled = false, skipToastEnabled = true, apps = emptyMap()))
        val parsedEmpty = SettingsBackup.parse(empty)
        assertTrue(parsedEmpty is BackupParseResult.Valid)
        val emptyBackup = (parsedEmpty as BackupParseResult.Valid).backup
        assertFalse(emptyBackup.masterEnabled)
        assertTrue(emptyBackup.skipToastEnabled)
        assertEquals(0, emptyBackup.appCount)
        assertEquals(0, emptyBackup.selectedCount)
        assertEquals(0, emptyBackup.autoClickCount)
        assertTrue(emptyBackup.apps.isEmpty())

        // Uninstalled (not launchable) packages are kept, and custom texts are trimmed on import.
        val appsJson = """{"com.example.uninstalled":${appJson(selected = true, autoClick = false, everMatched = true, customTexts = """["  免广告  "]""")}}"""
        val parsed = SettingsBackup.parse(backupJson(appsJson = appsJson))
        assertTrue(parsed is BackupParseResult.Valid)
        val backup = (parsed as BackupParseResult.Valid).backup
        val cfg = backup.apps.getValue("com.example.uninstalled")
        assertTrue(cfg.selected)
        assertFalse(cfg.everMatchedInPreview)
        assertEquals(listOf("免广告"), cfg.customTexts)
    }

    @Test
    fun invalidJsonFormatVersionTypesUnknownFieldsAndPackageNamesAreRejected() {
        // Broken / non-object JSON.
        assertInvalid("")
        assertInvalid("   ")
        assertInvalid("not json")
        assertInvalid("[]")
        assertInvalid("null")
        assertInvalid(backupJson() + "{}", "trailing content")
        assertInvalid(backupJson(version = "1.0"), "decimal version")
        assertInvalid(backupJson(version = "-1"), "negative version")

        // Wrong format or version.
        assertInvalid(backupJson(format = "other-format"))
        assertInvalid(backupJson(version = "2"))
        assertInvalid(backupJson(version = "0"))
        assertInvalid(backupJson(version = "\"1\""))

        // Missing fields.
        assertInvalid("""{"format":"${SettingsBackup.FORMAT}","version":1,"skipToastEnabled":true,"apps":{}}""")
        assertInvalid("""{"format":"${SettingsBackup.FORMAT}","version":1,"masterEnabled":true,"apps":{}}""")
        assertInvalid("""{"format":"${SettingsBackup.FORMAT}","version":1,"masterEnabled":true,"skipToastEnabled":true}""")
        assertInvalid(backupJson(appsJson = """{"com.example.a":{"selected":true,"autoClick":false,"everMatchedInPreview":false}}"""))

        // Unknown fields (top-level and per-app) are rejected strictly.
        assertInvalid("""{"format":"${SettingsBackup.FORMAT}","version":1,"masterEnabled":true,"skipToastEnabled":true,"apps":{},"extra":1}""")
        assertInvalid(
            backupJson(
                appsJson = """{"com.example.a":{"selected":true,"autoClick":false,"everMatchedInPreview":false,"customTexts":[],"extra":true}}"""
            )
        )

        // Wrong field types.
        assertInvalid(backupJson(master = "\"true\""))
        assertInvalid(backupJson(toast = "1"))
        assertInvalid(backupJson(appsJson = """[]"""))
        assertInvalid(backupJson(appsJson = """{"com.example.a":null}"""))
        assertInvalid(backupJson(appsJson = """{"com.example.a":{"selected":"true","autoClick":false,"everMatchedInPreview":false,"customTexts":[]}}"""))
        assertInvalid(backupJson(appsJson = """{"com.example.a":{"selected":true,"autoClick":0,"everMatchedInPreview":false,"customTexts":[]}}"""))
        assertInvalid(backupJson(appsJson = """{"com.example.a":{"selected":true,"autoClick":false,"everMatchedInPreview":"no","customTexts":[]}}"""))
        assertInvalid(backupJson(appsJson = """{"com.example.a":{"selected":true,"autoClick":false,"everMatchedInPreview":false,"customTexts":"免广告"}}"""))
        assertInvalid(backupJson(appsJson = """{"com.example.a":{"selected":true,"autoClick":true,"everMatchedInPreview":1,"customTexts":[]}}"""))

        // Invalid package names.
        for (badPkg in listOf("nopkg", "com..x", "1com.x", "../evil", "com.example.", "", "a".repeat(129))) {
            assertInvalid(backupJson(appsJson = """{"$badPkg":${appJson()}}"""), "package [$badPkg]")
        }

        // Too many apps.
        val manyApps = (1..(SettingsBackup.MAX_APPS + 1)).joinToString(",") { i ->
            """"com.example.app$i":${appJson()}"""
        }
        assertInvalid(backupJson(appsJson = "{$manyApps}"), "too many apps")

        // Oversized input.
        assertInvalid(backupJson() + " ".repeat(SettingsBackup.MAX_JSON_CHARS), "oversized json")
    }

    @Test
    fun invalidCustomTextsAreRejectedAndBoundariesAccepted() {
        fun appsWithTexts(textsJson: String): String = """{"com.example.a":${appJson(customTexts = textsJson)}}"""

        // Too many entries (max 5).
        assertInvalid(backupJson(appsJson = appsWithTexts("""["a","b","c","d","e","f"]""")), "six texts")
        // Over-long text (max 16 chars).
        assertInvalid(backupJson(appsJson = appsWithTexts("""["${"a".repeat(17)}"]""")), "17 chars")
        // Control characters / blank / zero-width-only.
        assertInvalid(backupJson(appsJson = appsWithTexts("""["坏\n文案"]""")), "control newline")
        assertInvalid(backupJson(appsJson = appsWithTexts("""["坏\t文案"]""")), "control tab")
        assertInvalid(backupJson(appsJson = appsWithTexts("""["   "]""")), "blank text")
        assertInvalid(backupJson(appsJson = appsWithTexts("""[""]""")), "empty text")
        assertInvalid(backupJson(appsJson = appsWithTexts("""["\u200B\u200B"]""")), "zero-width only")
        // Duplicates after normalization (exact and full-width variant).
        assertInvalid(backupJson(appsJson = appsWithTexts("""["免广告","免广告"]""")), "exact duplicate")
        assertInvalid(backupJson(appsJson = appsWithTexts("""["VIP","ｖｉｐ"]""")), "normalized duplicate")
        assertInvalid(backupJson(appsJson = appsWithTexts("""["免 广告","免　　　广告"]""")), "whitespace duplicate")

        // Positive boundary: exactly 5 texts, one of them 16 characters.
        val valid = backupJson(appsJson = appsWithTexts("""["${"一".repeat(16)}","b","c","d","e"]"""))
        val parsed = SettingsBackup.parse(valid)
        assertTrue("boundary-valid texts should parse: $parsed", parsed is BackupParseResult.Valid)
        assertEquals(
            listOf("一".repeat(16), "b", "c", "d", "e"),
            (parsed as BackupParseResult.Valid).backup.apps.getValue("com.example.a").customTexts
        )
    }

    @Test
    fun optionalLeadingBomIsToleratedOnImport() {
        val parsed = SettingsBackup.parse("\uFEFF" + backupJson())
        assertTrue(parsed is BackupParseResult.Valid)
        assertEquals("com.example.a", (parsed as BackupParseResult.Valid).backup.apps.keys.single())
    }

    @Test
    fun exportFileNameUsesCompactDate() {
        assertEquals("SplashSkipper-settings-20261222.json", SettingsBackup.exportFileName(LocalDate.of(2026, 12, 22)))
        assertEquals("SplashSkipper-settings-20240101.json", SettingsBackup.exportFileName(LocalDate.of(2024, 1, 1)))
        assertTrue(Regex("SplashSkipper-settings-\\d{8}\\.json").matches(SettingsBackup.exportFileName()))
    }
}
