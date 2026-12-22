package com.example.splashskipper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.splashskipper.data.RecordsRepository
import com.example.splashskipper.data.RecordsState
import com.example.splashskipper.ui.components.RecordRow
import com.example.splashskipper.ui.components.SectionCard

@Composable
fun RecordsScreen(
    records: RecordsState,
    appLabels: Map<String, String>,
    onClearRecords: () -> Unit
) {
    var showClearConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text(
                    "处理记录",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    enabled = records.records.isNotEmpty()
                ) { Text("清空记录") }
            }
        }

        item(key = "explain") {
            SectionCard(title = "结果说明") {
                Text(
                    "仅匹配：识别到候选但没有点击（预览模式，或弱规则尚待预览验证）。",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "点击已派发：系统已接受点击动作，不代表广告一定已经消失。",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "点击后按钮消失：点击后做了一次只读复核，未再发现同一候选。",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "未匹配 / 安全中止 / 点击失败：分别表示启动窗口内未发现候选、因安全门槛中止、点击动作未能派发。",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.padding(top = 4.dp))
                Text(
                    "记录只保存时间、包名、结果、规则 ID、候选类型和原因代码，最多保留 ${RecordsRepository.MAX_RECORDS} 条；不保存按钮原文、截图或节点树。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (records.records.isEmpty()) {
            item(key = "empty") {
                Text(
                    "暂无处理记录。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
        } else {
            items(records.records, key = { it.id }) { record ->
                RecordRow(
                    record = record,
                    appLabel = appLabels[record.packageName] ?: record.packageName
                )
            }
        }

        item(key = "footer") {
            Spacer(Modifier.width(1.dp))
            Text(
                "今日触发 ${records.todayTriggersFor(java.time.LocalDate.now().toString())} 次 · 累计触发 ${records.totalTriggers} 次",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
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
