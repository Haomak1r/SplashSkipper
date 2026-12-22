package com.example.splashskipper.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Height of the drawing area for the bars (all bars share one baseline). */
private val BAR_AREA_HEIGHT = 96.dp

/** Low-key stub drawn for zero-count days / the empty state so the axis stays readable. */
private val EMPTY_STUB_HEIGHT = 3.dp

/** Smallest visible bar for a non-zero count so a single skip is still clearly visible. */
private val MIN_VISIBLE_BAR_HEIGHT = 8.dp

/**
 * "最近 7 天" card with a 7-bar mini chart drawn on Compose Canvas (no chart library).
 * Bar heights are proportional to the maximum daily count in the window; today is highlighted
 * with the theme primary color and other days use a softer primary tint. Counts appear above
 * non-zero bars, axis labels below each bar ("今天" for today). The whole chart is one merged
 * accessibility node described by [weeklyStatsContentDescription].
 */
@Composable
fun WeeklySkipChartCard(
    stats: WeeklySkipStats,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val emptyBarColor = scheme.outlineVariant.copy(alpha = 0.55f)
    val otherBarColor = scheme.primary.copy(alpha = 0.32f)
    val todayBarColor = scheme.primary

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("weekly_skip_chart"),
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "最近 7 天",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "共跳过 ${stats.totalVerified} 次",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (stats.isEmpty) scheme.onSurfaceVariant else scheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (stats.isEmpty) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "还没有跳过记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { contentDescription = weeklyStatsContentDescription(stats) },
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                stats.days.forEach { day ->
                    val barColor = when {
                        stats.isEmpty -> emptyBarColor
                        day.isToday -> todayBarColor
                        day.verifiedCount > 0 -> otherBarColor
                        else -> emptyBarColor
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Reserve the count row height even for zero days so all bars share a baseline.
                        Text(
                            text = if (day.verifiedCount > 0) day.verifiedCount.toString() else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (day.isToday) scheme.primary else scheme.onSurfaceVariant,
                            fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.height(16.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(BAR_AREA_HEIGHT)
                        ) {
                            val maxBar = size.height
                            val stub = EMPTY_STUB_HEIGHT.toPx()
                            val ratio = if (stats.maxCount <= 0) 0f else day.verifiedCount.toFloat() / stats.maxCount
                            val barHeight = if (day.verifiedCount <= 0) {
                                stub
                            } else {
                                maxOf(MIN_VISIBLE_BAR_HEIGHT.toPx(), maxBar * ratio).coerceAtMost(maxBar)
                            }
                            val barWidth = (size.width * 0.56f).coerceIn(6.dp.toPx(), 26.dp.toPx())
                            val left = (size.width - barWidth) / 2f
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(left, size.height - barHeight),
                                size = Size(barWidth, barHeight),
                                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = day.displayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (day.isToday) scheme.primary else scheme.onSurfaceVariant,
                            fontWeight = if (day.isToday) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "基于最近 200 条记录统计",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        }
    }
}
