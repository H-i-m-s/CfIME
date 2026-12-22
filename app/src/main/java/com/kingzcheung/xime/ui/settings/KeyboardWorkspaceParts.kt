package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.CustomKeySoundEntry
import com.kingzcheung.xime.settings.CustomKeySoundManager
import com.kingzcheung.xime.settings.CustomKeySoundSlot
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeyCustomStyleStore
import com.kingzcheung.xime.settings.KeySkinOverride
import com.kingzcheung.xime.settings.NumberRowAction
import com.kingzcheung.xime.settings.NumberRowBindings
import com.kingzcheung.xime.settings.QwertySwipeSymbols
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.rememberStudioSkinImage
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalUnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons
import com.kingzcheung.xime.ui.keyboard.SpaceHoldAction
import com.kingzcheung.xime.ui.keyboard.UnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.drawKeyCapSkinImage
import com.kingzcheung.xime.ui.keyboard.rememberAppIconBitmap
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.rememberPluginToolbarIconBitmap
import com.kingzcheung.xime.ui.keyboard.rememberUnifiedKeyOverlayImage
import com.kingzcheung.xime.ui.keyboard.spacePunctuationKeys
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 皮肤编辑器「布局工作区」共享件：键级功能面板、预览键帽、格式刷、单键几何与单键皮肤。
 * 摘自 Cj KeyboardVisualStudioScreen.kt（每个函数注释里标 Cj 行号）。公共件（StudioPanelCard / StudioSwitchRow /
 * StudioSliderRow / StudioJumpLinkRow / SettingsChoiceChip / ScrollableRowWithHint）用同包 StudioComponents.kt。
 * 与 Cj 的差异：
 * - 数字行预览已接入槽位绑定（NumberRowBindings / NumberRowSlotConfig），与真键盘同样显示点按标签、图标与显示的角标；
 * - 底排预览与已隐藏底排键条读取当前作用域（由页面 [english] 决定中/英文）的底排标点覆盖，与真键盘一致；
 * - Cf 没有 languageKeyOnLeft，语言键固定画在空格之后、回车之前（与 Cf 真实底排一致）；
 * - 功能键面板里 Cf 偏好层没有的项（删除键与回车键滑动动作可选表、语言键位置）跳过并注明。
 */

/** Cf 没有 Cj 的 KeyboardInputPreferences.update(context) { copy(...) }：读最新一份、改、存。 */
internal fun updateInputPreferences(
    context: Context,
    transform: (KeyboardInputPreferences) -> KeyboardInputPreferences,
) {
    transform(KeyboardInputPreferences.read(context)).save(context)
}

/** 「快捷功能显示为图标」开关行：全局生效，开启后按键角标与数字行绑定的快捷功能显示图标，关闭显示文字。 */
@Composable
internal fun ShortcutActionShowIconsSwitchRow(
    context: Context,
    inputSettings: KeyboardInputPreferences,
    includeSearchAnchor: Boolean = false,
) {
    StudioSwitchRow(
        title = "快捷功能显示为图标",
        subtitle = "全局生效：开启后按键角标与数字行绑定的复制、粘贴、工具栏等快捷功能显示图标，关闭则显示文字（启动应用始终显示应用图标）",
        checked = inputSettings.shortcutActionShowIcons,
        searchAliases = if (includeSearchAnchor) listOf("角标图标", "数字行图标", "快捷功能图标", "图标与文字") else emptyList(),
    ) { enabled ->
        updateInputPreferences(context) { p ->
            p.copy(appearance = p.appearance.copy(shortcutActionShowIcons = enabled))
        }
    }
}

/** 「去本页『功能』标签」的目标：落点写明在功能›通用手势，分区屏的 LocalSettingsJump 按落点切页并高亮锚点。 */
private fun keyboardFunctionTabEntry(anchor: String): SettingsSearchEntry =
    settingsPlaceEntry(anchor, "", SettingsPlace(SettingsZone.KEYBOARD, "function", "gesture"), anchor = anchor)
internal data class KeySkinBrush(
    val sourceKeyId: String,
    val sourceLabel: String,
    val skin: com.kingzcheung.xime.settings.KeySkinOverride,
    val isDark: Boolean,
    val textOnly: Boolean = false,
    /** 本次格式刷会话中已刷按键 -> 刷之前的原始皮肤（用于二次点击或滑选取消时精准恢复）。 */
    val paintedOriginals: Map<String, com.kingzcheung.xime.settings.KeySkinOverride?> = emptyMap(),
) {
    val paintedCount: Int get() = paintedOriginals.size
}

internal fun foregroundColorLabelForKey(keyId: String): String = when (keyId) {
    "enter", "shift", "emoji", "symbol_lock" -> "按键图标色"
    "delete", "space", "language" -> "图标/文字色"
    else -> "按键文字色"
}

/**
 * 将皮肤格式刷应用或取消到 [targetStyleId]：
 * - [forcePaint] = null 表示点击切换（未刷则刷上，已刷则还原刷前原样式并取消选中）；
 * - [forcePaint] = true / false 供划选连刷或划选取消使用；
 * - 始终从 [KeyCustomStyleStore.load] 读取最新内存快照，避免快速滑过多个按键时丢写。
 */
internal fun applyOrToggleSkinBrush(
    context: Context,
    geometryScope: String?,
    targetStyleId: String,
    brush: KeySkinBrush,
    forcePaint: Boolean? = null,
): KeySkinBrush {
    if (targetStyleId == brush.sourceKeyId) return brush
    val alreadyPainted = targetStyleId in brush.paintedOriginals
    val shouldPaint = forcePaint ?: !alreadyPainted
    if (shouldPaint == alreadyPainted) return brush

    val latest = KeyCustomStyleStore.load(context).withGeometryScope(geometryScope)
    return if (shouldPaint) {
        val original = latest.rawSkinFor(targetStyleId, brush.isDark)
        val next = if (brush.textOnly) {
            latest.withSkin(targetStyleId, brush.isDark) { cur ->
                cur.copy(textColorArgb = brush.skin.textColorArgb)
            }
        } else {
            latest.applySkinToKeys(listOf(targetStyleId), brush.isDark, brush.skin)
        }
        KeyCustomStyleStore.save(context, next)
        brush.copy(paintedOriginals = brush.paintedOriginals + (targetStyleId to original))
    } else {
        val original = brush.paintedOriginals[targetStyleId]
        val next = if (brush.textOnly) {
            latest.withSkin(targetStyleId, brush.isDark) { cur ->
                cur.copy(textColorArgb = original?.textColorArgb)
            }
        } else {
            latest.applySkinToKeys(listOf(targetStyleId), brush.isDark, original)
        }
        KeyCustomStyleStore.save(context, next)
        brush.copy(paintedOriginals = brush.paintedOriginals - targetStyleId)
    }
}

@Composable
internal fun FormatPainterBanner(
    brush: KeySkinBrush,
    onExit: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    if (brush.textOnly) "皮肤格式刷已开启（仅文字/图标色）：来自${brush.sourceLabel}"
                    else "皮肤格式刷已开启：来自${brush.sourceLabel}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    if (brush.textOnly) "点按或滑动连刷文字/图标色，再点已刷按键可取消（已刷 ${brush.paintedCount} 键）"
                    else "点按或滑动连刷多个按键，再点已刷按键可取消（已刷 ${brush.paintedCount} 键）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
            }
            TextButton(onClick = onExit) { Text("退出") }
        }
    }
}

@Composable
internal fun HideKeySwitchRow(
    context: Context,
    keyId: String,
    label: String,
    customStyle: KeyCustomStyleConfig,
) {
    val isNineGrid = customStyle.geometryScope == KeyCustomStyleConfig.SCOPE_T9 ||
        customStyle.geometryScope == KeyCustomStyleConfig.SCOPE_STROKE
    val subtitle = when {
        keyId == "symbol" && isNineGrid ->
            "仅对当前布局生效；隐藏后由左侧符号栏拉满整列；若 123 键保持显示，长按 123 不拖动仍可打开符号面板；点预览键可随时恢复"
        keyId == "symbol" ->
            "隐藏后由空格键补宽；若 123 键保持显示，长按 123 不拖动仍可打开符号面板；点预览键可随时恢复"
        isNineGrid ->
            "仅对当前布局生效；隐藏后由空格键自动补宽；仍可在上方预览中点击恢复显示"
        else ->
            "隐藏后由空格键自动补宽；仍可在上方预览中点击恢复显示"
    }
    StudioSwitchRow(
        title = if (label.endsWith("键")) "隐藏「$label」" else "隐藏「$label」键",
        subtitle = subtitle,
        checked = customStyle.isKeyHidden(keyId),
    ) { hidden ->
        KeyCustomStyleStore.save(context, customStyle.withKeyHidden(keyId, hidden))
    }
}

@Composable
internal fun RowScope.Row2GapEdgeChip(
    mode: String,
    isLeft: Boolean,
    edgeKeyLabel: String,
    selected: Boolean,
    weight: Float,
    heightDp: Int,
    keepLabel: String = "留\n白",
    onClick: () -> Unit,
) {
    val label = when (mode) {
        KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR -> if (isLeft) "←\n$edgeKeyLabel" else "$edgeKeyLabel\n→"
        KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW -> "整\n排"
        else -> keepLabel
    }
    val highlighted = selected || mode != KeyCustomStyleConfig.ROW2_GAP_KEEP
    Surface(
        modifier = Modifier
            .weight(weight.coerceAtLeast(0.25f))
            .height(heightDp.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            mode != KeyCustomStyleConfig.ROW2_GAP_KEEP -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f),
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = if (edgeKeyLabel.length > 1 && mode == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR) 8.5.sp else 10.sp,
                    lineHeight = 12.sp,
                ),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                color = if (highlighted) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                maxLines = 2,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Row2EdgeGapPanel(
    context: Context,
    isLeft: Boolean,
    customStyle: KeyCustomStyleConfig,
    leftKeyLabel: String = "A",
    rightKeyLabel: String = "L",
    fallbackToGlobal: Boolean = true,
    scopeHint: String = "仅对存在第二排留白的布局生效；分体键盘与带分号 10 键排布自动忽略。上方预览中的占位格保持常驻，方便随时切换。",
    defaultKeepDesc: String? = null,
) {
    val current = if (isLeft) customStyle.effectiveRow2LeftGapMode(fallbackToGlobal) else customStyle.effectiveRow2RightGapMode(fallbackToGlobal)
    val sideName = if (isLeft) "左侧" else "右侧"
    val neighborKey = if (isLeft) leftKeyLabel else rightKeyLabel
    val otherName = if (isLeft) "右侧" else "左侧"
    val options = listOf(
        Triple(KeyCustomStyleConfig.ROW2_GAP_KEEP, "保留留白", defaultKeepDesc ?: "保持第二排$sideName 的默认留白"),
        Triple(KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR, "延伸 $neighborKey 键填满", "关闭$sideName 留白，仅拉宽 $neighborKey 键填满空白，其余字母位置不变"),
        Triple(KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW, "整排均分填满", "关闭$sideName 留白，由第二排全部按键按各自宽度比例拉宽填满该区域"),
    )
    Text(
        text = scopeHint,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.settingsSearchAnchor("第二排两侧留白", bleed = 6.dp, bleedVertical = 4.dp),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (mode, title, _) ->
            SettingsChoiceChip(
                selected = current == mode,
                onClick = {
                    val updated = if (isLeft) {
                        customStyle.withRow2GapMode(left = mode, fallbackToGlobal = fallbackToGlobal)
                    } else {
                        customStyle.withRow2GapMode(right = mode, fallbackToGlobal = fallbackToGlobal)
                    }
                    KeyCustomStyleStore.save(context, updated)
                },
                label = { Text(title) },
            )
        }
    }
    options.firstOrNull { it.first == current }?.let { (_, _, desc) ->
        Text(
            text = desc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    val otherCurrent = if (isLeft) customStyle.effectiveRow2RightGapMode(fallbackToGlobal) else customStyle.effectiveRow2LeftGapMode(fallbackToGlobal)
    if (otherCurrent != current) {
        OutlinedButton(
            onClick = {
                KeyCustomStyleStore.save(
                    context,
                    customStyle.withRow2GapMode(left = current, right = current, fallbackToGlobal = fallbackToGlobal),
                )
            },
        ) {
            Text("同步到$otherName")
        }
    }
}

@Composable
internal fun StudioSideBarPreview(
    symbols: List<String>,
    selected: Boolean,
    heightDp: Int,
    customStyle: KeyCustomStyleConfig,
    styleKeyId: String,
    isDark: Boolean,
    footerLabel: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val defaultBg = studioPreviewKeyBg(
        customStyle, isDark, special = false, styleKeyId = styleKeyId,
        fallback = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    )
    val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
    val customSkin = customStyle.resolveSkinColors(styleKeyId, isDark, defaultBg, defaultText)
    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(styleKeyId, isDark), studioKeyImageBucket(styleKeyId))
    val keyImgAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, isDark)
    val unifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark, styleKeyId)
    val unifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val layeredBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, isDark, defaultBg)
    val radius = customStyle.resolveCornerRadius(styleKeyId, 8.dp)
    val resolvedBg = customSkin?.first ?: defaultBg
    val resolvedText = customSkin?.second ?: defaultText
    Surface(
        modifier = modifier
            .height(heightDp.dp)
            .clickable(onClick = onClick),
        shape = com.kingzcheung.xime.ui.theme.keyCapShape(radius),
        color = resolvedBg,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .drawKeyCapSkinImage(
                    unifiedOverlayImage = unifiedImg,
                    unifiedOverlayAlpha = unifiedAlpha,
                    singleKeyImage = keyImg,
                    singleKeyAlpha = keyImgAlpha,
                    singleKeyBgOverlay = layeredBg,
                    unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, styleKeyId),
                    singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, isDark),
                )
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly,
            ) {
                symbols.forEach { s ->
                    Text(s, style = MaterialTheme.typography.labelLarge, color = resolvedText)
                }
                if (footerLabel != null) {
                    Text(
                        footerLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (customSkin != null) resolvedText.copy(alpha = 0.72f) else MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun StudioBoxKeyCap(
    label: String,
    selected: Boolean,
    special: Boolean,
    heightDp: Int = 52,
    customStyle: KeyCustomStyleConfig = KeyCustomStyleConfig.EMPTY,
    styleKeyId: String? = null,
    isDark: Boolean = false,
    hidden: Boolean = false,
    onClick: () -> Unit,
) {
    val defaultBg = studioPreviewKeyBg(
        customStyle = customStyle,
        isDark = isDark,
        special = special,
        styleKeyId = styleKeyId,
        fallback = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            special -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
    )
    val defaultText = studioPreviewKeyText(customStyle, isDark, special = special, fallback = MaterialTheme.colorScheme.onSurface)
    val customSkin = customStyle.resolveSkinColors(styleKeyId, isDark, defaultBg, defaultText, isFunctionKey = special)
    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(styleKeyId, isDark), studioKeyImageBucket(styleKeyId))
    val keyImgAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, isDark)
    val unifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark, styleKeyId)
    val unifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val layeredBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, isDark, defaultBg)
    val radius = customStyle.resolveCornerRadius(styleKeyId, 8.dp)
    val extraInset = (customStyle.geometryFor(styleKeyId)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
    val isBrushPainted = isBrushPaintedKey(styleKeyId)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .padding(extraInset)
            .alpha(if (hidden) 0.45f else 1f)
            .registerBrushKey(styleKeyId),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clickable(onClick = onClick),
            shape = com.kingzcheung.xime.ui.theme.keyCapShape(radius),
            color = if (unifiedImg != null) Color.Transparent else (customSkin?.first ?: defaultBg),
            border = when {
                isBrushPainted -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                selected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                hidden -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                else -> null
            },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp.dp)
                    .drawKeyCapSkinImage(
                        unifiedOverlayImage = unifiedImg,
                        unifiedOverlayAlpha = unifiedAlpha,
                        singleKeyImage = keyImg,
                        singleKeyAlpha = keyImgAlpha,
                        singleKeyBgOverlay = layeredBg,
                        unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, styleKeyId),
                        singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, isDark),
                    ),
            ) {
                if (hidden) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            label,
                            modifier = Modifier.padding(horizontal = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = customSkin?.second ?: defaultText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "隐藏",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                } else {
                    Text(
                        label,
                        modifier = Modifier.padding(horizontal = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = customSkin?.second ?: defaultText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

internal fun studioPreviewKeyBg(
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    special: Boolean,
    styleKeyId: String?,
    fallback: Color,
): Color {
    val p = customStyle.paletteFor(isDark)
    val argb = when {
        styleKeyId == "enter" -> p.enterKeyBgArgb ?: p.functionKeyBgArgb
        special -> p.functionKeyBgArgb
        else -> p.keyBgArgb
    }
    return argb?.let(::Color) ?: fallback
}

internal fun studioPreviewKeyText(
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    special: Boolean,
    fallback: Color,
): Color {
    val p = customStyle.paletteFor(isDark)
    val argb = if (special) p.functionKeyTextArgb else p.keyTextArgb
    return argb?.let(::Color) ?: fallback
}

@Composable
internal fun RowScope.StudioKeyCap(
    label: String,
    weight: Float,
    selected: Boolean,
    special: Boolean,
    heightDp: Int = 52,
    customStyle: KeyCustomStyleConfig = KeyCustomStyleConfig.EMPTY,
    styleKeyId: String? = null,
    isDark: Boolean = false,
    hidden: Boolean = false,
    upHint: String? = null,
    downHint: String? = null,
    cornerHintOpacity: Float = 1f,
    centerVectorIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    centerBitmapIcon: androidx.compose.ui.graphics.ImageBitmap? = null,
    onClick: () -> Unit,
) {
    val defaultBg = studioPreviewKeyBg(
        customStyle = customStyle,
        isDark = isDark,
        special = special,
        styleKeyId = styleKeyId,
        fallback = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            special -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
    )
    val defaultText = studioPreviewKeyText(customStyle, isDark, special = special, fallback = MaterialTheme.colorScheme.onSurface)
    val customSkin = customStyle.resolveSkinColors(styleKeyId, isDark, defaultBg, defaultText, isFunctionKey = special)
    val keyImgFile = customStyle.resolveKeyImageFile(styleKeyId, isDark)
    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(keyImgFile, studioKeyImageBucket(styleKeyId))
    val keyImgAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, isDark)
    val unifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark, styleKeyId)
    val unifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val layeredBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, isDark, defaultBg)
    val radius = customStyle.resolveCornerRadius(styleKeyId, 8.dp)
    val extraInset = (customStyle.geometryFor(styleKeyId)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
    val showHints = !hidden && (!upHint.isNullOrEmpty() || !downHint.isNullOrEmpty())
    val isBrushPainted = isBrushPaintedKey(styleKeyId)
    Box(
        modifier = Modifier
            .weight(weight.coerceAtLeast(0.05f))
            .height(heightDp.dp)
            .padding(extraInset)
            .alpha(if (hidden) 0.45f else 1f)
            .registerBrushKey(styleKeyId),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clickable(onClick = onClick),
            shape = com.kingzcheung.xime.ui.theme.keyCapShape(radius),
            color = customSkin?.first ?: defaultBg,
            border = when {
                isBrushPainted -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                selected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                hidden -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                else -> null
            },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp.dp)
                    .drawKeyCapSkinImage(
                        unifiedOverlayImage = unifiedImg,
                        unifiedOverlayAlpha = unifiedAlpha,
                        singleKeyImage = keyImg,
                        singleKeyAlpha = keyImgAlpha,
                        singleKeyBgOverlay = layeredBg,
                        unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, styleKeyId),
                        singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, isDark),
                    ),
            ) {
                if (showHints) {
                    val studioSubColor = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                        val c = Color(it)
                        c.copy(alpha = (c.alpha * cornerHintOpacity).coerceIn(0f, 1f))
                    }
                    val cornerColor = studioSubColor
                        ?: (customSkin?.second ?: defaultText).copy(alpha = (0.72f * cornerHintOpacity).coerceIn(0f, 1f))
                    Column(
                        modifier = Modifier.fillMaxSize().padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Text(
                            upHint.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            color = cornerColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                        )
                        if (centerBitmapIcon != null) {
                            Image(
                                bitmap = centerBitmapIcon,
                                contentDescription = label,
                                modifier = Modifier.size(16.dp).clip(RoundedCornerShape(3.dp)),
                            )
                        } else if (centerVectorIcon != null) {
                            Icon(
                                imageVector = centerVectorIcon,
                                contentDescription = label,
                                tint = customSkin?.second ?: defaultText,
                                modifier = Modifier.size(15.dp),
                            )
                        } else {
                            Text(
                                label,
                                modifier = Modifier.padding(horizontal = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = customSkin?.second ?: defaultText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            downHint.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            color = cornerColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                        )
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (centerBitmapIcon != null) {
                            Image(
                                bitmap = centerBitmapIcon,
                                contentDescription = label,
                                modifier = Modifier.size(if (hidden) 15.dp else 18.dp).clip(RoundedCornerShape(4.dp)),
                            )
                        } else if (centerVectorIcon != null) {
                            Icon(
                                imageVector = centerVectorIcon,
                                contentDescription = label,
                                tint = customSkin?.second ?: defaultText,
                                modifier = Modifier.size(if (hidden) 15.dp else 17.dp),
                            )
                        } else if (styleKeyId == "language" || label == "🌐") {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = "切换语言",
                                tint = customSkin?.second ?: defaultText,
                                modifier = Modifier.size(if (hidden) 15.dp else 18.dp),
                            )
                        } else {
                            Text(
                                label,
                                modifier = Modifier.padding(horizontal = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = customSkin?.second ?: defaultText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (hidden) {
                            Text(
                                "隐藏",
                                fontSize = 9.sp,
                                lineHeight = 10.sp,
                                color = MaterialTheme.colorScheme.outline,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 皮肤工坊统一字母键帽内容（与真键盘一致采用 Box 叠放角标，避免紧凑行高下三行 Column 纵向裁切）。 */
@Composable
internal fun StudioPreviewLetterKeyContent(
    label: String,
    labelColor: Color,
    customStyle: KeyCustomStyleConfig,
    showUp: Boolean,
    upText: String,
    upIcon: androidx.compose.ui.graphics.vector.ImageVector?,
    upTint: Color,
    showDown: Boolean,
    downText: String,
    downIcon: androidx.compose.ui.graphics.vector.ImageVector?,
    downTint: Color,
    mergedLetterColors: Pair<Color?, Color?>? = null,
    upUnderline: Boolean = false,
    downUnderline: Boolean = false,
    downCenterOverride: Boolean = false,
) {
    val upAlign = when (customStyle.upCornerAlign) {
        KeyCustomStyleConfig.CORNER_ALIGN_START -> Alignment.TopStart
        KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.TopCenter
        else -> Alignment.TopEnd
    }
    val downAlign = if (downCenterOverride) {
        Alignment.BottomCenter
    } else when (customStyle.downCornerAlign) {
        KeyCustomStyleConfig.CORNER_ALIGN_END -> Alignment.BottomEnd
        KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.BottomCenter
        else -> Alignment.BottomStart
    }
    val cornerStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 8.5.sp,
        lineHeight = 9.5.sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    )
    val mainStyle = MaterialTheme.typography.titleSmall.copy(
        fontSize = 14.sp,
        lineHeight = 16.sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 2.5.dp, vertical = 1.5.dp),
    ) {
        if (showUp && (upIcon != null || upText.isNotEmpty())) {
            Box(modifier = Modifier.align(upAlign)) {
                if (upIcon != null) {
                    Icon(
                        imageVector = upIcon,
                        contentDescription = upText,
                        tint = upTint,
                        modifier = Modifier.size(10.dp),
                    )
                } else {
                    Text(
                        text = upText,
                        style = cornerStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = TextDecoration.Underline.takeIf { upUnderline },
                        color = upTint,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (customStyle.activeTypography().keyTextOffsetYDp ?: 0f).dp),
        ) {
            if (label.length == 2 && mergedLetterColors != null) {
                Text(
                    text = androidx.compose.ui.text.buildAnnotatedString {
                        val c0 = mergedLetterColors.first
                        val c1 = mergedLetterColors.second
                        if (c0 != null) pushStyle(androidx.compose.ui.text.SpanStyle(color = c0))
                        append(label[0])
                        if (c0 != null) pop()
                        if (c1 != null) pushStyle(androidx.compose.ui.text.SpanStyle(color = c1))
                        append(label[1])
                        if (c1 != null) pop()
                    },
                    style = mainStyle,
                    color = labelColor,
                    maxLines = 1,
                    softWrap = false,
                )
            } else {
                Text(
                    text = label,
                    style = mainStyle,
                    color = labelColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (showDown && (downIcon != null || downText.isNotEmpty())) {
            Box(modifier = Modifier.align(downAlign)) {
                if (downIcon != null) {
                    Icon(
                        imageVector = downIcon,
                        contentDescription = downText,
                        tint = downTint,
                        modifier = Modifier.size(10.dp),
                    )
                } else {
                    Text(
                        text = downText,
                        style = cornerStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = TextDecoration.Underline.takeIf { downUnderline },
                        color = downTint,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PerKeyGeometryPanel(
    context: Context,
    keyId: String,
    label: String,
    customStyle: KeyCustomStyleConfig,
    allowWidth: Boolean = true,
    widthDisabledHint: String? = null,
) {
    val geo = customStyle.rawGeometryFor(keyId)
    val widthScale = geo?.widthScale ?: customStyle.widthScaleFor(keyId)
    val insetDp = geo?.visualInsetDp ?: 0f
    val cornerDp = geo?.cornerRadiusDp
    val canAlignToPanel = keyId in setOf("enter", "symbol", "number") &&
        customStyle.geometryScope in setOf(null, KeyCustomStyleConfig.SCOPE_FOURTEEN, KeyCustomStyleConfig.SCOPE_CUSTOM)
    val splitEnabled = remember(context) { KeyboardInputPreferences.read(context).splitKeyboardEnabled }
    val aligned = geo?.alignToPanelColumn == true

    if (canAlignToPanel) {
        val alignSubtitle = when {
            splitEnabled -> "分体键盘模式下暂不启用，保持分体对称比例"
            keyId == "number" && !customStyle.isKeyHidden("symbol") ->
                "与数字/符号键盘底部键位宽度对齐（开启后将同时对齐 !@#，由空格自动让宽）"
            else -> "与数字/符号键盘底部对应键位宽度对齐（由空格自动让宽）"
        }
        StudioSwitchRow(
            title = "切换键盘保持对齐",
            subtitle = alignSubtitle,
            checked = aligned,
            enabled = !splitEnabled,
        ) { enabled ->
            var next = customStyle.withGeometry(keyId) { it.copy(alignToPanelColumn = enabled) }
            if (enabled && keyId == "number" && !customStyle.isKeyHidden("symbol")) {
                next = next.withGeometry("symbol") { it.copy(alignToPanelColumn = true) }
            }
            KeyCustomStyleStore.save(context, next)
        }
    }

    if (allowWidth) {
        val widthSliderEnabled = !(canAlignToPanel && aligned && !splitEnabled)
        StudioSliderRow(
            title = "宽窄比例（同排其他键自动让宽）",
            valueLabel = if (!widthSliderEnabled) "已对齐" else "${"%.1f".format(widthScale)}x",
            value = widthScale.coerceIn(KeyCustomStyleConfig.MIN_WIDTH_SCALE, KeyCustomStyleConfig.MAX_WIDTH_SCALE),
            valueRange = KeyCustomStyleConfig.MIN_WIDTH_SCALE..KeyCustomStyleConfig.MAX_WIDTH_SCALE,
            steps = 13,
            enabled = widthSliderEnabled,
            searchAliases = listOf("单键宽窄与内缩圆角"),
        ) { v ->
            KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(widthScale = v) })
        }
    } else if (!widthDisabledHint.isNullOrBlank()) {
        Text(
            widthDisabledHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    StudioSliderRow(
        title = "单键视觉大小（内缩，不破坏触摸区与行高）",
        valueLabel = when {
            insetDp < 0f -> "饱满 (${"%.1f".format(insetDp)} dp)"
            insetDp > 0f -> "小巧 (+${"%.1f".format(insetDp)} dp)"
            else -> "默认"
        },
        value = insetDp.coerceIn(KeyCustomStyleConfig.MIN_INSET_DP, KeyCustomStyleConfig.MAX_INSET_DP),
        valueRange = KeyCustomStyleConfig.MIN_INSET_DP..KeyCustomStyleConfig.MAX_INSET_DP,
        steps = 18,
    ) { v ->
        KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(visualInsetDp = v) })
    }

    StudioSliderRow(
        title = "单键圆角弧度",
        valueLabel = when {
            cornerDp == null -> "跟随全局"
            cornerDp >= KeyCustomStyleConfig.MAX_CORNER_DP -> "胶囊"
            else -> "${cornerDp.roundToInt()} dp"
        },
        value = (cornerDp ?: customStyle.globalCornerRadiusDp ?: 8f).coerceIn(
            KeyCustomStyleConfig.MIN_CORNER_DP,
            KeyCustomStyleConfig.MAX_CORNER_DP,
        ),
        valueRange = KeyCustomStyleConfig.MIN_CORNER_DP..KeyCustomStyleConfig.MAX_CORNER_DP,
        steps = 23,
    ) { v ->
        KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(cornerRadiusDp = v) })
    }

    val scopePrefix = customStyle.geometryScope?.takeIf { it.isNotBlank() }?.let { "$it:" }
    val hasAnyScopeGeo = customStyle.geometry.keys.any { k ->
        if (scopePrefix == null) ':' !in k else k.startsWith(scopePrefix)
    }
    var confirmClearScopeGeo by remember { mutableStateOf(false) }
    if (confirmClearScopeGeo) {
        AlertDialog(
            onDismissRequest = { confirmClearScopeGeo = false },
            title = { Text("重置当前形态全部单键尺寸？") },
            text = { Text("将清除当前键盘形态下所有单键的宽窄、内缩与独立圆角，恢复默认排布。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearScopeGeo = false
                    val nextGeo = customStyle.geometry.filterKeys { k ->
                        if (scopePrefix == null) ':' in k else !k.startsWith(scopePrefix)
                    }
                    KeyCustomStyleStore.save(context, customStyle.copy(geometry = nextGeo))
                }) { Text("全部重置") }
            },
            dismissButton = { TextButton(onClick = { confirmClearScopeGeo = false }) { Text("取消") } },
        )
    }
    if ((geo != null && !geo.isEmpty) || hasAnyScopeGeo) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (geo != null && !geo.isEmpty) {
                TextButton(onClick = {
                    KeyCustomStyleStore.save(context, customStyle.clearGeometry(keyId))
                }) { Text("恢复此键默认") }
            } else Spacer(Modifier.width(1.dp))
            if (hasAnyScopeGeo) {
                TextButton(onClick = { confirmClearScopeGeo = true }) {
                    Text("重置全部单键尺寸")
                }
            }
        }
    }
}

/** 由「按键」设置区注入，允许单键皮肤页内直接切换浅色/深色预览与编辑状态。 */
internal val LocalStudioKeysDarkSetter = staticCompositionLocalOf<((Boolean) -> Unit)?> { null }

/** 预览键盘格式刷划选坐标表（与拆词划选同一套根坐标命中机制）。 */
private class BrushKeyBoundsRegistry {
    val bounds = mutableMapOf<String, Rect>()

    fun findKeyAtRoot(rootPos: Offset): String? =
        bounds.entries.firstOrNull { (_, r) -> r.contains(rootPos) }?.key
}

private val LocalBrushKeyRegistry = staticCompositionLocalOf<BrushKeyBoundsRegistry?> { null }
private val LocalBrushPaintedKeys = staticCompositionLocalOf<Set<String>> { emptySet() }

@Composable
internal fun Modifier.registerBrushKey(keyId: String?): Modifier {
    val registry = LocalBrushKeyRegistry.current
    if (registry == null || keyId.isNullOrBlank()) return this
    DisposableEffect(registry, keyId) {
        onDispose { registry.bounds.remove(keyId) }
    }
    return this.onGloballyPositioned { coords ->
        registry.bounds[keyId] = coords.boundsInRoot()
    }
}

@Composable
internal fun isBrushPaintedKey(keyId: String?): Boolean {
    if (keyId.isNullOrBlank()) return false
    val painted = LocalBrushPaintedKeys.current
    if (keyId in painted) return true
    val norm = CustomKeySoundManager.normalizeSoundKeyId(keyId)
    return norm in painted
}

/**
 * 预览键盘格式刷划选容器：
 * - 非格式刷状态零开销透传；
 * - 开启格式刷后支持手指按住划选多个按键（对齐拆词选定交互：起手在未刷键上则一路刷上，起手在已刷键上则一路取消恢复）；
 * - 普通短按仍交由按键自身的 clickable 触发点按切换（刷上 / 再次点击取消）。
 */
@Composable
private fun BrushDragSelectBox(
    active: Boolean,
    paintedKeys: Set<String>,
    onApplyKey: (keyId: String, paint: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val registry = remember { BrushKeyBoundsRegistry() }
    var containerRoot by remember { mutableStateOf(Offset.Zero) }
    val latestPainted by rememberUpdatedState(paintedKeys)
    val latestApply by rememberUpdatedState(onApplyKey)

    CompositionLocalProvider(
        LocalBrushKeyRegistry provides registry,
        LocalBrushPaintedKeys provides paintedKeys,
    ) {
        Box(
            modifier = modifier
                .onGloballyPositioned { containerRoot = it.positionInRoot() }
                .then(
                    if (active) {
                        Modifier.pointerInput(Unit) {
                            var dragPaintMode: Boolean? = null
                            val visitedInDrag = linkedSetOf<String>()
                            fun handleRootPos(rootPos: Offset) {
                                val hit = registry.findKeyAtRoot(rootPos) ?: return
                                if (hit in visitedInDrag) return
                                val mode = dragPaintMode ?: run {
                                    val norm = CustomKeySoundManager.normalizeSoundKeyId(hit)
                                    val already = hit in latestPainted || norm in latestPainted
                                    (!already).also { dragPaintMode = it }
                                }
                                visitedInDrag.add(hit)
                                latestApply(hit, mode)
                            }
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    dragPaintMode = null
                                    visitedInDrag.clear()
                                    handleRootPos(startOffset + containerRoot)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    handleRootPos(change.position + containerRoot)
                                },
                                onDragEnd = {
                                    dragPaintMode = null
                                    visitedInDrag.clear()
                                },
                                onDragCancel = {
                                    dragPaintMode = null
                                    visitedInDrag.clear()
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            content()
        }
    }
}

/**
 * 预览键盘格式刷容器（Cj :7510-7534）：皮肤格式刷与音效格式刷共用一套划选交互，任一开启都进入划选态。
 */
@Composable
internal fun StudioBrushKeyboardHost(
    unifiedHost: UnifiedKeyOverlayHost,
    skinBrush: KeySkinBrush?,
    soundBrush: KeySoundBrush?,
    onApplyKey: (keyId: String, paint: Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val active = skinBrush != null || soundBrush != null
    val paintedKeys = remember(skinBrush, soundBrush) {
        when {
            skinBrush != null -> skinBrush.paintedOriginals.keys
            soundBrush != null -> soundBrush.paintedOriginals.keys
            else -> emptySet()
        }
    }
    CompositionLocalProvider(LocalUnifiedKeyOverlayHost provides unifiedHost) {
        BrushDragSelectBox(
            active = active,
            paintedKeys = paintedKeys,
            onApplyKey = onApplyKey,
            content = content,
        )
    }
}

/** 音效格式刷的源：来自哪个键的哪一条单键音效，以及本次会话已刷按键的原音效（null 表示原本无单键音效）。（Cj :7548-7556） */
internal data class KeySoundBrush(
    val sourceKeyId: String,
    val sourceLabel: String,
    val entry: CustomKeySoundEntry,
    val paintedOriginals: Map<String, CustomKeySoundEntry?> = emptyMap(),
) {
    val paintedCount: Int get() = paintedOriginals.size
}

/** 将音效格式刷应用或取消到 [targetStyleId]（点击二次取消，划选批量刷上/取消）。（Cj :7608-7646） */
internal fun applyOrToggleSoundBrush(
    context: Context,
    targetStyleId: String,
    brush: KeySoundBrush,
    forcePaint: Boolean? = null,
): KeySoundBrush {
    val normTarget = CustomKeySoundManager.normalizeSoundKeyId(targetStyleId)
    if (normTarget.isBlank() || normTarget == brush.sourceKeyId) return brush
    val alreadyPainted = normTarget in brush.paintedOriginals
    val shouldPaint = forcePaint ?: !alreadyPainted
    if (shouldPaint == alreadyPainted) return brush

    return if (shouldPaint) {
        val original = CustomKeySoundManager.listKeySounds(context)[normTarget]
        val assigned = CustomKeySoundManager.assignExistingAudioToKeys(context, listOf(normTarget), brush.entry)
        if (assigned > 0) {
            brush.copy(paintedOriginals = brush.paintedOriginals + (normTarget to original))
        } else {
            brush
        }
    } else {
        val original = brush.paintedOriginals[normTarget]
        if (original != null) {
            CustomKeySoundManager.assignExistingAudioToKeys(context, listOf(normTarget), original)
        } else {
            CustomKeySoundManager.clearKeySound(context, normTarget)
        }
        brush.copy(paintedOriginals = brush.paintedOriginals - normTarget)
    }
}

@Composable
internal fun SoundFormatPainterBanner(
    brush: KeySoundBrush,
    onExit: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    "音效格式刷已开启：来自${brush.sourceLabel}（${brush.entry.displayName}）",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "点按或滑动连刷多个按键，再点已刷按键可取消（已刷 ${brush.paintedCount} 键）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                )
            }
            TextButton(onClick = onExit) { Text("退出") }
        }
    }
}

@Composable
private fun CustomKeyLabelField(
    fieldKey: String,
    label: String,
    placeholder: String,
    resetText: String,
    currentValue: String?,
    maxLength: Int,
    searchAnchor: String,
    onSave: (String) -> Unit,
) {
    var draft by remember(fieldKey, currentValue) { mutableStateOf(currentValue.orEmpty()) }
    key(fieldKey) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .settingsSearchAnchor(searchAnchor, bleed = 6.dp, bleedVertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(maxLength) },
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                placeholder = { Text(placeholder, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { onSave(draft) }) { Text("保存") }
        }
    }
    if (!currentValue.isNullOrEmpty()) {
        TextButton(onClick = {
            draft = ""
            onSave("")
        }) { Text(resetText) }
    }
}

@Composable
internal fun PerKeyCornerVisibilitySection(
    context: Context,
    keyId: String,
    customStyle: KeyCustomStyleConfig,
    globalUp: Boolean,
    globalDown: Boolean,
) {
    val upOverride = customStyle.rawUpCornerVisibility(keyId)
    val downOverride = customStyle.rawDownCornerVisibility(keyId)
    val options = listOf(null to "跟随全局", true to "显示", false to "隐藏")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "上方角标显示（当前全局：${if (globalUp) "显示" else "隐藏"}）",
            style = MaterialTheme.typography.labelLarge,
        )
        ScrollableRowWithHint {
            options.forEach { (value, label) ->
                SettingsChoiceChip(
                    selected = upOverride == value,
                    onClick = {
                        KeyCustomStyleStore.save(context, customStyle.withCornerVisibility(keyId, up = value))
                    },
                    label = { Text(label, maxLines = 1) },
                )
            }
        }
        Text(
            "下方角标显示（当前全局：${if (globalDown) "显示" else "隐藏"}）",
            style = MaterialTheme.typography.labelLarge,
        )
        ScrollableRowWithHint {
            options.forEach { (value, label) ->
                SettingsChoiceChip(
                    selected = downOverride == value,
                    onClick = {
                        KeyCustomStyleStore.save(context, customStyle.withCornerVisibility(keyId, down = value))
                    },
                    label = { Text(label, maxLines = 1) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PerKeySkinPanel(
    context: Context,
    keyId: String,
    label: String,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    activeBrush: KeySkinBrush? = null,
    englishMode: Boolean = false,
    hideFunctionKeyHints: Boolean = false,
    bulkLetterKeyIds: Collection<String> = KeyCustomStyleConfig.ALL_LETTER_IDS,
    onToggleBrush: ((KeySkinBrush?) -> Unit)? = null,
) {
    val skin = customStyle.rawSkinFor(keyId, isDark)
    val currentBg = skin?.bgColorArgb
    val currentAlpha = skin?.bgAlpha ?: 1.0f
    val currentImageAlpha = skin?.imageAlpha ?: customStyle.skinImages.keyImageAlpha
    val currentText = skin?.textColorArgb
    val currentImage = skin?.imageFile
    val currentImageCrop = skin?.imageCrop
    val unifiedOverlayActive = customStyle.isUnifiedKeyOverlayActive(isDark)
    val unifiedOverlayAllowSingle = unifiedOverlayActive && customStyle.skinImages.unifiedKeyOverlayAllowSingleKey
    val unifiedOverlayPaused = customStyle.isUnifiedOverlayPausedForSingleKey(isDark)
    val unifiedOverlaySwitchPending = customStyle.isUnifiedKeyOverlayEnabled && !unifiedOverlayActive
    val fgLabel = foregroundColorLabelForKey(keyId)
    var skinColorTarget by rememberSaveable { mutableIntStateOf(0) } // 0: 按键背景 1: 文字/图标色 2: 单键贴图
    val effectiveColorTarget = if (unifiedOverlayPaused) 1 else skinColorTarget
    val scope = rememberCoroutineScope()
    var editingBmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var editingAnimatedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var editingExistingFileName by remember { mutableStateOf<String?>(null) }
    var editingExistingIsAnimated by remember { mutableStateOf(false) }
    var editingInitialCrop by remember { mutableStateOf<com.kingzcheung.xime.settings.StudioImageCropTransform?>(null) }
    var savingImg by remember { mutableStateOf(false) }

    fun closeSingleKeyEditor() {
        editingBmp?.recycle()
        editingBmp = null
        editingAnimatedUri = null
        editingExistingFileName = null
        editingExistingIsAnimated = false
        editingInitialCrop = null
    }

    val singleKeyImagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val isAnimated = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinImageManager.detectAnimatedUri(context, uri) != null
            }
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinImageManager.decodePreviewBitmap(context, uri)
            }
            res.onSuccess { bmp ->
                editingBmp?.recycle()
                editingBmp = bmp
                editingAnimatedUri = if (isAnimated) uri else null
                editingExistingFileName = null
                editingExistingIsAnimated = false
                editingInitialCrop = null
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "读取图片失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchAdjustSingleKey(
        fileName: String,
        initial: com.kingzcheung.xime.settings.StudioImageCropTransform?,
    ) {
        scope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val file = com.kingzcheung.xime.settings.StudioSkinImageManager.resolveFile(context, fileName)
                    ?: return@withContext Result.failure<Pair<android.graphics.Bitmap, Boolean>>(IllegalStateException("贴图文件不存在"))
                val isAnim = com.kingzcheung.xime.settings.StudioSkinImageManager.detectAnimatedFile(file) != null
                com.kingzcheung.xime.settings.StudioSkinImageManager.decodePreviewBitmap(file).map { it to isAnim }
            }
            res.onSuccess { (bmp, isAnim) ->
                editingBmp?.recycle()
                editingBmp = bmp
                editingAnimatedUri = null
                editingExistingFileName = fileName
                editingExistingIsAnimated = isAnim
                editingInitialCrop = initial
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "读取贴图失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    val activeBmp = editingBmp
    if (activeBmp != null) {
        val cropTarget = when (keyId) {
            "space" -> SkinCropTarget.SPACE_KEY
            "enter" -> SkinCropTarget.ENTER_KEY
            else -> SkinCropTarget.SINGLE_KEY
        }
        val skinInputSettings = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
        val keyBodyMetrics = rememberStudioKeyBodyMetrics(context, skinInputSettings)
        val singleKeyAspectOverride = remember(keyId, keyBodyMetrics, customStyle, skinInputSettings) {
            val bottomRow = resolveStudioBottomRowWeights(
                bodyMetrics = keyBodyMetrics,
                bottomWeights = QwertyBottomRowWeights.Standard,
                customStyle = customStyle,
                inputSettings = skinInputSettings,
            )
            resolveStudioSingleKeyAspectRatio(
                keyId = keyId,
                bodyMetrics = keyBodyMetrics,
                bottomRow = bottomRow,
                customStyle = customStyle,
            )
        }
        val isAnim = editingAnimatedUri != null || editingExistingIsAnimated
        val animFile = remember(editingExistingFileName, editingExistingIsAnimated) {
            if (editingExistingIsAnimated) {
                editingExistingFileName?.let { com.kingzcheung.xime.settings.StudioSkinImageManager.resolveFile(context, it) }
            } else null
        }
        StudioSkinEditorDialog(
            target = cropTarget,
            sourceBitmap = activeBmp,
            isDarkPreview = isDark,
            saving = savingImg,
            isAnimated = isAnim,
            isReAdjust = editingExistingFileName != null,
            initialCrop = editingInitialCrop,
            animatedPreviewUri = editingAnimatedUri,
            animatedPreviewFile = animFile,
            aspectRatioOverride = singleKeyAspectOverride,
            onDismiss = { closeSingleKeyEditor() },
            onConfirm = { scale, panX, panY, _ ->
                val crop = com.kingzcheung.xime.settings.StudioImageCropTransform(scale, panX, panY).normalized()
                val reAdjustFile = editingExistingFileName
                val animUri = editingAnimatedUri
                if (reAdjustFile != null) {
                    KeyCustomStyleStore.save(
                        context,
                        customStyle.withSkin(keyId, isDark) { it.copy(imageCrop = crop) },
                    )
                    android.widget.Toast.makeText(context, "已更新「$label」取景位置", android.widget.Toast.LENGTH_SHORT).show()
                    closeSingleKeyEditor()
                    return@StudioSkinEditorDialog
                }
                savingImg = true
                scope.launch {
                    val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val isWideKey = keyId == "space" || keyId == "enter"
                        val bucket = if (isWideKey) {
                            com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY_WIDE
                        } else {
                            com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY
                        }
                        if (animUri != null) {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.importAnimatedImage(
                                context = context,
                                uri = animUri,
                                prefix = "key_${keyId}",
                                maxBytes = com.kingzcheung.xime.settings.StudioSkinImageManager.MAX_KEY_ANIMATED_BYTES,
                                bucket = bucket,
                            )
                        } else {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.saveUncroppedStaticImage(
                                context = context,
                                source = activeBmp,
                                maxSide = if (isWideKey) 960 else 720,
                                prefix = "key_${keyId}",
                                preserveTransparency = true,
                                bucket = bucket,
                            )
                        }
                    }
                    savingImg = false
                    saved.onSuccess { fileName ->
                        val next = customStyle.withSkin(keyId, isDark) {
                            it.copy(imageFile = fileName, imageCrop = crop)
                        }
                        KeyCustomStyleStore.save(context, next)
                        if (currentImage != null && currentImage != fileName) {
                            com.kingzcheung.xime.settings.StudioSkinPackageManager.deleteSkinImageIfUnused(context, next, currentImage)
                        }
                        val msg = if (animUri != null) "已设置「$label」动态贴图" else "已设置「$label」独立贴图"
                        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                        closeSingleKeyEditor()
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, err.message ?: "保存贴图失败", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }

    val setKeysDark = LocalStudioKeysDarkSetter.current
    if (!customStyle.shareLightDarkSkin && setKeysDark != null) {
        ScrollableRowWithHint {
            SettingsChoiceChip(
                selected = !isDark,
                onClick = { setKeysDark(false) },
                label = { Text("浅色皮肤") },
            )
            SettingsChoiceChip(
                selected = isDark,
                onClick = { setKeysDark(true) },
                label = { Text("深色皮肤") },
            )
        }
    }
    Text(
        if (customStyle.shareLightDarkSkin) {
            "当前编辑：「$label」独立皮肤（已开启全局「深浅色共用一套自定义皮肤」，此处修改对浅色与深色同时生效）"
        } else {
            "当前编辑：${if (isDark) "深色模式" else "浅色模式"}下的「$label」独立皮肤（未设置时跟随全局调色，设置后仅覆盖当前按键，浅深色分开保存）"
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.settingsSearchAnchor("单键皮肤", bleed = 6.dp, bleedVertical = 4.dp),
    )

    if (keyId == "space") {
        val currentSpaceLabel = if (englishMode) customStyle.customEnglishSpaceLabel else customStyle.customSpaceLabel
        var spaceLabelDraft by remember(englishMode, currentSpaceLabel) {
            mutableStateOf(currentSpaceLabel.orEmpty())
        }
        StudioSwitchRow(
            title = "显示空格小符号 (␣)",
            subtitle = "关闭后隐藏空格键上的横槽小符号；颜色与不透明度请在下方「图标/文字色」中调节",
            checked = customStyle.showSpaceIcon,
        ) { show ->
            KeyCustomStyleStore.save(context, customStyle.withSpaceStyle(showIcon = show))
        }
        key("space-label-$englishMode") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = spaceLabelDraft,
                    onValueChange = { spaceLabelDraft = it.take(48) },
                    label = {
                        Text(
                            if (englishMode) "自定义英文空格文字" else "自定义中文空格文字",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    placeholder = {
                        Text(
                            if (englishMode) "留空显示英文，输空格留空"
                            else "留空跟方案名，输空格留空",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = {
                    val updated = if (englishMode) {
                        customStyle.withSpaceStyle(englishLabel = spaceLabelDraft)
                    } else {
                        customStyle.withSpaceStyle(label = spaceLabelDraft)
                    }
                    KeyCustomStyleStore.save(context, updated)
                }) { Text("保存") }
            }
        }
        if (!currentSpaceLabel.isNullOrEmpty()) {
            TextButton(onClick = {
                spaceLabelDraft = ""
                val updated = if (englishMode) {
                    customStyle.withSpaceStyle(englishLabel = "")
                } else {
                    customStyle.withSpaceStyle(label = "")
                }
                KeyCustomStyleStore.save(context, updated)
            }) { Text(if (englishMode) "恢复英文默认文字" else "恢复中文默认方案名") }
        }
        if (hideFunctionKeyHints && currentSpaceLabel.isNullOrEmpty()) {
            Text(
                if (englishMode) "提示：当前已开启「功能键仅显示图标」，空格默认文字会被隐藏（仅切语言时短暂闪显）；可填写上方自定义文字或关闭该开关。"
                else "提示：当前已开启「功能键仅显示图标」，空格默认方案名会被隐藏（仅切语言时短暂闪显）；可填写上方自定义文字或关闭该开关。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    } else if (keyId == "delete") {
        var deleteLabelDraft by remember(customStyle.customDeleteLabel) {
            mutableStateOf(customStyle.customDeleteLabel.orEmpty())
        }
        StudioSwitchRow(
            title = "显示删除图标 (⌫)",
            subtitle = "关闭后隐藏删除键上的退格图标；颜色与不透明度请在下方「图标/文字色」中调节",
            checked = customStyle.showDeleteIcon,
        ) { show ->
            KeyCustomStyleStore.save(context, customStyle.withDeleteStyle(showIcon = show))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = deleteLabelDraft,
                onValueChange = { deleteLabelDraft = it.take(24) },
                label = {
                    Text(
                        "自定义删除键文字",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                placeholder = {
                    Text(
                        "留空显示「清空」，输空格留空",
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = {
                KeyCustomStyleStore.save(context, customStyle.withDeleteStyle(label = deleteLabelDraft))
            }) { Text("保存") }
        }
        if (!customStyle.customDeleteLabel.isNullOrEmpty()) {
            TextButton(onClick = {
                deleteLabelDraft = ""
                KeyCustomStyleStore.save(context, customStyle.withDeleteStyle(label = ""))
            }) { Text("恢复默认「清空」") }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    } else if (keyId == "symbol") {
        CustomKeyLabelField(
            fieldKey = "symbol-label",
            label = "自定义符号键文字",
            placeholder = "留空显示「!@#」，输空格留空",
            resetText = "恢复默认「!@#」",
            currentValue = customStyle.customSymbolLabel,
            maxLength = 12,
            searchAnchor = "自定义符号键文字",
            onSave = { value -> KeyCustomStyleStore.save(context, customStyle.withSymbolLabel(value)) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    } else if (keyId == "number") {
        CustomKeyLabelField(
            fieldKey = "number-label",
            label = "自定义数字键文字",
            placeholder = "留空显示「123」，输空格留空",
            resetText = "恢复默认「123」",
            currentValue = customStyle.customNumberLabel,
            maxLength = 12,
            searchAnchor = "自定义数字键文字",
            onSave = { value -> KeyCustomStyleStore.save(context, customStyle.withNumberLabel(value)) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }

    if (unifiedOverlayPaused) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "已开启「整图覆盖按键皮肤」",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    "单键背景色与单键贴图已暂时隐藏并暂停生效（原有设置会保留，关闭后即恢复）；可点击下方「允许单键叠加」在整图上单独定制个别按键。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            KeyCustomStyleStore.save(
                                context,
                                customStyle.withSkinImages { it.copy(unifiedKeyOverlayAllowSingleKey = true) },
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("允许单键叠加", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            KeyCustomStyleStore.save(
                                context,
                                customStyle.withSkinImages { it.copy(unifiedKeyOverlayEnabled = false) },
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("关闭整图覆盖", fontSize = 12.sp)
                    }
                }
            }
        }
    } else if (unifiedOverlayAllowSingle) {
        val hideUnified = skin?.hideUnifiedOverlay == true
        StudioSwitchRow(
            title = "此键隐藏全局整图",
            subtitle = "开启后仅显示此键自身背景色/单键贴图或透出底层背景；关闭时单键样式叠画在全局整图之上",
            checked = hideUnified,
        ) { hide ->
            KeyCustomStyleStore.save(context, customStyle.withSkin(keyId, isDark) { it.copy(hideUnifiedOverlay = hide) })
        }
    } else if (unifiedOverlaySwitchPending) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(
                "已开启「整图覆盖按键皮肤」，但当前${if (isDark) "深色" else "浅色"}模式尚未配置覆盖图，单键皮肤目前仍正常生效。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }

    val isMergedPair = keyId.length == 2 && keyId.all { it in 'a'..'z' || it == ';' }
    val leftLetterId = if (isMergedPair) keyId[0].toString() else null
    val rightLetterId = if (isMergedPair) keyId[1].toString() else null
    val leftLetterText = leftLetterId?.let { customStyle.rawSkinFor(it, isDark)?.textColorArgb }
    val rightLetterText = rightLetterId?.let { customStyle.rawSkinFor(it, isDark)?.textColorArgb }
    val hasAnyTextOverride = currentText != null || leftLetterText != null || rightLetterText != null

    if (!unifiedOverlayPaused) {
        ScrollableRowWithHint {
            SettingsChoiceChip(
                selected = effectiveColorTarget == 0,
                onClick = { skinColorTarget = 0 },
                label = { Text("按键背景色" + if (currentBg != null || skin?.bgAlpha != null) " *" else "") },
            )
            SettingsChoiceChip(
                selected = effectiveColorTarget == 1,
                onClick = { skinColorTarget = 1 },
                label = { Text(fgLabel + if (hasAnyTextOverride) " *" else "") },
            )
            SettingsChoiceChip(
                selected = effectiveColorTarget == 2,
                onClick = { skinColorTarget = 2 },
                label = { Text("单键贴图" + if (currentImage != null) " *" else "") },
            )
        }
    }

    if (effectiveColorTarget == 2) {
        val singleKeyAnimated = com.kingzcheung.xime.settings.rememberIsAnimatedSkinFile(currentImage)
        SkinImageSlotRow(
            title = "「$label」独立图片贴图",
            subtitle = when {
                currentImage == null -> "未设置（点击选图）"
                singleKeyAnimated -> "已设置动态贴图（可随时调位置）"
                else -> "已设置单键贴图（可随时调位置）"
            },
            fileName = currentImage,
            onAdjustCrop = if (currentImage != null) {
                { launchAdjustSingleKey(currentImage, currentImageCrop) }
            } else null,
            onImport = {
                singleKeyImagePicker.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            },
            onClear = {
                val oldFile = currentImage
                val next = customStyle.withSkin(keyId, isDark) { it.copy(imageFile = null, imageCrop = null) }
                KeyCustomStyleStore.save(context, next)
                com.kingzcheung.xime.settings.StudioSkinPackageManager.deleteSkinImageIfUnused(context, next, oldFile)
            },
        )
        StudioSliderRow(
            title = "单键贴图不透明度",
            valueLabel = "${(currentImageAlpha * 100f).roundToInt()}%",
            value = currentImageAlpha.coerceIn(0.1f, 1f),
            valueRange = 0.1f..1f,
            steps = 17,
        ) { v ->
            KeyCustomStyleStore.save(context, customStyle.withSkin(keyId, isDark) { it.copy(imageAlpha = v) })
        }
    } else if (effectiveColorTarget == 0) {
        val activeThemeId = SettingsPreferences.getKeyboardTheme(context)
        val activeScheme = remember(activeThemeId) { KeyboardThemes.getThemeById(activeThemeId) }
        val combinedBgArgb = currentBg?.let { rgb ->
            val a = (currentAlpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
            (a shl 24) or (rgb and 0x00FFFFFF)
        }
        val inheritedBg = customStyle.inheritedBgArgb(keyId, isDark)
        val defaultBgArgb = inheritedBg ?: themeFallbackArgbForKey(activeScheme, keyId, isDark, isText = false)
        val bgFallbackLabel = if (inheritedBg != null) {
            "当前继承外观配色（${formatArgbHex(inheritedBg, true)}）"
        } else {
            "当前跟随主题默认"
        }
        key(keyId, isDark) {
            StudioHsvaColorPicker(
                title = "「$label」背景色与不透明度",
                currentArgb = combinedBgArgb,
                fallbackArgb = defaultBgArgb,
                includeAlpha = true,
                fallbackLabel = bgFallbackLabel,
                onColorChange = { argb ->
                    val a = ((argb ushr 24) and 0xFF) / 255f
                    val opaqueRgb = (0xFF shl 24) or (argb and 0x00FFFFFF)
                    KeyCustomStyleStore.save(
                        context,
                        customStyle.withSkin(keyId, isDark) { it.copy(bgColorArgb = opaqueRgb, bgAlpha = a) },
                    )
                },
                onReset = {
                    KeyCustomStyleStore.save(
                        context,
                        customStyle.withSkin(keyId, isDark) { it.copy(bgColorArgb = null, bgAlpha = null) },
                    )
                },
            )
        }
    } else {
        val activeThemeId = SettingsPreferences.getKeyboardTheme(context)
        val activeScheme = remember(activeThemeId) { KeyboardThemes.getThemeById(activeThemeId) }
        val inheritedText = customStyle.inheritedTextArgb(keyId, isDark)
        val defaultTextArgb = inheritedText ?: themeFallbackArgbForKey(activeScheme, keyId, isDark, isText = true)
        val textFallbackLabel = if (inheritedText != null) {
            "当前继承外观配色（${formatArgbHex(inheritedText, true)}）"
        } else {
            "当前跟随主题默认"
        }
        if (com.kingzcheung.xime.ui.keyboard.AppFonts.keyFontIsColor && !customStyle.activeTypography().overrideColorFont) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "当前按键字体为彩色字体，默认保留字体原色；如需用单键自定义颜色强行染色，请开启「彩色字体颜色覆盖」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    OutlinedButton(
                        onClick = {
                            KeyCustomStyleStore.save(
                                context,
                                customStyle.withTypography { it.copy(overrideColorFont = true) },
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) { Text("开启彩色字体颜色覆盖", fontSize = 12.sp) }
                }
            }
        }
        if (isMergedPair && leftLetterId != null && rightLetterId != null) {
            var mergedTextPart by rememberSaveable(keyId) {
                mutableIntStateOf(if (currentText == null && (leftLetterText != null || rightLetterText != null)) 1 else 0)
            }
            val leftChar = keyId[0].uppercaseChar()
            val rightChar = keyId[1].uppercaseChar()
            Text(
                "合并键支持字母双色与透明度：分别设置「$leftChar」与「$rightChar」的颜色即可左右异色（设置左右单色时自动清除整键单色覆盖）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ScrollableRowWithHint {
                SettingsChoiceChip(
                    selected = mergedTextPart == 0,
                    onClick = { mergedTextPart = 0 },
                    label = { Text("整键同色" + if (currentText != null) " *" else "") },
                )
                SettingsChoiceChip(
                    selected = mergedTextPart == 1,
                    onClick = { mergedTextPart = 1 },
                    label = { Text("左字母 $leftChar" + if (leftLetterText != null) " *" else "") },
                )
                SettingsChoiceChip(
                    selected = mergedTextPart == 2,
                    onClick = { mergedTextPart = 2 },
                    label = { Text("右字母 $rightChar" + if (rightLetterText != null) " *" else "") },
                )
            }
            val targetId = when (mergedTextPart) {
                1 -> leftLetterId
                2 -> rightLetterId
                else -> keyId
            }
            val targetTitle = when (mergedTextPart) {
                1 -> "左字母「$leftChar」文字色与不透明度"
                2 -> "右字母「$rightChar」文字色与不透明度"
                else -> "「$label」整键$fgLabel（支持透明度，恢复默认即启用左右双色/高对比）"
            }
            val targetArgb = when (mergedTextPart) {
                1 -> leftLetterText
                2 -> rightLetterText
                else -> currentText
            }
            key(keyId, targetId, isDark) {
                StudioHsvaColorPicker(
                    title = targetTitle,
                    currentArgb = targetArgb,
                    fallbackArgb = defaultTextArgb,
                    includeAlpha = true,
                    fallbackLabel = textFallbackLabel,
                    onColorChange = { argb ->
                        val updated = if (mergedTextPart == 0) {
                            customStyle.withSkin(keyId, isDark) { it.copy(textColorArgb = argb) }
                        } else {
                            customStyle
                                .withSkin(keyId, isDark) { it.copy(textColorArgb = null) }
                                .withSkin(targetId, isDark) { it.copy(textColorArgb = argb) }
                        }
                        KeyCustomStyleStore.save(context, updated)
                    },
                    onReset = {
                        KeyCustomStyleStore.save(
                            context,
                            customStyle.withSkin(targetId, isDark) { it.copy(textColorArgb = null) },
                        )
                    },
                )
            }
        } else {
            key(keyId, isDark) {
                StudioHsvaColorPicker(
                    title = "「$label」$fgLabel（支持透明度，恢复默认即自动高对比）",
                    currentArgb = currentText,
                    fallbackArgb = defaultTextArgb,
                    includeAlpha = true,
                    fallbackLabel = textFallbackLabel,
                    onColorChange = { argb ->
                        KeyCustomStyleStore.save(
                            context,
                            customStyle.withSkin(keyId, isDark) { it.copy(textColorArgb = argb) },
                        )
                    },
                    onReset = {
                        KeyCustomStyleStore.save(
                            context,
                            customStyle.withSkin(keyId, isDark) { it.copy(textColorArgb = null) },
                        )
                    },
                )
            }
        }
    }

    // 格式刷与恢复此键统一放在色码调节下方
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    val brushEnabled = if (unifiedOverlayPaused) currentText != null else (skin != null && !skin.isEmpty)

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (onToggleBrush != null) {
            val isBrushingThis = activeBrush != null && activeBrush.sourceKeyId == keyId && activeBrush.isDark == isDark
            if (isBrushingThis) {
                Button(onClick = { onToggleBrush(null) }) {
                    Text("退出格式刷（已刷 ${activeBrush!!.paintedCount} 键）")
                }
            } else {
                Button(
                    enabled = brushEnabled,
                    onClick = {
                        if (unifiedOverlayPaused && currentText != null) {
                            onToggleBrush(
                                KeySkinBrush(
                                    sourceKeyId = keyId,
                                    sourceLabel = label,
                                    skin = com.kingzcheung.xime.settings.KeySkinOverride(textColorArgb = currentText),
                                    isDark = isDark,
                                    textOnly = true,
                                ),
                            )
                        } else if (!unifiedOverlayPaused && skin != null && !skin.isEmpty) {
                            onToggleBrush(KeySkinBrush(keyId, label, skin, isDark, textOnly = false))
                        }
                    },
                ) {
                    Text(if (unifiedOverlayPaused) "格式刷（点选/滑选复制文字色）" else "格式刷（点选/滑选复制）")
                }
            }
        }
        val canResetKeySkin = brushEnabled || (isMergedPair && (leftLetterText != null || rightLetterText != null))
        if (canResetKeySkin) {
            TextButton(onClick = {
                if (unifiedOverlayPaused) {
                    var next = customStyle.withSkin(keyId, isDark) { it.copy(textColorArgb = null) }
                    if (leftLetterId != null) next = next.withSkin(leftLetterId, isDark) { it.copy(textColorArgb = null) }
                    if (rightLetterId != null) next = next.withSkin(rightLetterId, isDark) { it.copy(textColorArgb = null) }
                    KeyCustomStyleStore.save(context, next)
                } else {
                    var next = customStyle.applySkinToKeys(listOf(keyId), isDark, null)
                    if (leftLetterId != null) next = next.withSkin(leftLetterId, isDark) { it.copy(textColorArgb = null) }
                    if (rightLetterId != null) next = next.withSkin(rightLetterId, isDark) { it.copy(textColorArgb = null) }
                    KeyCustomStyleStore.save(context, next)
                }
            }) { Text(if (unifiedOverlayPaused) "恢复此键$fgLabel" else "恢复此键皮肤") }
        }
    }

    val allCurrentSkins = customStyle.skinsFor(isDark)
    var confirmClearAllSkins by remember { mutableStateOf(false) }
    if (confirmClearAllSkins) {
        AlertDialog(
            onDismissRequest = { confirmClearAllSkins = false },
            title = {
                Text(
                    if (customStyle.shareLightDarkSkin) "清空全部共用单键皮肤？"
                    else "清空当前${if (isDark) "深色" else "浅色"}全部单键皮肤？",
                )
            },
            text = { Text("将清除全部单键自定义颜色、透明度与单键贴图，恢复为全局主题样式。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAllSkins = false
                    KeyCustomStyleStore.save(context, customStyle.clearAllSkins(isDark))
                }) { Text("清空全部") }
            },
            dismissButton = { TextButton(onClick = { confirmClearAllSkins = false }) { Text("取消") } },
        )
    }
    if (allCurrentSkins.isNotEmpty() && !unifiedOverlayPaused) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = { confirmClearAllSkins = true }) {
                Text(
                    if (customStyle.shareLightDarkSkin) "清空全部单键皮肤（${allCurrentSkins.size} 键）"
                    else "清空全部${if (isDark) "深色" else "浅色"}单键皮肤（${allCurrentSkins.size} 键）",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

/** 把全局音色切到「自定义音效」；已处于自定义时返回 false。（Cj :8449-8456） */
private fun ensureCustomSoundStyleEnabled(context: Context): Boolean {
    val prefs = SettingsPreferences.getPrefsPublic(context)
    val key = com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE
    val current = com.kingzcheung.xime.service.FeedbackManager.resolveKeySoundStyle(prefs.getString(key, null), hardware = false)
    if (current == CustomKeySoundManager.STYLE_CUSTOM) return false
    prefs.edit().putString(key, CustomKeySoundManager.STYLE_CUSTOM).apply()
    return true
}

/** 单键音效面板：当前键的单键独立音效（导入/更换/试听、复用方案内已有音频、音效格式刷、清除）。（Cj :8458-8713） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PerKeySoundPanel(
    context: Context,
    keyId: String,
    label: String,
    activeBrush: KeySoundBrush? = null,
    onToggleBrush: ((KeySoundBrush?) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val normKeyId = remember(keyId) { CustomKeySoundManager.normalizeSoundKeyId(keyId) }
    var soundRev by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
            if (k == CustomKeySoundManager.KEY_CUSTOM_SOUND_REVISION ||
                k == com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE
            ) {
                soundRev++
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val activePack = remember(soundRev) { CustomKeySoundManager.activePack(context) }
    val allKeySounds = activePack?.keySounds.orEmpty()
    val legacySlotEntry = remember(soundRev, normKeyId) {
        CustomKeySoundSlot.fromKey(normKeyId)
            ?.takeIf { it != CustomKeySoundSlot.STANDARD }
            ?.let { slot -> activePack?.slots?.get(slot) }
            ?.let { info ->
                CustomKeySoundEntry(
                    fileName = info.fileName,
                    displayName = info.displayName,
                    sizeBytes = info.sizeBytes,
                    durationMs = info.durationMs,
                )
            }
    }
    val currentEntry = allKeySounds[normKeyId] ?: legacySlotEntry
    val isCustomStyleActive = remember(soundRev) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        com.kingzcheung.xime.service.FeedbackManager.resolveKeySoundStyle(
            prefs.getString(com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE, null),
            hardware = false,
        ) == CustomKeySoundManager.STYLE_CUSTOM
    }
    val uniquePackAudios = remember(soundRev) {
        CustomKeySoundManager.listUniqueAudioEntriesInActivePack(context)
    }
    var busy by remember { mutableStateOf(false) }

    val audioPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch(Dispatchers.IO) {
            val res = runCatching {
                CustomKeySoundManager.importKeySoundFromUri(context, normKeyId, uri)
            }
            withContext(Dispatchers.Main) {
                busy = false
                res.onSuccess { entry ->
                    val switched = ensureCustomSoundStyleEnabled(context)
                    soundRev++
                    val suffix = if (switched) "（已自动切换至自定义音效）" else ""
                    android.widget.Toast.makeText(context, "已为「$label」设置单键音效：${entry.displayName}$suffix", android.widget.Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    android.widget.Toast.makeText(context, err.message ?: "导入单键音效失败", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Text(
        text = buildString {
            append("当前编辑「$label」独立按键音")
            if (activePack != null) append("（所属方案：${activePack.name}）")
            append("。单键音效仅在全局音色为「自定义音效」时生效，切回内置音色时自动暂停；未设置的按键沿用默认通用按键音。")
            if (normKeyId == "enter") append("剪贴板点击上屏也会同步使用此处设置的回车音效。")
            // 符号格（`_symbol_cell`）与 `!@#` 符号键归一到同一个 `symbol` 角色，面板上说明一下共用关系。
            if (normKeyId == "symbol") append("符号格整体与「!@#」符号键共用这份符号音效，未单独设置音效的标点、符号键也沿用它。")
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.settingsSearchAnchor("单键音效", bleed = 6.dp, bleedVertical = 4.dp),
    )
    if (!isCustomStyleActive) {
        Text(
            text = "当前全局音色为内置音色，单键音效暂未启用；导入或选择音频时将自动切至「自定义音效」。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (currentEntry != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = currentEntry?.displayName ?: "未单独设置（跟随全局按键音色）",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (currentEntry != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (currentEntry != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (currentEntry != null) {
                    val kb = ((currentEntry.sizeBytes + 1023L) / 1024L).coerceAtLeast(1L)
                    val dur = currentEntry.durationMs?.let { " / ${it}ms" }.orEmpty()
                    Text(
                        text = "${kb}KB$dur",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "支持 WAV / OGG / MP3 / M4A，单文件 ≤ 1 MB，时长 ≤ 3 秒",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (currentEntry != null) {
                    TextButton(
                        enabled = !busy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        onClick = {
                            previewCustomSoundFile(
                                context,
                                CustomKeySoundManager.resolveAudioFile(context, currentEntry.fileName),
                            )
                        },
                    ) { Text("试听", fontSize = 12.sp) }
                }
                OutlinedButton(
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    onClick = {
                        audioPicker.launch(CustomKeySoundManager.SUPPORTED_MIME_TYPES)
                    },
                ) { Text(if (currentEntry != null) "更换音频" else "导入音频", fontSize = 12.sp) }
            }
        }
    }

    if (uniquePackAudios.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "快速复用当前方案已有音频（零额外内存）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                uniquePackAudios.forEach { audio ->
                    val isSelected = currentEntry?.fileName == audio.fileName
                    SettingsChoiceChip(
                        selected = isSelected,
                        onClick = {
                            CustomKeySoundManager.assignExistingAudioToKeys(context, listOf(normKeyId), audio)
                            ensureCustomSoundStyleEnabled(context)
                            soundRev++
                            previewCustomSoundFile(
                                context,
                                CustomKeySoundManager.resolveAudioFile(context, audio.fileName),
                            )
                        },
                        label = {
                            Text(
                                audio.displayName.substringBeforeLast('.').take(16),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (onToggleBrush != null) {
            val isBrushingThis = activeBrush != null && activeBrush.sourceKeyId == normKeyId
            if (isBrushingThis) {
                Button(onClick = { onToggleBrush(null) }) {
                    Text("退出音效格式刷（已刷 ${activeBrush!!.paintedCount} 键）")
                }
            } else {
                Button(
                    enabled = currentEntry != null,
                    onClick = {
                        if (currentEntry != null) {
                            ensureCustomSoundStyleEnabled(context)
                            onToggleBrush(KeySoundBrush(normKeyId, label, currentEntry))
                        }
                    },
                ) { Text("格式刷（点选/滑选复制音效）") }
            }
        }
        if (currentEntry != null) {
            TextButton(
                enabled = !busy,
                onClick = {
                    CustomKeySoundManager.clearKeySound(context, normKeyId)
                    soundRev++
                },
            ) { Text("清除此键音效") }
        }
    }

    var confirmClearAllSounds by remember { mutableStateOf(false) }
    if (confirmClearAllSounds) {
        AlertDialog(
            onDismissRequest = { confirmClearAllSounds = false },
            title = { Text("清空当前方案全部单键音效？") },
            text = { Text("将清除所有单键独立音效设置，保留方案本身与默认通用按键音。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAllSounds = false
                    CustomKeySoundManager.clearAllKeySounds(context)
                    onToggleBrush?.invoke(null)
                    soundRev++
                }) { Text("清空全部") }
            },
            dismissButton = { TextButton(onClick = { confirmClearAllSounds = false }) { Text("取消") } },
        )
    }
    if (allKeySounds.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = { confirmClearAllSounds = true }) {
                Text("清空全部单键音效（${allKeySounds.size} 键）", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** 空格键面板（Cj :5865-5898，Cf 版只留「去功能标签」入口）。 */
@Composable
internal fun SpaceKeyPanel(context: Context, inputSettings: KeyboardInputPreferences) {
    val jump = LocalSettingsJump.current
    val active = inputSettings.effectiveSpaceHold
    val holdSummary = if (active == SpaceHoldAction.REPEAT) {
        "长按：${active.label}"
    } else {
        "长按：${active.label}（${"%.1f".format(inputSettings.cursorHoldSeconds)} 秒）"
    }
    StudioJumpLinkRow(
        title = "空格键长按与手势行为",
        subtitle = "当前：$holdSummary；前往本页「功能」标签调整",
        onClick = { jump?.invoke(keyboardFunctionTabEntry("长按空格")) },
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    KeyCtrlActionPicker(
        keyId = "space",
        keyTitle = "空格键",
        inputSettings = inputSettings,
        context = context,
    )
}
/** 删除键面板（Cj :5900-6017，Cf 版只留行为摘要入口）。 */
@Composable
internal fun DeleteKeyPanel(context: Context, tick: Int, inputSettings: KeyboardInputPreferences) {
    val jump = LocalSettingsJump.current
    val skipAssoc = remember(tick) { SettingsPreferences.isDeleteSkipsAssociation(context) }
    val summary = buildList {
        if (inputSettings.swipeDistanceDelete) add("横滑连删已开")
        if (skipAssoc) add("退格直接删字")
        add("清空距离 ${inputSettings.clearSwipePercent.roundToInt()}%")
    }.joinToString(" / ")
    StudioJumpLinkRow(
        title = "删除键其他行为",
        subtitle = "当前：$summary；前往本页「功能」标签调整",
        onClick = { jump?.invoke(keyboardFunctionTabEntry("删除键左右滑动连删")) },
    )
    // Cj 的删除键上下滑动作可选表（DeleteSwipeAction / deleteSwipeTop / deleteSwipeBottom /
    // effectiveDeleteSwipeTop / effectiveDeleteSwipeBottom）Cf 偏好层没有，清空与撤回只由「反转上下滑方向」对调。
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    KeyCtrlActionPicker(
        keyId = "delete",
        keyTitle = "删除键",
        inputSettings = inputSettings,
        context = context,
    )
}
/** Shift 键面板（Cj :6019-6040）。 */
@Composable
internal fun ShiftKeyPanel(context: Context, inputSettings: KeyboardInputPreferences) {
    val jump = LocalSettingsJump.current
    val summary = buildList {
        if (inputSettings.shiftTapLocks) add("点按锁定大写")
        if (inputSettings.shiftSyllableSplit) add("充当分词键")
        if (inputSettings.doublePinyinSemicolonOnShift) add("双拼分号放 Shift")
    }.joinToString(" / ").ifEmpty { "默认大小写切换" }
    StudioJumpLinkRow(
        title = "Shift 锁定与分词行为",
        subtitle = "当前：$summary；前往本页「功能」标签调整",
        onClick = { jump?.invoke(keyboardFunctionTabEntry("点按 Shift 锁定大写")) },
    )
}
/** 符号键 / 数字键面板（Cj :6102-6170）。 */
@Composable
internal fun SymbolKeyPanel(
    context: Context,
    inputSettings: KeyboardInputPreferences,
    keyId: String,
    customStyle: KeyCustomStyleConfig,
) {
    val isSymbolKey = keyId == "symbol"
    val keyLabel = if (isSymbolKey) "!@# 符号" else "123 数字"
    HideKeySwitchRow(
        context = context,
        keyId = keyId,
        label = keyLabel,
        customStyle = customStyle,
    )
    // Cj 的「按住此键当 Ctrl 快捷键」（symbolKeyCtrlEnabled / numberKeyCtrlEnabled / symbolKeyHoldSeconds）
    // Cf 用现有的 !@#/123 长按当 Ctrl 机制，不另设开关。
    if (!isSymbolKey) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        // Cj 这里读 numberKeyboardSwapSymbolReturn；Cf 同一件事的偏好是 swapModeKeys（数字键盘左下角 !@# 与返回互换）。
        StudioSwitchRow(
            title = "数字键盘返回键与 123 同位",
            subtitle = "开启后切入数字键盘时左下角依次为「!@#」「返回」，再点同位即可切回主键盘",
            checked = inputSettings.swapModeKeys,
        ) { enabled ->
            updateInputPreferences(context) { it.copy(layout = it.layout.copy(swapModeKeys = enabled)) }
        }
    }
    if (!isSymbolKey && customStyle.isKeyHidden("symbol")) {
        Text(
            text = "当前已隐藏 !@# 符号键：长按 123 不拖动可打开符号面板。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
/** 语言键面板（Cj :6199-6223；Cf 没有 languageKeyOnLeft，Cj 的「语言键位置」两选一不搬）。 */
@Composable
internal fun LanguageKeyPanel(
    context: Context,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
) {
    val jump = LocalSettingsJump.current
    HideKeySwitchRow(context, "language", "语言键", customStyle)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    StudioJumpLinkRow(
        title = "长按语言键行为与触发时长",
        subtitle = "当前：长按 ${"%.2f".format(inputSettings.languageMenuHoldSeconds)} 秒${if (inputSettings.languageKeyImePicker) "切系统输入法" else "开语言列表"}；前往本页「功能」标签调整",
        onClick = { jump?.invoke(keyboardFunctionTabEntry("长按语言键切系统输入法")) },
    )
}
/** 回车键面板（Cj :6225-6326；Cf 没有回车键上下滑动作 EnterSwipeAction，只保留发送/换行入口）。 */
@Composable
internal fun EnterKeyPanel(context: Context, tick: Int, inputSettings: KeyboardInputPreferences) {
    val jump = LocalSettingsJump.current
    val enterSends = remember(tick) { SettingsPreferences.isEnterSendsEnabled(context) }
    StudioJumpLinkRow(
        title = "回车键发送与换行行为",
        subtitle = if (enterSends) "当前：点按直接发送，长按换行；前往本页「功能」标签调整" else "当前：默认换行；前往本页「功能」标签调整",
        onClick = { jump?.invoke(keyboardFunctionTabEntry("回车直接发送消息")) },
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    KeyCtrlActionPicker(
        keyId = "enter",
        keyTitle = "回车键",
        inputSettings = inputSettings,
        context = context,
    )
}
/**
 * 数字行预览（Cj :6668-6745 的 Cf 版）：按槽位配置显示解析后的点按标签、图标（与真键盘同一规则），
 * 以及打开「显示此键角标」时的上下角标；键列表本身由按键编辑器（SideSymbolTarget.NUMBER_ROW）维护。
 */
@Composable
internal fun StudioNumberRowPreview(
    keys: List<String>,
    slotConfigs: List<com.kingzcheung.xime.settings.NumberRowSlotConfig>,
    selectedIndex: Int?,
    shortcutActionShowIcons: Boolean,
    cornerHintOpacity: Float,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    onKeyClick: (index: Int, styleId: String, label: String) -> Unit,
) {
    val aligned = NumberRowBindings.alignConfigs(keys.size, slotConfigs)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        keys.forEachIndexed { idx, slotText ->
            val cfg = aligned[idx]
            val styleId = KeyCustomStyleConfig.numberRowKeyId(idx, slotText)
            val tapAction = NumberRowBindings.resolvedTapAction(slotText, cfg)
            val displayLabel = NumberRowBindings.resolvedTapDisplayLabel(slotText, cfg)
            val hasCustomLabel = !cfg.tapLabel.isNullOrBlank()
            val allowIcon = shortcutActionShowIcons && !hasCustomLabel
            val centerVectorIcon = when (tapAction) {
                is NumberRowAction.KeyAction -> if (allowIcon) ShortcutActionIcons.keyActionIcon(tapAction.actionId) else null
                is NumberRowAction.ToolbarAction -> if (allowIcon) ShortcutActionIcons.toolbarActionIcon(tapAction.buttonId) else null
                else -> null
            }
            val appBmp = rememberAppIconBitmap(
                (tapAction as? NumberRowAction.LaunchApp)?.packageName?.takeIf { !hasCustomLabel },
            )
            val pluginBmp = rememberPluginToolbarIconBitmap(
                (tapAction as? NumberRowAction.ToolbarAction)?.buttonId?.takeIf { allowIcon && centerVectorIcon == null },
            )
            val centerBitmapIcon = when (tapAction) {
                is NumberRowAction.LaunchApp -> appBmp
                is NumberRowAction.ToolbarAction -> pluginBmp
                else -> null
            }
            val upHint = NumberRowBindings.resolvedUpSymbol(slotText, cfg)
                .takeIf { cfg.showCornerHints && it.isNotEmpty() }
            val downHint = NumberRowBindings.resolvedDownSymbol(slotText, cfg)
                .takeIf { cfg.showCornerHints && it.isNotEmpty() }
            StudioKeyCap(
                label = displayLabel.ifEmpty { "·" },
                weight = 1f * customStyle.widthScaleFor(styleId),
                selected = selectedIndex == idx,
                special = false,
                heightDp = 38,
                customStyle = customStyle,
                styleKeyId = styleId,
                isDark = isDark,
                upHint = upHint,
                downHint = downHint,
                cornerHintOpacity = cornerHintOpacity,
                centerVectorIcon = centerVectorIcon,
                centerBitmapIcon = centerBitmapIcon,
            ) { onKeyClick(idx, styleId, displayLabel) }
        }
    }
}
/** 26 键 / 14 键 / 自定义布局共用的底排真实比例预览（Cj :6961-7093；去掉语言键左右位）。 */
@Composable
internal fun StudioPreviewBottomRow(
    bottom: StudioBottomRowWeights,
    rowHeightDp: Int,
    spacingDp: Int,
    activeFn: KeyFunctionTarget?,
    customStyle: KeyCustomStyleConfig,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
    english: Boolean,
    bottomPunctOverrides: Map<String, String> = emptyMap(),
    showUpHints: Boolean,
    showDownHints: Boolean,
    onSelectFn: (keyId: String, target: KeyFunctionTarget) -> Unit,
) {
    val (defComma, defPeriod) = remember(english) {
        spacePunctuationKeys(true, true, fullWidth = true, english = english)
    }
    val commaTap = bottomPunctOverrides["tap.${QwertySwipeSymbols.COMMA_KEY}"]?.ifEmpty { null } ?: defComma?.primary
    val commaUpHint = (bottomPunctOverrides["up.${QwertySwipeSymbols.COMMA_KEY}"] ?: defComma?.alternate.orEmpty())
        .takeIf { showUpHints && it.isNotEmpty() }
    val commaDownHint = bottomPunctOverrides["down.${QwertySwipeSymbols.COMMA_KEY}"].orEmpty()
        .takeIf { showDownHints && it.isNotEmpty() }
    val periodTap = bottomPunctOverrides["tap.${QwertySwipeSymbols.PERIOD_KEY}"]?.ifEmpty { null } ?: defPeriod?.primary
    val periodUpHint = (bottomPunctOverrides["up.${QwertySwipeSymbols.PERIOD_KEY}"] ?: defPeriod?.alternate.orEmpty())
        .takeIf { showUpHints && it.isNotEmpty() }
    val periodDownHint = bottomPunctOverrides["down.${QwertySwipeSymbols.PERIOD_KEY}"].orEmpty()
        .takeIf { showDownHints && it.isNotEmpty() }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacingDp.dp)) {
        if (bottom.symbolVisible && bottom.symbol > 0f) {
            StudioKeyCap(
                label = customStyle.resolvedSymbolLabel(),
                weight = bottom.symbol,
                selected = activeFn == KeyFunctionTarget.SYMBOL,
                special = true,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "symbol",
                isDark = isDark,
            ) { onSelectFn("symbol", KeyFunctionTarget.SYMBOL) }
        }
        if (bottom.numberVisible && bottom.number > 0f) {
            StudioKeyCap(
                label = customStyle.resolvedNumberLabel(),
                weight = bottom.number,
                selected = activeFn == KeyFunctionTarget.NUMBER,
                special = true,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "number",
                isDark = isDark,
            ) { onSelectFn("number", KeyFunctionTarget.NUMBER) }
        }
        if (bottom.commaVisible && bottom.comma > 0f && defComma != null) {
            StudioKeyCap(
                label = commaTap.orEmpty(),
                weight = bottom.comma,
                selected = activeFn == KeyFunctionTarget.COMMA,
                special = false,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "comma",
                isDark = isDark,
                upHint = commaUpHint?.takeIf { customStyle.resolveUpCornerVisible("comma", showUpHints) },
                downHint = commaDownHint?.takeIf { customStyle.resolveDownCornerVisible("comma", showDownHints) },
                cornerHintOpacity = inputSettings.cornerHintOpacity,
            ) { onSelectFn("comma", KeyFunctionTarget.COMMA) }
        }
        StudioKeyCap(
            label = if (english) {
                customStyle.customEnglishSpaceLabel?.takeIf { it.isNotEmpty() } ?: "English"
            } else {
                customStyle.customSpaceLabel?.takeIf { it.isNotEmpty() } ?: "空格"
            },
            weight = bottom.space,
            selected = activeFn == KeyFunctionTarget.SPACE,
            special = false,
            heightDp = rowHeightDp,
            customStyle = customStyle,
            styleKeyId = "space",
            isDark = isDark,
        ) { onSelectFn("space", KeyFunctionTarget.SPACE) }
        if (bottom.periodVisible && bottom.period > 0f && defPeriod != null) {
            StudioKeyCap(
                label = periodTap.orEmpty(),
                weight = bottom.period,
                selected = activeFn == KeyFunctionTarget.PERIOD,
                special = false,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "period",
                isDark = isDark,
                upHint = periodUpHint?.takeIf { customStyle.resolveUpCornerVisible("period", showUpHints) },
                downHint = periodDownHint?.takeIf { customStyle.resolveDownCornerVisible("period", showDownHints) },
                cornerHintOpacity = inputSettings.cornerHintOpacity,
            ) { onSelectFn("period", KeyFunctionTarget.PERIOD) }
        }
        if (bottom.languageVisible && bottom.language > 0f) {
            StudioKeyCap(
                label = "🌐",
                weight = bottom.language,
                selected = activeFn == KeyFunctionTarget.LANGUAGE,
                special = true,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "language",
                isDark = isDark,
            ) { onSelectFn("language", KeyFunctionTarget.LANGUAGE) }
        }
        StudioKeyCap(
            label = "↵",
            weight = bottom.enter,
            selected = activeFn == KeyFunctionTarget.ENTER,
            special = true,
            heightDp = rowHeightDp,
            customStyle = customStyle,
            styleKeyId = "enter",
            isDark = isDark,
        ) { onSelectFn("enter", KeyFunctionTarget.ENTER) }
    }
}
/** 预览键盘外侧的已隐藏底排按键紧凑恢复条（Cj :7217-7272）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioHiddenBottomKeysBar(
    bottom: StudioBottomRowWeights,
    activeFn: KeyFunctionTarget?,
    customStyle: KeyCustomStyleConfig,
    english: Boolean,
    bottomPunctOverrides: Map<String, String> = emptyMap(),
    onSelectFn: (keyId: String, target: KeyFunctionTarget) -> Unit,
) {
    val (defComma, defPeriod) = remember(english) {
        spacePunctuationKeys(true, true, fullWidth = true, english = english)
    }
    val hiddenEntries = buildList {
        if (!bottom.symbolVisible) add(Triple("symbol", KeyFunctionTarget.SYMBOL, customStyle.resolvedSymbolLabel()))
        if (!bottom.numberVisible) add(Triple("number", KeyFunctionTarget.NUMBER, customStyle.resolvedNumberLabel()))
        if (!bottom.commaVisible && defComma != null) {
            val label = bottomPunctOverrides["tap.${QwertySwipeSymbols.COMMA_KEY}"]?.ifEmpty { null } ?: defComma.primary
            add(Triple("comma", KeyFunctionTarget.COMMA, label))
        }
        if (!bottom.periodVisible && defPeriod != null) {
            val label = bottomPunctOverrides["tap.${QwertySwipeSymbols.PERIOD_KEY}"]?.ifEmpty { null } ?: defPeriod.primary
            add(Triple("period", KeyFunctionTarget.PERIOD, label))
        }
        if (!bottom.languageVisible) add(Triple("language", KeyFunctionTarget.LANGUAGE, "🌐"))
    }
    if (hiddenEntries.isEmpty()) return
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "已隐藏底排键：",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically),
        )
        hiddenEntries.forEach { (keyId, target, label) ->
            SettingsChoiceChip(
                selected = activeFn == target,
                onClick = { onSelectFn(keyId, target) },
                label = {
                    if (keyId == "language") {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "切换语言",
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Text(label, maxLines = 1)
                    }
                },
            )
        }
    }
}
