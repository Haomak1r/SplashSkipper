package com.example.splashskipper.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.service.computeServiceStatus
import com.example.splashskipper.ui.UiState
import com.example.splashskipper.ui.components.IconBadge
import com.example.splashskipper.ui.components.InfoBanner
import com.example.splashskipper.ui.components.PrimaryButton
import com.example.splashskipper.ui.components.RecordRow
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.components.ScreenHeader
import com.example.splashskipper.ui.components.SectionCard
import com.example.splashskipper.ui.components.StatCard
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
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val today = LocalDate.now().toString()
    val todayTriggers = uiState.records.todayTriggersFor(today)
    val statusAccent = when (status) {
        ServiceStatus.RUNNING -> if (dark) Color(0xFF7BDCA2) else Color(0xFF1B7F45)
        ServiceStatus.AUTHORIZED_NOT_RUNNING -> if (dark) Color(0xFFFFC46B) else Color(0xFFA85B00)
        ServiceStatus.NOT_AUTHORIZED -> scheme.primary
    }
    val statusIcon = when (status) {
        ServiceStatus.RUNNING -> Icons.Default.CheckCircle
        ServiceStatus.AUTHORIZED_NOT_RUNNING -> Icons.Default.Warning
        ServiceStatus.NOT_AUTHORIZED -> Icons.Default.Lock
    }

    ScreenBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            ScreenHeader(
                title = "开屏跳过助手",
                subtitle = "只处理你勾选应用的官方开屏“跳过”按钮",
                modifier = Modifier.padding(top = 14.dp)
            )
            Spacer(Modifier.height(14.dp))

            SectionCard(containerColor = statusAccent.copy(alpha = if (dark) 0.16f else 0.08f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon = statusIcon, tint = statusAccent, size = 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        StatusBadge(status)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = serviceStatusDetail(uiState, status),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (!uiState.settings.consentAccepted) {
                    PrimaryButton(
                        text = "查看用途说明并开启",
                        onClick = onOpenDisclosure,
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.AutoMirrored.Filled.ArrowForward
                    )
                } else {
                    PrimaryButton(
                        text = when (status) {
                            ServiceStatus.RUNNING -> "查看无障碍设置"
                            else -> "去开启无障碍服务"
                        },
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.AutoMirrored.Filled.ArrowForward
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon = Icons.Default.Star, tint = scheme.primary, size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("总开关", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (uiState.settings.masterEnabled) "已开启 · 自动识别已启用" else "已关闭 · 不执行任何识别与点击",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.settings.masterEnabled,
                        enabled = uiState.settings.consentAccepted,
                        onCheckedChange = onToggleMaster
                    )
                }
                if (!uiState.settings.consentAccepted) {
                    Spacer(Modifier.height(10.dp))
                    InfoBanner(
                        icon = Icons.Default.Warning,
                        title = "需要先同意用途说明",
                        text = "关闭后不会识别，但需先阅读并同意无障碍用途说明才能开启总开关。",
                        containerColor = scheme.errorContainer.copy(alpha = 0.65f),
                        contentColor = scheme.onErrorContainer
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard(
                    label = "已选择应用",
                    value = uiState.settings.selectedCount.toString(),
                    accent = scheme.primary,
                    icon = Icons.AutoMirrored.Filled.List,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    label = "今日触发",
                    value = todayTriggers.toString(),
                    accent = scheme.secondary,
                    icon = Icons.Default.DateRange,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    label = "累计触发",
                    value = uiState.records.totalTriggers.toString(),
                    accent = scheme.tertiary,
                    icon = Icons.Default.Star,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = "“触发”指识别到跳过候选的次数（含预览与点击尝试），不等于广告一定已经消失。",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 7.dp)
            )
            Spacer(Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickActionCard(
                    icon = Icons.AutoMirrored.Filled.List,
                    title = "管理应用",
                    subtitle = "${uiState.settings.selectedCount} 个已选择",
                    onClick = onOpenApps,
                    modifier = Modifier.weight(1f)
                )
                QuickActionCard(
                    icon = Icons.Default.Settings,
                    title = "帮助与设置",
                    subtitle = "预览流程 · 隐私 · 规则",
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(14.dp))

            SectionCard(contentPadding = PaddingValues(0.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "最近处理记录",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenRecords) { Text("查看全部") }
                }
                val recent = uiState.records.records.take(4)
                if (recent.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        IconBadge(icon = Icons.Default.Info, tint = scheme.onSurfaceVariant, size = 40.dp)
                        Spacer(Modifier.height(8.dp))
                        Text("暂无记录", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "开启预览或自动点击后，处理结果会显示在这里。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                } else {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        recent.forEachIndexed { index, record ->
                            RecordRow(
                                record = record,
                                appLabel = appLabels[record.packageName] ?: record.packageName
                            )
                            if (index != recent.lastIndex) {
                                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "说明：“仅匹配”表示识别到候选但没有点击；“点击已派发”只表示系统接受了点击动作；“点击后按钮消失”来自点击后一次只读复核；“安全中止”“未匹配”“点击失败”均不代表广告已消失。",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun QuickActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = scheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onClick)
                .padding(14.dp)
        ) {
            IconBadge(icon = icon, tint = scheme.primary, size = 38.dp)
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
                maxLines = 1
            )
        }
    }
}
