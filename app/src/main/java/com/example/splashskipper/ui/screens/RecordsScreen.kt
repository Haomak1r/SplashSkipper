package com.example.splashskipper.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.splashskipper.data.RecordsRepository
import com.example.splashskipper.data.RecordsState
import com.example.splashskipper.data.SkipRecord
import com.example.splashskipper.ui.components.ExpandableCard
import com.example.splashskipper.ui.components.IconBadge
import com.example.splashskipper.ui.components.RecordRow
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.components.ScreenHeader
import com.example.splashskipper.ui.components.StatCard
import com.example.splashskipper.ui.components.formatDayLabel
import com.example.splashskipper.ui.components.recordLocalDate
import java.time.LocalDate

private data class DayGroup(val date: LocalDate, val records: List<SkipRecord>)

@Composable
fun RecordsScreen(
    records: RecordsState,
    appLabels: Map<String, String>,
    onClearRecords: () -> Unit
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    var showExplain by rememberSaveable { mutableStateOf(false) }
    val today = remember { LocalDate.now() }
    val scheme = MaterialTheme.colorScheme
    val todayTriggers = records.todayTriggersFor(today.toString())

    val groups = remember(records.records) {
        val map = LinkedHashMap<LocalDate, MutableList<SkipRecord>>()
        for (record in records.records) {
            map.getOrPut(recordLocalDate(record.timestampMs)) { ArrayList() }.add(record)
        }
        map.map { (date, list) -> DayGroup(date, list) }
    }

    ScreenBackground {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "header") {
                ScreenHeader(
                    title = "处理记录",
                    subtitle = "仅保存结果与代码，不保存按钮原文、截图或节点树",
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

            item(key = "stats") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        label = "今日触发",
                        value = todayTriggers.toString(),
                        accent = scheme.secondary,
                        icon = Icons.Default.DateRange,
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        label = "累计触发",
                        value = records.totalTriggers.toString(),
                        accent = scheme.tertiary,
                        icon = Icons.Default.Star,
                        modifier = Modifier.weight(1f)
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
                    ExplainLine("点击后按钮消失", "点击后做了一次只读复核，未再发现同一候选。")
                    ExplainLine("未匹配", "启动窗口内未发现符合条件的候选。")
                    ExplainLine("安全中止", "因敏感页面、根包名不匹配、节点树超限或只能点击全屏区域等主动放弃。")
                    ExplainLine("点击失败", "点击动作未能派发或被系统拒绝，不会重试。")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "最多保留 ${RecordsRepository.MAX_RECORDS} 条记录，只包含时间、包名、结果状态、规则 ID、候选类型和原因代码。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (groups.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = scheme.surfaceContainerLow,
                        tonalElevation = 0.dp,
                        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            IconBadge(icon = Icons.Default.Info, tint = scheme.onSurfaceVariant, size = 44.dp)
                            Spacer(Modifier.height(10.dp))
                            Text("暂无处理记录", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "开启预览或自动点击后，处理结果会显示在这里。",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                }
            } else {
                groups.forEach { group ->
                    item(key = "day-${group.date}") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatDayLabel(group.date, today),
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
                    item(key = "card-${group.date}") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = scheme.surfaceContainerLow,
                            tonalElevation = 0.dp,
                            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                                group.records.forEachIndexed { index, record ->
                                    RecordRow(
                                        record = record,
                                        appLabel = appLabels[record.packageName] ?: record.packageName
                                    )
                                    if (index != group.records.lastIndex) {
                                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "footer") {
                Text(
                    text = "今日触发 ${todayTriggers} 次 · 累计触发 ${records.totalTriggers} 次",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                )
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空全部记录？") },
            text = { Text("将删除本机保存的全部处理记录，并把今日/累计触发次数归零。应用开关和同意状态不受影响。") },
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
