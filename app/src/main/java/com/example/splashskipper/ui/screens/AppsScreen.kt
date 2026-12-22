package com.example.splashskipper.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.ui.AppListState
import com.example.splashskipper.ui.components.AppIcon
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.components.ScreenHeader
import com.example.splashskipper.ui.components.SegmentedToggle

@Composable
fun AppsScreen(
    appListState: AppListState,
    settings: AppSettings,
    iconLoader: AppIconLoader,
    onRefresh: () -> Unit,
    onToggleSelected: (String, Boolean) -> Unit,
    onSetAutoClick: (String, Boolean) -> Unit,
    onClearAll: () -> Unit,
    onOpenDebugFixture: (() -> Unit)? = null
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedOnly by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var pendingAutoApp by remember { mutableStateOf<LaunchableApp?>(null) }

    val filtered = remember(appListState.apps, settings.apps, query, selectedOnly) {
        val q = query.trim().lowercase()
        appListState.apps.filter { app ->
            val selected = settings.apps[app.packageName]?.selected == true
            val matchesQuery = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            (!selectedOnly || selected) && matchesQuery
        }
    }

    ScreenBackground {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "header") {
                ScreenHeader(
                    title = "应用管理",
                    subtitle = "默认全部关闭；勾选后先进入“仅识别（预览）”，确认可靠再开启自动点击。",
                    trailing = {
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新应用列表")
                        }
                    }
                )
            }

            item(key = "search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = {
                        Text("搜索应用名称或包名", style = MaterialTheme.typography.bodyMedium)
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            item(key = "filters") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterPill(
                        label = "仅看已选择",
                        selected = selectedOnly,
                        onClick = { selectedOnly = !selectedOnly }
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "已选 ${settings.selectedCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { showClearConfirm = true },
                        enabled = settings.selectedCount > 0,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("清除")
                    }
                }
            }

            if (appListState.loading) {
                item(key = "loading") {
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp)) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "正在读取可启动应用…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (filtered.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 0.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = if (selectedOnly) "还没有已选择的应用。" else "没有匹配的应用。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }
            } else {
                items(filtered, key = { it.packageName }, contentType = { "app_row" }) { app ->
                    val config = settings.apps[app.packageName] ?: AppConfig()
                    AppRow(
                        app = app,
                        config = config,
                        iconLoader = iconLoader,
                        onToggleSelected = { selected -> onToggleSelected(app.packageName, selected) },
                        onSetPreview = { onSetAutoClick(app.packageName, false) },
                        onRequestAutoClick = { pendingAutoApp = app },
                        onOpenDebugFixture = if (app.isDebugFixture) onOpenDebugFixture else null
                    )
                }
            }

            item(key = "footer") {
                Text(
                    text = "应用列表通过 MAIN/LAUNCHER intent 查询，未申请 QUERY_ALL_PACKAGES。白名单变化后会立即更新无障碍服务的 packageNames 过滤，服务入口仍会再次校验白名单。由于系统只投递白名单应用的事件，从桌面或未勾选应用返回时的重新布防采用保守策略，可能漏跳。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清除全部选择？") },
            text = { Text("将关闭所有已勾选应用的开关，并恢复为预览模式。处理记录不会被删除。") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearAll()
                }) { Text("清除") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }

    pendingAutoApp?.let { app ->
        val hasPreview = settings.apps[app.packageName]?.everMatchedInPreview == true
        AlertDialog(
            onDismissRequest = { pendingAutoApp = null },
            title = { Text("开启自动点击？") },
            text = {
                Text(
                    if (hasPreview) {
                        "已有弱规则预览验证记录。开启后，当“${app.label}”进入前台后的启动窗口内识别到官方“跳过”按钮时，会自动点击一次；每次启动最多一次，失败不重试。"
                    } else {
                        "“${app.label}”尚无弱规则预览验证记录（单独的“跳过/关闭/×”等弱规则首次识别只记录、不点击，需先预览验证一次）。\n\n强烈建议先保持“仅识别（预览）”，打开该应用后到“记录”中确认识别结果，再开启自动点击。\n\n仍要现在开启吗？"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingAutoApp = null
                    onSetAutoClick(app.packageName, true)
                }) { Text(if (hasPreview) "开启自动点击" else "仍然开启") }
            },
            dismissButton = {
                TextButton(onClick = { pendingAutoApp = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (selected) scheme.primaryContainer else scheme.surfaceContainerLow
    val fg = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, if (selected) scheme.primary.copy(alpha = 0.35f) else scheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier
                .clickable(role = Role.Checkbox, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = fg, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun AppRow(
    app: LaunchableApp,
    config: AppConfig,
    iconLoader: AppIconLoader,
    onToggleSelected: (Boolean) -> Unit,
    onSetPreview: () -> Unit,
    onRequestAutoClick: () -> Unit,
    onOpenDebugFixture: (() -> Unit)?
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(
            1.dp,
            if (config.selected) scheme.primary.copy(alpha = 0.35f) else scheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app = app, iconLoader = iconLoader, size = 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Switch(checked = config.selected, onCheckedChange = onToggleSelected)
            }
            if (config.selected) {
                Spacer(Modifier.height(10.dp))
                SegmentedToggle(
                    options = listOf("仅识别（预览）", "自动点击"),
                    selectedIndex = if (config.autoClick) 1 else 0,
                    onSelected = { index ->
                        if (index == 1) onRequestAutoClick() else onSetPreview()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(9.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (config.autoClick) scheme.primary else scheme.secondary)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = when {
                            config.autoClick && config.everMatchedInPreview ->
                                "自动点击已开启：每次启动最多点击一次；建议随时回看记录确认效果。"
                            config.autoClick ->
                                "自动点击已开启，但尚无弱规则预览验证记录：单独的“跳过/关闭/×”等弱规则首次识别只记录、不点击，验证一次后再次识别才会自动点击。"
                            config.everMatchedInPreview ->
                                "预览模式（只识别、不点击）：已有弱规则预览匹配记录，可在“记录”中核对后再开启自动点击。"
                            else ->
                                "预览模式（只识别、不点击）：建议先打开该应用，再到“记录”中确认是否识别正确。"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (config.autoClick) scheme.primary else scheme.onSurfaceVariant
                    )
                }
            }
            if (app.isDebugFixture && onOpenDebugFixture != null) {
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = onOpenDebugFixture,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
                ) {
                    Text("打开模拟开屏广告页（仅 Debug）")
                }
            }
        }
    }
}
