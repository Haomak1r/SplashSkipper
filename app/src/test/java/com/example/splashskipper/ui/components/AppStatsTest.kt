package com.example.splashskipper.ui.components

import com.example.splashskipper.data.AppStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStatsTest {
    @Test
    fun rowsSortByTotalDescendingResolveInstalledLabelsAndFlagUninstalled() {
        val stats = mapOf(
            "com.example.zero" to AppStat(),
            "com.example.b" to AppStat(todayVerified = 1, totalVerified = 2L),
            "com.example.a" to AppStat(todayVerified = 3, totalVerified = 5L, todayReverted = 1, totalReverted = 2L),
            "com.example.gone" to AppStat(todayVerified = 4, totalVerified = 5L, todayReverted = 0, totalReverted = 1L)
        )
        val rows = buildAppStatRows(
            stats = stats,
            installedLabels = mapOf("com.example.a" to "应用A", "com.example.b" to "应用B"),
            installedPackages = setOf("com.example.a", "com.example.b")
        )
        // zero rows filtered; com.example.a and com.example.gone tie on total=5 ->
        // reverted=2 > 1 puts a first; then label/package order.
        assertEquals(listOf("com.example.a", "com.example.gone", "com.example.b"), rows.map { it.packageName })
        val a = rows[0]
        assertEquals("应用A", a.label)
        assertEquals(3, a.todayVerified)
        assertEquals(5L, a.totalVerified)
        assertEquals(2L, a.totalReverted)
        assertTrue(a.isInstalled)
        assertTrue(a.hasReverted)

        val gone = rows[1]
        assertEquals("com.example.gone", gone.label)
        assertFalse(gone.isInstalled)
        assertEquals(1L, gone.totalReverted)

        val b = rows[2]
        assertEquals("应用B", b.label)
        assertFalse(b.hasReverted)
    }

    @Test
    fun progressFractionIsRelativeToMaxAndClamped() {
        assertEquals(0f, appStatProgressFraction(0L, 0L), 0.0001f)
        assertEquals(0f, appStatProgressFraction(0L, 10L), 0.0001f)
        assertEquals(0.4f, appStatProgressFraction(4L, 10L), 0.0001f)
        assertEquals(1f, appStatProgressFraction(10L, 10L), 0.0001f)
        assertEquals(1f, appStatProgressFraction(20L, 10L), 0.0001f)
    }
}
