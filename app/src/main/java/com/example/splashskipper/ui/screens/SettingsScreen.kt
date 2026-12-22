package com.example.splashskipper.ui.screens

import android.widget.Toast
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.splashskipper.BuildConfig
import com.example.splashskipper.data.DISCLOSURE_VERSION
import com.example.splashskipper.diagnostics.Diagnostics
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.service.computeServiceStatus
import com.example.splashskipper.ui.UiState
import com.example.splashskipper.ui.components.ExpandableCard
import com.example.splashskipper.ui.components.IconBadge
import com.example.splashskipper.ui.components.PrimaryButton
import com.example.splashskipper.ui.components.RestrictedSettingsGuideCard
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.components.ScreenHeader
import com.example.splashskipper.ui.components.SecondaryButton
import com.example.splashskipper.ui.components.SectionCard
import com.example.splashskipper.ui.components.StatusBadge
import com.example.splashskipper.ui.components.formatDateTime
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
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val status = computeServiceStatus(
        uiState.settings,
        uiState.accessibilityEnabled,
        uiState.serviceConnected
    )
    var showWithdrawConfirm by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var expandedHelp by rememberSaveable { mutableStateOf<String?>(null) }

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
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScreenHeader(
                title = "设置与帮助",
                subtitle = "服务控制、同意管理、隐私与使用说明",
                modifier = Modifier.padding(top = 14.dp)
            )

            // ---- Accessibility service ----
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon = statusIcon, tint = statusAccent, size = 46.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        StatusBadge(status)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = serviceStatusDetail(uiState, status),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = "打开无障碍设置",
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        text = "关闭无障碍服务",
                        onClick = {
                            val requested = onDisableService()
                            Toast.makeText(
                                context,
                                if (requested) "已请求关闭无障碍服务；需要时请到系统设置中重新开启" else "服务当前未连接，请在系统无障碍设置中关闭",
                                Toast.LENGTH_LONG
                            ).show()
                        },
                        modifier = Modifier.weight(1f),
                        enabled = uiState.accessibilityEnabled || uiState.serviceConnected
                    )
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = "打开本应用详情（用于允许受限设置）",
                    onClick = onOpenAppDetails,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "“关闭无障碍服务”会调用系统 disableSelf() 关闭本服务；应用无法也不会自动重新开启，重新使用需你在系统设置中手动开启。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            RestrictedSettingsGuideCard(onOpenAppDetails = onOpenAppDetails)

            // ---- Consent ----
            SectionCard(title = "同意与隐私") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = if (uiState.settings.consentAccepted) Icons.Default.CheckCircle else Icons.Default.Lock,
                        tint = if (uiState.settings.consentAccepted) statusAccent else scheme.onSurfaceVariant,
                        size = 40.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (uiState.settings.consentAccepted) "已同意无障碍用途说明" else "尚未同意无障碍用途说明",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = if (uiState.settings.consentAccepted) {
                                "版本 ${uiState.settings.consentVersion} · ${formatDateTime(uiState.settings.consentAcceptedAtMs)}"
                            } else {
                                "当前披露版本：$DISCLOSURE_VERSION。不同意时不会进行任何识别或点击。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(
                        text = "查看披露全文",
                        onClick = onOpenDisclosure,
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        text = "撤回同意",
                        onClick = { showWithdrawConfirm = true },
                        modifier = Modifier.weight(1f),
                        enabled = uiState.settings.consentAccepted
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "撤回同意会同时关闭总开关并请求关闭无障碍服务，但不会自动删除处理记录；如需删除请使用下方“清除本地记录”。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            // ---- Local records ----
            SectionCard(title = "本地记录") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon = Icons.Default.DateRange, tint = scheme.secondary, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${uiState.records.records.size} 条记录 · 累计触发 ${uiState.records.totalTriggers} 次",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "最多保留 200 条，只含时间、包名、结果、规则 ID、候选类型和原因代码。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                SecondaryButton(
                    text = "清除本地记录",
                    onClick = { showClearConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = uiState.records.records.isNotEmpty() || uiState.records.totalTriggers > 0L,
                    icon = Icons.Default.Delete
                )
            }

            // ---- Rules & privacy ----
            SectionCard(title = "规则与隐私") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon = Icons.Default.Star, tint = scheme.tertiary, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = Diagnostics.ruleSummary(uiState.ruleVersion, uiState.ruleIsFallback, uiState.ruleErrorCount),
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        if (uiState.settings.ruleVersion.isNotBlank()) {
                            Text(
                                text = "已记录规则版本：${uiState.settings.ruleVersion}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                BulletLine("不申请 INTERNET 权限，不包含广告 SDK、统计 SDK 或服务器组件。")
                BulletLine("规则为随包内置的静态 JSON（schemaVersion 1），只含正则、文本、viewId、安全区域与阈值，无脚本或远程更新。")
                BulletLine("识别与决策只在内存中进行；不保存按钮原文、contentDescription 原文、截图、完整节点树、输入内容或设备标识符。")
                BulletLine("不处理信息流、激励视频、网页广告或摇一摇广告；不拦截网络；不修改、Hook 或重打包其他应用。")
            }

            // ---- Help ----
            Text(
                text = "使用帮助",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )
            ExpandableCard(
                title = "开启与验证流程",
                icon = Icons.Default.PlayArrow,
                expanded = expandedHelp == "start",
                onToggle = { expandedHelp = if (expandedHelp == "start") null else "start" }
            ) {
                HelpStep(1, "完成披露同意，并在系统无障碍设置中开启“开屏跳过助手”，确保首页状态为“正在运行”。")
                HelpStep(2, "在“应用管理”中勾选需要处理的应用；新勾选的应用默认是“仅识别（预览）”。")
                HelpStep(3, "保持预览模式打开一次该应用，回到“处理记录”查看是否出现“仅匹配”以及规则 ID、候选类型、原因。")
                HelpStep(4, "确认识别可靠后，再把该应用切换为“自动点击”。弱规则（单独的“跳过/关闭/×”）首次识别只记录、不点击，验证一次后再次识别才会自动点击。")
                HelpStep(5, "预览结果只在应用内查看，不发送通知（未申请通知权限）。")
            }
            ExpandableCard(
                title = "每次启动的识别限制",
                icon = Icons.Default.DateRange,
                expanded = expandedHelp == "timing",
                onToggle = { expandedHelp = if (expandedHelp == "timing") null else "timing" }
            ) {
                BulletLine("启动识别窗口初始约 7 秒、最多 45 次扫描、间隔至少 150 毫秒。")
                BulletLine("点击后冷却至少 5 秒；每次会话最多点击一次，失败不重试。")
                BulletLine("点击组件优先级：可点击候选自身 → 合规小尺寸可点击父节点 → 连续两帧稳定后的手势兜底。")
                BulletLine("点击派发 600 毫秒后做一次只读复核，按钮消失时把记录更新为“点击后按钮消失”。")
            }
            ExpandableCard(
                title = "国产 ROM 与后台限制",
                icon = Icons.Default.Warning,
                expanded = expandedHelp == "rom",
                onToggle = { expandedHelp = if (expandedHelp == "rom") null else "rom" }
            ) {
                Text(
                    text = "MIUI/HyperOS、ColorOS、OriginOS、EMUI/MagicOS 等可能在省电、隐私保护、重启或清理后台时关闭无障碍服务。如果首页显示“已授权但未运行”，请重新开启无障碍服务，并在系统设置中允许本应用后台运行（本应用不会申请自启动或电池白名单权限）。HarmonyOS NEXT 不运行 Android APK。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            ExpandableCard(
                title = "已知边界与重布防限制",
                icon = Icons.Default.Lock,
                expanded = expandedHelp == "limits",
                onToggle = { expandedHelp = if (expandedHelp == "limits") null else "limits" }
            ) {
                BulletLine("不保证所有 App、所有版本均可跳过：Canvas/自绘/纯图片/部分网页开屏、无跳过按钮、摇一摇、信息流/激励/网页广告均不支持，也不绕过倒计时、登录或付费。")
                BulletLine("全屏可点击广告容器不会被点击并会安全中止；节点树超过 800 节点 / 25 层 / 50ms 时安全中止。")
                BulletLine("系统只向本应用投递白名单应用的事件，因此从桌面或未勾选应用返回时的重新布防采用保守策略（仅切到另一已勾选应用、熄屏再亮屏后、或引擎重启后从非勾选前台进入才重新布防），可能漏跳。")
            }

            if (BuildConfig.DEBUG && onOpenDebugFixture != null) {
                SectionCard(title = "调试（仅 Debug 构建）") {
                    Text(
                        text = "内置“模拟开屏广告”测试页仅用于在真机上验证识别与点击流程，不代表任何真实第三方 App 已适配。Debug 构建会为“开屏跳过助手”自身注入与 com.example.fixture 示例专属规则相同的测试规则。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(
                        text = "打开模拟开屏广告页（Debug）",
                        onClick = onOpenDebugFixture,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Text(
                text = "开屏跳过助手 v${BuildConfig.VERSION_NAME}（versionCode ${BuildConfig.VERSION_CODE}）",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 24.dp)
            )
        }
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

@Composable
private fun BulletLine(text: String) {
    Row(
        modifier = Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun HelpStep(number: Int, text: String) {
    Row(
        modifier = Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = "$number.",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(20.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}
