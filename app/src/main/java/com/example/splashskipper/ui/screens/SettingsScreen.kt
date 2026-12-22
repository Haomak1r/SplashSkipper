package com.example.splashskipper.ui.screens

import android.widget.Toast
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.splashskipper.BuildConfig
import com.example.splashskipper.data.DISCLOSURE_VERSION
import com.example.splashskipper.diagnostics.Diagnostics
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.service.computeServiceStatus
import com.example.splashskipper.ui.UiState
import com.example.splashskipper.ui.components.RestrictedSettingsGuideCard
import com.example.splashskipper.ui.components.SectionCard
import com.example.splashskipper.ui.components.StatusBadge
import com.example.splashskipper.ui.components.formatTimestamp
import com.example.splashskipper.ui.components.serviceStatusDetail

@Composable
fun SettingsScreen(
    uiState: UiState,
    onOpenDisclosure: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onDisableService: () -> Boolean,
    onWithdrawConsent: () -> Unit,
    onClearRecords: () -> Unit,
    onOpenDebugFixture: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val status = computeServiceStatus(
        uiState.settings,
        uiState.accessibilityEnabled,
        uiState.serviceConnected
    )
    var showWithdrawConfirm by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "设置与使用帮助",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp)
        )

        SectionCard(title = "无障碍服务") {
            StatusBadge(status)
            Spacer(Modifier.height(8.dp))
            Text(serviceStatusDetail(uiState, status), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val requested = onDisableService()
                        Toast.makeText(
                            context,
                            if (requested) "已请求关闭无障碍服务；需要时请到系统设置中重新开启" else "服务当前未连接，请在系统无障碍设置中关闭",
                            Toast.LENGTH_LONG
                        ).show()
                    },
                    enabled = uiState.accessibilityEnabled || uiState.serviceConnected,
                    modifier = Modifier.weight(1f)
                ) { Text("关闭无障碍服务") }
                OutlinedButton(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.weight(1f)
                ) { Text("打开无障碍设置") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenAppDetails,
                modifier = Modifier.fillMaxWidth()
            ) { Text("打开本应用详情（用于允许受限设置）") }
            Spacer(Modifier.height(6.dp))
            Text(
                "“关闭无障碍服务”会调用系统 disableSelf() 关闭本服务；应用无法也不会自动重新开启，重新使用需你在系统设置中手动开启。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        RestrictedSettingsGuideCard(onOpenAppDetails = onOpenAppDetails)

        SectionCard(title = "同意与隐私") {
            Text(
                text = if (uiState.settings.consentAccepted) {
                    "已同意无障碍用途说明（版本 ${uiState.settings.consentVersion}，时间 ${formatTimestamp(uiState.settings.consentAcceptedAtMs)}）。"
                } else {
                    "尚未同意无障碍用途说明。"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "当前披露版本：$DISCLOSURE_VERSION。同意是独立、主动的：不同意时不会进行任何识别或点击。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenDisclosure,
                    modifier = Modifier.weight(1f)
                ) { Text("查看披露全文") }
                Button(
                    onClick = { showWithdrawConfirm = true },
                    enabled = uiState.settings.consentAccepted,
                    modifier = Modifier.weight(1f)
                ) { Text("撤回同意") }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "撤回同意会同时关闭总开关并请求关闭无障碍服务，但不会自动删除处理记录；如需删除请使用下方“清除本地记录”。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard(title = "本地记录") {
            Text(
                "当前保存 ${uiState.records.records.size} 条处理记录（最多 200 条），累计触发 ${uiState.records.totalTriggers} 次。记录只含时间、包名、结果、规则 ID、候选类型和原因代码。",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showClearConfirm = true },
                enabled = uiState.records.records.isNotEmpty() || uiState.records.totalTriggers > 0L,
                modifier = Modifier.fillMaxWidth()
            ) { Text("清除本地记录") }
        }

        SectionCard(title = "规则与隐私") {
            Text(
                Diagnostics.ruleSummary(uiState.ruleVersion, uiState.ruleIsFallback, uiState.ruleErrorCount),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (uiState.settings.ruleVersion.isNotBlank()) {
                Text(
                    "已记录规则版本：${uiState.settings.ruleVersion}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            listOf(
                "本应用不申请 INTERNET 权限，不包含广告 SDK、统计 SDK 或服务器组件。",
                "规则为随包内置的静态 JSON（schemaVersion 1），仅包含正则、文本、viewId、安全区域和阈值，不包含脚本或远程更新。",
                "识别与决策只在内存中进行；不保存按钮原文、contentDescription 原文、截图、完整节点树、输入内容或设备标识符。",
                "不处理信息流、激励视频、网页广告或摇一摇广告；不拦截网络；不修改、Hook 或重打包其他应用。"
            ).forEach { line ->
                Text("• $line", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
            }
        }

        SectionCard(title = "使用帮助") {
            listOf(
                "1. 完成披露同意并在系统无障碍设置中开启“开屏跳过助手”，确保首页状态为“正在运行”。",
                "2. 在“应用管理”中勾选需要处理的应用；新勾选的应用默认是“仅识别（预览）”。",
                "3. 先保持预览模式打开一次该应用，回到本应用“处理记录”查看是否出现“仅匹配”以及规则 ID、候选类型、原因。",
                "4. 确认识别可靠后，再在应用管理里切换为“自动点击”。单独的“跳过/关闭/×”等弱规则需要先有一次弱规则预览匹配记录；首次识别到弱规则只会记录“仅匹配”不点击，验证后再次识别才自动点击。",
                "5. 预览结果在应用内查看，不会发送通知（未申请通知权限）。",
                "6. 每次启动识别窗口初始约 7 秒、最多 45 次扫描、间隔至少 150 毫秒；点击后冷却至少 5 秒；每次会话最多点击一次，失败不重试。",
                "7. 国产系统（MIUI/HyperOS、ColorOS、OriginOS、EMUI/MagicOS 等）可能在省电、隐私保护或重启后关闭无障碍服务；如状态显示“已授权但未运行”，请重新开启无障碍服务，并在系统设置中允许本应用后台运行（本应用不会申请自启动或电池白名单权限）。",
                "8. 由于系统只向本应用投递白名单应用的事件，从桌面或其他未勾选应用返回时的重新布防采用保守策略（仅当切到另一个已勾选应用、或熄屏再亮屏后重新进入才会重新布防），可能漏跳。",
                "9. 已知边界：不保证所有 App、所有版本均可跳过。Canvas/自绘/纯图片/部分网页开屏、没有跳过按钮的广告、需要绕过倒计时/登录/付费的广告均不支持；全屏可点击广告容器不会被点击并会终止本次会话。"
            ).forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 3.dp))
            }
        }

        if (BuildConfig.DEBUG && onOpenDebugFixture != null) {
            SectionCard(title = "调试（仅 Debug 构建）") {
                Text(
                    "内置“模拟开屏广告”测试页仅用于在真机上验证识别与点击流程，不代表任何真实第三方 App 已适配。Debug 构建会为“开屏跳过助手”自身注入与 com.example.fixture 示例专属规则相同的测试规则。",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenDebugFixture,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("打开模拟开屏广告页（Debug）") }
            }
        }

        Text(
            "开屏跳过助手 v${BuildConfig.VERSION_NAME}（versionCode ${BuildConfig.VERSION_CODE}）",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
    }

    if (showWithdrawConfirm) {
        AlertDialog(
            onDismissRequest = { showWithdrawConfirm = false },
            title = { Text("撤回同意并关闭服务？") },
            text = {
                Text("将立即撤销同意、关闭总开关，并请求关闭系统无障碍服务；之后不会进行任何识别或点击。处理记录不会自动删除。需要重新使用时，须再次阅读并同意用途说明，并手动在系统设置中开启无障碍服务。")
            },
            confirmButton = {
                TextButton(onClick = {
                    showWithdrawConfirm = false
                    onWithdrawConsent()
                    Toast.makeText(context, "已撤回同意并请求关闭无障碍服务", Toast.LENGTH_LONG).show()
                }) { Text("撤回同意并关闭") }
            },
            dismissButton = {
                TextButton(onClick = { showWithdrawConfirm = false }) { Text("取消") }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清除本地记录？") },
            text = { Text("将删除全部处理记录，并把今日与累计触发次数归零。应用选择和同意状态不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearRecords()
                }) { Text("清除") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }
}
