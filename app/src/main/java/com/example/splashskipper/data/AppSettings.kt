package com.example.splashskipper.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Version of the in-app accessibility disclosure text. Bump when the text changes.
 * Version 2 adds the default-launcher window-switch leave signal note.
 * Version 3 adds the per-app interception statistics note and the optional accidental-jump guard
 * note (foreground package name only, no content).
 */
const val DISCLOSURE_VERSION = 3

/**
 * A stored consent is effective when it was given for the current disclosure version, OR when
 * the user already completed the first-run setup wizard: completed setups keep their consent
 * across disclosure-version bumps (the stored version is silently refreshed in the background;
 * major changes are communicated via release notes). Only users who never completed the wizard
 * with an outdated version are asked to re-consent.
 */
fun isConsentEffective(
    storedAccepted: Boolean,
    storedVersion: Int,
    setupCompleted: Boolean = false
): Boolean = storedAccepted && (storedVersion >= DISCLOSURE_VERSION || setupCompleted)

@Serializable
data class AppConfig(
    val selected: Boolean = false,
    /** false = preview mode ("只识别、不点击"); true = auto click. Default is preview. */
    val autoClick: Boolean = false,
    /** Set once a preview match (MATCH_ONLY) has been observed; required before weak rules may click. */
    val everMatchedInPreview: Boolean = false,
    /**
     * Per-app user-defined recognition texts (trimmed literals, 1..16 chars, max 5). Compiled as
     * weak whole-string rules for this app only; empty means "not set". Stored in the apps JSON.
     */
    val customTexts: List<String> = emptyList(),
    /**
     * Per-app "recognition of bare 跳过/关闭/× labels" switch (default off). Only widens which
     * labels are candidates; hard gates are unchanged and a preview match is still required first.
     */
    val allowWeakText: Boolean = false
)

/** Result of adding/removing a per-app custom recognition text in [SettingsRepository]. */
sealed interface CustomTextUpdateResult {
    data class Updated(val customTexts: List<String>) : CustomTextUpdateResult
    data class Rejected(val error: CustomTextError) : CustomTextUpdateResult
    data object SaveFailed : CustomTextUpdateResult
}

data class AppSettings(
    val consentAccepted: Boolean = false,
    val consentVersion: Int = 0,
    val consentAcceptedAtMs: Long = 0L,
    val onboardingDismissed: Boolean = false,
    val serviceSetupAcknowledged: Boolean = false,
    /** True once the first-run setup wizard has been completed (persisted; legacy users migrate to true). */
    val setupCompleted: Boolean = false,
    val masterEnabled: Boolean = false,
    /** System Toast feedback for successful skip / preview recognition (default on). */
    val skipToastEnabled: Boolean = true,
    /** Low-priority foreground keep-alive notification (default on; optional). */
    val keepAliveNotificationEnabled: Boolean = true,
    /** Experimental accidental-jump guard during the launch window (default off). */
    val accidentalJumpGuardEnabled: Boolean = false,
    val apps: Map<String, AppConfig> = emptyMap(),
    val ruleVersion: String = ""
) {
    /**
     * Non-empty when a consent exists but was given for an older disclosure version AND the user
     * never completed the setup wizard. Users who completed setup continue consenting silently.
     */
    val consentOutdated: Boolean
        get() = consentVersion in 1 until DISCLOSURE_VERSION && !setupCompleted

    val whitelist: Set<String> get() = apps.filterValues { it.selected }.keys

    fun configOf(packageName: String): AppConfig = apps[packageName] ?: AppConfig()

    val selectedCount: Int get() = apps.values.count { it.selected }
}

@Serializable
private data class AppConfigsWrapper(val apps: Map<String, AppConfig> = emptyMap())

/**
 * Local-only settings backed by Preferences DataStore. All data stays in app-private storage.
 * Write failures never crash the accessibility service or UI: writes return false so the UI can
 * show "保存失败，请重试", while the in-memory flow keeps the previous value.
 */
class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(AppSettings())
    val state: StateFlow<AppSettings> = _state.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** Serializes local edits in call order (UI + engine) so the optimistic state stays ordered. */
    private val writeMutex = Mutex()

    init {
        scope.launch(Dispatchers.IO) {
            migrateSetupStateIfNeeded()
            dataStore.data
                .catch { emit(emptyPreferences()) }
                .collect { prefs ->
                    _state.value = parse(prefs)
                    _loaded.value = true
                }
        }
    }

    /**
     * One-time upgrade compatibility (v0.4.1): when the setup_completed key does not exist yet,
     * legacy users who already accepted consent are marked as setup-completed so they never see
     * the first-run wizard. Completed-setup users with an older consent version are treated as
     * continuing to consent, so their stored consent version is silently refreshed to the current
     * disclosure version in the background.
     */
    private suspend fun migrateSetupStateIfNeeded() {
        val snapshot = try {
            dataStore.data.first()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        val hasSetupKey = snapshot.contains(KEY_SETUP_COMPLETED)
        val storedAccepted = snapshot[KEY_CONSENT_ACCEPTED] ?: false
        val storedVersion = snapshot[KEY_CONSENT_VERSION] ?: 0
        val effectiveSetup = if (hasSetupKey) {
            snapshot[KEY_SETUP_COMPLETED] ?: false
        } else {
            storedAccepted
        }
        val needsSetupWrite = !hasSetupKey
        val needsConsentSync = effectiveSetup && storedAccepted && storedVersion < DISCLOSURE_VERSION
        if (!needsSetupWrite && !needsConsentSync) return
        try {
            val updated = dataStore.edit { prefs ->
                if (!prefs.contains(KEY_SETUP_COMPLETED)) {
                    prefs[KEY_SETUP_COMPLETED] = prefs[KEY_CONSENT_ACCEPTED] ?: false
                }
                val setup = prefs[KEY_SETUP_COMPLETED] ?: false
                val accepted = prefs[KEY_CONSENT_ACCEPTED] ?: false
                if (setup && accepted && (prefs[KEY_CONSENT_VERSION] ?: 0) < DISCLOSURE_VERSION) {
                    prefs[KEY_CONSENT_VERSION] = DISCLOSURE_VERSION
                }
            }
            _state.value = parse(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Never crash on storage errors; the normal collector will still emit stored state.
        }
    }

    /** Fire-and-forget helper used by the accessibility service engine thread. */
    fun enqueueMarkPreviewMatched(packageName: String) {
        scope.launch(Dispatchers.IO) { markPreviewMatched(packageName) }
    }

    /**
     * Applies an edit and returns true only when DataStore persisted it. On success the in-memory
     * state is updated immediately from the persisted snapshot so callers awaiting state changes
     * do not depend on collector scheduling.
     */
    private suspend fun safeEdit(block: (MutablePreferences) -> Unit): Boolean = writeMutex.withLock {
        try {
            val updated = dataStore.edit { prefs -> block(prefs) }
            _state.value = parse(updated)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Local persistence failure: keep running with the previous in-memory value.
            false
        }
    }

    private fun parse(prefs: Preferences): AppSettings {
        val storedAccepted = prefs[KEY_CONSENT_ACCEPTED] ?: false
        val storedVersion = prefs[KEY_CONSENT_VERSION] ?: 0
        val setupCompleted = prefs[KEY_SETUP_COMPLETED] ?: false
        return AppSettings(
            consentAccepted = isConsentEffective(storedAccepted, storedVersion, setupCompleted),
            consentVersion = storedVersion,
            consentAcceptedAtMs = prefs[KEY_CONSENT_ACCEPTED_AT] ?: 0L,
            onboardingDismissed = prefs[KEY_ONBOARDING_DISMISSED] ?: false,
            serviceSetupAcknowledged = prefs[KEY_SERVICE_SETUP_ACK] ?: false,
            setupCompleted = setupCompleted,
            masterEnabled = prefs[KEY_MASTER_ENABLED] ?: false,
            skipToastEnabled = prefs[KEY_SKIP_TOAST_ENABLED] ?: true,
            keepAliveNotificationEnabled = prefs[KEY_KEEP_ALIVE_NOTIFICATION_ENABLED] ?: true,
            accidentalJumpGuardEnabled = prefs[KEY_ACCIDENTAL_JUMP_GUARD_ENABLED] ?: false,
            apps = parseApps(prefs),
            ruleVersion = prefs[KEY_RULE_VERSION].orEmpty()
        )
    }

    suspend fun acceptConsent(version: Int, nowMs: Long): Boolean = safeEdit { prefs ->
        prefs[KEY_CONSENT_ACCEPTED] = true
        prefs[KEY_CONSENT_VERSION] = version
        prefs[KEY_CONSENT_ACCEPTED_AT] = nowMs
        prefs[KEY_ONBOARDING_DISMISSED] = false
        // Consenting in onboarding enables the engine switch; the service still needs manual system enable.
        prefs[KEY_MASTER_ENABLED] = true
    }

    suspend fun withdrawConsent(): Boolean = safeEdit { prefs ->
        prefs[KEY_CONSENT_ACCEPTED] = false
        prefs[KEY_CONSENT_VERSION] = 0
        prefs[KEY_CONSENT_ACCEPTED_AT] = 0L
        prefs[KEY_MASTER_ENABLED] = false
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean): Boolean = safeEdit { prefs ->
        prefs[KEY_ONBOARDING_DISMISSED] = dismissed
    }

    suspend fun setServiceSetupAcknowledged(acknowledged: Boolean): Boolean = safeEdit { prefs ->
        prefs[KEY_SERVICE_SETUP_ACK] = acknowledged
    }

    suspend fun setMasterEnabled(enabled: Boolean): Boolean = safeEdit { prefs ->
        prefs[KEY_MASTER_ENABLED] = enabled
    }

    suspend fun setSkipToastEnabled(enabled: Boolean): Boolean = safeEdit { prefs ->
        prefs[KEY_SKIP_TOAST_ENABLED] = enabled
    }

    suspend fun setKeepAliveNotificationEnabled(enabled: Boolean): Boolean = safeEdit { prefs ->
        prefs[KEY_KEEP_ALIVE_NOTIFICATION_ENABLED] = enabled
    }

    suspend fun setAccidentalJumpGuardEnabled(enabled: Boolean): Boolean = safeEdit { prefs ->
        prefs[KEY_ACCIDENTAL_JUMP_GUARD_ENABLED] = enabled
    }

    /**
     * Persists wizard completion. Completing also marks the legacy onboarding flags acknowledged
     * and silently refreshes an outdated stored consent version for already-consented users.
     */
    suspend fun setSetupCompleted(completed: Boolean): Boolean = safeEdit { prefs ->
        prefs[KEY_SETUP_COMPLETED] = completed
        if (completed) {
            prefs[KEY_ONBOARDING_DISMISSED] = true
            prefs[KEY_SERVICE_SETUP_ACK] = true
            val accepted = prefs[KEY_CONSENT_ACCEPTED] ?: false
            if (accepted && (prefs[KEY_CONSENT_VERSION] ?: 0) < DISCLOSURE_VERSION) {
                prefs[KEY_CONSENT_VERSION] = DISCLOSURE_VERSION
            }
        }
    }

    /**
     * Wizard "自动点击 / 仅识别" mode for all currently selected apps in one atomic DataStore edit.
     * Unselected apps are untouched; custom texts and preview markers are preserved.
     */
    suspend fun setAllSelectedAutoClick(autoClick: Boolean): Boolean = safeEdit { prefs ->
        val apps = parseApps(prefs).toMutableMap()
        for ((packageName, cfg) in apps.toMap()) {
            if (cfg.selected && cfg.autoClick != autoClick) {
                apps[packageName] = cfg.copy(autoClick = autoClick)
            }
        }
        prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
    }

    suspend fun setAppSelected(packageName: String, selected: Boolean): Boolean = safeEdit { prefs ->
        val apps = parseApps(prefs).toMutableMap()
        val current = apps[packageName] ?: AppConfig()
        apps[packageName] = if (selected) {
            // Newly selected apps start in preview mode.
            current.copy(selected = true, autoClick = if (current.selected) current.autoClick else false)
        } else {
            current.copy(selected = false, autoClick = false)
        }
        prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
    }

    suspend fun setAppAutoClick(packageName: String, autoClick: Boolean): Boolean = safeEdit { prefs ->
        val apps = parseApps(prefs).toMutableMap()
        val current = apps[packageName]
        if (current != null && current.selected) {
            apps[packageName] = current.copy(autoClick = autoClick, selected = true)
            prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
        }
    }

    /**
     * Enables/disables the per-app "recognize bare 跳过/关闭/× labels" switch. Enabling resets
     * that app's weak-rule preview confirmation marker (everMatchedInPreview = false), so the
     * next weak match is only recorded until the user confirms one preview match.
     */
    suspend fun setAppAllowWeakText(packageName: String, allow: Boolean): Boolean = safeEdit { prefs ->
        val apps = parseApps(prefs).toMutableMap()
        val current = apps[packageName] ?: AppConfig()
        val updated = current.copy(
            allowWeakText = allow,
            everMatchedInPreview = if (allow) false else current.everMatchedInPreview
        )
        if (packageName !in apps || updated != current) {
            apps[packageName] = updated
            prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
        }
    }

    suspend fun markPreviewMatched(packageName: String): Boolean = safeEdit { prefs ->
        val apps = parseApps(prefs).toMutableMap()
        val current = apps[packageName]
        if (current != null && !current.everMatchedInPreview) {
            apps[packageName] = current.copy(everMatchedInPreview = true)
            prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
        }
    }

    suspend fun clearAllSelections(): Boolean = safeEdit { prefs ->
        val apps = parseApps(prefs).mapValues { (_, cfg) -> cfg.copy(selected = false, autoClick = false) }
        prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
    }

    /**
     * Batch operation "全选（仅识别）": marks every launchable package in [packageNames] as
     * selected in preview mode (selected = true, autoClick = false) in one atomic DataStore edit.
     * Existing custom texts and preview markers are preserved; packages not listed stay untouched.
     */
    suspend fun selectAllForPreview(packageNames: Collection<String>): Boolean = safeEdit { prefs ->
        val apps = parseApps(prefs).toMutableMap()
        for (packageName in packageNames) {
            val current = apps[packageName] ?: AppConfig()
            apps[packageName] = current.copy(selected = true, autoClick = false)
        }
        prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
    }

    /**
     * Batch operation "全部设为仅识别": turns off autoClick for every currently selected app in
     * one atomic DataStore edit. Selection state, custom texts and everMatchedInPreview are kept.
     */
    suspend fun disableAllAutoClick(): Boolean = safeEdit { prefs ->
        val apps = parseApps(prefs).toMutableMap()
        for ((packageName, cfg) in apps.toMap()) {
            if (cfg.selected && cfg.autoClick) {
                apps[packageName] = cfg.copy(autoClick = false)
            }
        }
        prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
    }

    /**
     * Adds one custom recognition text for [packageName]. Validation and the read-modify-write
     * happen inside the DataStore edit transaction under [writeMutex]; rejected input never
     * modifies stored data, and persistence failures return [CustomTextUpdateResult.SaveFailed].
     * Adding a custom text introduces a new weak literal, so the app's weak-rule preview
     * confirmation marker is reset: the next weak match is only recorded (WEAK_RULE_NEEDS_PREVIEW)
     * until the user has confirmed one preview match for the updated configuration.
     */
    suspend fun addAppCustomText(packageName: String, rawText: String): CustomTextUpdateResult =
        writeMutex.withLock {
            var result: CustomTextUpdateResult = CustomTextUpdateResult.SaveFailed
            try {
                val updated = dataStore.edit { prefs ->
                    val apps = parseApps(prefs).toMutableMap()
                    val current = apps[packageName] ?: AppConfig()
                    when (val add = CustomTextRules.add(current.customTexts, rawText)) {
                        is CustomTextAddResult.Rejected -> {
                            result = CustomTextUpdateResult.Rejected(add.error)
                        }
                        is CustomTextAddResult.Added -> {
                            apps[packageName] = current.copy(
                                customTexts = add.texts,
                                everMatchedInPreview = false
                            )
                            prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
                            result = CustomTextUpdateResult.Updated(add.texts)
                        }
                    }
                }
                _state.value = parse(updated)
                result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CustomTextUpdateResult.SaveFailed
            }
        }

    /** Removes one stored custom recognition text for [packageName]; unknown texts are a no-op. */
    suspend fun removeAppCustomText(packageName: String, rawText: String): CustomTextUpdateResult =
        writeMutex.withLock {
            var result: CustomTextUpdateResult = CustomTextUpdateResult.SaveFailed
            try {
                val updated = dataStore.edit { prefs ->
                    val apps = parseApps(prefs).toMutableMap()
                    val current = apps[packageName] ?: AppConfig()
                    val remaining = CustomTextRules.remove(current.customTexts, rawText)
                    if (remaining != current.customTexts) {
                        apps[packageName] = current.copy(customTexts = remaining)
                        prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
                    }
                    result = CustomTextUpdateResult.Updated(remaining)
                }
                _state.value = parse(updated)
                result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CustomTextUpdateResult.SaveFailed
            }
        }

    suspend fun recordRuleVersion(version: String): Boolean = safeEdit { prefs ->
        prefs[KEY_RULE_VERSION] = version
    }

    /**
     * Atomically replaces the master switch, skip-toast flag and per-app configurations with an
     * imported [backup] in one DataStore `edit {}` transaction. Consent fields, onboarding flags,
     * rule version and records are left untouched. Defensively, every imported app gets
     * `everMatchedInPreview = false` and sanitized custom texts, so a backup can never restore the
     * weak-rule preview confirmation of another environment.
     */
    suspend fun importSettings(backup: SettingsBackupData): Boolean = safeEdit { prefs ->
        val apps = backup.apps.mapValues { (_, cfg) ->
            cfg.copy(
                everMatchedInPreview = false,
                customTexts = CustomTextRules.sanitizeStored(cfg.customTexts)
            )
        }
        prefs[KEY_MASTER_ENABLED] = backup.masterEnabled
        prefs[KEY_SKIP_TOAST_ENABLED] = backup.skipToastEnabled
        prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
    }

    private fun parseApps(prefs: Preferences): Map<String, AppConfig> {
        val raw = prefs[KEY_APP_CONFIGS].orEmpty()
        if (raw.isBlank()) return emptyMap()
        // Defensive sanitization: stored custom texts are always re-validated on read, so legacy
        // or tampered JSON can never bypass the length/count/control-character/duplicate limits.
        return runCatching { json.decodeFromString<AppConfigsWrapper>(raw).apps }
            .getOrDefault(emptyMap())
            .mapValues { (_, cfg) -> cfg.copy(customTexts = CustomTextRules.sanitizeStored(cfg.customTexts)) }
    }

    private companion object {
        val KEY_CONSENT_ACCEPTED = booleanPreferencesKey("consent_accepted")
        val KEY_CONSENT_VERSION = intPreferencesKey("consent_version")
        val KEY_CONSENT_ACCEPTED_AT = longPreferencesKey("consent_accepted_at_ms")
        val KEY_ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
        val KEY_SERVICE_SETUP_ACK = booleanPreferencesKey("service_setup_acknowledged")
        val KEY_SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
        val KEY_MASTER_ENABLED = booleanPreferencesKey("master_enabled")
        val KEY_SKIP_TOAST_ENABLED = booleanPreferencesKey("skip_toast_enabled")
        val KEY_KEEP_ALIVE_NOTIFICATION_ENABLED = booleanPreferencesKey("keep_alive_notification_enabled")
        val KEY_ACCIDENTAL_JUMP_GUARD_ENABLED = booleanPreferencesKey("accidental_jump_guard_enabled")
        val KEY_APP_CONFIGS = stringPreferencesKey("app_configs")
        val KEY_RULE_VERSION = stringPreferencesKey("rule_version")
    }
}
