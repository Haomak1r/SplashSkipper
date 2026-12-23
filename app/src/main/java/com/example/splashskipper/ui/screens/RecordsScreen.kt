package com.example.splashskipper.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.splashskipper.data.ReasonCodes
import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.RecordsRepository
import com.example.splashskipper.data.RecordsState
import com.example.splashskipper.data.SkipRecord
import com.example.splashskipper.ui.components.AdaptiveStatRow
import com.example.splashskipper.ui.components.ExpandableCard
import com.example.splashskipper.ui.components.IconBadge
import com.example.splashskipper.ui.components.PrimaryButton
import com.example.splashskipper.ui.components.RecordFilter
import com.example.splashskipper.ui.components.RecordListEntry
import com.example.splashskipper.ui.components.RecordRow
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.components.ScreenHeader
import com.example.splashskipper.ui.components.SecondaryButton
import com.example.splashskipper.ui.components.StatSpec
import com.example.splashskipper.ui.components.WeeklySkipChartCard
import com.example.splashskipper.ui.components.buildRecordListEntries
import com.example.splashskipper.ui.components.buildWeeklySkipStats
import com.example.splashskipper.ui.components.filterRecords
import com.example.splashskipper.ui.components.recordRawDetails
import com.example.splashskipper.ui.components.recordsCsvFileName
import java.time.LocalDate

@Composable
fun RecordsScreen(
    records: RecordsState,
    appLabels: Map<String, String>,
    onClearRecords: () -> Unit,
    onGoToApps: () -> Unit,
    onExportRecords: (Uri) -> Unit = {},
    onOpenWeakTextSettings: (String) -> Unit = {}
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    var showExplain by rememberSaveable { mutableStateOf(false) }
    var rawRecord by remember { mutableStateOf<SkipRecord?>(null) }
    // rememberSaveable keeps the selected result filter across bottom-tab switches.
    var recordFilter by rememberSaveable { mutableStateOf(RecordFilter.ALL) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    // Computed on every composition (not cached in remember) so the date rolls over correctly (C8).
    val today = LocalDate.now()
    val todayStr = today.toString()
    // Storage Access Framework document creator ("text/csv"): no storage permission needed.
    val exportRecordsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) onExportRecords(uri) }
    val scheme = MaterialTheme.colorScheme
    val todayVerified = records.todayVerifiedFor(todayStr)
    val todayTriggers = records.todayTriggersFor(todayStr)

    // Filter first, then emit one entry per day header + one per matching record so only visible
    // records are composed (C8). Keys depend on record ids / dates, so they stay stable while
    // filtering; day headers disappear when a day has no matching records.
    val filteredRecords = remember(records.records, recordFilter) {
        filterRecords(records.records, recordFilter)
    }
    val entries = remember(filteredRecords, today) {
        buildRecordListEntries(filteredRecords, today)
    }
    val weeklyStats = remember(records.records, today) {
        buildWeeklySkipStats(records.records, today)
    }

    ScreenBackground {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("records_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "header") {
                ScreenHeader(
                    title = "处理记录",
                    subtitle = "记录只保存在本机；长按任意记录可查看原始代码并复制",
                    trailing = {
                        TextButton(
                            onClick = { showClearConfirm = true },
                            enabled = records.records.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("清空")
                        }
                    }
                )
            }

            item(key = "weekly") {
                WeeklySkipChartCard(stats = weeklyStats)
            }

            item(key = "stats") {
                Column {
                    AdaptiveStatRow(
                        stats = listOf(
                            StatSpec(
                                label = "今日已跳过",
                                value = todayVerified.toString(),
                                accent = scheme.secondary,
                                icon = Icons.Default.DateRange
                            ),
                            StatSpec(
                                label = "累计已跳过",
                                value = records.totalVerified.toString(),
                                accent = scheme.tertiary,
                                icon = Icons.Default.Star
                            )
                        )
                    )
                    Text(
                        text = "识别次数（含预览）：今日 $todayTriggers · 累计 ${records.totalTriggers}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp, top = 7.dp)
                    )
                }
            }

            item(key = "explain") {
                ExpandableCard(
                    title = "结果说明与保存范围",
                    icon = Icons.Default.Info,
                    expanded = showExplain,
                    onToggle = { showExplain = !showExplain }
                ) {
                    ExplainLine("仅匹配", "识别到候选但没有点击（预览模式，或弱规则尚待预览验证）。")
                    ExplainLine("点击已派发", "系统已接受点击动作，不代表广告一定已经消失。")
                    ExplainLine("点击后按钮消失", "点击后做了一次只读复核，确认原候选已消失。")
                    ExplainLine("未匹配", "达到扫描上限仍未确认、发现多个相似按钮而放弃，或发现疑似跳过按钮但被安全门槛拒绝时的诊断原因（只记录门槛类型、候选类型与九宫格位置，不保存任何屏幕文字）。")
                    ExplainLine("安全中止", "因敏感页面、只能点击全屏区域、界面结构异常等原因主动放弃；同一应用连续无法读取时只提示一次。")
                    ExplainLine("点击失败", "点击动作未能派发、被系统取消/拒绝，或重扫后按钮位置不稳定而放弃，不会循环重试。")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "最多保留 ${RecordsRepository.MAX_RECORDS} 条记录，只包含时间、包名、结果状态、规则 ID、候选类型和原因代码；默认显示中文说明，长按任意记录可查看原始代码并复制。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item(key = "export") {
                SecondaryButton(
                    text = "导出记录",
                    onClick = { exportRecordsLauncher.launch(recordsCsvFileName()) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("records_export_button")
                )
            }

            item(key = "filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RecordFilter.entries.forEach { option ->
                        FilterChip(
                            selected = recordFilter == option,
                            onClick = { recordFilter = option },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("record_filter_${option.name}")
                        )
                    }
                }
            }

            if (records.records.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = scheme.surfaceContainerLow,
                        tonalElevation = 0.dp,
                        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            IconBadge(icon = Icons.Default.Info, tint = scheme.onSurfaceVariant, size = 44.dp)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "还没有记录。先在「应用」里勾选一个应用，再打开它试试。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(14.dp))
                            PrimaryButton(
                                text = "去选择应用",
                                onClick = onGoToApps,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            } else if (entries.isEmpty()) {
                item(key = "empty_filter") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("records_filter_empty"),
                        shape = RoundedCornerShape(20.dp),
                        color = scheme.surfaceContainerLow,
                        tonalElevation = 0.dp,
                        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            IconBadge(icon = Icons.Default.Info, tint = scheme.onSurfaceVariant, size = 44.dp)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "没有符合条件的记录",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(14.dp))
                            SecondaryButton(
                                text = "清除筛选",
                                onClick = { recordFilter = RecordFilter.ALL },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            } else {
                items(
                    items = entries,
                    key = { it.key },
                    contentType = { entry ->
                        when (entry) {
                            is RecordListEntry.DayHeader -> "day_header"
                            is RecordListEntry.RecordItem -> "record"
                        }
                    }
                ) { entry ->
                    when (entry) {
                        is RecordListEntry.DayHeader -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = entry.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.width(10.dp))
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = scheme.outlineVariant.copy(alpha = 0.55f)
                                )
                            }
                        }
                        is RecordListEntry.RecordItem -> {
                            val record = entry.record
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = scheme.surfaceContainerLow,
                                tonalElevation = 0.dp,
                                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    RecordRow(
                                        record = record,
                                        appLabel = appLabels[record.packageName] ?: record.packageName,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                                        onLongClick = { rawRecord = record }
                                    )
                                    if (record.result == RecordResult.NO_MATCH &&
                                        record.reasonCode == ReasonCodes.WEAK_TEXT_SEEN
                                    ) {
                                        TextButton(
                                            onClick = { onOpenWeakTextSettings(record.packageName) },
                                            modifier = Modifier
                                                .align(Alignment.End)
                                                .padding(end = 6.dp)
                                                .testTag("record_open_weak_text_settings_${record.id}")
                                        ) {
                                            Text("去设置")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "footer") {
                Text(
                    text = "今日已跳过 $todayVerified 次 · 累计已跳过 ${records.totalVerified} 次 · 识别次数（含预览）：今日 $todayTriggers · 累计 ${records.totalTriggers}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                )
            }
        }
    }

    rawRecord?.let { record ->
        val label = appLabels[record.packageName] ?: record.packageName
        val rawText = recordRawDetails(record, label)
        AlertDialog(
            onDismissRequest = { rawRecord = null },
            title = { Text("记录详情（原始代码）") },
            text = {
                SelectionContainer {
                    Text(
                        text = rawText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(rawText))
                    rawRecord = null
                    Toast.makeText(context, "已复制记录详情", Toast.LENGTH_SHORT).show()
                }) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = { rawRecord = null }) { Text("关闭") }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空全部记录？") },
            text = { Text("将删除本机保存的全部处理记录，并把今日/累计的已跳过与识别次数归零。应用开关和同意状态不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearRecords()
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ExplainLine(label: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(104.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}
