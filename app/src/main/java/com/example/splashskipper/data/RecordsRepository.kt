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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@Serializable
enum class RecordResult(val label: String) {
    MATCH_ONLY("仅匹配（未点击）"),
    CLICK_DISPATCHED("点击已派发"),
    CLICK_VERIFIED_GONE("点击后按钮消失"),
    NO_MATCH("未匹配"),
    SAFE_ABORT("安全中止"),
    CLICK_FAILED("点击失败"),
    JUMP_REVERTED("已退出误触跳转");

    fun countsAsTrigger(): Boolean =
        this == MATCH_ONLY || this == CLICK_DISPATCHED || this == CLICK_VERIFIED_GONE || this == CLICK_FAILED
}

/**
 * Per-app interception statistics persisted independently of the 200-record ring list, so evicting
 * old records never decreases these counters. today* values reset when the local date flips.
 */
@Serializable
data class AppStat(
    val todayVerified: Int = 0,
    val totalVerified: Long = 0L,
    val todayReverted: Int = 0,
    val totalReverted: Long = 0L
)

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
    const val GESTURE_CANCELLED = "GESTURE_CANCELLED"
    const val GESTURE_NOT_CONFIRMED = "GESTURE_NOT_CONFIRMED"
    const val GESTURE_IN_FLIGHT = "GESTURE_IN_FLIGHT"
    const val NODE_UNAVAILABLE = "NODE_UNAVAILABLE"
    const val CLICK_FAILED = "CLICK_FAILED"

    /** The click executor callback never arrived within the bounded watchdog window. */
    const val CLICK_RESULT_UNKNOWN = "CLICK_RESULT_UNKNOWN"

    // ---- Near-miss diagnostics (NO_MATCH, at most one per ended session; no screen text) ----
    const val NEAR_MISS_OUTSIDE_REGION = "NEAR_MISS_OUTSIDE_REGION"
    const val NEAR_MISS_TOO_LARGE = "NEAR_MISS_TOO_LARGE"
    const val NEAR_MISS_TOO_SMALL = "NEAR_MISS_TOO_SMALL"
    const val NEAR_MISS_DANGEROUS_CONTEXT = "NEAR_MISS_DANGEROUS_CONTEXT"
    const val WEAK_TEXT_SEEN = "WEAK_TEXT_SEEN"
}

/**
 * Minimal local record. Allowed fields only: time, package name, result, rule id, candidate type,
 * an exclusion/failure/diagnostic reason code and (for near-miss diagnostics) the coarse 3x3 grid
 * cell such as "右下". No screen text, contentDescription, screenshot or node tree is ever stored.
 */
@Serializable
data class SkipRecord(
    val id: Long,
    val timestampMs: Long,
    val packageName: String,
    val result: RecordResult,
    val ruleId: String? = null,
    val candidateType: String? = null,
    val reasonCode: String? = null,
    /** Near-miss diagnostics only: 3x3 grid cell of the rejected candidate ("左上".."右下"). */
    val region: String? = null,
    /** JUMP_REVERTED records only: the landing package that was left via system BACK. */
    val targetPackage: String? = null
)

data class RecordsState(
    val records: List<SkipRecord> = emptyList(),
    val totalTriggers: Long = 0L,
    val todayTriggers: Int = 0,
    val totalVerified: Long = 0L,
    val todayVerified: Int = 0,
    val todayDate: String = "",
    /** Per-package interception / accidental-jump-revert counters (independent of the 200-record list). */
    val perAppStats: Map<String, AppStat> = emptyMap()
) {
    fun todayTriggersFor(today: String): Int = if (todayDate == today) todayTriggers else 0

    fun todayVerifiedFor(today: String): Int = if (todayDate == today) todayVerified else 0
}

@Serializable
private data class RecordsWrapper(val records: List<SkipRecord> = emptyList())

@Serializable
private data class PerAppStatsWrapper(val stats: Map<String, AppStat> = emptyMap())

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

    private val _writeFailure = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val writeFailure: SharedFlow<Unit> = _writeFailure.asSharedFlow()
    private val failureNotified = AtomicBoolean(false)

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

    /** Suspend variant used by tests and callers that need ordering guarantees. */
    suspend fun addRecord(record: SkipRecord) = withContext(writeDispatcher) { addInternal(record) }

    /** Suspend variant used by tests. */
    suspend fun updateResult(recordId: Long, newResult: RecordResult) =
        withContext(writeDispatcher) { updateResultInternal(recordId, newResult) }

    suspend fun clearAll() = withContext(writeDispatcher) {
        safeEdit { prefs ->
            prefs[KEY_RECORDS] = json.encodeToString(RecordsWrapper(emptyList()))
            prefs[KEY_TOTAL_TRIGGERS] = 0L
            prefs[KEY_TODAY_TRIGGERS] = 0
            prefs[KEY_TOTAL_VERIFIED] = 0L
            prefs[KEY_TODAY_VERIFIED] = 0
            prefs[KEY_TODAY_DATE] = todayProvider()
            prefs[KEY_PER_APP_STATS] = json.encodeToString(PerAppStatsWrapper(emptyMap()))
        }
        Unit
    }

    private suspend fun addInternal(record: SkipRecord) {
        safeEdit { prefs ->
            val existing = parseRecords(prefs)
            val updated = (listOf(record) + existing).take(MAX_RECORDS)
            prefs[KEY_RECORDS] = json.encodeToString(RecordsWrapper(updated))
            val today = todayProvider()
            val todayChanged = prefs[KEY_TODAY_DATE].orEmpty() != today
            var stats = readStatsForWrite(prefs, todayChanged)
            ensureToday(prefs, today)
            if (record.result.countsAsTrigger()) {
                prefs[KEY_TOTAL_TRIGGERS] = (prefs[KEY_TOTAL_TRIGGERS] ?: 0L) + 1L
                prefs[KEY_TODAY_TRIGGERS] = (prefs[KEY_TODAY_TRIGGERS] ?: 0) + 1
            }
            if (record.result == RecordResult.CLICK_VERIFIED_GONE) {
                prefs[KEY_TOTAL_VERIFIED] = (prefs[KEY_TOTAL_VERIFIED] ?: 0L) + 1L
                prefs[KEY_TODAY_VERIFIED] = (prefs[KEY_TODAY_VERIFIED] ?: 0) + 1
                val current = stats[record.packageName] ?: AppStat()
                stats = stats + (record.packageName to current.copy(
                    todayVerified = current.todayVerified + 1,
                    totalVerified = current.totalVerified + 1L
                ))
            }
            if (record.result == RecordResult.JUMP_REVERTED) {
                val current = stats[record.packageName] ?: AppStat()
                stats = stats + (record.packageName to current.copy(
                    todayReverted = current.todayReverted + 1,
                    totalReverted = current.totalReverted + 1L
                ))
            }
            if (stats != parsePerAppStats(prefs) || todayChanged) {
                if (stats.isNotEmpty() || prefs.contains(KEY_PER_APP_STATS)) {
                    prefs[KEY_PER_APP_STATS] = json.encodeToString(PerAppStatsWrapper(stats))
                }
            }
        }
    }

    private suspend fun updateResultInternal(recordId: Long, newResult: RecordResult) {
        safeEdit { prefs ->
            val list = parseRecords(prefs)
            val idx = list.indexOfFirst { it.id == recordId }
            val today = todayProvider()
            val todayChanged = prefs[KEY_TODAY_DATE].orEmpty() != today
            var stats = readStatsForWrite(prefs, todayChanged)
            ensureToday(prefs, today)
            if (idx >= 0) {
                val old = list[idx]
                if (old.result != newResult) {
                    val updated = list.toMutableList()
                    updated[idx] = old.copy(result = newResult)
                    prefs[KEY_RECORDS] = json.encodeToString(RecordsWrapper(updated))
                    if (newResult == RecordResult.CLICK_VERIFIED_GONE) {
                        // Only increment when upgrading from another state; repeating the same
                        // verification update must not double count.
                        prefs[KEY_TOTAL_VERIFIED] = (prefs[KEY_TOTAL_VERIFIED] ?: 0L) + 1L
                        prefs[KEY_TODAY_VERIFIED] = (prefs[KEY_TODAY_VERIFIED] ?: 0) + 1
                        val current = stats[old.packageName] ?: AppStat()
                        stats = stats + (old.packageName to current.copy(
                            todayVerified = current.todayVerified + 1,
                            totalVerified = current.totalVerified + 1L
                        ))
                    } else if (newResult == RecordResult.JUMP_REVERTED) {
                        val current = stats[old.packageName] ?: AppStat()
                        stats = stats + (old.packageName to current.copy(
                            todayReverted = current.todayReverted + 1,
                            totalReverted = current.totalReverted + 1L
                        ))
                    }
                }
            }
            if (todayChanged || stats != parsePerAppStats(prefs)) {
                if (stats.isNotEmpty() || prefs.contains(KEY_PER_APP_STATS)) {
                    prefs[KEY_PER_APP_STATS] = json.encodeToString(PerAppStatsWrapper(stats))
                }
            }
        }
    }

    /** Reads per-app stats, clearing today* fields in memory when the local date rolled over. */
    private fun readStatsForWrite(prefs: Preferences, todayChanged: Boolean): Map<String, AppStat> {
        val raw = parsePerAppStatsRaw(prefs)
        return if (todayChanged) {
            raw.mapValues { (_, s) -> s.copy(todayVerified = 0, todayReverted = 0) }
        } else {
            raw
        }
    }

    private fun ensureToday(prefs: MutablePreferences, today: String) {
        if (prefs[KEY_TODAY_DATE].orEmpty() != today) {
            prefs[KEY_TODAY_DATE] = today
            prefs[KEY_TODAY_TRIGGERS] = 0
            prefs[KEY_TODAY_VERIFIED] = 0
        }
    }

    private suspend fun safeEdit(block: (MutablePreferences) -> Unit): Boolean {
        return try {
            dataStore.edit { prefs -> block(prefs) }
            failureNotified.set(false)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Local persistence failure: notify once (not for every failed write) instead of crashing.
            if (failureNotified.compareAndSet(false, true)) {
                _writeFailure.tryEmit(Unit)
            }
            false
        }
    }

    private fun parse(prefs: Preferences): RecordsState = RecordsState(
        records = parseRecords(prefs),
        totalTriggers = prefs[KEY_TOTAL_TRIGGERS] ?: 0L,
        todayTriggers = prefs[KEY_TODAY_TRIGGERS] ?: 0,
        totalVerified = prefs[KEY_TOTAL_VERIFIED] ?: 0L,
        todayVerified = prefs[KEY_TODAY_VERIFIED] ?: 0,
        todayDate = prefs[KEY_TODAY_DATE].orEmpty(),
        perAppStats = parsePerAppStats(prefs)
    )

    /** Per-app stats as shown to the UI: today* fields are zeroed when the stored date is stale. */
    private fun parsePerAppStats(prefs: Preferences): Map<String, AppStat> {
        val raw = parsePerAppStatsRaw(prefs)
        if (raw.isEmpty()) return emptyMap()
        val today = todayProvider()
        if (prefs[KEY_TODAY_DATE].orEmpty() == today) return raw
        return raw.mapValues { (_, s) -> s.copy(todayVerified = 0, todayReverted = 0) }
    }

    private fun parsePerAppStatsRaw(prefs: Preferences): Map<String, AppStat> {
        val raw = prefs[KEY_PER_APP_STATS].orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching { json.decodeFromString<PerAppStatsWrapper>(raw).stats }
            .getOrDefault(emptyMap())
    }

    private fun parseRecords(prefs: Preferences): List<SkipRecord> {
        val raw = prefs[KEY_RECORDS].orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<RecordsWrapper>(raw).records }
            .getOrDefault(emptyList())
            // Old builds wrote uptimeMillis as the timestamp, which the UI rendered as 1970.
            // Those records cannot be repaired, so discard anything before 2020-01-01 UTC.
            .filter { it.timestampMs >= MIN_VALID_TIMESTAMP_MS }
            .sortedByDescending { it.timestampMs }
            .take(MAX_RECORDS)
    }

    companion object {
        const val MAX_RECORDS = 200

        /** 2020-01-01T00:00:00Z — records older than this are treated as corrupt legacy data. */
        const val MIN_VALID_TIMESTAMP_MS = 1577836800000L

        private val KEY_RECORDS = stringPreferencesKey("records_json")
        private val KEY_TOTAL_TRIGGERS = longPreferencesKey("total_triggers")
        private val KEY_TODAY_TRIGGERS = intPreferencesKey("today_triggers")
        private val KEY_TOTAL_VERIFIED = longPreferencesKey("total_verified")
        private val KEY_TODAY_VERIFIED = intPreferencesKey("today_verified")
        private val KEY_TODAY_DATE = stringPreferencesKey("today_date")
        private val KEY_PER_APP_STATS = stringPreferencesKey("per_app_stats_json")
    }
}
