package com.example.splashskipper.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** JSON wire format for settings backup export/import (strict decoding, unknown fields rejected). */
@Serializable
private data class SettingsBackupDto(
    val format: String,
    val version: Int,
    val masterEnabled: Boolean,
    val skipToastEnabled: Boolean,
    val apps: Map<String, AppBackupDto>
)

@Serializable
private data class AppBackupDto(
    val selected: Boolean,
    val autoClick: Boolean,
    val everMatchedInPreview: Boolean,
    val customTexts: List<String>,
    val allowWeakText: Boolean = false
)

/**
 * Validated, import-ready settings backup. Contains only the app's selection/settings: master
 * switch, skip-toast flag and per-app mode/custom texts. It never contains consent state,
 * onboarding flags or records. On import every app's `everMatchedInPreview` is always reset to
 * false so the new environment has to preview-confirm weak rules again.
 */
data class SettingsBackupData(
    val masterEnabled: Boolean,
    val skipToastEnabled: Boolean,
    val apps: Map<String, AppConfig>
) {
    val appCount: Int get() = apps.size
    val selectedCount: Int get() = apps.values.count { it.selected }
    /** Selected apps whose mode is auto click. */
    val autoClickCount: Int get() = apps.values.count { it.selected && it.autoClick }
}

sealed interface BackupParseResult {
    data class Valid(val backup: SettingsBackupData) : BackupParseResult
    data class Invalid(val reason: String) : BackupParseResult
}

/**
 * Pure settings backup serialization + strict validation.
 *
 * Export format (version 1):
 * ```
 * {
 *   "format": "splash-skipper-settings",
 *   "version": 1,
 *   "masterEnabled": true,
 *   "skipToastEnabled": true,
 *   "apps": {
 *     "com.example.app": {
 *       "selected": true, "autoClick": false, "everMatchedInPreview": false,
 *       "customTexts": ["免广告"], "allowWeakText": false
 *     }
 *   }
 * }
 * ```
 * Consent fields (accepted/version/time) and records are deliberately NOT exported. Import is
 * strict: format id, version, field presence/types, unknown fields, package names, app count,
 * JSON size and custom-text rules (via [CustomTextRules]) are all validated; any violation
 * rejects the whole file without producing partial data. Imported `everMatchedInPreview` values
 * are ignored and reset to false.
 */
object SettingsBackup {
    const val FORMAT = "splash-skipper-settings"
    const val VERSION = 1
    const val MAX_JSON_CHARS = 256 * 1024
    const val MAX_APPS = 500
    const val FILE_PREFIX = "SplashSkipper-settings-"

    private const val MAX_PACKAGE_NAME_LENGTH = 128
    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
    private val FILE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd")

    private val exportJson = Json {
        encodeDefaults = true
        prettyPrint = true
    }
    private val strictJson = Json {
        ignoreUnknownKeys = false
        isLenient = false
        coerceInputValues = false
    }

    private val TOP_LEVEL_KEYS = setOf("format", "version", "masterEnabled", "skipToastEnabled", "apps")
    private val APP_KEYS = setOf("selected", "autoClick", "everMatchedInPreview", "customTexts")
    /** Optional since v0.3.1 (older files without it stay valid and import as false). */
    private const val APP_KEY_ALLOW_WEAK_TEXT = "allowWeakText"
    private val APP_KEYS_ALLOWED = APP_KEYS + APP_KEY_ALLOW_WEAK_TEXT

    fun exportFileName(today: LocalDate = LocalDate.now()): String =
        "$FILE_PREFIX${today.format(FILE_DATE)}.json"

    fun toJson(settings: AppSettings): String {
        val dto = SettingsBackupDto(
            format = FORMAT,
            version = VERSION,
            masterEnabled = settings.masterEnabled,
            skipToastEnabled = settings.skipToastEnabled,
            apps = settings.apps.mapValues { (_, cfg) ->
                AppBackupDto(
                    selected = cfg.selected,
                    autoClick = cfg.autoClick,
                    everMatchedInPreview = cfg.everMatchedInPreview,
                    customTexts = CustomTextRules.sanitizeStored(cfg.customTexts),
                    allowWeakText = cfg.allowWeakText
                )
            }
        )
        return exportJson.encodeToString(dto)
    }

    /**
     * Strictly parses + validates a backup JSON. Types are checked on the JSON tree itself so
     * e.g. `"version": "1"` or `"selected": "true"` are rejected (string-for-number/boolean
     * coercion is never allowed). Unknown or missing keys are rejected at every level.
     */
    fun parse(jsonText: String): BackupParseResult {
        val text = if (jsonText.startsWith("\uFEFF")) jsonText.substring(1) else jsonText
        if (text.isBlank()) return BackupParseResult.Invalid("blank")
        if (text.length > MAX_JSON_CHARS) return BackupParseResult.Invalid("too large")
        val root = try {
            strictJson.parseToJsonElement(text)
        } catch (t: Throwable) {
            return BackupParseResult.Invalid("decode failed: ${t.javaClass.simpleName}")
        }
        val obj = root as? JsonObject ?: return BackupParseResult.Invalid("root is not an object")
        if (obj.keys != TOP_LEVEL_KEYS) return BackupParseResult.Invalid("unexpected or missing fields")
        val format = obj.stringOrNull("format") ?: return BackupParseResult.Invalid("format must be a string")
        if (format != FORMAT) return BackupParseResult.Invalid("unsupported format")
        val version = obj.intOrNull("version") ?: return BackupParseResult.Invalid("version must be an integer")
        if (version != VERSION) return BackupParseResult.Invalid("unsupported version")
        val masterEnabled = obj.boolOrNull("masterEnabled") ?: return BackupParseResult.Invalid("masterEnabled must be a boolean")
        val skipToastEnabled = obj.boolOrNull("skipToastEnabled") ?: return BackupParseResult.Invalid("skipToastEnabled must be a boolean")
        val appsObj = obj["apps"] as? JsonObject ?: return BackupParseResult.Invalid("apps must be an object")
        if (appsObj.size > MAX_APPS) return BackupParseResult.Invalid("too many apps")
        val apps = LinkedHashMap<String, AppConfig>(appsObj.size)
        for ((packageName, element) in appsObj) {
            if (packageName.length > MAX_PACKAGE_NAME_LENGTH || !PACKAGE_NAME_REGEX.matches(packageName)) {
                return BackupParseResult.Invalid("invalid package name")
            }
            val appObj = element as? JsonObject ?: return BackupParseResult.Invalid("app entry must be an object")
            val keys = appObj.keys
            if (!keys.containsAll(APP_KEYS) || !APP_KEYS_ALLOWED.containsAll(keys)) {
                return BackupParseResult.Invalid("unexpected or missing app fields")
            }
            val selected = appObj.boolOrNull("selected") ?: return BackupParseResult.Invalid("selected must be a boolean")
            val autoClick = appObj.boolOrNull("autoClick") ?: return BackupParseResult.Invalid("autoClick must be a boolean")
            // The field must be present with a boolean type, but its value is never restored.
            appObj.boolOrNull("everMatchedInPreview") ?: return BackupParseResult.Invalid("everMatchedInPreview must be a boolean")
            val textsArray = appObj["customTexts"] as? JsonArray ?: return BackupParseResult.Invalid("customTexts must be an array")
            val validatedTexts = ArrayList<String>(textsArray.size)
            for (textElement in textsArray) {
                val raw = textElement.stringOrNull() ?: return BackupParseResult.Invalid("custom text must be a string")
                val error = CustomTextRules.validate(raw, validatedTexts)
                if (error != null) {
                    return BackupParseResult.Invalid("invalid custom text: ${error.name}")
                }
                validatedTexts += raw.trim()
            }
            val allowWeakText = if (APP_KEY_ALLOW_WEAK_TEXT in appObj) {
                appObj.boolOrNull(APP_KEY_ALLOW_WEAK_TEXT)
                    ?: return BackupParseResult.Invalid("allowWeakText must be a boolean")
            } else {
                false
            }
            apps[packageName] = AppConfig(
                selected = selected,
                autoClick = autoClick,
                // Security: a backup must never restore the weak-rule preview confirmation.
                everMatchedInPreview = false,
                customTexts = validatedTexts,
                allowWeakText = allowWeakText
            )
        }
        return BackupParseResult.Valid(
            SettingsBackupData(
                masterEnabled = masterEnabled,
                skipToastEnabled = skipToastEnabled,
                apps = apps
            )
        )
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return if (primitive.isString) primitive.content else null
    }

    private fun JsonObject.intOrNull(key: String): Int? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return primitive.content.toIntOrNull()
    }

    private fun JsonObject.boolOrNull(key: String): Boolean? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return when (primitive.content) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }

    private fun JsonElement.stringOrNull(): String? {
        val primitive = this as? JsonPrimitive ?: return null
        return if (primitive.isString) primitive.content else null
    }
}
