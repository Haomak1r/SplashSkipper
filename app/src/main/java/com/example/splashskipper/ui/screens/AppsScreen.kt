package com.example.splashskipper.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.ui.AppListState
import com.example.splashskipper.ui.components.AppIcon

@Composable
fun AppsScreen(
    appListState: AppListState,
    settings: AppSettings,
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "header") {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "应用管理",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新应用列表")
                    }
                }
                Text(
                    "默认全部关闭。勾选后默认进入“仅识别（预览）”：只记录候选类型、规则 ID、时间和包名，不点击。确认可靠后再开启自动点击。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("搜索应用名称或包名") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) }
            )
        }

        item(key = "filters") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = selectedOnly,
                    onClick = { selectedOnly = !selectedOnly },
                    label = { Text("仅看已选择") }
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "已选择 ${settings.selectedCount} 个",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { showClearConfirm = true },
                    enabled = settings.selectedCount > 0
                ) { Text("清除全部选择") }
            }
        }

        if (appListState.loading) {
            item(key = "loading") {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("正在读取可启动应用…", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else if (filtered.isEmpty()) {
            item(key = "empty") {
                Text(
                    if (selectedOnly) "还没有已选择的应用。" else "没有匹配的应用。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
        } else {
            items(filtered, key = { it.packageName }) { app ->
                val config = settings.apps[app.packageName] ?: AppConfig()
                AppRow(
                    app = app,
                    config = config,
                    onToggleSelected = { selected -> onToggleSelected(app.packageName, selected) },
                    onSetPreview = { onSetAutoClick(app.packageName, false) },
                    onRequestAutoClick = { pendingAutoApp = app },
                    onOpenDebugFixture = if (app.isDebugFixture) onOpenDebugFixture else null
                )
            }
        }

        item(key = "footer") {
            Text(
                "说明：应用列表通过 MAIN/LAUNCHER intent 查询，未申请 QUERY_ALL_PACKAGES。白名单变化后会立即更新无障碍服务的 packageNames 过滤；服务入口仍会再次校验白名单。由于系统只投递白名单应用的事件，从桌面或未勾选应用返回时的重新布防采用保守策略，可能漏跳。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp)
            )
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
                        "“${app.label}”尚无弱规则预览验证记录（单独的“跳过/关闭/×”等弱规则在首次识别时只会记录、不点击，需先预览验证一次）。\n\n强烈建议先保持“仅识别（预览）”，打开该应用后到“记录”中确认识别结果，再开启自动点击。\n\n仍要现在开启吗？"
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
private fun AppRow(
    app: LaunchableApp,
    config: AppConfig,
    onToggleSelected: (Boolean) -> Unit,
    onSetPreview: () -> Unit,
    onRequestAutoClick: () -> Unit,
    onOpenDebugFixture: (() -> Unit)?
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        app.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = config.selected, onCheckedChange = onToggleSelected)
            }
            if (app.isDebugFixture && onOpenDebugFixture != null) {
                TextButton(onClick = onOpenDebugFixture) { Text("打开模拟开屏广告页（仅 Debug）") }
            }
            if (config.selected) {
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !config.autoClick,
                        onClick = onSetPreview,
                        label = { Text("仅识别（预览）") }
                    )
                    FilterChip(
                        selected = config.autoClick,
                        onClick = onRequestAutoClick,
                        label = { Text("自动点击") }
                    )
                }
                Spacer(Modifier.height(4.dp))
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
                    color = if (config.autoClick) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}
