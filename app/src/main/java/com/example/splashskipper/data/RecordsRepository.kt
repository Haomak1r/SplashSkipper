package com.example.splashskipper.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

@Serializable
enum class RecordResult(val label: String) {
    MATCH_ONLY("仅匹配（未点击）"),
    CLICK_DISPATCHED("点击已派发"),
    CLICK_VERIFIED_GONE("点击后按钮消失"),
    NO_MATCH("未匹配"),
    SAFE_ABORT("安全中止"),
    CLICK_FAILED("点击失败");

    fun countsAsTrigger(): Boolean =
        this == MATCH_ONLY || this == CLICK_DISPATCHED || this == CLICK_VERIFIED_GONE || this == CLICK_FAILED
}

object ReasonCodes {
    const val PREVIEW_MODE = "PREVIEW_MODE"
    const val WEAK_RULE_NEEDS_PREVIEW = "WEAK_RULE_NEEDS_PREVIEW"
    const val WINDOW_EXPIRED = "WINDOW_EXPIRED"
    const val MAX_SCANS_REACHED = "MAX_SCANS_REACHED"
    const val LEFT_FOREGROUND = "LEFT_FOREGROUND"
    const val SCREEN_OFF = "SCREEN_OFF"
    const val NO_CANDIDATE = "NO_CANDIDATE"
    const val AMBIGUOUS_TARGETS = "AMBIGUOUS_TARGETS"
    const val ROOT_PACKAGE_MISMATCH = "ROOT_PACKAGE_MISMATCH"
    const val ROOT_UNAVAILABLE = "ROOT_UNAVAILABLE"
    const val TREE_INVALID = "TREE_INVALID"
    const val SENSITIVE_PAGE_PASSWORD = "SENSITIVE_PAGE_PASSWORD"
    const val SENSITIVE_PAGE_AUTH = "SENSITIVE_PAGE_AUTH"
    const val ONLY_FULLSCREEN_CLICKABLE = "ONLY_FULLSCREEN_CLICKABLE"
    const val UNCONFIRMED_CLICK_AREA = "UNCONFIRMED_CLICK_AREA"
    const val CLICK_ACTION_RETURNED_FALSE = "CLICK_ACTION_RETURNED_FALSE"
    const val GESTURE_REJECTED = "GESTURE_REJECTED"
    const val GESTURE_NOT_CONFIRMED = "GESTURE_NOT_CONFIRMED"
    const val GESTURE_IN_FLIGHT = "GESTURE_IN_FLIGHT"
    const val NODE_UNAVAILABLE = "NODE_UNAVAILABLE"
    const val CLICK_FAILED = "CLICK_FAILED"
}

/**
 * Minimal local record. Allowed fields only: time, package name, result, rule id, candidate type
 * and an exclusion/failure reason code. No screen text, contentDescription, screenshot or node tree.
 */
@Serializable
data class SkipRecord(
    val id: Long,
    val timestampMs: Long,
    val packageName: String,
    val result: RecordResult,
    val ruleId: String? = null,
    val candidateType: String? = null,
    val reasonCode: String? = null
)

data class RecordsState(
    val records: List<SkipRecord> = emptyList(),
    val totalTriggers: Long = 0L,
    val todayTriggers: Int = 0,
    val todayDate: String = ""
) {
    fun todayTriggersFor(today: String): Int = if (todayDate == today) todayTriggers else 0
}

@Serializable
private data class RecordsWrapper(val records: List<SkipRecord> = emptyList())

/**
 * Local record store backed by Preferences DataStore. At most [MAX_RECORDS] records are kept.
 * All writes are serialized on one background thread so a verification update always follows the
 * record insertion it belongs to.
 */
class RecordsRepository(
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val todayProvider: () -> String = { LocalDate.now().toString() }
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(RecordsState())
    val state: StateFlow<RecordsState> = _state.asStateFlow()

    private val writeExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SplashSkipRecords").apply { isDaemon = true }
    }
    private val writeDispatcher = writeExecutor.asCoroutineDispatcher()
    private val writeScope = CoroutineScope(SupervisorJob() + writeDispatcher)
    private val idCounter = AtomicLong(0L)

    init {
        scope.launch(Dispatchers.IO) {
            dataStore.data
                .catch { emit(emptyPreferences()) }
                .collect { prefs -> _state.value = parse(prefs) }
        }
    }

    fun nextRecordId(): Long {
        val now = clock()
        return idCounter.updateAndGet { prev -> maxOf(prev + 1, now) }
    }

    /** Adds a record asynchronously; writes are applied in call order. */
    fun enqueueAdd(record: SkipRecord) {
        writeScope.launch { addInternal(record) }
    }

    /** Updates only the result field of an existing record (used for post-click verification). */
    fun enqueueUpdateResult(recordId: Long, newResult: RecordResult) {
        writeScope.launch { updateResultInternal(recordId, newResult) }
    }

    suspend fun clearAll() = withContext(writeDispatcher) {
        safeEdit { prefs ->
            prefs[KEY_RECORDS] = json.encodeToString(RecordsWrapper(emptyList()))
            prefs[KEY_TOTAL_TRIGGERS] = 0L
            prefs[KEY_TODAY_TRIGGERS] = 0
            prefs[KEY_TODAY_DATE] = todayProvider()
        }
    }

    private suspend fun addInternal(record: SkipRecord) {
        safeEdit { prefs ->
            val existing = parseRecords(prefs)
            val updated = (listOf(record) + existing).take(MAX_RECORDS)
            prefs[KEY_RECORDS] = json.encodeToString(RecordsWrapper(updated))
            if (record.result.countsAsTrigger()) {
                prefs[KEY_TOTAL_TRIGGERS] = (prefs[KEY_TOTAL_TRIGGERS] ?: 0L) + 1L
                val today = todayProvider()
                val storedDate = prefs[KEY_TODAY_DATE].orEmpty()
                val count = if (storedDate == today) (prefs[KEY_TODAY_TRIGGERS] ?: 0) else 0
                prefs[KEY_TODAY_DATE] = today
                prefs[KEY_TODAY_TRIGGERS] = count + 1
            }
        }
    }

    private suspend fun updateResultInternal(recordId: Long, newResult: RecordResult) {
        safeEdit { prefs ->
            val list = parseRecords(prefs)
            val idx = list.indexOfFirst { it.id == recordId }
            if (idx >= 0) {
                val updated = list.toMutableList()
                updated[idx] = updated[idx].copy(result = newResult)
                prefs[KEY_RECORDS] = json.encodeToString(RecordsWrapper(updated))
            }
        }
    }

    private suspend fun safeEdit(block: (MutablePreferences) -> Unit) {
        try {
            dataStore.edit { prefs -> block(prefs) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Local persistence failure: drop this write instead of crashing the caller.
        }
    }

    private fun parse(prefs: Preferences): RecordsState = RecordsState(
        records = parseRecords(prefs),
        totalTriggers = prefs[KEY_TOTAL_TRIGGERS] ?: 0L,
        todayTriggers = prefs[KEY_TODAY_TRIGGERS] ?: 0,
        todayDate = prefs[KEY_TODAY_DATE].orEmpty()
    )

    private fun parseRecords(prefs: Preferences): List<SkipRecord> {
        val raw = prefs[KEY_RECORDS].orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<RecordsWrapper>(raw).records }
            .getOrDefault(emptyList())
            .sortedByDescending { it.timestampMs }
            .take(MAX_RECORDS)
    }

    companion object {
        const val MAX_RECORDS = 200
        private val KEY_RECORDS = stringPreferencesKey("records_json")
        private val KEY_TOTAL_TRIGGERS = longPreferencesKey("total_triggers")
        private val KEY_TODAY_TRIGGERS = intPreferencesKey("today_triggers")
        private val KEY_TODAY_DATE = stringPreferencesKey("today_date")
    }
}
