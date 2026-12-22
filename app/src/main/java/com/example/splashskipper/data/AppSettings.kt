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
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Version of the in-app accessibility disclosure text. Bump when the text changes. */
const val DISCLOSURE_VERSION = 1

@Serializable
data class AppConfig(
    val selected: Boolean = false,
    /** false = preview mode ("只识别、不点击"); true = auto click. Default is preview. */
    val autoClick: Boolean = false,
    /** Set once a preview match (MATCH_ONLY) has been observed; required before weak rules may click. */
    val everMatchedInPreview: Boolean = false
)

data class AppSettings(
    val consentAccepted: Boolean = false,
    val consentVersion: Int = 0,
    val consentAcceptedAtMs: Long = 0L,
    val onboardingDismissed: Boolean = false,
    val serviceSetupAcknowledged: Boolean = false,
    val masterEnabled: Boolean = false,
    val apps: Map<String, AppConfig> = emptyMap(),
    val ruleVersion: String = ""
) {
    val whitelist: Set<String> get() = apps.filterValues { it.selected }.keys

    fun configOf(packageName: String): AppConfig = apps[packageName] ?: AppConfig()

    val selectedCount: Int get() = apps.values.count { it.selected }
}

@Serializable
private data class AppConfigsWrapper(val apps: Map<String, AppConfig> = emptyMap())

/**
 * Local-only settings backed by Preferences DataStore. All data stays in app-private storage.
 * Write failures are swallowed (except coroutine cancellation) so a disk error never crashes the
 * accessibility service or UI; the in-memory flow simply keeps the previous value.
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

    init {
        scope.launch(Dispatchers.IO) {
            dataStore.data
                .catch { emit(emptyPreferences()) }
                .collect { prefs ->
                    _state.value = parse(prefs)
                    _loaded.value = true
                }
        }
    }

    /** Fire-and-forget helper used by the accessibility service engine thread. */
    fun enqueueMarkPreviewMatched(packageName: String) {
        scope.launch(Dispatchers.IO) { markPreviewMatched(packageName) }
    }

    private suspend fun safeEdit(block: (MutablePreferences) -> Unit) {
        try {
            dataStore.edit { prefs -> block(prefs) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Local persistence failure: keep running with the previous in-memory value.
        }
    }

    private fun parse(prefs: Preferences): AppSettings = AppSettings(
        consentAccepted = prefs[KEY_CONSENT_ACCEPTED] ?: false,
        consentVersion = prefs[KEY_CONSENT_VERSION] ?: 0,
        consentAcceptedAtMs = prefs[KEY_CONSENT_ACCEPTED_AT] ?: 0L,
        onboardingDismissed = prefs[KEY_ONBOARDING_DISMISSED] ?: false,
        serviceSetupAcknowledged = prefs[KEY_SERVICE_SETUP_ACK] ?: false,
        masterEnabled = prefs[KEY_MASTER_ENABLED] ?: false,
        apps = parseApps(prefs),
        ruleVersion = prefs[KEY_RULE_VERSION].orEmpty()
    )

    suspend fun acceptConsent(version: Int, nowMs: Long) {
        safeEdit { prefs ->
            prefs[KEY_CONSENT_ACCEPTED] = true
            prefs[KEY_CONSENT_VERSION] = version
            prefs[KEY_CONSENT_ACCEPTED_AT] = nowMs
            prefs[KEY_ONBOARDING_DISMISSED] = false
            // Consenting in onboarding enables the engine switch; the service still needs manual system enable.
            prefs[KEY_MASTER_ENABLED] = true
        }
    }

    suspend fun withdrawConsent() {
        safeEdit { prefs ->
            prefs[KEY_CONSENT_ACCEPTED] = false
            prefs[KEY_CONSENT_VERSION] = 0
            prefs[KEY_CONSENT_ACCEPTED_AT] = 0L
            prefs[KEY_MASTER_ENABLED] = false
        }
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean) {
        safeEdit { prefs -> prefs[KEY_ONBOARDING_DISMISSED] = dismissed }
    }

    suspend fun setServiceSetupAcknowledged(acknowledged: Boolean) {
        safeEdit { prefs -> prefs[KEY_SERVICE_SETUP_ACK] = acknowledged }
    }

    suspend fun setMasterEnabled(enabled: Boolean) {
        safeEdit { prefs -> prefs[KEY_MASTER_ENABLED] = enabled }
    }

    suspend fun setAppSelected(packageName: String, selected: Boolean) {
        safeEdit { prefs ->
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
    }

    suspend fun setAppAutoClick(packageName: String, autoClick: Boolean) {
        safeEdit { prefs ->
            val apps = parseApps(prefs).toMutableMap()
            val current = apps[packageName]
            if (current != null && current.selected) {
                apps[packageName] = current.copy(autoClick = autoClick, selected = true)
                prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
            }
        }
    }

    suspend fun markPreviewMatched(packageName: String) {
        safeEdit { prefs ->
            val apps = parseApps(prefs).toMutableMap()
            val current = apps[packageName]
            if (current != null && !current.everMatchedInPreview) {
                apps[packageName] = current.copy(everMatchedInPreview = true)
                prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
            }
        }
    }

    suspend fun clearAllSelections() {
        safeEdit { prefs ->
            val apps = parseApps(prefs).mapValues { (_, cfg) -> cfg.copy(selected = false, autoClick = false) }
            prefs[KEY_APP_CONFIGS] = json.encodeToString(AppConfigsWrapper(apps))
        }
    }

    suspend fun recordRuleVersion(version: String) {
        safeEdit { prefs -> prefs[KEY_RULE_VERSION] = version }
    }

    private fun parseApps(prefs: Preferences): Map<String, AppConfig> {
        val raw = prefs[KEY_APP_CONFIGS].orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching { json.decodeFromString<AppConfigsWrapper>(raw).apps }.getOrDefault(emptyMap())
    }

    private companion object {
        val KEY_CONSENT_ACCEPTED = booleanPreferencesKey("consent_accepted")
        val KEY_CONSENT_VERSION = intPreferencesKey("consent_version")
        val KEY_CONSENT_ACCEPTED_AT = longPreferencesKey("consent_accepted_at_ms")
        val KEY_ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
        val KEY_SERVICE_SETUP_ACK = booleanPreferencesKey("service_setup_acknowledged")
        val KEY_MASTER_ENABLED = booleanPreferencesKey("master_enabled")
        val KEY_APP_CONFIGS = stringPreferencesKey("app_configs")
        val KEY_RULE_VERSION = stringPreferencesKey("rule_version")
    }
}
