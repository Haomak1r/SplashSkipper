package com.example.splashskipper.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.splashskipper.data.AppConfig
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.AppSettings
import com.example.splashskipper.data.CustomTextAddResult
import com.example.splashskipper.data.CustomTextRules
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.data.SkipRecord
import com.example.splashskipper.ui.AppListState
import com.example.splashskipper.ui.AppsEmptyAction
import com.example.splashskipper.ui.AppsEmptyState
import com.example.splashskipper.ui.appsEmptyState
import com.example.splashskipper.ui.components.AppIcon
import com.example.splashskipper.ui.components.PrimaryButton
import com.example.splashskipper.ui.components.ScreenBackground
import com.example.splashskipper.ui.components.ScreenHeader
import com.example.splashskipper.ui.components.SecondaryButton
import com.example.splashskipper.ui.components.SegmentedToggle
import com.example.splashskipper.ui.components.appLastRecordSummary
import java.time.LocalDate

@Composable
fun AppsScreen(
    appListState: AppListState,
    settings: AppSettings,
    unsupportedPackages: Set<String>,
    lastRecords: Map<String, SkipRecord>,
    iconLoader: AppIconLoader,
    onRefresh: () -> Unit,
    onToggleSelected: (String, Boolean) -> Unit,
    onSetAutoClick: (String, Boolean) -> Unit,
    onClearAll: () -> Unit,
    onAddCustomText: (String, String) -> Unit = { _, _ -> },
    onRemoveCustomText: (String, String) -> Unit = { _, _ -> },
    onSelectAllPreview: () -> Unit = {},
    onDisableAllAutoClick: () -> Unit = {},
    onSetAllowWeakText: (String, Boolean) -> Unit = { _, _ -> },
    onOpenDebugFixture: (() -> Unit)? = null,
    /** When non-null, opens that app's "更多选项" dialog once the list is available. */
    openOptionsPackage: String? = null,
    onOpenOptionsHandled: () -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedOnly by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showDisableAllConfirm by remember { mutableStateOf(false) }
    var pendingAutoApp by remember { mutableStateOf<LaunchableApp?>(null) }
    var optionsApp by remember { mutableStateOf<LaunchableApp?>(null) }

    // "去设置" from a WEAK_TEXT_SEEN record navigates here with openOptionsPackage set.
    LaunchedEffect(openOptionsPackage, appListState.initialLoading, appListState.apps) {
        val pkg = openOptionsPackage ?: return@LaunchedEffect
        if (appListState.initialLoading) return@LaunchedEffect
        val target = appListState.apps.firstOrNull { it.packageName == pkg }
        if (target != null) optionsApp = target
        onOpenOptionsHandled()
    }
    // Batch actions are unavailable while the app list is loading, failed, or empty.
    val batchEnabled = !appListState.initialLoading && !appListState.error && appListState.apps.isNotEmpty()
    // Computed at composition time (not cached) so 今天/昨天 stay correct across midnight.
    val today = LocalDate.now()

    val installedPackages = remember(appListState.apps) {
        appListState.apps.mapTo(HashSet()) { it.packageName }
    }
    val installedSelectedCount = remember(settings.apps, installedPackages) {
        settings.apps.count { (pkg, cfg) -> cfg.selected && pkg in installedPackages }
    }
    val uninstalledSelected = remember(settings.apps, installedPackages) {
        settings.apps
            .filter { (pkg, cfg) -> cfg.selected && pkg !in installedPackages }
            .keys
            .sorted()
    }
    // Selected apps first, then by display name; the debug fixture stays last within its group.
    val sortedApps = remember(appListState.apps, settings.apps) {
        appListState.apps.sortedWith(
            compareBy<LaunchableApp> { settings.apps[it.packageName]?.selected != true }
                .thenBy { it.isDebugFixture }
                .thenBy { it.label.lowercase() }
        )
    }
    val normalizedQuery = query.trim().lowercase()
    val filtered = remember(sortedApps, settings.apps, normalizedQuery, selectedOnly) {
        sortedApps.filter { app ->
            val selected = settings.apps[app.packageName]?.selected == true
            val matchesQuery = normalizedQuery.isEmpty() ||
                app.label.lowercase().contains(normalizedQuery) ||
                app.packageName.lowercase().contains(normalizedQuery)
            (!selectedOnly || selected) && matchesQuery
        }
    }
    val uninstalledFiltered = remember(uninstalledSelected, normalizedQuery) {
        uninstalledSelected.filter { pkg ->
            normalizedQuery.isEmpty() || pkg.lowercase().contains(normalizedQuery)
        }
    }
    val emptyState: AppsEmptyState? = appsEmptyState(
        initialLoading = appListState.initialLoading,
        error = appListState.error,
        totalInstalledApps = appListState.apps.size,
        installedSelectedCount = installedSelectedCount,
        uninstalledSelectedCount = uninstalledSelected.size,
        selectedOnly = selectedOnly,
        query = query,
        installedFilteredCount = filtered.size,
        uninstalledFilteredCount = uninstalledFiltered.size
    )

    ScreenBackground {
        Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("apps_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "header") {
                ScreenHeader(
                    title = "应用管理",
                    subtitle = "默认全部关闭；勾选后先进入“仅识别（预览）”，确认可靠再开启自动点击。",
                    trailing = {
                        IconButton(
                            onClick = onRefresh,
                            enabled = !appListState.initialLoading && !appListState.refreshing
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新应用列表")
                        }
                    }
                )
            }

            item(key = "search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().testTag("apps_search"),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    label = { Text("搜索应用") },
                    placeholder = { Text("应用名称或包名", style = MaterialTheme.typography.bodySmall) },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "清除搜索",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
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
                        text = "已选 $installedSelectedCount",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "batch_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onSelectAllPreview,
                        enabled = batchEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("batch_select_all_preview"),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        Text("全选（仅识别）", textAlign = TextAlign.Center)
                    }
                    TextButton(
                        onClick = { showDisableAllConfirm = true },
                        enabled = batchEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("batch_all_preview"),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        Text("全部设为仅识别", textAlign = TextAlign.Center)
                    }
                    TextButton(
                        onClick = { showClearConfirm = true },
                        enabled = batchEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("batch_clear_selection"),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        Text("清空选择", textAlign = TextAlign.Center)
                    }
                }
            }

            if (appListState.refreshing) {
                item(key = "refreshing_indicator") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .testTag("apps_refreshing"),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
            }

            if (appListState.error && appListState.apps.isNotEmpty() && !appListState.initialLoading) {
                item(key = "refresh_error") {
                    Surface(
                        modifier = Modifier.fillMaxWidth().testTag("apps_refresh_error"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        tonalElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "刷新失败",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onRefresh,
                                enabled = !appListState.refreshing
                            ) { Text("重试") }
                        }
                    }
                }
            }

            if (appListState.initialLoading) {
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
            } else if (emptyState != null) {
                item(key = "empty") {
                    EmptyStateCard(
                        state = emptyState,
                        onAction = {
                            when (emptyState.action) {
                                AppsEmptyAction.RETRY, AppsEmptyAction.REFRESH -> onRefresh()
                                AppsEmptyAction.CLEAR_SEARCH -> query = ""
                                AppsEmptyAction.SHOW_ALL -> selectedOnly = false
                            }
                        }
                    )
                }
            } else {
                items(filtered, key = { "app-${it.packageName}" }, contentType = { "app_row" }) { app ->
                    val config = settings.apps[app.packageName] ?: AppConfig()
                    AppRow(
                        app = app,
                        config = config,
                        isUnsupported = app.packageName in unsupportedPackages,
                        lastSummary = appLastRecordSummary(lastRecords[app.packageName], today),
                        iconLoader = iconLoader,
                        onToggleSelected = { selected -> onToggleSelected(app.packageName, selected) },
                        onSetPreview = { onSetAutoClick(app.packageName, false) },
                        onRequestAutoClick = { pendingAutoApp = app },
                        onOpenMoreOptions = { optionsApp = app },
                        onOpenDebugFixture = if (app.isDebugFixture) onOpenDebugFixture else null
                    )
                }
                if (uninstalledFiltered.isNotEmpty()) {
                    item(key = "uninstalled_header") {
                        Text(
                            text = "已卸载",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp)
                        )
                    }
                    items(uninstalledFiltered, key = { "uninstalled-$it" }, contentType = { "uninstalled_row" }) { pkg ->
                        UninstalledRow(
                            packageName = pkg,
                            lastSummary = appLastRecordSummary(lastRecords[pkg], today),
                            onRemove = { onToggleSelected(pkg, false) }
                        )
                    }
                }
            }

            item(key = "footer") {
                Text(
                    text = "只处理你勾选的应用；从桌面返回时也会识别。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
            }
        }
        optionsApp?.let { app ->
            val config = settings.apps[app.packageName] ?: AppConfig()
            CustomTextsOverlay(
                appLabel = app.label,
                customTexts = config.customTexts,
                allowWeakText = config.allowWeakText,
                onToggleAllowWeakText = { allow -> onSetAllowWeakText(app.packageName, allow) },
                onAdd = { text -> onAddCustomText(app.packageName, text) },
                onRemove = { text -> onRemoveCustomText(app.packageName, text) },
                onDismiss = { optionsApp = null }
            )
        }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空选择？") },
            text = { Text("将取消全部已选择的应用，并停止处理它们。记录不会被删除。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAll()
                    },
                    modifier = Modifier.testTag("confirm_clear_selection")
                ) { Text("清空") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirm = false },
                    modifier = Modifier.testTag("cancel_clear_selection")
                ) { Text("取消") }
            }
        )
    }

    if (showDisableAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDisableAllConfirm = false },
            title = { Text("全部设为仅识别？") },
            text = { Text("将所有应用的自动点击关闭，只保留识别与记录？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDisableAllConfirm = false
                        onDisableAllAutoClick()
                    },
                    modifier = Modifier.testTag("confirm_all_preview")
                ) { Text("确认") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDisableAllConfirm = false },
                    modifier = Modifier.testTag("cancel_all_preview")
                ) { Text("取消") }
            }
        )
    }

    pendingAutoApp?.let { app ->
        val hasPreview = settings.apps[app.packageName]?.everMatchedInPreview == true
        val message = if (hasPreview) {
            "开启后，打开「${app.label}」出现跳过按钮时会自动点一下，每次打开最多点一次。"
        } else {
            "开启后，打开「${app.label}」出现跳过按钮时会自动点一下，每次打开最多点一次。\n\n部分应用的按钮只写「跳过」两字，第一次会先记录不点击，确认一次后再自动点。"
        }
        AlertDialog(
            onDismissRequest = { pendingAutoApp = null },
            title = { Text("开启自动点击？") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = {
                    pendingAutoApp = null
                    onSetAutoClick(app.packageName, true)
                }) { Text("开启") }
            },
            dismissButton = {
                TextButton(onClick = { pendingAutoApp = null }) { Text("取消") }
            }
        )
    }
}

/**
 * Per-app "更多选项" modal dialog: lets the user add/remove up to 5 custom recognition texts.
 * Rendered as an in-layout modal overlay (scrim + centered card + BackHandler) instead of a
 * platform AlertDialog so it stays in the same window/composition as the app list.
 * Input is validated with pure [CustomTextRules]; errors are shown as in-dialog text (no Toast).
 * Successful additions/removals are persisted immediately through the callbacks.
 */
@Composable
private fun CustomTextsOverlay(
    appLabel: String,
    customTexts: List<String>,
    allowWeakText: Boolean,
    onToggleAllowWeakText: (Boolean) -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by rememberSaveable(appLabel) { mutableStateOf("") }
    var errorMessage by rememberSaveable(appLabel) { mutableStateOf<String?>(null) }
    val scheme = MaterialTheme.colorScheme
    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    BackHandler(onBack = onDismiss)

    Box(modifier = Modifier.fillMaxSize().testTag("custom_texts_dialog")) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss)
                .testTag("custom_texts_scrim")
        )
        Surface(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .clickable(interactionSource = cardInteraction, indication = null, onClick = {})
                .testTag("custom_texts_card"),
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerHigh,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.7f))
        ) {
            Column(modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 10.dp)) {
                Text(
                    text = "「$appLabel」的更多选项",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "某个应用的跳过按钮文案很特别时，可以在这里添加它的文字。自定义文案仍受安全规则限制，并且需要先完成一次「仅识别」预览确认后才会自动点击。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = allowWeakText,
                                role = Role.Switch,
                                onValueChange = onToggleAllowWeakText
                            )
                            .testTag("allow_weak_text_switch")
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "识别只写「跳过」的按钮",
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurface
                            )
                            Text(
                                text = "部分应用的跳过按钮只写「跳过」两字。开启后仍需先用「仅识别」验证一次。",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(checked = allowWeakText, onCheckedChange = null)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "已添加的自定义文案（${customTexts.size}/${CustomTextRules.MAX_TEXTS}）",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    if (customTexts.isEmpty()) {
                        Text(
                            text = "还没有自定义文案",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            customTexts.forEach { text ->
                                InputChip(
                                    selected = false,
                                    onClick = {
                                        errorMessage = null
                                        onRemove(text)
                                    },
                                    label = { Text(text) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "删除文案：$text",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("custom_text_chip_$text")
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_text_input"),
                        singleLine = true,
                        isError = errorMessage != null,
                        label = { Text("添加自定义文案") },
                        placeholder = { Text("例如：免广告", style = MaterialTheme.typography.bodySmall) }
                    )
                    errorMessage?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .testTag("custom_text_error")
                        )
                    }
                    if (customTexts.size >= CustomTextRules.MAX_TEXTS) {
                        Text(
                            text = "已达到上限：最多 ${CustomTextRules.MAX_TEXTS} 条",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("custom_texts_close")
                    ) { Text("关闭") }
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        onClick = {
                            when (val result = CustomTextRules.add(customTexts, input)) {
                                is CustomTextAddResult.Rejected -> errorMessage = result.error.message
                                is CustomTextAddResult.Added -> {
                                    errorMessage = null
                                    input = ""
                                    onAdd(result.added)
                                }
                            }
                        },
                        modifier = Modifier.testTag("custom_text_add")
                    ) { Text("添加") }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    state: AppsEmptyState,
    onAction: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 14.dp)
            )
            if (state.action == AppsEmptyAction.RETRY || state.action == AppsEmptyAction.REFRESH) {
                PrimaryButton(
                    text = state.actionLabel,
                    onClick = onAction,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                SecondaryButton(
                    text = state.actionLabel,
                    onClick = onAction,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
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
                .heightIn(min = 48.dp)
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onClick() })
                .padding(horizontal = 12.dp, vertical = 8.dp),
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
private fun UninstalledRow(
    packageName: String,
    lastSummary: String,
    onRemove: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = packageName,
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "应用已卸载，不再计入“已选择应用”。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = lastSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onRemove) { Text("移除") }
        }
    }
}

@Composable
private fun AppRow(
    app: LaunchableApp,
    config: AppConfig,
    isUnsupported: Boolean,
    lastSummary: String,
    iconLoader: AppIconLoader,
    onToggleSelected: (Boolean) -> Unit,
    onSetPreview: () -> Unit,
    onRequestAutoClick: () -> Unit,
    onOpenMoreOptions: () -> Unit,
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
            // Header: the left part (icon + texts + switch) toggles selection; TalkBack reads
            // "选择 {应用名}" plus state (F3). The "更多选项" button sits outside the merged
            // toggleable node so it remains a separate 48dp accessible target.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "选择 ${app.label}"
                        }
                        .toggleable(
                            value = config.selected,
                            role = Role.Switch,
                            onValueChange = onToggleSelected
                        )
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(app = app, iconLoader = iconLoader, size = 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                        maxLines = 2,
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
                    Text(
                        text = lastSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    if (isUnsupported) {
                        Text(
                            text = "可能不支持：界面结构无法读取",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = config.selected, onCheckedChange = null)
                }
                IconButton(
                    onClick = onOpenMoreOptions,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("app_more_options_${app.packageName}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "更多选项：${app.label}"
                    )
                }
            }
            if (config.selected) {
                Spacer(Modifier.height(10.dp))
                SegmentedToggle(
                    options = listOf("仅识别", "自动点击"),
                    selectedIndex = if (config.autoClick) 1 else 0,
                    onSelected = { index ->
                        if (index == 1) onRequestAutoClick() else onSetPreview()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (config.everMatchedInPreview && !config.autoClick) {
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(
                        text = "开启自动点击",
                        onClick = onRequestAutoClick,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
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
                                "预览模式（只识别、不点击）：已有弱规则预览匹配记录，可点击上方“开启自动点击”。"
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
