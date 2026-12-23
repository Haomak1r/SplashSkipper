package com.example.splashskipper.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.splashskipper.R
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.ui.AppListState
import com.example.splashskipper.ui.UiState
import com.example.splashskipper.ui.components.AppIcon
import com.example.splashskipper.ui.components.AppStatRow
import com.example.splashskipper.ui.components.MascotImage
import com.example.splashskipper.ui.components.ScreenHeader
import com.example.splashskipper.ui.components.WeeklySkipChartCard
import com.example.splashskipper.ui.components.appStatProgressFraction
import com.example.splashskipper.ui.components.buildAppStatRows
import com.example.splashskipper.ui.components.buildWeeklySkipStats
import java.time.LocalDate

/**
 * "统计" tab: hero banner with today/total intercepts + recognition count, the 7-day chart
 * (moved here from the records page) and the per-app interception list.
 */
@Composable
fun StatsScreen(
    uiState: UiState,
    appListState: AppListState,
    iconLoader: AppIconLoader
) {
    val today = LocalDate.now()
    val todayStr = today.toString()
    val todayVerified = uiState.records.todayVerifiedFor(todayStr)
    val totalVerified = uiState.records.totalVerified
    val totalTriggers = uiState.records.totalTriggers
    val weeklyStats = remember(uiState.records.records, today) {
        buildWeeklySkipStats(uiState.records.records, today)
    }
    val installedPackages = remember(appListState.apps) {
        appListState.apps.mapTo(HashSet()) { it.packageName }
    }
    val installedLabels = remember(appListState.apps) {
        appListState.apps.associate { it.packageName to it.label }
    }
    val rows = remember(uiState.records.perAppStats, installedPackages, installedLabels) {
        buildAppStatRows(uiState.records.perAppStats, installedLabels, installedPackages)
    }
    val maxTotal = remember(rows) { rows.maxOfOrNull { it.totalVerified } ?: 0L }
    val scheme = MaterialTheme.colorScheme

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("stats_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "header") {
            ScreenHeader(
                title = "统计",
                subtitle = "按应用查看拦截次数，只保存在本机"
            )
        }

        item(key = "banner") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .testTag("stats_banner")
            ) {
                Image(
                    painter = painterResource(R.drawable.img_hero_banner),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color(0x26000000),
                                0.45f to Color(0x66000000),
                                1f to Color(0xE6001026)
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    BannerStat(
                        label = "今日拦截",
                        value = todayVerified.toString(),
                        valueTag = "stats_today_value",
                        modifier = Modifier.weight(1f)
                    )
                    BannerStat(
                        label = "累计拦截",
                        value = totalVerified.toString(),
                        valueTag = "stats_total_value",
                        modifier = Modifier.weight(1f)
                    )
                    BannerStat(
                        label = "识别次数（含预览）",
                        value = totalTriggers.toString(),
                        valueTag = "stats_triggers_value",
                        modifier = Modifier.weight(1.2f)
                    )
                }
            }
        }

        item(key = "weekly") {
            WeeklySkipChartCard(stats = weeklyStats)
        }

        item(key = "app_section") {
            Text(
                text = "按应用",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
            )
        }

        if (rows.isEmpty()) {
            item(key = "empty") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stats_empty"),
                    shape = RoundedCornerShape(20.dp),
                    color = scheme.surfaceContainerLow,
                    tonalElevation = 0.dp,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        scheme.outlineVariant.copy(alpha = 0.55f)
                    )
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        MascotImage(size = 104.dp, modifier = Modifier.testTag("stats_empty_mascot"))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "还没有拦截记录。先在「应用」里勾选应用，再打开它试试。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(rows, key = { "appstat-${it.packageName}" }, contentType = { "app_stat_row" }) { row ->
                AppStatCard(row = row, maxTotal = maxTotal, iconLoader = iconLoader)
            }
        }
    }
}

@Composable
private fun BannerStat(
    label: String,
    value: String,
    valueTag: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.testTag(valueTag)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFD6E4FF),
            maxLines = 2
        )
    }
}

@Composable
private fun AppStatCard(
    row: AppStatRow,
    maxTotal: Long,
    iconLoader: AppIconLoader
) {
    val scheme = MaterialTheme.colorScheme
    val fraction = appStatProgressFraction(row.totalVerified, maxTotal)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (row.isInstalled) 1f else 0.55f)
            .testTag("stats_app_row_${row.packageName}"),
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            scheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(
                    app = LaunchableApp(packageName = row.packageName, label = row.label),
                    iconLoader = iconLoader,
                    size = 40.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = row.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (row.isInstalled) scheme.onSurface else scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!row.isInstalled) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = scheme.surfaceVariant,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = "已卸载",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "今日 ${row.todayVerified} 次 / 累计 ${row.totalVerified} 次",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    if (row.hasReverted) {
                        Text(
                            text = "误触回弹 ${row.totalReverted} 次",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.secondary,
                            modifier = Modifier.padding(top = 1.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .testTag("stats_app_progress_${row.packageName}"),
                color = if (row.isInstalled) scheme.primary else scheme.onSurfaceVariant,
                trackColor = scheme.surfaceContainerHigh
            )
        }
    }
}
