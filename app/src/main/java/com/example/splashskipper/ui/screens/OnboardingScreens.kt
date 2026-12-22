package com.example.splashskipper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.service.computeServiceStatus
import com.example.splashskipper.ui.DISCLOSURE_SECTIONS
import com.example.splashskipper.ui.UiState
import com.example.splashskipper.ui.components.IconBadge
import com.example.splashskipper.ui.components.InfoBanner
import com.example.splashskipper.ui.components.PrimaryButton
import com.example.splashskipper.ui.components.RestrictedSettingsGuideCard
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.components.ScreenHeader
import com.example.splashskipper.ui.components.SecondaryButton
import com.example.splashskipper.ui.components.SectionCard
import com.example.splashskipper.ui.components.StatusBadge
import com.example.splashskipper.ui.components.StepNumber
import com.example.splashskipper.ui.components.serviceStatusDetail
import androidx.compose.foundation.BorderStroke

@Composable
fun WelcomeScreen(
    onStart: () -> Unit,
    onSkip: () -> Unit
) {
    ScreenBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
        ) {
            Spacer(Modifier.height(30.dp))
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF3157D5), Color(0xFF0E878B)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(42.dp)
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = "开屏跳过助手",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "只帮你点一下官方“跳过”按钮的本地小工具。",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            InfoBanner(
                icon = Icons.Default.Lock,
                title = "全程本机处理 · 不申请联网权限",
                text = "不保存、不上传屏幕原文和截图，不截屏；只处理你手动勾选的应用。"
            )
            Spacer(Modifier.height(18.dp))
            FeatureCard(
                icon = Icons.Default.Search,
                title = "识别官方“跳过”按钮",
                description = "在勾选应用进入前台后的启动窗口内分析界面，不拦截网络广告。"
            )
            Spacer(Modifier.height(10.dp))
            FeatureCard(
                icon = Icons.Default.CheckCircle,
                title = "默认只识别、不点击",
                description = "先用“预览”核对记录，确认可靠后再为单个应用开启自动点击。"
            )
            Spacer(Modifier.height(10.dp))
            FeatureCard(
                icon = Icons.Default.Lock,
                title = "每次启动最多点击一次",
                description = "危险操作与敏感页面安全中止，失败不重试，不绕过倒计时或登录付费。"
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = "不保证支持所有应用与版本；无法确认时不会点击。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(22.dp))
            PrimaryButton(
                text = "开始设置",
                onClick = onStart,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.AutoMirrored.Filled.ArrowForward
            )
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "暂不开启，先看看",
                onClick = onSkip,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "点击“开始设置”后会先阅读独立的无障碍用途说明；在你主动同意前不会进行任何识别。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 24.dp)
            )
        }
    }
}

@Composable
private fun FeatureCard(
    icon: ImageVector,
    title: String,
    description: String
) {
    SectionCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = icon, tint = MaterialTheme.colorScheme.primary, size = 42.dp)
            Spacer(Modifier.width(13.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

@Composable
fun DisclosureScreen(
    onAgreeAndOpen: () -> Unit,
    onNotNow: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    var checked by rememberSaveable { mutableStateOf(false) }
    ScreenBackground {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                } else {
                    Spacer(Modifier.width(10.dp))
                }
                Column {
                    Text(
                        text = "无障碍用途说明",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "请完整阅读后由你主动决定",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(Modifier.height(6.dp))
                InfoBanner(
                    icon = Icons.Default.Lock,
                    title = "同意前不会开启任何识别",
                    text = "只有你勾选并点击“同意并去开启”，才会记录同意并跳转系统无障碍设置；本应用不会自动开启无障碍服务。"
                )
                Spacer(Modifier.height(12.dp))
                DISCLOSURE_SECTIONS.forEachIndexed { index, section ->
                    SectionCard(modifier = Modifier.padding(bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StepNumber(index + 1)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = section.heading,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = section.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = { checked = it })
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "我已阅读并理解上述说明，同意在本机开启无障碍服务完成上述操作",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    PrimaryButton(
                        text = "同意并去开启",
                        onClick = onAgreeAndOpen,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = checked,
                        icon = Icons.AutoMirrored.Filled.ArrowForward
                    )
                    TextButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) {
                        Text("暂不开启", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun ServiceSetupScreen(
    uiState: UiState,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onOpenDisclosure: () -> Unit,
    onContinue: (goToApps: Boolean) -> Unit
) {
    val status = computeServiceStatus(
        uiState.settings,
        uiState.accessibilityEnabled,
        uiState.serviceConnected
    )
    val dark = isSystemInDarkTheme()
    val statusAccent = when (status) {
        ServiceStatus.RUNNING -> if (dark) Color(0xFF7BDCA2) else Color(0xFF1B7F45)
        ServiceStatus.AUTHORIZED_NOT_RUNNING -> if (dark) Color(0xFFFFC46B) else Color(0xFFA85B00)
        ServiceStatus.NOT_AUTHORIZED -> MaterialTheme.colorScheme.primary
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
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScreenHeader(
                title = "开启无障碍服务",
                subtitle = "服务是否开启由系统控制，必须由你在系统设置中手动开启或关闭。",
                modifier = Modifier.padding(top = 12.dp)
            )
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (!uiState.settings.consentAccepted) {
                    PrimaryButton(
                        text = "先阅读并同意用途说明",
                        onClick = onOpenDisclosure,
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.AutoMirrored.Filled.ArrowForward
                    )
                } else {
                    PrimaryButton(
                        text = if (status == ServiceStatus.RUNNING) "已开启，查看无障碍设置" else "去开启无障碍服务",
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.AutoMirrored.Filled.ArrowForward
                    )
                }
            }
            SectionCard(title = "开启步骤") {
                listOf(
                    "点击上方按钮进入系统无障碍设置。",
                    "在“已下载的应用 / 已安装的服务”中找到“开屏跳过助手”。",
                    "点击进入详情并打开开关，按系统提示确认。",
                    "返回本应用，本页状态应显示“正在运行”。",
                    "下一步选择要处理的应用，并先用“仅识别（预览）”验证。"
                ).forEachIndexed { index, line ->
                    Row(modifier = Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                        StepNumber(index + 1)
                        Spacer(Modifier.width(10.dp))
                        Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
            }
            RestrictedSettingsGuideCard(onOpenAppDetails = onOpenAppDetails)
            if (status != ServiceStatus.RUNNING) {
                InfoBanner(
                    icon = Icons.Default.Info,
                    title = "当前服务尚未运行",
                    text = "你也可以先选择应用并保持“仅识别（预览）”；服务连接后只会按你的白名单工作。"
                )
            }
            PrimaryButton(
                text = "下一步：选择应用",
                onClick = { onContinue(true) },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.AutoMirrored.Filled.ArrowForward
            )
            SecondaryButton(
                text = "稍后再说，先进入首页",
                onClick = { onContinue(false) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}
