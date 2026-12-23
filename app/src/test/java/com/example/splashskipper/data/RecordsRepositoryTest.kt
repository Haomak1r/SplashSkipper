package com.example.splashskipper.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

class RecordsRepositoryTest {
    private lateinit var tmpDir: File
    private lateinit var scope: CoroutineScope
    private val wallTime = 1_735_000_000_000L // 2024-12-22T...Z
    private val today = "2024-12-22"

    @Before
    fun setUp() {
        tmpDir = Files.createTempDirectory("records-repo-test").toFile()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
        tmpDir.deleteRecursively()
    }

    private fun newStore(file: File = File(tmpDir, "test.preferences_pb")): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })

    private suspend fun awaitState(
        repo: RecordsRepository,
        predicate: (RecordsState) -> Boolean
    ): RecordsState = withTimeout(10_000L) { repo.state.first(predicate) }

    // ---------------------------------------------------------------- E11: verified counters

    @Test
    fun verifiedCountersCountOnceOnAddAndOnUpgrade() = runBlocking {
        val repo = RecordsRepository(newStore(), scope, clock = { wallTime }, todayProvider = { today })
        awaitState(repo) { it.records.isEmpty() && it.totalTriggers == 0L }

        // 1) Adding CLICK_DISPATCHED counts as a trigger but not as verified.
        val id1 = repo.nextRecordId()
        repo.addRecord(
            SkipRecord(
                id = id1,
                timestampMs = wallTime,
                packageName = "com.example.a",
                result = RecordResult.CLICK_DISPATCHED,
                ruleId = "rule.skip",
                candidateType = "STRONG_TEXT"
            )
        )
        val afterDispatch = awaitState(repo) { it.records.size == 1 }
        assertEquals(1, afterDispatch.todayTriggers)
        assertEquals(1L, afterDispatch.totalTriggers)
        assertEquals(0, afterDispatch.todayVerified)
        assertEquals(0L, afterDispatch.totalVerified)

        // 2) Upgrading to CLICK_VERIFIED_GONE increments verified counters exactly once.
        repo.updateResult(id1, RecordResult.CLICK_VERIFIED_GONE)
        val afterVerified = awaitState(repo) { it.records.single().result == RecordResult.CLICK_VERIFIED_GONE }
        assertEquals(1, afterVerified.todayVerified)
        assertEquals(1L, afterVerified.totalVerified)
        assertEquals(1, afterVerified.todayTriggers)
        assertEquals(1L, afterVerified.totalTriggers)

        // 3) Repeating the same update must not double count (ordering through the same write thread:
        //    the next addRecord is only processed after both repeated updates).
        repo.updateResult(id1, RecordResult.CLICK_VERIFIED_GONE)
        repo.updateResult(id1, RecordResult.CLICK_VERIFIED_GONE)

        // 4) Adding a record that is already CLICK_VERIFIED_GONE increments verified directly.
        val id2 = repo.nextRecordId()
        repo.addRecord(
            SkipRecord(
                id = id2,
                timestampMs = wallTime + 1,
                packageName = "com.example.b",
                result = RecordResult.CLICK_VERIFIED_GONE,
                ruleId = "rule.skip",
                candidateType = "VIEW_ID"
            )
        )
        val afterSecondVerified = awaitState(repo) { it.records.size == 2 }
        assertEquals(2, afterSecondVerified.todayVerified)
        assertEquals(2L, afterSecondVerified.totalVerified)
        assertEquals(2, afterSecondVerified.todayTriggers)
        assertEquals(2L, afterSecondVerified.totalTriggers)

        // 5) A repeated update of the already-verified record must not increment again, and a
        //    NO_MATCH record must not count as trigger or verified.
        repo.updateResult(id2, RecordResult.CLICK_VERIFIED_GONE)
        val id3 = repo.nextRecordId()
        repo.addRecord(
            SkipRecord(
                id = id3,
                timestampMs = wallTime + 2,
                packageName = "com.example.c",
                result = RecordResult.NO_MATCH,
                reasonCode = ReasonCodes.MAX_SCANS_REACHED
            )
        )
        val afterNoMatch = awaitState(repo) { it.records.size == 3 }
        assertEquals(2, afterNoMatch.todayVerified)
        assertEquals(2L, afterNoMatch.totalVerified)
        assertEquals(2, afterNoMatch.todayTriggers)
        assertEquals(2L, afterNoMatch.totalTriggers)

        // 6) Upgrade of the NO_MATCH record to verified is a new verified count (+1).
        repo.updateResult(id3, RecordResult.CLICK_VERIFIED_GONE)
        val afterUpgradeNoMatch = awaitState(repo) { s ->
            s.records.firstOrNull { it.id == id3 }?.result == RecordResult.CLICK_VERIFIED_GONE
        }
        assertEquals(3, afterUpgradeNoMatch.todayVerified)
        assertEquals(3L, afterUpgradeNoMatch.totalVerified)

        // 7) clearAll resets records and all counters.
        repo.clearAll()
        val cleared = awaitState(repo) { it.records.isEmpty() && it.totalTriggers == 0L && it.totalVerified == 0L }
        assertEquals(0, cleared.todayTriggers)
        assertEquals(0, cleared.todayVerified)
        assertEquals(today, cleared.todayDate)
    }

    @Test
    fun todayCountersResetWhenDateChanges() = runBlocking {
        var currentDay = "2024-12-22"
        val repo = RecordsRepository(newStore(), scope, clock = { wallTime }, todayProvider = { currentDay })
        awaitState(repo) { it.records.isEmpty() }
        repo.addRecord(
            SkipRecord(
                id = 100L,
                timestampMs = wallTime,
                packageName = "com.example.a",
                result = RecordResult.CLICK_VERIFIED_GONE
            )
        )
        val day1 = awaitState(repo) { it.records.size == 1 }
        assertEquals(1, day1.todayVerifiedFor("2024-12-22"))
        assertEquals(0, day1.todayVerifiedFor("2024-12-23"))
        assertEquals(1L, day1.totalVerified)

        currentDay = "2024-12-23"
        repo.addRecord(
            SkipRecord(
                id = 101L,
                timestampMs = wallTime + 86_400_000L,
                packageName = "com.example.a",
                result = RecordResult.CLICK_DISPATCHED
            )
        )
        val day2 = awaitState(repo) { it.records.size == 2 }
        assertEquals(0, day2.todayTriggersFor("2024-12-22"))
        assertEquals(1, day2.todayTriggersFor("2024-12-23"))
        assertEquals(0, day2.todayVerifiedFor("2024-12-23"))
        assertEquals("2024-12-23", day2.todayDate)
        assertEquals(1L, day2.totalVerified)
        assertEquals(2L, day2.totalTriggers)
    }

    // ---------------------------------------------------------------- E12: legacy timestamps filtered

    @Test
    fun legacyUptimeTimestampsAreDiscardedDuringParsing() = runBlocking {
        val file = File(tmpDir, "legacy.preferences_pb")
        val store = newStore(file)
        val legacyJson = """
            {"records":[
              {"id":1,"timestampMs":123456,"packageName":"com.example.uptime1","result":"CLICK_DISPATCHED","ruleId":"rule.skip","candidateType":"STRONG_TEXT"},
              {"id":2,"timestampMs":${RecordsRepository.MIN_VALID_TIMESTAMP_MS - 1L},"packageName":"com.example.uptime2","result":"MATCH_ONLY","reasonCode":"PREVIEW_MODE"},
              {"id":3,"timestampMs":${RecordsRepository.MIN_VALID_TIMESTAMP_MS},"packageName":"com.example.boundary","result":"CLICK_DISPATCHED"},
              {"id":4,"timestampMs":$wallTime,"packageName":"com.example.today","result":"CLICK_DISPATCHED"}
            ]}
        """.trimIndent()
        store.edit { prefs ->
            prefs[stringPreferencesKey("records_json")] = legacyJson
            prefs[longPreferencesKey("total_triggers")] = 4L
        }

        val repo = RecordsRepository(store, scope, clock = { wallTime }, todayProvider = { today })
        val state = awaitState(repo) { it.records.isNotEmpty() }
        // Records before 2020-01-01 are gone; the boundary record and today's record remain.
        assertEquals(2, state.records.size)
        assertEquals(listOf("com.example.today", "com.example.boundary"), state.records.map { it.packageName })
        assertTrue(state.records.none { it.packageName.startsWith("com.example.uptime") })
        assertEquals(wallTime, state.records[0].timestampMs)
        assertEquals(RecordsRepository.MIN_VALID_TIMESTAMP_MS, state.records[1].timestampMs)
        assertEquals(1_577_836_800_000L, RecordsRepository.MIN_VALID_TIMESTAMP_MS)
        assertFalse(state.records.any { it.timestampMs < RecordsRepository.MIN_VALID_TIMESTAMP_MS })
    }

    // ---------------------------------------------------------------- 1.4 data-layer hardening

    @Test
    fun verifiedAndTriggerCountersSurviveRepositoryRestart() = runBlocking {
        val file = File(tmpDir, "restart.preferences_pb")
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val repo1 = RecordsRepository(
            PreferenceDataStoreFactory.create(scope = scope1, produceFile = { file }),
            scope1,
            clock = { wallTime },
            todayProvider = { today }
        )
        val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            awaitState(repo1) { it.records.isEmpty() }
            repo1.addRecord(
                SkipRecord(id = 1L, timestampMs = wallTime, packageName = "com.example.a", result = RecordResult.CLICK_DISPATCHED)
            )
            repo1.updateResult(1L, RecordResult.CLICK_VERIFIED_GONE)
            val before = awaitState(repo1) { it.totalVerified == 1L && it.todayVerified == 1 }
            assertEquals(1L, before.totalTriggers)
            assertEquals(1, before.todayTriggers)

            // Simulate a process restart: tear down the first DataStore and reopen the same file.
            scope1.cancel()
            val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                var store2: DataStore<Preferences>? = null
                withTimeout(10_000L) {
                    while (store2 == null) {
                        store2 = runCatching {
                            PreferenceDataStoreFactory.create(scope = scope2, produceFile = { file })
                        }.getOrNull()
                        if (store2 == null) delay(50L)
                    }
                }
                val repo2 = RecordsRepository(store2!!, scope2, clock = { wallTime }, todayProvider = { today })
                val restored = withTimeout(10_000L) { repo2.state.first { it.records.isNotEmpty() } }
                assertEquals(1L, restored.totalVerified)
                assertEquals(1, restored.todayVerified)
                assertEquals(1L, restored.totalTriggers)
                assertEquals(1, restored.todayTriggers)
                assertEquals(RecordResult.CLICK_VERIFIED_GONE, restored.records.single().result)
                assertEquals("com.example.a", restored.records.single().packageName)
            } finally {
                scope2.cancel()
            }
        } finally {
            repoScope.cancel()
        }
    }

    @Test
    fun evictingOldestRecordsNeverDecreasesCounters() = runBlocking {
        val repo = RecordsRepository(newStore(), scope, clock = { wallTime }, todayProvider = { today })
        awaitState(repo) { it.records.isEmpty() }

        val total = RecordsRepository.MAX_RECORDS + 5
        for (i in 1..total) {
            repo.addRecord(
                SkipRecord(
                    id = i.toLong(),
                    timestampMs = wallTime + i,
                    packageName = "com.example.app${i % 2}",
                    result = RecordResult.CLICK_DISPATCHED
                )
            )
        }
        val full = awaitState(repo) {
            it.records.size == RecordsRepository.MAX_RECORDS && it.totalTriggers == total.toLong()
        }
        assertEquals(total.toLong(), full.totalTriggers)
        assertEquals(total, full.todayTriggers)
        assertEquals(total.toLong(), full.records.first().id) // newest kept
        assertEquals(6L, full.records.last().id) // ids 1..5 evicted
        assertEquals(0L, full.totalVerified)

        // Upgrade the oldest kept record (id 6) to verified, then add 10 more verified records:
        // the 10 oldest entries (ids 6..15, including the upgraded one) are evicted from the
        // 200-record window; cumulative counters must never decrease when records are evicted.
        repo.updateResult(6L, RecordResult.CLICK_VERIFIED_GONE)
        awaitState(repo) { it.totalVerified == 1L }
        for (i in 1..10) {
            repo.addRecord(
                SkipRecord(
                    id = 1000L + i,
                    timestampMs = wallTime + 1000L + i,
                    packageName = "com.example.app1",
                    result = RecordResult.CLICK_VERIFIED_GONE
                )
            )
        }
        val after = awaitState(repo) {
            it.totalTriggers == total.toLong() + 10L && it.records.size == RecordsRepository.MAX_RECORDS
        }
        assertEquals(RecordsRepository.MAX_RECORDS, after.records.size)
        assertEquals(total.toLong() + 10L, after.totalTriggers)
        assertEquals(total + 10, after.todayTriggers)
        assertEquals(11L, after.totalVerified)
        assertEquals(11, after.todayVerified)
        assertEquals(1010L, after.records.first().id)
        // The upgraded record (id 6) was evicted from the 200-record window; its verified count is
        // still included in the cumulative total.
        assertFalse(after.records.any { it.id == 6L })
        assertEquals(11L, after.totalVerified)
    }

    // ---------------------------------------------------------------- Round 8 B: per-app stats

    @Test
    fun perAppStatsTrackAddUpgradeRevertDateFlipAndClear() = runBlocking {
        var currentDay = "2024-12-22"
        val repo = RecordsRepository(newStore(), scope, clock = { wallTime }, todayProvider = { currentDay })
        awaitState(repo) { it.records.isEmpty() }

        // CLICK_DISPATCHED then upgraded to CLICK_VERIFIED_GONE -> per-app verified +1 once.
        repo.addRecord(SkipRecord(id = 1L, timestampMs = wallTime, packageName = "com.example.a", result = RecordResult.CLICK_DISPATCHED))
        repo.updateResult(1L, RecordResult.CLICK_VERIFIED_GONE)
        val s1 = awaitState(repo) { it.records.firstOrNull()?.result == RecordResult.CLICK_VERIFIED_GONE }
        val a1 = s1.perAppStats.getValue("com.example.a")
        assertEquals(1, a1.todayVerified)
        assertEquals(1L, a1.totalVerified)
        assertEquals(0, a1.todayReverted)
        assertEquals(0L, a1.totalReverted)

        // Repeating the same upgrade and a direct CLICK_VERIFIED_GONE add for another package.
        repo.updateResult(1L, RecordResult.CLICK_VERIFIED_GONE)
        repo.addRecord(SkipRecord(id = 2L, timestampMs = wallTime + 1, packageName = "com.example.b", result = RecordResult.CLICK_VERIFIED_GONE))
        val s2 = awaitState(repo) { it.records.size == 2 }
        assertEquals(1L, s2.perAppStats.getValue("com.example.a").totalVerified)
        assertEquals(1, s2.perAppStats.getValue("com.example.b").todayVerified)
        assertEquals(1L, s2.perAppStats.getValue("com.example.b").totalVerified)
        assertEquals(2L, s2.totalVerified)
        assertEquals(2L, s2.totalTriggers)

        // JUMP_REVERTED increments only todayReverted/totalReverted (not triggers or verified).
        repo.addRecord(
            SkipRecord(
                id = 3L,
                timestampMs = wallTime + 2,
                packageName = "com.example.a",
                result = RecordResult.JUMP_REVERTED,
                targetPackage = "com.android.vending"
            )
        )
        val s3 = awaitState(repo) { it.records.size == 3 }
        val a3 = s3.perAppStats.getValue("com.example.a")
        assertEquals(1, a3.todayReverted)
        assertEquals(1L, a3.totalReverted)
        assertEquals(1, a3.todayVerified)
        assertEquals(1L, a3.totalVerified)
        assertEquals(2L, s3.totalTriggers)
        assertEquals(2L, s3.totalVerified)
        assertEquals("com.android.vending", s3.records.first { it.id == 3L }.targetPackage)

        // Date flip: the next write resets per-app today* while keeping cumulative totals.
        currentDay = "2024-12-23"
        repo.addRecord(SkipRecord(id = 4L, timestampMs = wallTime + 86_400_000L, packageName = "com.example.a", result = RecordResult.JUMP_REVERTED))
        val s4 = awaitState(repo) { it.records.size == 4 }
        val a4 = s4.perAppStats.getValue("com.example.a")
        assertEquals(0, a4.todayVerified)
        assertEquals(1L, a4.totalVerified)
        assertEquals(1, a4.todayReverted)
        assertEquals(2L, a4.totalReverted)
        val b4 = s4.perAppStats.getValue("com.example.b")
        assertEquals(0, b4.todayVerified)
        assertEquals(1L, b4.totalVerified)

        // clearAll wipes the per-app stats as well.
        repo.clearAll()
        val cleared = awaitState(repo) { it.records.isEmpty() && it.perAppStats.isEmpty() }
        assertEquals(0L, cleared.totalVerified)
        assertEquals(0L, cleared.totalTriggers)
    }

    @Test
    fun perAppStatsSurviveEvictionAndRestartAndZeroStaleTodayOnRead() = runBlocking {
        val repo = RecordsRepository(newStore(), scope, clock = { wallTime }, todayProvider = { today })
        awaitState(repo) { it.records.isEmpty() }

        val total = RecordsRepository.MAX_RECORDS + 5
        for (i in 1..total) {
            repo.addRecord(
                SkipRecord(
                    id = i.toLong(),
                    timestampMs = wallTime + i,
                    packageName = "com.example.app${i % 2}",
                    result = RecordResult.CLICK_DISPATCHED
                )
            )
        }
        awaitState(repo) { it.records.size == RecordsRepository.MAX_RECORDS }
        // id 6 is the oldest kept record (ids 1..5 were already evicted) and belongs to app0;
        // upgrade it, then add 10 verified records for app0 so id 6 is evicted afterwards.
        repo.updateResult(6L, RecordResult.CLICK_VERIFIED_GONE)
        for (i in 1..10) {
            repo.addRecord(
                SkipRecord(
                    id = 1000L + i,
                    timestampMs = wallTime + 1000L + i,
                    packageName = "com.example.app0",
                    result = RecordResult.CLICK_VERIFIED_GONE
                )
            )
        }
        val after = awaitState(repo) {
            it.totalVerified == 11L && it.records.size == RecordsRepository.MAX_RECORDS && it.records.none { r -> r.id == 6L }
        }
        val app0 = after.perAppStats.getValue("com.example.app0")
        assertEquals(11L, app0.totalVerified)
        assertEquals(11, app0.todayVerified)

        // Fresh repository on the next day: today* read as 0, totals preserved.
        val store = FakeDataStore()
        val day1 = RecordsRepository(store, scope, clock = { wallTime }, todayProvider = { "2024-12-22" })
        awaitState(day1) { it.records.isEmpty() }
        day1.addRecord(SkipRecord(id = 1L, timestampMs = wallTime, packageName = "com.example.a", result = RecordResult.CLICK_VERIFIED_GONE))
        awaitState(day1) { it.perAppStats.containsKey("com.example.a") }
        val day2 = RecordsRepository(store, scope, clock = { wallTime }, todayProvider = { "2024-12-23" })
        val stale = awaitState(day2) { it.perAppStats.isNotEmpty() }
        val stat = stale.perAppStats.getValue("com.example.a")
        assertEquals(0, stat.todayVerified)
        assertEquals(1L, stat.totalVerified)
    }

    @Test
    fun writeFailureIsReportedOncePerFailureStreakAndResetsAfterSuccess() = runBlocking {
        val store = FakeDataStore()
        val repo = RecordsRepository(store, scope, clock = { wallTime }, todayProvider = { today })
        val reports = AtomicInteger(0)
        val listenerScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val job = listenerScope.launch { repo.writeFailure.collect { reports.incrementAndGet() } }
        try {
            store.failWrites = true
            repo.addRecord(SkipRecord(id = 1L, timestampMs = wallTime, packageName = "com.example.a", result = RecordResult.CLICK_DISPATCHED))
            repo.addRecord(SkipRecord(id = 2L, timestampMs = wallTime + 1, packageName = "com.example.a", result = RecordResult.CLICK_DISPATCHED))
            repo.updateResult(1L, RecordResult.CLICK_VERIFIED_GONE)
            withTimeout(5_000L) {
                while (reports.get() < 1) delay(10L)
            }
            // Three failed writes in the same failure streak produce exactly one notification.
            delay(100L)
            assertEquals(1, reports.get())
            assertEquals(0, repo.state.value.records.size)
            assertEquals(0L, store.writeCount.toLong())

            // A successful write resets the notification state.
            store.failWrites = false
            repo.addRecord(SkipRecord(id = 3L, timestampMs = wallTime + 2, packageName = "com.example.a", result = RecordResult.CLICK_DISPATCHED))
            awaitState(repo) { it.records.size == 1 }

            // A new failure streak notifies once again (process-local flag; a fresh process would
            // start with a clean flag and notify on its first failure as well).
            store.failWrites = true
            repo.addRecord(SkipRecord(id = 4L, timestampMs = wallTime + 3, packageName = "com.example.a", result = RecordResult.CLICK_DISPATCHED))
            repo.addRecord(SkipRecord(id = 5L, timestampMs = wallTime + 4, packageName = "com.example.a", result = RecordResult.CLICK_DISPATCHED))
            withTimeout(5_000L) {
                while (reports.get() < 2) delay(10L)
            }
            delay(100L)
            assertEquals(2, reports.get())
            assertEquals(1, repo.state.value.records.size)
        } finally {
            job.cancel()
            listenerScope.cancel()
        }
    }
}
