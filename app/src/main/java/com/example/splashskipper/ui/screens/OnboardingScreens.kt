package com.example.splashskipper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.splashskipper.ui.DISCLOSURE_SECTIONS
import com.example.splashskipper.ui.UiState
import com.example.splashskipper.ui.components.RestrictedSettingsGuideCard
import com.example.splashskipper.ui.components.SectionCard
import com.example.splashskipper.ui.components.StatusBadge
import com.example.splashskipper.ui.components.serviceStatusDetail
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.service.computeServiceStatus

@Composable
fun WelcomeScreen(
    onStart: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        Spacer(Modifier.height(36.dp))
        Text(
            "开屏跳过助手",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "在你打开已勾选的应用时，通过无障碍服务识别并点击应用官方提供的开屏广告“跳过”按钮。",
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(Modifier.height(26.dp))
        WelcomeBullet("只在本机识别：不申请联网权限，不保存、不上传屏幕原文和截图，不截屏。")
        WelcomeBullet("只处理你勾选的应用：默认全部关闭；每次启动最多点击一次，失败不重试。")
        WelcomeBullet("建议先用“仅识别（预览）”：确认记录中的识别结果可靠后，再开启自动点击。")
        WelcomeBullet("只点击官方“跳过”按钮：不拦截网络广告，不处理信息流/激励视频/网页/摇一摇广告，不绕过倒计时、登录或付费。")
        WelcomeBullet("不保证支持所有应用和版本：无法确认时安全失败，不会点击。")
        Spacer(Modifier.height(30.dp))
        Button(
            onClick = onStart,
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text("开始设置") }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onSkip,
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text("暂不开启，先看看") }
        Spacer(Modifier.height(14.dp))
        Text(
            "点击“开始设置”后会先阅读独立的无障碍用途说明；在你主动同意前不会进行任何识别。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun WelcomeBullet(text: String) {
    Row(modifier = Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text("•", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun DisclosureScreen(
    onAgreeAndOpen: () -> Unit,
    onNotNow: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    var checked by rememberSaveable { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 4.dp)
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            Text(
                "无障碍服务用途说明",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Text(
                "请先完整阅读以下说明。只有你主动勾选并点击“同意并去开启”，本应用才会记录同意并跳转系统无障碍设置；本应用不会自动开启无障碍服务。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
            DISCLOSURE_SECTIONS.forEach { section ->
                SectionCard(
                    title = section.heading,
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    Text(section.body, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Surface(tonalElevation = 3.dp) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = checked, onCheckedChange = { checked = it })
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "我已阅读并理解上述说明，同意在本机开启无障碍服务完成上述操作",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Button(
                    onClick = onAgreeAndOpen,
                    enabled = checked,
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) { Text("同意并去开启") }
                OutlinedButton(
                    onClick = onNotNow,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("暂不开启") }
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "开启无障碍服务",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            "服务是否开启由系统控制，必须由你在系统设置中手动开启或关闭。本应用只检测并显示状态。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SectionCard(title = "当前状态") {
            StatusBadge(status)
            Spacer(Modifier.height(8.dp))
            Text(serviceStatusDetail(uiState, status), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            if (!uiState.settings.consentAccepted) {
                Button(
                    onClick = onOpenDisclosure,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("先阅读并同意用途说明") }
            } else {
                Button(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) { Text(if (status == ServiceStatus.RUNNING) "已开启，查看无障碍设置" else "去开启无障碍服务") }
            }
        }

        SectionCard(title = "开启步骤") {
            listOf(
                "1. 点击上方“去开启无障碍服务”，进入系统无障碍设置。",
                "2. 在“已下载的应用 / 已安装的服务”列表中找到“开屏跳过助手”。",
                "3. 点击进入详情并打开开关，按系统提示确认。",
                "4. 返回本应用，本页状态应显示“正在运行”；如果显示“已授权但未运行”，请关闭再重新开启一次。",
                "5. 下一步选择需要处理的应用，并先用“仅识别（预览）”验证。"
            ).forEach { line ->
                Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp))
            }
        }

        RestrictedSettingsGuideCard(onOpenAppDetails = onOpenAppDetails)

        if (status != ServiceStatus.RUNNING) {
            Text(
                "提示：当前服务尚未运行。你也可以先选择应用并保持预览模式；服务连接后只会按你的白名单工作。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Button(
            onClick = { onContinue(true) },
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text("下一步：选择应用") }
        OutlinedButton(
            onClick = { onContinue(false) },
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) { Text("稍后再说，先进入首页") }
        Spacer(Modifier.height(8.dp))
    }
}
