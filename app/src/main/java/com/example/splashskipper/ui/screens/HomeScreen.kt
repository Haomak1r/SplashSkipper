package com.example.splashskipper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.service.computeServiceStatus
import com.example.splashskipper.ui.UiState
import com.example.splashskipper.ui.components.RecordRow
import com.example.splashskipper.ui.components.SectionCard
import com.example.splashskipper.ui.components.StatusBadge
import com.example.splashskipper.ui.components.serviceStatusDetail
import java.time.LocalDate

@Composable
fun HomeScreen(
    uiState: UiState,
    appLabels: Map<String, String>,
    onOpenDisclosure: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onToggleMaster: (Boolean) -> Unit,
    onOpenApps: () -> Unit,
    onOpenRecords: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val status = computeServiceStatus(
        uiState.settings,
        uiState.accessibilityEnabled,
        uiState.serviceConnected
    )
    val today = LocalDate.now().toString()
    val todayTriggers = uiState.records.todayTriggersFor(today)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.padding(top = 8.dp)) {
            Text(
                "开屏跳过助手",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                "只识别并点击你勾选应用的官方开屏“跳过”按钮，全部在本机完成。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard(title = "服务状态") {
            StatusBadge(status)
            Spacer(Modifier.height(8.dp))
            Text(serviceStatusDetail(uiState, status), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            if (!uiState.settings.consentAccepted) {
                Button(
                    onClick = onOpenDisclosure,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("查看用途说明并开启") }
            } else {
                Button(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        when (status) {
                            ServiceStatus.RUNNING -> "查看无障碍设置"
                            else -> "去开启无障碍服务"
                        }
                    )
                }
            }
        }

        SectionCard(title = "总开关") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (uiState.settings.masterEnabled) "已开启" else "已关闭",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "关闭后立即停止识别与点击，并取消待处理任务；不会改变系统无障碍服务开关。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = uiState.settings.masterEnabled,
                    enabled = uiState.settings.consentAccepted,
                    onCheckedChange = onToggleMaster
                )
            }
            if (!uiState.settings.consentAccepted) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "请先阅读并同意无障碍用途说明后才能开启总开关。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard(
                label = "已选择应用",
                value = uiState.settings.selectedCount.toString(),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "今日触发",
                value = todayTriggers.toString(),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "累计触发",
                value = uiState.records.totalTriggers.toString(),
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            "“触发”指识别到跳过候选的次数（含预览与点击尝试），不等于广告一定已经消失。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onOpenApps,
                modifier = Modifier.weight(1f)
            ) { Text("管理应用") }
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier.weight(1f)
            ) { Text("使用帮助与设置") }
        }

        SectionCard(title = "最近处理记录") {
            val recent = uiState.records.records.take(5)
            if (recent.isEmpty()) {
                Text(
                    "暂无记录。开启预览或自动点击后，处理结果会显示在这里。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                recent.forEach { record ->
                    RecordRow(record = record, appLabel = appLabels[record.packageName] ?: record.packageName)
                }
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onOpenRecords) { Text("查看全部记录") }
        }

        Text(
            "说明：“仅匹配”表示识别到候选但没有点击（预览或弱规则待预览）；“点击已派发”只表示系统接受了点击动作；“点击后按钮消失”来自点击后一次只读复核；“安全中止”“未匹配”“点击失败”均不代表广告已消失。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
