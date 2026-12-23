package com.example.splashskipper.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.splashskipper.R
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.service.computeServiceStatus
import com.example.splashskipper.ui.HomeStepAction
import com.example.splashskipper.ui.UiState
import com.example.splashskipper.ui.computeHomeNextStep
import com.example.splashskipper.ui.engineSubstatus
import com.example.splashskipper.ui.masterSwitchSubtitle
import com.example.splashskipper.ui.components.AdaptiveStatRow
import com.example.splashskipper.ui.components.FloatingMascot
import com.example.splashskipper.ui.components.IconBadge
import com.example.splashskipper.ui.components.InfoBanner
import com.example.splashskipper.ui.components.PrimaryButton
import com.example.splashskipper.ui.components.RecordRow
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.components.ScreenHeader
import com.example.splashskipper.ui.components.SectionCard
import com.example.splashskipper.ui.components.StatSpec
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
    onOpenRecords: () -> Unit
) {
    val status = computeServiceStatus(
        uiState.settings,
        uiState.accessibilityEnabled,
        uiState.serviceConnected,
        uiState.serviceConfirming
    )
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val today = LocalDate.now().toString()
    val todayTriggers = uiState.records.todayTriggersFor(today)
    val todayVerified = uiState.records.todayVerifiedFor(today)
    val totalVerified = uiState.records.totalVerified
    val selectedInstalledConfigs = uiState.settings.apps
        .filter { (pkg, cfg) -> cfg.selected && pkg in uiState.installedPackages }
        .values
        .toList()
    val nextStep = computeHomeNextStep(
        consentAccepted = uiState.settings.consentAccepted,
        status = status,
        selectedInstalledConfigs = selectedInstalledConfigs,
        selectedInstalledCount = uiState.selectedInstalledCount
    )
    val substatus = engineSubstatus(uiState.settings, status, uiState.selectedInstalledCount)
    val masterSubtitle = masterSwitchSubtitle(
        masterEnabled = uiState.settings.masterEnabled,
        consentAccepted = uiState.settings.consentAccepted,
        status = status,
        selectedInstalledCount = uiState.selectedInstalledCount
    )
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
    val onNextAction: () -> Unit = when (nextStep.action) {
        HomeStepAction.OPEN_DISCLOSURE -> onOpenDisclosure
        HomeStepAction.OPEN_ACCESSIBILITY_SETTINGS -> onOpenAccessibilitySettings
        HomeStepAction.OPEN_APPS -> onOpenApps
        HomeStepAction.OPEN_RECORDS -> onOpenRecords
    }

    ScreenBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            ScreenHeader(
                title = "清屏",
                subtitle = "开屏广告自动跳过，少一点打扰",
                modifier = Modifier.padding(top = 14.dp)
            )
            Spacer(Modifier.height(12.dp))

            // ---- Hero banner: mascot illustration + today counter + short service status ----
            val bannerStatus = when (status) {
                ServiceStatus.RUNNING -> "无障碍服务运行中"
                ServiceStatus.CONFIRMING -> "正在确认服务状态…"
                ServiceStatus.AUTHORIZED_NOT_RUNNING -> "已授权但未运行"
                ServiceStatus.NOT_AUTHORIZED ->
                    if (!uiState.settings.consentAccepted) "尚未同意用途说明" else "无障碍服务未开启"
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .testTag("home_banner")
            ) {
                Image(
                    painter = painterResource(R.drawable.img_hero_banner),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color(0x14000000),
                                0.45f to Color(0x33000000),
                                1f to Color(0xD9001026)
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = Color(0xFFE3ECFF), fontSize = 13.sp)) {
                                append("今日已跳过 ")
                            }
                            withStyle(
                                SpanStyle(
                                    color = Color.White,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            ) {
                                append(todayVerified.toString())
                            }
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1
                    )
                    Text(
                        text = bannerStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFD6E4FF)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            // ---- Status + single next-step guidance (C1 / C5 / F1 / F4) ----
            SectionCard(
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                containerColor = statusAccent.copy(alpha = if (dark) 0.16f else 0.08f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon = statusIcon, tint = statusAccent, size = 48.dp)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = nextStep.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurface
                        )
                        Text(
                            text = nextStep.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FloatingMascot(
                        size = 78.dp,
                        modifier = Modifier.testTag("home_next_mascot")
                    )
                }
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    text = nextStep.buttonText,
                    onClick = onNextAction,
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.AutoMirrored.Filled.ArrowForward
                )
            }
            Spacer(Modifier.height(12.dp))

            // ---- Master switch: the whole row is the toggle (F3) ----
            SectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {}
                        .toggleable(
                            value = uiState.settings.masterEnabled,
                            enabled = uiState.settings.consentAccepted,
                            role = Role.Switch,
                            onValueChange = onToggleMaster
                        )
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconBadge(icon = Icons.Default.Star, tint = scheme.primary, size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("总开关", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = masterSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.settings.masterEnabled,
                        enabled = uiState.settings.consentAccepted,
                        onCheckedChange = null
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

            // ---- User-facing stats (C2) ----
            AdaptiveStatRow(
                stats = listOf(
                    StatSpec(
                        label = "今日已跳过",
                        value = todayVerified.toString(),
                        accent = scheme.secondary,
                        icon = Icons.Default.DateRange,
                        animateValue = true
                    ),
                    StatSpec(
                        label = "累计已跳过",
                        value = totalVerified.toString(),
                        accent = scheme.tertiary,
                        icon = Icons.Default.Star,
                        animateValue = true
                    ),
                    StatSpec(
                        label = "已选择应用",
                        value = uiState.selectedInstalledCount.toString(),
                        accent = scheme.primary,
                        icon = Icons.AutoMirrored.Filled.List
                    )
                )
            )
            Text(
                text = "识别次数（含预览）：今日 $todayTriggers · 累计 ${uiState.records.totalTriggers}",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 7.dp)
            )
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 18.dp),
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
                text = "记录只保存在本机。",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
