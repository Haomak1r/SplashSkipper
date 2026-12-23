package com.example.splashskipper.ui.components

import com.example.splashskipper.data.AppStat

/** One row of the per-app statistics list ("统计 → 按应用"). */
data class AppStatRow(
    val packageName: String,
    val label: String,
    val todayVerified: Int,
    val totalVerified: Long,
    val todayReverted: Int,
    val totalReverted: Long,
    val isInstalled: Boolean
) {
    val hasReverted: Boolean get() = totalReverted > 0L || todayReverted > 0

    val hasAny: Boolean
        get() = totalVerified > 0L || todayVerified > 0 || totalReverted > 0L || todayReverted > 0
}

/**
 * Builds the per-app stats rows: entries with any count, installed apps resolved to their launch
 * labels, uninstalled packages flagged (grey + "已卸载") and sorted by total verified descending.
 */
fun buildAppStatRows(
    stats: Map<String, AppStat>,
    installedLabels: Map<String, String>,
    installedPackages: Set<String>
): List<AppStatRow> = stats
    .map { (packageName, stat) ->
        val installed = packageName in installedPackages
        AppStatRow(
            packageName = packageName,
            label = installedLabels[packageName]?.takeIf { it.isNotBlank() } ?: packageName,
            todayVerified = stat.todayVerified,
            totalVerified = stat.totalVerified,
            todayReverted = stat.todayReverted,
            totalReverted = stat.totalReverted,
            isInstalled = installed
        )
    }
    .filter { it.hasAny }
    .sortedWith(
        compareByDescending<AppStatRow> { it.totalVerified }
            .thenByDescending { it.totalReverted }
            .thenBy { it.label.lowercase() }
            .thenBy { it.packageName }
    )

/** Thin per-row progress fraction relative to the maximum total in the list (0 when max is 0). */
fun appStatProgressFraction(totalVerified: Long, maxTotalVerified: Long): Float {
    if (maxTotalVerified <= 0L) return 0f
    return (totalVerified.toDouble() / maxTotalVerified.toDouble())
        .coerceIn(0.0, 1.0)
        .toFloat()
}
