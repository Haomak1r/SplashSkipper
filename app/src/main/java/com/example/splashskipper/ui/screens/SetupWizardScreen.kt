package com.example.splashskipper.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.splashskipper.R
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.service.computeServiceStatus
import com.example.splashskipper.ui.AppListState
import com.example.splashskipper.ui.CONSENT_VERSION_NOTE
import com.example.splashskipper.ui.DISCLOSURE_SECTIONS
import com.example.splashskipper.ui.SETUP_TOTAL_STEPS
import com.example.splashskipper.ui.UiState
import com.example.splashskipper.ui.buildSetupSummary
import com.example.splashskipper.ui.components.AdaptiveButtonPair
import com.example.splashskipper.ui.components.ExpandableCard
import com.example.splashskipper.ui.components.IconBadge
import com.example.splashskipper.ui.components.InfoBanner
import com.example.splashskipper.ui.components.PrimaryButton
import com.example.splashskipper.ui.components.RestrictedSettingsGuideCard
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.components.SecondaryButton
import com.example.splashskipper.ui.components.SectionCard
import com.example.splashskipper.ui.components.SegmentedToggle
import com.example.splashskipper.ui.components.StatusBadge
import com.example.splashskipper.ui.components.StepNumber
import com.example.splashskipper.ui.components.serviceStatusDetail
import com.example.splashskipper.ui.setupAllSelectedAutoClick
import com.example.splashskipper.ui.setupStepLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * First-run setup wizard (6 steps): welcome → consent → accessibility service → apps/mode →
 * keep-alive & options → done. All choices are persisted through the supplied callbacks, so once
 * completed the app opens straight to the main home without any further prompts.
 */
@Composable
fun SetupWizardScreen(
    uiState: UiState,
    appListState: AppListState,
    onAcceptConsent: suspend () -> Boolean,
    onSelectAllAppsPreview: () -> Unit,
    onSetAppSelected: (String, Boolean) -> Unit,
    onSetAllSelectedAutoClick: (Boolean) -> Unit,
    onSetKeepAliveNotification: (Boolean) -> Unit,
    onSetSkipToast: (Boolean) -> Unit,
    onSetAccidentalJumpGuard: (Boolean) -> Unit,
    onRefreshSystemPermissions: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onOpenAutoStartSettings: () -> Unit,
    onComplete: suspend () -> Boolean,
    onFinished: () -> Unit
) {
    var step by rememberSaveable { mutableStateOf(0) }
    var consentChecked by rememberSaveable { mutableStateOf(uiState.settings.consentAccepted) }
    var consentPending by remember { mutableStateOf(false) }
    var consentError by remember { mutableStateOf<String?>(null) }
    var completePending by remember { mutableStateOf(false) }
    var completeError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val status = computeServiceStatus(
        uiState.settings,
        uiState.accessibilityEnabled,
        uiState.serviceConnected,
        uiState.serviceConfirming
    )
    val busy = consentPending || completePending

    fun goBack() {
        if (busy || step <= 0) return
        consentError = null
        completeError = null
        step -= 1
    }

    BackHandler(enabled = step > 0 && !busy) { goBack() }

    val submitConsent: () -> Unit = {
        if (!consentPending && consentChecked) {
            if (uiState.settings.consentAccepted) {
                consentError = null
                step = 2
            } else {
                consentPending = true
                consentError = null
                scope.launch {
                    val ok = try {
                        onAcceptConsent()
                    } catch (e: CancellationException) {
                        consentPending = false
                        throw e
                    } catch (e: Exception) {
                        false
                    }
                    consentPending = false
                    if (ok) {
                        step = 2
                    } else {
                        consentError = "保存失败，请重试"
                    }
                }
            }
        }
    }

    val finishSetup: () -> Unit = {
        if (!completePending) {
            completePending = true
            completeError = null
            scope.launch {
                val ok = try {
                    onComplete()
                } catch (e: CancellationException) {
                    completePending = false
                    throw e
                } catch (e: Exception) {
                    false
                }
                completePending = false
                if (ok) {
                    onFinished()
                } else {
                    completeError = "保存失败，请重试"
                }
            }
        }
    }

    if (step == 0) {
        WizardWelcomeStep(onStart = { step = 1 })
        return
    }

    val nextText = if (step == SETUP_TOTAL_STEPS - 1) "开始使用" else "下一步"
    val nextEnabled = if (step == 1) consentChecked && !consentPending else !completePending
    val nextHighlight = if (step == 2) status == ServiceStatus.RUNNING else true
    val nextLoading = if (step == 1) consentPending else if (step == SETUP_TOTAL_STEPS - 1) completePending else false
    val onNext: () -> Unit = {
        when (step) {
            1 -> submitConsent()
            SETUP_TOTAL_STEPS - 1 -> finishSetup()
            else -> step += 1
        }
    }

    ScreenBackground {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            WizardProgressHeader(step = step)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .testTag("setup_content_step_${step + 1}")
            ) {
                Spacer(Modifier.height(4.dp))
                when (step) {
                    1 -> ConsentSetupStep(
                        checked = consentChecked,
                        alreadyEffective = uiState.settings.consentAccepted,
                        pending = consentPending,
                        error = consentError,
                        onCheckedChange = { consentChecked = it }
                    )
                    2 -> ServiceSetupStep(
                        uiState = uiState,
                        status = status,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        onOpenAppInfo = onOpenAppInfo
                    )
                    3 -> AppsSetupStep(
                        uiState = uiState,
                        appListState = appListState,
                        onSelectAllAppsPreview = onSelectAllAppsPreview,
                        onSetAppSelected = onSetAppSelected,
                        onSetAllSelectedAutoClick = onSetAllSelectedAutoClick
                    )
                    4 -> KeepAliveSetupStep(
                        uiState = uiState,
                        onSetKeepAliveNotification = onSetKeepAliveNotification,
                        onSetSkipToast = onSetSkipToast,
                        onSetAccidentalJumpGuard = onSetAccidentalJumpGuard,
                        onRefreshSystemPermissions = onRefreshSystemPermissions,
                        onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
                        onOpenAutoStartSettings = onOpenAutoStartSettings
                    )
                    5 -> DoneSetupStep(
                        uiState = uiState,
                        status = status,
                        error = completeError,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
            WizardBottomBar(
                nextText = nextText,
                nextEnabled = nextEnabled,
                nextHighlight = nextHighlight,
                nextLoading = nextLoading,
                onBack = { goBack() },
                onNext = onNext
            )
        }
    }
}

@Composable
private fun WizardProgressHeader(step: Int, onHero: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val active = if (onHero) Color(0xFF0B2A5B) else scheme.primary
    val inactive = if (onHero) Color(0x55315A8C) else scheme.outlineVariant.copy(alpha = 0.55f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = setupStepLabel(step),
                style = MaterialTheme.typography.labelLarge,
                color = active,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("setup_step_label")
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "清屏首次设置",
                style = MaterialTheme.typography.labelSmall,
                color = if (onHero) Color(0xFF123C7A) else scheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(SETUP_TOTAL_STEPS) { index ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (index <= step) active else inactive)
                )
            }
        }
    }
}

@Composable
private fun WizardWelcomeStep(onStart: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.img_hero),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xE6E8F4FF),
                        0.32f to Color(0x66E8F4FF),
                        0.52f to Color.Transparent
                    )
                )
        )
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            WizardProgressHeader(step = 0, onHero = true)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
            ) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "清屏",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 44.sp, lineHeight = 50.sp),
                    color = Color(0xFF0B2A5B),
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "只需这一次设置，之后打开即用",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFF123C7A)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "开屏广告自动跳过，少一点打扰",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF1E4C8F)
                )
                Spacer(Modifier.height(16.dp))
                Surface(
                    color = Color(0xCCFFFFFF),
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color(0xFF3157D5),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = "一次完成同意、开启服务、选择应用与保活设置；所有设置只保存在本机，不联网。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF16305E)
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color(0xD9F5F7FB)
                        )
                    )
                    .padding(horizontal = 22.dp, vertical = 14.dp)
            ) {
                PrimaryButton(
                    text = "开始设置",
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().testTag("setup_start"),
                    icon = Icons.AutoMirrored.Filled.ArrowForward
                )
            }
        }
    }
}

@Composable
private fun WizardBottomBar(
    nextText: String,
    nextEnabled: Boolean,
    nextHighlight: Boolean,
    nextLoading: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(color = scheme.background.copy(alpha = 0.97f), tonalElevation = 0.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))
            Spacer(Modifier.height(10.dp))
            AdaptiveButtonPair(
                first = {
                    SecondaryButton(
                        text = "上一步",
                        onClick = onBack,
                        enabled = !nextLoading,
                        modifier = Modifier.fillMaxWidth().testTag("setup_back")
                    )
                },
                second = {
                    val modifier = Modifier.fillMaxWidth().testTag("setup_next")
                    if (nextHighlight) {
                        PrimaryButton(
                            text = nextText,
                            onClick = onNext,
                            enabled = nextEnabled && !nextLoading,
                            loading = nextLoading,
                            modifier = modifier
                        )
                    } else {
                        SecondaryButton(
                            text = nextText,
                            onClick = onNext,
                            enabled = nextEnabled && !nextLoading,
                            loading = nextLoading,
                            modifier = modifier
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun ConsentSetupStep(
    checked: Boolean,
    alreadyEffective: Boolean,
    pending: Boolean,
    error: String?,
    onCheckedChange: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = "用途说明与同意",
        style = MaterialTheme.typography.headlineSmall,
        color = scheme.onBackground
    )
    Spacer(Modifier.height(8.dp))
    InfoBanner(
        icon = Icons.Default.Lock,
        title = "先了解用途，再开始使用",
        text = "默认会把所有应用设为「仅识别」，确认无误后可一键切换为自动点击。同意前不会开启任何识别。"
    )
    Spacer(Modifier.height(10.dp))
    Text(
        text = CONSENT_VERSION_NOTE,
        style = MaterialTheme.typography.labelSmall,
        color = scheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
    )
    Spacer(Modifier.height(8.dp))
    DISCLOSURE_SECTIONS.forEachIndexed { index, section ->
        SectionCard(modifier = Modifier.padding(bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepNumber(index + 1)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = section.heading,
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = section.body,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = scheme.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {}
                    .toggleable(
                        value = checked,
                        enabled = !pending,
                        role = Role.Checkbox,
                        onValueChange = onCheckedChange
                    )
                    .testTag("setup_consent_checkbox")
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = checked, onCheckedChange = null, enabled = !pending)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "我已阅读并理解上述说明，同意无障碍用途说明，同意在本机开启无障碍服务完成上述操作",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
            if (alreadyEffective) {
                Text(
                    text = "此前已完成同意，可直接进入下一步。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                    modifier = Modifier.padding(top = 4.dp).testTag("setup_consent_error")
                )
            }
        }
    }
}

@Composable
private fun ServiceSetupStep(
    uiState: UiState,
    status: ServiceStatus,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val statusAccent = when (status) {
        ServiceStatus.RUNNING -> if (dark) Color(0xFF7BDCA2) else Color(0xFF1B7F45)
        ServiceStatus.CONFIRMING -> if (dark) Color(0xFFB8C4D9) else Color(0xFF4A5568)
        ServiceStatus.AUTHORIZED_NOT_RUNNING -> if (dark) Color(0xFFFFC46B) else Color(0xFFA85B00)
        ServiceStatus.NOT_AUTHORIZED -> scheme.primary
    }
    val statusIcon: ImageVector = when (status) {
        ServiceStatus.RUNNING -> Icons.Default.CheckCircle
        ServiceStatus.CONFIRMING -> Icons.Default.Info
        ServiceStatus.AUTHORIZED_NOT_RUNNING -> Icons.Default.Warning
        ServiceStatus.NOT_AUTHORIZED -> Icons.Default.Lock
    }
    Text(
        text = "开启无障碍服务",
        style = MaterialTheme.typography.headlineSmall,
        color = scheme.onBackground
    )
    Spacer(Modifier.height(8.dp))
    SectionCard(containerColor = statusAccent.copy(alpha = if (dark) 0.16f else 0.08f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = statusIcon, tint = statusAccent, size = 46.dp)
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
        PrimaryButton(
            text = when (status) {
                ServiceStatus.RUNNING -> "已开启，查看无障碍设置"
                ServiceStatus.CONFIRMING -> "查看无障碍设置"
                else -> "去开启无障碍服务"
            },
            onClick = onOpenAccessibilitySettings,
            modifier = Modifier.fillMaxWidth().testTag("setup_open_accessibility"),
            icon = Icons.AutoMirrored.Filled.ArrowForward
        )
        Spacer(Modifier.height(8.dp))
        SecondaryButton(
            text = "打开本应用的应用信息页",
            onClick = onOpenAppInfo,
            modifier = Modifier.fillMaxWidth()
        )
    }
    if (status != ServiceStatus.RUNNING) {
        Spacer(Modifier.height(10.dp))
        InfoBanner(
            icon = Icons.Default.Info,
            title = "也可以稍后再开启",
            text = "未开启时仍可先继续完成其他设置；完成页和首页都会提示你开启。"
        )
    }
    Spacer(Modifier.height(10.dp))
    RestrictedSettingsGuideCard(onOpenAppInfo = onOpenAppInfo)
}

@Composable
private fun AppsSetupStep(
    uiState: UiState,
    appListState: AppListState,
    onSelectAllAppsPreview: () -> Unit,
    onSetAppSelected: (String, Boolean) -> Unit,
    onSetAllSelectedAutoClick: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val settings = uiState.settings
    val selectedCount = settings.selectedCount
    val autoMode = setupAllSelectedAutoClick(settings)
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var showAutoConfirm by remember { mutableStateOf(false) }

    Text(
        text = "选择应用与默认模式",
        style = MaterialTheme.typography.headlineSmall,
        color = scheme.onBackground
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "新加入的应用默认是「仅识别（安全，先验证）」，只记录不点击；确认无误后可随时切换为自动点击。",
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant
    )
    Spacer(Modifier.height(12.dp))
    if (appListState.initialLoading) {
        Text(
            text = "正在读取可启动应用…",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
    } else if (appListState.error && appListState.apps.isEmpty()) {
        InfoBanner(
            icon = Icons.Default.Warning,
            title = "读取应用列表失败",
            text = "可稍后在「应用」页刷新并手动选择；先继续下一步不影响其他设置。"
        )
        Spacer(Modifier.height(8.dp))
    }
    val appsReady = !appListState.initialLoading && appListState.apps.isNotEmpty()
    PrimaryButton(
        text = "全部应用加入（推荐）",
        onClick = onSelectAllAppsPreview,
        enabled = appsReady,
        modifier = Modifier.fillMaxWidth().testTag("setup_accept_all_apps")
    )
    Spacer(Modifier.height(8.dp))
    SecondaryButton(
        text = "我来选择",
        onClick = { showPicker = !showPicker },
        enabled = appsReady,
        modifier = Modifier.fillMaxWidth().testTag("setup_choose_apps")
    )
    Spacer(Modifier.height(10.dp))
    Text(
        text = "已选应用：$selectedCount 个",
        style = MaterialTheme.typography.titleSmall,
        color = scheme.primary,
        modifier = Modifier.testTag("setup_selected_count")
    )
    if (showPicker) {
        Spacer(Modifier.height(8.dp))
        SectionCard(contentPadding = PaddingValues(8.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("setup_app_picker")
            ) {
                appListState.apps.forEach { app ->
                    val selected = settings.apps[app.packageName]?.selected == true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics(mergeDescendants = true) {}
                            .toggleable(
                                value = selected,
                                role = Role.Checkbox,
                                onValueChange = { onSetAppSelected(app.packageName, it) }
                            )
                            .testTag("setup_app_row_${app.packageName}")
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = selected, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = scheme.onSurface,
                                maxLines = 2
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    Text(
        text = "默认模式",
        style = MaterialTheme.typography.titleMedium,
        color = scheme.onSurface
    )
    Spacer(Modifier.height(6.dp))
    Box(modifier = Modifier.fillMaxWidth().testTag("setup_mode_toggle")) {
        SegmentedToggle(
            options = listOf("仅识别（安全，先验证）", "自动点击"),
            selectedIndex = if (autoMode) 1 else 0,
            onSelected = { index ->
                if (selectedCount > 0) {
                    if (index == 1) {
                        if (!autoMode) showAutoConfirm = true
                    } else if (autoMode) {
                        onSetAllSelectedAutoClick(false)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
    Spacer(Modifier.height(6.dp))
    Text(
        text = when {
            selectedCount == 0 -> "请先选择应用，再选择模式（默认「仅识别」）。"
            autoMode -> "当前为自动点击：每次启动最多点一次；只写「跳过」两字的按钮仍需先预览确认一次。"
            else -> "当前为仅识别（安全，先验证）：只记录不点击；确认无误后可随时切换为自动点击。"
        },
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
        modifier = Modifier.testTag("setup_mode_hint")
    )
    if (showAutoConfirm) {
        AlertDialog(
            onDismissRequest = { showAutoConfirm = false },
            title = { Text("开启自动点击？") },
            text = {
                Text("开启后，打开应用出现跳过按钮时会自动点一下，每次打开最多点一次；只写「跳过」两字的按钮仍需先预览确认一次")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAutoConfirm = false
                        onSetAllSelectedAutoClick(true)
                    },
                    modifier = Modifier.testTag("setup_confirm_auto_click")
                ) { Text("开启") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAutoConfirm = false },
                    modifier = Modifier.testTag("setup_cancel_auto_click")
                ) { Text("取消") }
            }
        )
    }
}

@Composable
private fun KeepAliveSetupStep(
    uiState: UiState,
    onSetKeepAliveNotification: (Boolean) -> Unit,
    onSetSkipToast: (Boolean) -> Unit,
    onSetAccidentalJumpGuard: (Boolean) -> Unit,
    onRefreshSystemPermissions: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onOpenAutoStartSettings: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onRefreshSystemPermissions() }
    var moreExpanded by rememberSaveable { mutableStateOf(false) }

    Text(
        text = "保活与通知（可跳过）",
        style = MaterialTheme.typography.headlineSmall,
        color = scheme.onBackground
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "以下三项均可稍后在「设置 → 开机自启与保活」中调整；现在完成一项会立即保存并刷新状态。",
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant
    )
    Spacer(Modifier.height(12.dp))
    SectionCard {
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
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                        onSetKeepAliveNotification(checked)
                    }
                )
                .testTag("setup_keep_alive_switch")
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "常驻通知与保活",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface
                )
                Text(
                    text = "显示低优先级常驻通知「清屏运行中 · 今日已拦截 N 次」，提高清理后台后的存活率。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Text(
                        text = if (uiState.notificationsGranted) {
                            "通知权限：已允许"
                        } else {
                            "通知权限：未授权（拒绝后保活服务仍运行，但常驻通知不可见，不影响继续设置）"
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
        WizardChecklistRow(
            title = "电池优化",
            status = if (uiState.batteryOptimizationIgnored) "已忽略（不限制）" else "未忽略",
            statusOk = uiState.batteryOptimizationIgnored,
            actionLabel = "设置为不限制",
            onAction = {
                onOpenBatteryOptimizationSettings()
                onRefreshSystemPermissions()
            },
            enabled = !uiState.batteryOptimizationIgnored,
            testTag = "setup_battery"
        )
        HorizontalDivider(
            color = scheme.outlineVariant.copy(alpha = 0.45f),
            modifier = Modifier.padding(vertical = 8.dp)
        )
        WizardChecklistRow(
            title = "自启动管理",
            status = "无法可靠检测",
            statusOk = null,
            actionLabel = "去设置",
            onAction = onOpenAutoStartSettings,
            testTag = "setup_autostart"
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "部分手机需在系统里允许自启动/后台运行，并在最近任务中锁定清屏。",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "无障碍服务由系统在开机后自动重新连接，清屏会在开机后同时恢复常驻通知以确保尽快工作。",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant
        )
    }
    Spacer(Modifier.height(10.dp))
    ExpandableCard(
        title = "更多选项",
        icon = Icons.Default.Settings,
        expanded = moreExpanded,
        onToggle = { moreExpanded = !moreExpanded },
        modifier = Modifier.testTag("setup_more_options")
    ) {
        WizardSwitchRow(
            title = "跳过提示（Toast，默认开）",
            subtitle = "识别或跳过成功时在屏幕下方显示简短系统提示",
            checked = uiState.settings.skipToastEnabled,
            onCheckedChange = onSetSkipToast,
            testTag = "setup_skip_toast_switch"
        )
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
        WizardSwitchRow(
            title = "误触保护（实验，默认关）",
            subtitle = "开屏期间误跳到常见浏览器/应用商店等落地页时自动按一次返回键",
            checked = uiState.settings.accidentalJumpGuardEnabled,
            onCheckedChange = onSetAccidentalJumpGuard,
            testTag = "setup_accidental_guard_switch"
        )
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
        Text(
            text = "快捷设置磁贴：下拉通知栏 → 编辑快捷开关，可把「清屏」磁贴拖到快捷设置中，随时暂停或恢复。",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp)
        )
    }
}

@Composable
private fun DoneSetupStep(
    uiState: UiState,
    status: ServiceStatus,
    error: String?,
    onOpenAccessibilitySettings: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val summary = buildSetupSummary(uiState.settings, status, uiState.batteryOptimizationIgnored)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.img_mascot),
            contentDescription = "看板娘小清",
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(176.dp).testTag("setup_done_mascot")
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "一切就绪",
            style = MaterialTheme.typography.headlineMedium,
            color = scheme.onBackground
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "所有设置已保存在本机，之后打开将直接进入首页，无需再次设置。",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))
        SectionCard(modifier = Modifier.fillMaxWidth()) {
            SummaryRow(label = "已选应用", value = "${summary.selectedCount} 个")
            HorizontalDivider(
                color = scheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(vertical = 6.dp)
            )
            SummaryRow(label = "默认模式", value = summary.modeLabel)
            HorizontalDivider(
                color = scheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(vertical = 6.dp)
            )
            SummaryRow(label = "无障碍服务", value = summary.serviceLabel)
            HorizontalDivider(
                color = scheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(vertical = 6.dp)
            )
            SummaryRow(label = "保活与通知", value = summary.keepAliveLabel)
        }
        if (summary.needsServiceAttention || summary.selectedCount == 0) {
            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("setup_done_pending"),
                shape = RoundedCornerShape(18.dp),
                color = scheme.surfaceContainerHigh,
                tonalElevation = 0.dp,
                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    if (summary.needsServiceAttention) {
                        Text(
                            text = "无障碍服务尚未开启",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "可以稍后在首页或设置中开启；不影响已经保存的其他设置。（当前：${summary.serviceLabel}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(
                            text = "去开启",
                            onClick = onOpenAccessibilitySettings,
                            modifier = Modifier.fillMaxWidth().testTag("setup_done_open_service")
                        )
                    }
                    if (summary.selectedCount == 0) {
                        if (summary.needsServiceAttention) Spacer(Modifier.height(10.dp))
                        Text(
                            text = "尚未选择应用",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "可稍后在「应用」页勾选要处理的应用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error,
                modifier = Modifier.testTag("setup_complete_error")
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun WizardChecklistRow(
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
        modifier = Modifier.fillMaxWidth().testTag(testTag).padding(vertical = 2.dp),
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
private fun WizardSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .testTag(testTag)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}
