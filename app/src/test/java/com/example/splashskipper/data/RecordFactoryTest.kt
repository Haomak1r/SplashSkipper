package com.example.splashskipper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RecordFactoryTest {

    @Test
    fun recordTimestampComesFromWallClockNotSessionUptime() {
        val fixedWallTime = 1_735_000_000_000L // 2024-12-22T...Z, far from any uptimeMillis
        val factory = RecordFactory(wallClock = { fixedWallTime }, idProvider = { 42L })
        val record = factory.create(
            packageName = "com.example.a",
            result = RecordResult.CLICK_DISPATCHED,
            ruleId = "rule.skip.ad",
            candidateType = "STRONG_TEXT"
        )
        assertEquals(42L, record.id)
        assertEquals(fixedWallTime, record.timestampMs)
        assertEquals("com.example.a", record.packageName)
        assertEquals(RecordResult.CLICK_DISPATCHED, record.result)
        assertEquals("rule.skip.ad", record.ruleId)
        assertEquals("STRONG_TEXT", record.candidateType)
        assertNull(record.reasonCode)
        // Sanity: the value is a plausible Unix epoch in milliseconds (not an uptime value).
        assertTrue(record.timestampMs > 1_600_000_000_000L)
    }

    @Test
    fun defaultFactoryUsesCurrentTimeMillis() {
        val factory = RecordFactory(idProvider = { 1L })
        val before = System.currentTimeMillis()
        val record = factory.create("com.example.a", RecordResult.NO_MATCH, reasonCode = ReasonCodes.MAX_SCANS_REACHED)
        val after = System.currentTimeMillis()
        assertTrue("timestamp ${record.timestampMs} not within [$before, $after]", record.timestampMs in before..after)
        assertTrue(abs(record.timestampMs - System.currentTimeMillis()) < 5_000L)
        assertEquals(ReasonCodes.MAX_SCANS_REACHED, record.reasonCode)
    }

    @Test
    fun eachCallReadsClockAndIdAgain() {
        var wall = 1_700_000_000_000L
        var nextId = 0L
        val factory = RecordFactory(wallClock = { wall }, idProvider = { ++nextId })
        val first = factory.create("com.example.a", RecordResult.MATCH_ONLY, reasonCode = ReasonCodes.PREVIEW_MODE)
        wall += 1_000L
        val second = factory.create("com.example.b", RecordResult.SAFE_ABORT, reasonCode = ReasonCodes.SENSITIVE_PAGE_PASSWORD)
        assertEquals(1L, first.id)
        assertEquals(1_700_000_000_000L, first.timestampMs)
        assertEquals(2L, second.id)
        assertEquals(1_700_000_001_000L, second.timestampMs)
    }
}
