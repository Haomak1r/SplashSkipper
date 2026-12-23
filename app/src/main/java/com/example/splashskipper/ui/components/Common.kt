package com.example.splashskipper.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.splashskipper.data.AppIconLoader
import com.example.splashskipper.data.LaunchableApp
import com.example.splashskipper.data.RecordResult
import com.example.splashskipper.data.SkipRecord
import com.example.splashskipper.service.ServiceStatus
import com.example.splashskipper.ui.UiState

/** Soft top gradient that fades into the page background. Cheap to draw, no blur or shadows. */
@Composable
fun ScreenBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val top = scheme.primaryContainer.copy(alpha = if (isSystemInDarkTheme()) 0.34f else 0.62f)
    val bottom = scheme.background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to top, 0.42f to bottom, 1f to bottom)),
        content = content
    )
}

@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
        trailing()
    }
}

/** Flat tonal card with a hairline border instead of heavy elevation shadows (smoother scrolling). */
@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(contentPadding)) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(10.dp))
            }
            content()
        }
    }
}

@Composable
fun IconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    contentDescription: String? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size * 0.55f)
        )
    }
}

/**
 * Primary button: minimum 52dp tall, text may wrap to two or more lines without ellipsis so key
 * action words are never cut off at large font scales or narrow widths (F9).
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    loading: Boolean = false
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = LocalContentColor.current
            )
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    loading: Boolean = false
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = LocalContentColor.current
            )
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/**
 * Two side-by-side actions that stack vertically on narrow screens (320dp) or with large fonts so
 * both labels stay fully readable and tappable (F9).
 */
@Composable
fun AdaptiveButtonPair(
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    first: @Composable () -> Unit,
    second: @Composable () -> Unit
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val stack = maxWidth < 260.dp || fontScale >= 1.5f
        if (stack) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) { first() }
                Box(modifier = Modifier.fillMaxWidth()) { second() }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing)
            ) {
                Box(modifier = Modifier.weight(1f)) { first() }
                Box(modifier = Modifier.weight(1f)) { second() }
            }
        }
    }
}

@Composable
fun StatusBadge(status: ServiceStatus) {
    val dark = isSystemInDarkTheme()
    val runningColor = if (dark) Color(0xFF7BDCA2) else Color(0xFF1B7F45)
    val waitingColor = if (dark) Color(0xFFFFC46B) else Color(0xFFA85B00)
    val confirmingColor = if (dark) Color(0xFFB8C4D9) else Color(0xFF4A5568)
    val (text, color) = when (status) {
        ServiceStatus.RUNNING -> "正在运行" to runningColor
        ServiceStatus.CONFIRMING -> "正在确认服务状态…" to confirmingColor
        ServiceStatus.AUTHORIZED_NOT_RUNNING -> "已授权但未运行" to waitingColor
        ServiceStatus.NOT_AUTHORIZED -> "未授权" to MaterialTheme.colorScheme.error
    }
    Surface(color = color.copy(alpha = 0.14f), shape = RoundedCornerShape(50)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = text,
                color = color,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

fun serviceStatusDetail(uiState: UiState, status: ServiceStatus): String = when (status) {
    ServiceStatus.NOT_AUTHORIZED ->
        if (!uiState.settings.consentAccepted) {
            "尚未同意无障碍用途说明，服务不会处理任何应用。"
        } else {
            "尚未在系统无障碍设置中开启“清屏”。"
        }
    ServiceStatus.CONFIRMING ->
        "正在确认服务状态…"
    ServiceStatus.AUTHORIZED_NOT_RUNNING ->
        "系统已开启无障碍服务，但服务当前未连接或未运行。可尝试在系统设置中关闭再重新开启无障碍服务；部分机型还需要在系统设置中允许本应用后台运行。"
    ServiceStatus.RUNNING ->
        "无障碍服务正在运行，只会处理你勾选的应用。"
}

/** Asynchronously loaded app icon decoded at the density-correct pixel size (C9). */
@Composable
fun AppIcon(
    app: LaunchableApp,
    iconLoader: AppIconLoader,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp
) {
    val density = LocalDensity.current
    val sizePx = remember(size, density) { with(density) { size.roundToPx() } }
    val initial = remember(app.packageName, iconLoader, sizePx) { iconLoader.peek(app.packageName, sizePx) }
    var bitmap by remember(app.packageName, iconLoader, sizePx) { mutableStateOf(initial) }
    LaunchedEffect(app.packageName, iconLoader, sizePx) {
        if (bitmap == null) {
            bitmap = iconLoader.load(app.packageName, sizePx)
        }
    }
    val shape = RoundedCornerShape(size * 0.28f)
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(shape)
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = app.label.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
fun StatCard(
    label: String,
    value: String,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    animateValue: Boolean = false
) {
    Surface(
        modifier = modifier.animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 13.dp)) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(8.dp))
            if (animateValue) {
                // Short fade + vertical slide (250ms) when the number changes; Compose animation
                // durations honour the system animator duration scale (0 when animations are off).
                AnimatedContent(
                    targetState = value,
                    transitionSpec = {
                        (
                            slideInVertically(tween(STAT_VALUE_ANIMATION_MS)) { height -> height / 2 } +
                                fadeIn(tween(STAT_VALUE_ANIMATION_MS))
                            ).togetherWith(
                            slideOutVertically(tween(STAT_VALUE_ANIMATION_MS)) { height -> -height / 2 } +
                                fadeOut(tween(STAT_VALUE_ANIMATION_MS))
                        )
                    },
                    label = "stat_value_$label"
                ) { targetValue ->
                    Text(
                        text = targetValue,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private const val STAT_VALUE_ANIMATION_MS = 250

data class StatSpec(
    val label: String,
    val value: String,
    val accent: Color,
    val icon: ImageVector,
    val animateValue: Boolean = false
)

/** Stat cards in a row, automatically stacked on narrow screens or at large font scales (F9). */
@Composable
fun AdaptiveStatRow(
    stats: List<StatSpec>,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val stack = maxWidth < 300.dp || fontScale >= 1.5f
        if (stack) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                stats.forEach { spec ->
                    StatCard(
                        label = spec.label,
                        value = spec.value,
                        accent = spec.accent,
                        icon = spec.icon,
                        modifier = Modifier.fillMaxWidth(),
                        animateValue = spec.animateValue
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                stats.forEach { spec ->
                    StatCard(
                        label = spec.label,
                        value = spec.value,
                        accent = spec.accent,
                        icon = spec.icon,
                        modifier = Modifier.weight(1f),
                        animateValue = spec.animateValue
                    )
                }
            }
        }
    }
}

@Composable
fun InfoBanner(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        tonalElevation = 0.dp
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, color = contentColor)
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.82f),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

/**
 * Segmented two/three-way toggle: each option is at least 48dp tall and text may wrap. On narrow
 * widths or large font scales the options stack vertically instead of truncating labels (F9).
 */
@Composable
fun SegmentedToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = scheme.surfaceContainerHigh,
        tonalElevation = 0.dp
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            val stack = maxWidth < 240.dp || (fontScale >= 1.5f && maxWidth < 320.dp)
            if (stack) {
                Column(
                    modifier = Modifier.padding(3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    options.forEachIndexed { index, label ->
                        SegmentOption(
                            label = label,
                            selected = index == selectedIndex,
                            onClick = { onSelected(index) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                Row(modifier = Modifier.padding(3.dp)) {
                    options.forEachIndexed { index, label ->
                        SegmentOption(
                            label = label,
                            selected = index == selectedIndex,
                            onClick = { onSelected(index) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (selected) scheme.surfaceContainerLowest else Color.Transparent
    val fg = if (selected) scheme.primary else scheme.onSurfaceVariant
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(bg)
            .then(
                if (selected) {
                    Modifier.border(
                        1.dp,
                        scheme.outlineVariant.copy(alpha = 0.5f),
                        shape
                    )
                } else Modifier
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun ExpandableCard(
    title: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(icon = icon, tint = MaterialTheme.colorScheme.primary, size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
fun recordResultColor(result: RecordResult): Color {
    val dark = isSystemInDarkTheme()
    return when (result) {
        RecordResult.CLICK_VERIFIED_GONE -> if (dark) Color(0xFF7BDCA2) else Color(0xFF1B7F45)
        RecordResult.CLICK_DISPATCHED, RecordResult.MATCH_ONLY -> MaterialTheme.colorScheme.primary
        RecordResult.CLICK_FAILED, RecordResult.SAFE_ABORT -> MaterialTheme.colorScheme.error
        RecordResult.NO_MATCH -> MaterialTheme.colorScheme.onSurfaceVariant
        RecordResult.JUMP_REVERTED -> MaterialTheme.colorScheme.secondary
    }
}

/**
 * One record row. Shows plain Chinese for candidate type / reason code; ruleId is hidden and only
 * available in the long-press raw details dialog / clipboard copy (C3).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecordRow(
    record: SkipRecord,
    appLabel: String,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    val accent = recordResultColor(record.result)
    val rowModifier = if (onLongClick != null) {
        modifier
            .fillMaxWidth()
            .combinedClickable(
                onLongClickLabel = "查看原始代码",
                onLongClick = onLongClick,
                onClick = {}
            )
    } else {
        modifier.fillMaxWidth()
    }
    Row(
        modifier = rowModifier.padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(9.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = appLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                Surface(color = accent.copy(alpha = 0.13f), shape = RoundedCornerShape(50)) {
                    Text(
                        text = record.result.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = record.packageName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val detail = recordDetailLine(record)
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = formatClock(record.timestampMs),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun RestrictedSettingsGuideCard(
    onOpenAppInfo: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (Build.VERSION.SDK_INT < 33) return
    SectionCard(
        title = "Android 13+ 侧载安装：允许受限设置",
        modifier = modifier
    ) {
        Text(
            "如果无障碍页面提示“受限设置 / 为了安全，此设置目前不可用”，或开关打开后自动弹回，请按下面三步操作（不同品牌文字略有差异）：",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(8.dp))
        val steps = listOf(
            "先触发受限提示：在系统无障碍列表中尝试打开“清屏”，看到受限提示后点“知道了 / 确定”。",
            "允许受限设置：点击下方“打开本应用的应用信息页”，在应用信息页点右上角 ⋮（部分机型在页面底部或“更多”中）→ 选择“允许受限设置”，并按提示验证锁屏密码。",
            "回到无障碍设置：返回本应用，再次点击“去开启无障碍服务”/“打开无障碍设置”，打开“清屏”的开关。"
        )
        steps.forEachIndexed { index, line ->
            Row(modifier = Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                StepNumber(index + 1)
                Spacer(Modifier.width(10.dp))
                Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "本应用不会尝试绕过系统限制。Android 15/16 的增强确认模式流程类似；如果设备开启了“高级保护模式”，非无障碍工具类服务可能被直接禁止。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        SecondaryButton(
            text = "打开本应用的应用信息页",
            onClick = onOpenAppInfo,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun StepNumber(number: Int) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.Bold
        )
    }
}
