package com.example.splashskipper.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.splashskipper.BuildConfig
import com.example.splashskipper.data.DISCLOSURE_VERSION
import com.example.splashskipper.data.SettingsBackup
import com.example.splashskipper.data.SettingsBackupData
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.service.computeServiceStatus
import com.example.splashskipper.ui.SnackbarMessage
import com.example.splashskipper.ui.UiState
import com.example.splashskipper.ui.WithdrawResult
import com.example.splashskipper.ui.components.AdaptiveButtonPair
import com.example.splashskipper.ui.components.ExpandableCard
import com.example.splashskipper.ui.components.IconBadge
import com.example.splashskipper.ui.components.InfoBanner
import com.example.splashskipper.ui.components.MascotImage
import com.example.splashskipper.ui.components.PrimaryButton
import com.example.splashskipper.ui.components.RestrictedSettingsGuideCard
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.components.ScreenHeader
import com.example.splashskipper.ui.components.SecondaryButton
import com.example.splashskipper.ui.components.SectionCard
import com.example.splashskipper.ui.components.StatusBadge
import com.example.splashskipper.ui.components.formatDateTime
import com.example.splashskipper.ui.components.serviceStatusDetail
import com.example.splashskipper.ui.engineSubstatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    uiState: UiState,
    onOpenDisclosure: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onDisableService: () -> Boolean,
    onWithdrawConsent: suspend () -> WithdrawResult,
    onClearRecords: () -> Unit,
    onShowSnackbar: (SnackbarMessage) -> Unit,
    onToggleSkipToast: (Boolean) -> Unit,
    onToggleKeepAliveNotification: (Boolean) -> Unit = {},
    onToggleAccidentalJumpGuard: (Boolean) -> Unit = {},
    onOpenBatteryOptimizationSettings: () -> Unit = {},
    onOpenAutoStartSettings: () -> Unit = {},
    onRerunSetupWizard: () -> Unit = {},
    onOpenDebugFixture: (() -> Unit)? = null,
    pendingImport: SettingsBackupData? = null,
    onExportSettings: (Uri) -> Unit = {},
    onImportSettings: (Uri) -> Unit = {},
    onConfirmImport: () -> Unit = {},
    onCancelImport: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val scope = rememberCoroutineScope()
    val status = computeServiceStatus(
        uiState.settings,
        uiState.accessibilityEnabled,
        uiState.serviceConnected,
        uiState.serviceConfirming
    )
    var showWithdrawConfirm by remember { mutableStateOf(false) }
    var withdrawInProgress by remember { mutableStateOf(false) }
    var withdrawError by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var expandedHelp by rememberSaveable { mutableStateOf<String?>(null) }
    // Storage Access Framework document pickers: no storage permission is requested or needed.
    val exportSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) onExportSettings(uri) }
    val importSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportSettings(uri) }
    // Optional POST_NOTIFICATIONS request (Android 13+): refusing keeps everything working, the
    // keep-alive foreground service simply stays invisible in the notification shade.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Result is reflected on the next ON_RESUME via refreshSystemPermissions. */ }

    val statusAccent = when (status) {
        ServiceStatus.RUNNING -> if (dark) Color(0xFF7BDCA2) else Color(0xFF1B7F45)
        ServiceStatus.CONFIRMING -> if (dark) Color(0xFFB8C4D9) else Color(0xFF4A5568)
        ServiceStatus.AUTHORIZED_NOT_RUNNING -> if (dark) Color(0xFFFFC46B) else Color(0xFFA85B00)
        ServiceStatus.NOT_AUTHORIZED -> scheme.primary
    }
    val statusIcon = when (status) {
        ServiceStatus.RUNNING -> Icons.Default.CheckCircle
        ServiceStatus.CONFIRMING -> Icons.Default.Info
        ServiceStatus.AUTHORIZED_NOT_RUNNING -> Icons.Default.Warning
        ServiceStatus.NOT_AUTHORIZED -> Icons.Default.Lock
    }
    val substatus = engineSubstatus(uiState.settings, status, uiState.selectedInstalledCount)
    val consentAccepted = uiState.settings.consentAccepted
    val consentOutdated = uiState.settings.consentOutdated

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
                        if (substatus != null) {
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = substatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurface
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = serviceStatusDetail(uiState, status),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                if (uiState.filterApplyFailed) {
                    Spacer(Modifier.height(10.dp))
                    InfoBanner(
                        icon = Icons.Default.Warning,
                        title = "事件过滤设置失败",
                        text = "事件过滤设置失败，请在系统设置中关闭再开启无障碍服务。",
                        containerColor = scheme.errorContainer.copy(alpha = 0.65f),
                        contentColor = scheme.onErrorContainer
                    )
                }
                Spacer(Modifier.height(12.dp))
                AdaptiveButtonPair(
                    first = {
                        PrimaryButton(
                            text = "打开无障碍设置",
                            onClick = onOpenAccessibilitySettings,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    second = {
                        SecondaryButton(
                            text = "关闭无障碍服务",
                            onClick = {
                                val requested = onDisableService()
                                onShowSnackbar(
                                    SnackbarMessage(
                                        if (requested) {
                                            "已请求关闭无障碍服务；需要时请到系统设置中重新开启"
                                        } else {
                                            "服务当前未连接，请在系统无障碍设置中关闭"
                                        }
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = uiState.accessibilityEnabled || uiState.serviceConnected
                        )
                    }
                )
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = "打开本应用的应用信息页",
                    onClick = onOpenAppInfo,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "“关闭无障碍服务”会调用系统 disableSelf() 关闭本服务；应用无法也不会自动重新开启，重新使用需你在系统设置中手动开启。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
                if (!consentAccepted) {
                    Spacer(Modifier.height(10.dp))
                    InfoBanner(
                        icon = Icons.Default.Warning,
                        title = "需要先同意用途说明",
                        text = "同意无障碍用途说明后，服务才会按你的设置工作。",
                        containerColor = scheme.errorContainer.copy(alpha = 0.65f),
                        contentColor = scheme.onErrorContainer
                    )
                }
            }

            RestrictedSettingsGuideCard(onOpenAppInfo = onOpenAppInfo)

            // ---- Consent ----
            SectionCard(title = "同意与隐私") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = if (consentAccepted) Icons.Default.CheckCircle else Icons.Default.Lock,
                        tint = if (consentAccepted) statusAccent else scheme.onSurfaceVariant,
                        size = 40.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                consentAccepted -> "已同意无障碍用途说明"
                                consentOutdated -> "用途说明已更新，需要重新同意"
                                else -> "尚未同意无障碍用途说明"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = when {
                                consentAccepted ->
                                    "版本 ${uiState.settings.consentVersion} · ${formatDateTime(uiState.settings.consentAcceptedAtMs)}"
                                consentOutdated ->
                                    "此前同意的是版本 ${uiState.settings.consentVersion}，当前版本为 $DISCLOSURE_VERSION；你的应用选择与处理记录均已保留。"
                                else ->
                                    "当前披露版本：$DISCLOSURE_VERSION。不同意时不会进行任何识别或点击。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                AdaptiveButtonPair(
                    first = {
                        SecondaryButton(
                            text = "查看披露全文",
                            onClick = onOpenDisclosure,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    second = {
                        SecondaryButton(
                            text = "撤回同意",
                            onClick = {
                                withdrawError = null
                                showWithdrawConfirm = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = consentAccepted
                        )
                    }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "撤回同意会同时关闭总开关并请求关闭无障碍服务，但不会自动删除处理记录；如需删除请使用下方“清除本地记录”。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            // ---- Feedback ----
            SectionCard(title = "反馈") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {}
                        .toggleable(
                            value = uiState.settings.skipToastEnabled,
                            role = Role.Switch,
                            onValueChange = onToggleSkipToast
                        )
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconBadge(icon = Icons.Default.Info, tint = scheme.primary, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "跳过时显示提示",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "识别或跳过成功时，屏幕下方会出现一条简短提示",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = uiState.settings.skipToastEnabled,
                        onCheckedChange = null
                    )
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "下拉通知栏，编辑快捷开关，可把「清屏」磁贴拖到快捷设置中，随时暂停或恢复。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }

            // ---- Boot auto-start & keep-alive checklist (Round 8 C) ----
            SectionCard(title = "开机自启与保活") {
                val serviceRunning = status == ServiceStatus.RUNNING
                ChecklistRow(
                    title = "无障碍服务",
                    status = if (serviceRunning) "运行中" else "未开启",
                    statusOk = serviceRunning,
                    actionLabel = "去开启",
                    onAction = onOpenAccessibilitySettings,
                    testTag = "keepalive_check_accessibility"
                )
                HorizontalDivider(
                    color = scheme.outlineVariant.copy(alpha = 0.45f),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {}
                        .toggleable(
                            value = uiState.settings.keepAliveNotificationEnabled,
                            role = Role.Switch,
                            onValueChange = { checked ->
                                if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !uiState.notificationsGranted
                                ) {
                                    runCatching {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                                onToggleKeepAliveNotification(checked)
                            }
                        )
                        .testTag("keep_alive_switch")
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "常驻通知与保活（推荐）",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "显示低优先级常驻通知「清屏运行中 · 今日已拦截 N 次」，在清理后台后提高进程存活率；关闭总开关或撤回同意时自动停止。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Text(
                                text = if (uiState.notificationsGranted) {
                                    "通知权限：已允许"
                                } else {
                                    "通知权限：未授权（拒绝后保活服务仍运行，但常驻通知不可见）"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = uiState.settings.keepAliveNotificationEnabled,
                        onCheckedChange = null
                    )
                }
                HorizontalDivider(
                    color = scheme.outlineVariant.copy(alpha = 0.45f),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                ChecklistRow(
                    title = "电池优化",
                    status = if (uiState.batteryOptimizationIgnored) "已忽略（不限制）" else "未忽略",
                    statusOk = uiState.batteryOptimizationIgnored,
                    actionLabel = "设置为不限制",
                    onAction = onOpenBatteryOptimizationSettings,
                    enabled = !uiState.batteryOptimizationIgnored,
                    testTag = "keepalive_check_battery"
                )
                HorizontalDivider(
                    color = scheme.outlineVariant.copy(alpha = 0.45f),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                ChecklistRow(
                    title = "自启动管理（小米/华为/荣耀/OPPO/vivo/三星等）",
                    status = "无法可靠检测",
                    statusOk = null,
                    actionLabel = "去设置",
                    onAction = onOpenAutoStartSettings,
                    testTag = "keepalive_check_autostart"
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "请在系统里允许清屏自启动、后台运行，并在最近任务中锁定清屏。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "开机自启",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "无障碍服务由系统在开机后自动重新连接，清屏会在开机后同时恢复常驻通知以确保尽快工作。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }

            // ---- Accidental-jump guard (Round 8 D, experimental, default off) ----
            SectionCard(title = "误触保护") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {}
                        .toggleable(
                            value = uiState.settings.accidentalJumpGuardEnabled,
                            role = Role.Switch,
                            onValueChange = onToggleAccidentalJumpGuard
                        )
                        .testTag("accidental_jump_guard_switch")
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "开屏期间自动退出误触跳转（实验）",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "开屏启动窗口内若误触跳到浏览器、应用商店、购物或短视频等落地页，会自动按一次系统返回键尝试退回源应用（每会话最多一次，计入每会话最多 2 次动作上限）。仅读取当前前台应用包名判断是否跳转，不读取其他应用内容；正常跳转也可能被退回，请先用「仅识别」观察后再决定是否长期开启。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = uiState.settings.accidentalJumpGuardEnabled,
                        onCheckedChange = null
                    )
                }
            }

            // ---- Local records ----
            SectionCard(title = "本地记录") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon = Icons.Default.DateRange, tint = scheme.secondary, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${uiState.records.records.size} 条记录 · 累计已跳过 ${uiState.records.totalVerified} 次 · 累计识别 ${uiState.records.totalTriggers} 次",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "记录最多保留 200 条，只含时间、包名、结果、规则 ID、候选类型、原因代码与诊断九宫格/目标包名；按应用拦截统计独立累计，淘汰记录不减计数。全部只保存在本机。",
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
                    enabled = uiState.records.records.isNotEmpty() ||
                        uiState.records.totalTriggers > 0L ||
                        uiState.records.totalVerified > 0L ||
                        uiState.records.perAppStats.isNotEmpty(),
                    icon = Icons.Default.Delete
                )
            }

            // ---- Backup & restore (SAF, no storage permission) ----
            SectionCard(title = "备份与恢复") {
                Text(
                    text = "只包含本应用的选择与设置（勾选的应用、每个应用的模式、自定义文案、提示开关、总开关），不包含同意状态，也不包含记录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                AdaptiveButtonPair(
                    first = {
                        PrimaryButton(
                            text = "导出设置",
                            onClick = { exportSettingsLauncher.launch(SettingsBackup.exportFileName()) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_export_button")
                        )
                    },
                    second = {
                        SecondaryButton(
                            text = "导入设置",
                            onClick = { importSettingsLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_import_button")
                        )
                    }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "导出文件名为 ${SettingsBackup.FILE_PREFIX}日期.json（通过系统文件选择器保存，不需要存储权限）。导入前会严格校验并显示将导入的应用数与自动点击数量；确认后一次性覆盖当前的选择与设置，并保留同意状态与记录。为安全起见，导入后所有应用的“已有预览匹配”标记会重置，弱规则需要重新完成一次「仅识别」预览确认。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            // ---- Rules & privacy (plain language) ----
            SectionCard(title = "规则与隐私") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon = Icons.Default.Star, tint = scheme.tertiary, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (uiState.ruleIsFallback) "内置规则读取异常，正在使用保底规则" else "内置跳过规则已就绪",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (uiState.ruleIsFallback) scheme.error else scheme.onSurface
                        )
                        Text(
                            text = if (uiState.ruleIsFallback) {
                                "校验问题 ${uiState.ruleErrorCount} 项；如需完整规则请更新或重新安装应用。"
                            } else {
                                "规则随应用内置，仅在更新应用时更新。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                BulletLine("不联网：本应用不申请网络权限，不含广告 SDK、统计 SDK 或服务器组件。")
                BulletLine("只在本机识别：不保存按钮原文、界面说明原文、截图、完整界面结构、输入内容或设备标识符。")
                BulletLine("只点击应用自己的官方“跳过”按钮；危险操作词、敏感页面与全屏广告区域都会被拒绝。")
                BulletLine("不处理信息流、激励视频、网页广告或摇一摇广告；不拦截网络；不修改、Hook 或重打包其他应用。")
            }

            ExpandableCard(
                title = "技术细节",
                icon = Icons.Default.Settings,
                expanded = expandedHelp == "tech",
                onToggle = { expandedHelp = if (expandedHelp == "tech") null else "tech" }
            ) {
                BulletLine("规则文件为随包内置的静态 JSON（schemaVersion 1），只包含正则、文本、viewId、安全区域与阈值；无脚本、无远程更新。")
                BulletLine("正则匹配使用 RE2/J；不依赖大模型。")
                BulletLine("当前规则版本：${uiState.ruleVersion}${if (uiState.ruleIsFallback) "（保底规则）" else ""}；校验问题：${uiState.ruleErrorCount} 项；已记录规则版本：${uiState.settings.ruleVersion.ifBlank { "—" }}。")
                BulletLine("界面读取上限：最多 800 个节点、25 层；单次读取时间预算 50ms；每会话最多 45 次扫描、动作最多 2 次。")
                BulletLine("记录中的原始代码：结果（如 CLICK_DISPATCHED）、规则 ID（如 rule.skip.ad）、候选类型（如 STRONG_TEXT / VIEW_ID）、原因代码（如 WINDOW_EXPIRED / GESTURE_CANCELLED）；长按记录可查看并复制。")
                BulletLine("应用列表通过 MAIN/LAUNCHER 查询，默认桌面通过 MAIN/HOME 解析（仅作为离开信号，不读取桌面内容）。")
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
                HelpStep(1, "完成披露同意，并在系统无障碍设置中开启“清屏”，确保首页状态为“正在运行”。")
                HelpStep(2, "在“应用”里勾选需要处理的应用；新勾选的应用默认是“仅识别”。")
                HelpStep(3, "保持“仅识别”打开一次该应用，回到“记录”查看是否出现“仅匹配”以及候选类型与原因说明。")
                HelpStep(4, "确认识别可靠后，再把该应用切换为“自动点击”。弱规则（单独的“跳过/关闭/×”）首次识别只记录、不点击，验证一次后再次识别才会自动点击。")
                HelpStep(5, "预览结果只在应用内查看；只有「开机自启与保活」的可选常驻通知会用到通知权限（Android 13+，可拒绝）。")
            }
            ExpandableCard(
                title = "每次启动的识别限制",
                icon = Icons.Default.DateRange,
                expanded = expandedHelp == "timing",
                onToggle = { expandedHelp = if (expandedHelp == "timing") null else "timing" }
            ) {
                BulletLine("启动识别窗口初始约 7 秒、最多 45 次扫描、相邻扫描至少间隔 150 毫秒；未发现按钮时扫描间隔会逐步放慢，最长 1 秒。")
                BulletLine("只有真正尝试点击后才会冷却至少 5 秒；超时、切走或熄屏后约 0.8 秒即可重新识别。")
                BulletLine("每次启动最多点击一次；若系统未接受点击动作，会在重新扫描确认按钮位置不变后再尝试一次手势点击，总动作不超过 2 次；失败不循环重试。")
                BulletLine("点击后约 0.6 秒做一次只读复核：只有确认按钮确实消失才标记“点击后按钮消失”；无法确认时保持“点击已派发”。")
                BulletLine("点击组件优先级：可点击候选自身 → 合规小尺寸可点击父节点 → 位置稳定确认后的手势。")
            }
            ExpandableCard(
                title = "国产 ROM 与后台限制",
                icon = Icons.Default.Warning,
                expanded = expandedHelp == "rom",
                onToggle = { expandedHelp = if (expandedHelp == "rom") null else "rom" }
            ) {
                Text(
                    text = "MIUI/HyperOS、ColorOS、OriginOS、EMUI/MagicOS 等可能在省电、隐私保护、重启或清理后台时关闭无障碍服务。如果首页显示“已授权但未运行”，请重新开启无障碍服务，并在上方「开机自启与保活」中开启常驻通知、设置为不限制电池优化，并在系统自启动管理中允许清屏后台运行；清屏不会尝试绕过系统限制。HarmonyOS NEXT 不运行 Android APK。",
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
                BulletLine("全屏可点击广告容器不会被点击并会安全中止；界面结构超过 800 节点 / 25 层 / 50ms 时会先有限重试，仍失败则结束本次识别并提示“可能不支持”（同一应用只提示一次）。")
                BulletLine("从桌面返回同一应用时可以重新识别（系统会转交默认桌面的窗口切换事件作为“已离开”信号，本应用不读取桌面内容）；但切到未勾选的应用再返回时收不到离开信号，仍可能漏跳。")
                BulletLine("点击后若无法确认按钮已消失（例如已切到其他应用），记录保持“点击已派发”，不会升级为“点击后按钮消失”。")
            }

            if (BuildConfig.DEBUG && onOpenDebugFixture != null) {
                SectionCard(title = "调试（仅 Debug 构建）") {
                    Text(
                        text = "内置“模拟开屏广告”测试页仅用于在真机上验证识别与点击流程，不代表任何真实第三方 App 已适配。Debug 构建会为“清屏”自身注入与 com.example.fixture 示例专属规则相同的测试规则。",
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

            SectionCard(title = "关于清屏", modifier = Modifier.testTag("about_qingping")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MascotImage(size = 76.dp, modifier = Modifier.testTag("about_mascot"))
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "清屏",
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "版本 ${BuildConfig.VERSION_NAME}（versionCode ${BuildConfig.VERSION_CODE}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        Text(
                            text = "看板娘：小清（AI 生成插画，doubao-seedream-5.0-pro）",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                SecondaryButton(
                    text = "重新运行设置向导",
                    onClick = onRerunSetupWizard,
                    modifier = Modifier.fillMaxWidth().testTag("rerun_setup_wizard")
                )
                Text(
                    text = "重新走一遍首次设置流程；会保留现有应用选择、模式和其他设置，不会清空白名单。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    if (showWithdrawConfirm) {
        AlertDialog(
            onDismissRequest = { if (!withdrawInProgress) showWithdrawConfirm = false },
            title = { Text("撤回同意并关闭服务？") },
            text = {
                Column {
                    Text("将立即撤销同意、关闭总开关，并请求关闭系统无障碍服务；之后不会进行任何识别或点击。处理记录不会自动删除。需要重新使用时，须再次阅读并同意用途说明，并手动在系统设置中开启无障碍服务。")
                    val error = withdrawError
                    if (error != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !withdrawInProgress,
                    onClick = {
                        if (withdrawInProgress) return@TextButton
                        withdrawInProgress = true
                        withdrawError = null
                        scope.launch {
                            val result = try {
                                onWithdrawConsent()
                            } catch (e: CancellationException) {
                                withdrawInProgress = false
                                throw e
                            } catch (e: Exception) {
                                WithdrawResult(consentPersisted = false, disableRequested = false)
                            }
                            withdrawInProgress = false
                            if (result.consentPersisted) {
                                showWithdrawConfirm = false
                                if (result.disableRequested) {
                                    onShowSnackbar(SnackbarMessage("已撤回同意并关闭服务"))
                                } else {
                                    onShowSnackbar(
                                        SnackbarMessage(
                                            text = "同意已撤回，请手动关闭系统无障碍服务",
                                            actionLabel = "打开无障碍设置",
                                            onAction = onOpenAccessibilitySettings
                                        )
                                    )
                                }
                            } else {
                                withdrawError = "撤回失败，请重试"
                            }
                        }
                    }
                ) { Text(if (withdrawInProgress) "正在撤回…" else "撤回同意并关闭") }
            },
            dismissButton = {
                TextButton(
                    enabled = !withdrawInProgress,
                    onClick = { showWithdrawConfirm = false }
                ) { Text("取消") }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清除本地记录？") },
            text = { Text("将删除全部处理记录，并把今日与累计的已跳过/识别次数、按应用拦截统计与误触回弹次数归零。应用选择和同意状态不受影响。") },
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

    pendingImport?.let { backup ->
        AlertDialog(
            onDismissRequest = onCancelImport,
            title = { Text("导入设置？") },
            text = {
                Column {
                    Text(
                        "将导入 ${backup.appCount} 个应用的设置（其中已勾选 ${backup.selectedCount} 个、自动点击 ${backup.autoClickCount} 个）。"
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("将覆盖当前的总开关、提示开关、应用选择、每个应用的模式与自定义文案；当前同意状态与处理记录不受影响。")
                    Spacer(Modifier.height(8.dp))
                    Text("导入后所有应用的“已有预览匹配”标记都会重置为否，弱规则需要重新完成一次「仅识别」预览确认后才会自动点击。")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmImport,
                    modifier = Modifier.testTag("confirm_import_settings")
                ) { Text("覆盖并导入") }
            },
            dismissButton = {
                TextButton(
                    onClick = onCancelImport,
                    modifier = Modifier.testTag("cancel_import_settings")
                ) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ChecklistRow(
    title: String,
    status: String,
    statusOk: Boolean?,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String,
    enabled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val statusColor = when (statusOk) {
        true -> if (isSystemInDarkTheme()) Color(0xFF7BDCA2) else Color(0xFF1B7F45)
        false -> scheme.error
        null -> scheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurface
            )
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        TextButton(
            onClick = onAction,
            enabled = enabled,
            modifier = Modifier.testTag("${testTag}_action")
        ) {
            Text(actionLabel)
        }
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
