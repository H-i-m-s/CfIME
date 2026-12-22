package com.kingzcheung.xime.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TabIndicatorScope
import androidx.compose.material3.TabRowDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.ui.i18n.Text

/**
 * 设置页分区屏与首页画布共用的轻量组件，摘自 Cj 的 VisualStylePicker.kt（SettingsChoiceChip、ScrollableRowWithHint）
 * 与 KeyboardVisualStudioScreen.kt（StudioPanelCard、StudioSwitchRow、StudioSliderRow、StudioJumpLinkRow）。
 * 配色全部取自 MaterialTheme（跟随键盘主题派生），不含 Cj 写死的中性灰。
 * 后续单（第 5、6 单）的外观/布局面板继续复用这些公共件，不再重复搬。
 */

internal val SettingsChipTextStyle = TextStyle(
    fontSize = 13.sp,
    lineHeight = 16.sp,
    fontWeight = FontWeight.Medium,
)

/**
 * 设置页统一可点击标签（Cj VisualStylePicker.kt:61-119）：
 * 10dp 圆角、13sp Medium；选中时用 onSurface 边框与略提亮的底色，不叠对钩以免宽度跳动。
 */
@Composable
internal fun SettingsChoiceChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        leadingIcon = leadingIcon,
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = MaterialTheme.colorScheme.onSurface,
            disabledBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            disabledSelectedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
            borderWidth = 0.8.dp,
            selectedBorderWidth = 1.5.dp,
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedLabelColor = MaterialTheme.colorScheme.onSurface,
            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onSurface,
        ),
        label = {
            ProvideTextStyle(SettingsChipTextStyle) {
                label()
            }
        },
    )
}

@Composable
internal fun SettingsChoiceChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    SettingsChoiceChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label, maxLines = 1) },
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
    )
}

/**
 * 单排横滑容器（Cj VisualStylePicker.kt:127-197）：内容没溢出一行时与普通 Row 一致，
 * 只有真实溢出时才在边缘显示渐变与左右滚动箭头。
 */
@Composable
internal fun ScrollableRowWithHint(
    modifier: Modifier = Modifier,
    fadeColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    horizontalSpacing: Dp = 8.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    var rowHeightPx by remember { mutableIntStateOf(0) }
    val overlayHeight = with(LocalDensity.current) { rowHeightPx.toDp() }
    val (leftAlpha, rightAlpha) = rememberScrollHintAlphas(scrollState)

    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { rowHeightPx = it.height }
                .horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        if (rowHeightPx > 0 && leftAlpha > 0.01f) ScrollHintLeft(leftAlpha, overlayHeight, fadeColor)
        if (rowHeightPx > 0 && rightAlpha > 0.01f) ScrollHintRight(rightAlpha, overlayHeight, fadeColor)
    }
}

/** 边缘提示的判定与淡入淡出：真实溢出（maxValue 已量出）且对应方向还能滚时淡入，滑到头淡出。 */
@Composable
private fun rememberScrollHintAlphas(scrollState: ScrollState): Pair<Float, Float> {
    val canScrollBackward = scrollState.maxValue != Int.MAX_VALUE && scrollState.canScrollBackward
    val canScrollForward = scrollState.maxValue != Int.MAX_VALUE && scrollState.canScrollForward
    val leftAlpha by animateFloatAsState(
        targetValue = if (canScrollBackward) 1f else 0f,
        animationSpec = tween(durationMillis = 140),
        label = "scrollHintLeftAlpha",
    )
    val rightAlpha by animateFloatAsState(
        targetValue = if (canScrollForward) 1f else 0f,
        animationSpec = tween(durationMillis = 140),
        label = "scrollHintRightAlpha",
    )
    return leftAlpha to rightAlpha
}

/** 左缘渐隐与左箭头；只画不拦触摸，点击与横向滑动照常落在下层内容上。 */
@Composable
private fun BoxScope.ScrollHintLeft(hintAlpha: Float, hintHeight: Dp, fadeColor: Color) {
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .width(26.dp)
            .height(hintHeight)
            .graphicsLayer { alpha = hintAlpha }
            .background(Brush.horizontalGradient(listOf(fadeColor, Color.Transparent))),
        contentAlignment = Alignment.CenterStart,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = "向左滚动更多",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

/** 右缘渐隐与右箭头，规格同左缘。 */
@Composable
private fun BoxScope.ScrollHintRight(hintAlpha: Float, hintHeight: Dp, fadeColor: Color) {
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .width(30.dp)
            .height(hintHeight)
            .graphicsLayer { alpha = hintAlpha }
            .background(Brush.horizontalGradient(listOf(Color.Transparent, fadeColor, fadeColor))),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "向右滚动更多",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** 标签栏默认下划线指示器高 3dp；边缘提示铺到它上沿为止，不压住下划线。 */
private val TabRowHintBottomInset = 3.dp

/**
 * 可横滑的顶部标签栏（M3 PrimaryScrollableTabRow）加边缘滚动提示：标签排不下一行时，
 * 还能滚的一侧显示渐隐与箭头，滑到头淡出，没溢出不画；提示层只画不拦，点击与横滑照常。
 * 标签外观、下划线指示器与 M3 默认一致，调用方需自定义时传 indicator。
 */
@Composable
internal fun ScrollableTabRowWithHint(
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    edgePadding: Dp,
    containerColor: Color = TabRowDefaults.primaryContainerColor,
    contentColor: Color = TabRowDefaults.primaryContentColor,
    indicator: @Composable TabIndicatorScope.() -> Unit = {
        TabRowDefaults.PrimaryIndicator(
            modifier = Modifier.tabIndicatorOffset(selectedTabIndex, matchContentSize = true),
        )
    },
    tabs: @Composable () -> Unit,
) {
    val scrollState = rememberScrollState()
    val (leftAlpha, rightAlpha) = rememberScrollHintAlphas(scrollState)
    var rowHeightPx by remember { mutableIntStateOf(0) }
    val hintHeight = (with(LocalDensity.current) { rowHeightPx.toDp() } - TabRowHintBottomInset)
        .coerceAtLeast(0.dp)
    Box(modifier = modifier.fillMaxWidth()) {
        PrimaryScrollableTabRow(
            selectedTabIndex = selectedTabIndex,
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { rowHeightPx = it.height },
            scrollState = scrollState,
            containerColor = containerColor,
            contentColor = contentColor,
            edgePadding = edgePadding,
            indicator = indicator,
            tabs = tabs,
        )
        if (rowHeightPx > 0 && leftAlpha > 0.01f) ScrollHintLeft(leftAlpha, hintHeight, containerColor)
        if (rowHeightPx > 0 && rightAlpha > 0.01f) ScrollHintRight(rightAlpha, hintHeight, containerColor)
    }
}

/** 分区屏里带标题与说明的一组设置（Cj KeyboardVisualStudioScreen.kt:6367-6403）。 */
@Composable
internal fun StudioPanelCard(
    title: String,
    scope: String,
    searchKeys: List<String> = emptyList(),
    headerActions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val anchorModifier = (listOf(title) + searchKeys).fold(Modifier.fillMaxWidth()) { acc, key ->
        acc.settingsSearchAnchor(key, bleed = 4.dp, bleedVertical = 4.dp)
    }
    Surface(
        modifier = anchorModifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(scope, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (headerActions != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, content = headerActions)
                }
            }
            content()
        }
    }
}

/** 分区屏的整行开关（Cj KeyboardVisualStudioScreen.kt:6489-6534）。 */
@Composable
internal fun StudioSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    searchAliases: List<String> = emptyList(),
    enabled: Boolean = true,
    subtitleJumps: List<String> = emptyList(),
    onCheckedChange: (Boolean) -> Unit,
) {
    val anchorMod = (listOf(title) + searchAliases).distinct().fold(Modifier.fillMaxWidth()) { acc, key ->
        acc.settingsSearchAnchor(key, bleed = 6.dp, bleedVertical = 4.dp)
    }
    Row(
        modifier = anchorMod
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle.isNotBlank()) {
                if (subtitleJumps.isNotEmpty()) {
                    Text(
                        text = settingsJumpText(subtitle, subtitleJumps, MaterialTheme.colorScheme.primary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled, colors = settingsSwitchColors())
    }
}

/** 分区屏的整行滑条（Cj KeyboardVisualStudioScreen.kt:6537-6564）。 */
@Composable
internal fun StudioSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    searchAliases: List<String> = emptyList(),
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
) {
    val anchorMod = (listOf(title) + searchAliases).distinct().fold(Modifier.fillMaxWidth()) { acc, key ->
        acc.settingsSearchAnchor(key, bleed = 6.dp, bleedVertical = 4.dp)
    }
    Column(anchorMod.alpha(if (enabled) 1f else 0.45f)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 去另一处设置的整行入口（Cj KeyboardVisualStudioScreen.kt:6329-6360）。 */
@Composable
internal fun StudioJumpLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor(title)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "前往设置",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

