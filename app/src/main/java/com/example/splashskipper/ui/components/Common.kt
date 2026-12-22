package com.example.splashskipper.ui.components

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.SkipRecord
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.ui.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
fun StatusBadge(status: ServiceStatus) {
    val runningColor = Color(0xFF2E7D32)
    val waitingColor = Color(0xFFB26A00)
    val (text, color) = when (status) {
        ServiceStatus.RUNNING -> "正在运行" to runningColor
        ServiceStatus.AUTHORIZED_NOT_RUNNING -> "已授权但未运行" to waitingColor
        ServiceStatus.NOT_AUTHORIZED -> "未授权" to MaterialTheme.colorScheme.error
    }
    Surface(color = color.copy(alpha = 0.14f), shape = RoundedCornerShape(50)) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

fun serviceStatusDetail(uiState: UiState, status: ServiceStatus): String = when (status) {
    ServiceStatus.NOT_AUTHORIZED ->
        if (!uiState.settings.consentAccepted) {
            "尚未同意无障碍用途说明，服务不会处理任何应用。"
        } else {
            "尚未在系统无障碍设置中开启“开屏跳过助手”。"
        }
    ServiceStatus.AUTHORIZED_NOT_RUNNING ->
        "系统已开启无障碍服务，但服务当前未连接或未运行。可尝试在系统设置中关闭再重新开启无障碍服务；部分机型还需要在系统设置中允许本应用后台运行。"
    ServiceStatus.RUNNING ->
        buildString {
            append("无障碍服务正在运行，只会处理你勾选的应用。")
            if (!uiState.settings.masterEnabled) append(" 总开关当前关闭，不会执行识别与点击。")
        }
}

@Composable
fun AppIcon(app: LaunchableApp, modifier: Modifier = Modifier) {
    val bitmap = remember(app.packageName) {
        app.icon?.let { d -> runCatching { d.toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            modifier = modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = app.label.take(1).uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
fun RecordRow(record: SkipRecord, appLabel: String) {
    val container = when (record.result) {
        RecordResult.CLICK_VERIFIED_GONE -> Color(0xFF2E7D32).copy(alpha = 0.16f)
        RecordResult.CLICK_DISPATCHED, RecordResult.MATCH_ONLY -> MaterialTheme.colorScheme.secondaryContainer
        RecordResult.CLICK_FAILED, RecordResult.SAFE_ABORT -> MaterialTheme.colorScheme.errorContainer
        RecordResult.NO_MATCH -> MaterialTheme.colorScheme.surfaceVariant
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = container, shape = RoundedCornerShape(50)) {
                Text(
                    text = record.result.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = formatTimestamp(record.timestampMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(appLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Text(
            record.packageName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val extras = buildList {
            record.ruleId?.let { add("规则 $it") }
            record.candidateType?.let { add("候选 $it") }
            record.reasonCode?.let { add("原因 $it") }
        }
        if (extras.isNotEmpty()) {
            Text(
                extras.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
    HorizontalDivider()
}

fun formatTimestamp(timestampMs: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))

@Composable
fun RestrictedSettingsGuideCard(onOpenAppDetails: () -> Unit) {
    if (Build.VERSION.SDK_INT < 33) return
    SectionCard(title = "Android 13+ 侧载安装：允许受限设置") {
        Text(
            "如果无障碍页面提示“受限设置 / 为了安全，此设置目前不可用”，或开关打开后自动弹回，请按以下步骤操作（不同品牌文字略有差异）：",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(6.dp))
        listOf(
            "1. 先在系统无障碍列表里尝试打开“开屏跳过助手”，看到受限提示后点“知道了 / 确定”。",
            "2. 打开系统设置 → 应用 → 查看全部应用 → 找到“开屏跳过助手”。",
            "3. 点击右上角 ⋮（部分机型在页面底部或“更多”中）→ 选择“允许受限设置”，并按提示验证锁屏密码。",
            "4. 返回本应用，再次前往无障碍设置开启服务。"
        ).forEach { line ->
            Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "本应用不会尝试绕过系统限制。Android 15/16 的增强确认模式流程类似；如果设备开启了“高级保护模式”，非无障碍工具类服务可能被直接禁止。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onOpenAppDetails) { Text("打开应用详情") }
    }
}
