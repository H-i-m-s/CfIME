package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.NumberRowAction
import com.kingzcheung.xime.settings.NumberRowBindings

/**
 * 「数字行」（设置 → 键盘布局 → 数字键盘，默认关）：26 键、14 键字母上方加一排，键和顺序在「按键符号 → 数字行」里改。
 * 键盘总高度不变，数字行比字母行矮一点（字母行的 [NUMBER_ROW_HEIGHT_WEIGHT]），字母键少缩一些。
 */
internal const val NUMBER_ROW_HEIGHT_WEIGHT = 0.8f

/** 数字行占几排高：默认矮一点；开了「数字行和字母一样高」（#444，默认关）就是整排。 */
internal fun numberRowHeightWeight(fullHeight: Boolean): Float = if (fullHeight) 1f else NUMBER_ROW_HEIGHT_WEIGHT

/** 分体中缝按行登记位置（[SplitGapSpacer]）；字母行用 0-3，数字行用一个不会撞上的行号。 */
internal const val NUMBER_ROW_SPLIT_ROW = 9

/** 这张字母键盘要不要数字行：注音（大千）首排本身就是数字位，不再加。 */
internal fun numberRowShown(setting: Boolean, zhuyin: Boolean): Boolean = setting && !zhuyin

/** 分体时左半的键数：一半归左手，单数时多出的一个给右手；不分体或只有一个键时 -1。 */
internal fun numberRowSplitAt(count: Int, split: Boolean): Int = if (split && count >= 2) count / 2 else -1

/**
 * 每个键的份数：不分体时平分整行；分体时左右两半各占一半宽，中缝和字母行的中缝对齐，
 * 键数是单数也不会把缝挤偏。
 */
internal fun numberRowSpans(count: Int, splitAt: Int): List<Float> =
    if (splitAt !in 1 until count) List(count) { 1f }
    else List(count) { index -> if (index < splitAt) 1f / splitAt else 1f / (count - splitAt) }

/** 电脑键盘上数字键按 Shift 出的符号；中英文都一样，不跟全角/半角。 */
private val NUMBER_SHIFT_SYMBOLS = "1234567890".zip("!@#$%^&*()").associate { (digit, symbol) -> digit.toString() to symbol.toString() }

/**
 * 数字行键上滑、下滑输入的符号：和电脑键帽一样，1 上是 !，……，0 上是 )（11-15 起不画在键上，见 [NumberKeyRow]）。跟着数字走，「按键符号 → 数字行」里改了顺序也不变；
 * 不是数字的格子（自己加的符号、短语）没有角标。开了数字行，这些符号从 26 键第一排挪到这里（用户 11-01 定）。
 */
internal fun numberRowShiftSymbol(key: String): String? = NUMBER_SHIFT_SYMBOLS[key]

/**
 * 数字键长按菜单（与 `123` 数字键盘、`!@#` 常用符号页首排共用 [KeyLongPressCatalog.digitMenu]）：
 * 原地松手输出上标（`¹`～`⁹`、`⁰`），左右横滑选同分子预组分数；自己加进数字行的符号或短语返回 null。
 */
internal fun numberRowLongPressItems(
    key: String,
    colIndex: Int = key.toIntOrNull()?.let { if (it == 0) 9 else it - 1 } ?: 0,
    colCount: Int = 10,
): List<String>? = KeyLongPressCatalog.digitMenu(key, colIndex, colCount)?.items

/**
 * 数字行槽位动作分发：输入字符、普通按键快捷动作、工具栏/插件功能、启动自定义应用。
 * 全部复用当前键盘已有的执行入口（[KeyboardInputActions]），不另建一套。
 */
internal fun dispatchNumberRowAction(
    action: NumberRowAction,
    onInput: (String) -> Unit,
    inputActions: KeyboardInputActions,
) {
    when (action) {
        NumberRowAction.None -> Unit
        is NumberRowAction.Text -> if (action.text.isNotEmpty()) onInput(action.text)
        is NumberRowAction.KeyAction -> inputActions.onLetterSwipeAction?.invoke(action.actionId)
        is NumberRowAction.ToolbarAction -> inputActions.onToolbarAction?.invoke(action.buttonId)
        is NumberRowAction.LaunchApp -> inputActions.onLaunchApp?.invoke(action.packageName, action.appLabel)
    }
}

/**
 * 数字行的一排键：
 * - 每格按槽位配置决定点按 / 长按动作与键面文字；没有配置时和原来一样：点按输入键上的字，长按弹数字上标/分数菜单。
 * - 上/下角标只在打开该格的「显示此键角标」时画出（默认不画）；上下滑照旧输入符号，除非「隐藏角标时同步关闭对应滑动触发」打开且该格不显示角标。
 * - 快捷功能显示为图标开关打开且没有自定义键面文字时，按键功能 / 工具栏功能画图标；启动应用始终按配置画应用图标。
 */
@Composable
internal fun NumberKeyRow(
    keys: List<String>,
    splitAt: Int,
    splitGap: Dp,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    onInput: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    onKeyRelease: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
    /** 长按菜单和按键气泡画在键盘上（[KeyboardLayout] 的 processSwipeState）；null 时不画。 */
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
) {
    val prefs = LocalKeyboardInputPreferences.current
    val inputActions = LocalKeyboardInputActions.current
    val longPressMs = prefs.symbolLongPressMs
    // 数字键共享覆盖保存/恢复后刷新，数字行的长按候选立即拿到新列表。
    val cfgVer by KeysConfigHelper.configVersion.collectAsState()
    val slotConfigs = NumberRowBindings.alignConfigs(keys.size, prefs.numberRowSlotConfigs)
    val spans = numberRowSpans(keys.size, splitAt)
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    Row(modifier.fillMaxWidth().testTag("number-row")) {
        keys.forEachIndexed { index, key ->
            if (index == splitAt) SplitGapSpacer(NUMBER_ROW_SPLIT_ROW, splitGap)
            val numStyleId = com.kingzcheung.xime.settings.KeyCustomStyleConfig.numberRowKeyId(index, key)
            val slotCfg = slotConfigs[index]
            val tapAction = NumberRowBindings.resolvedTapAction(key, slotCfg)
            val displayLabel = NumberRowBindings.resolvedTapDisplayLabel(key, slotCfg)
            val longPressAction = NumberRowBindings.resolvedLongPressAction(slotCfg)
            val hasLongPress = longPressAction != NumberRowAction.None
            val longPressBubble = if (hasLongPress) NumberRowBindings.compactKeycapLabel(longPressAction, "") else null
            val showCorners = slotCfg.showCornerHints
            val disableHiddenCorners = prefs.hideCornerDisablesSwipe && !showCorners
            val activeUpSymbol = NumberRowBindings.resolvedUpSymbol(key, slotCfg)
                .takeIf { it.isNotEmpty() }?.takeUnless { disableHiddenCorners }
            val activeDownSymbol = NumberRowBindings.resolvedDownSymbol(key, slotCfg)
                .takeIf { it.isNotEmpty() }?.takeUnless { disableHiddenCorners }
            val labelFontSize = when {
                displayLabel.length >= 3 -> 11.sp
                displayLabel.length == 2 -> 13.sp
                else -> TextUnit.Unspecified
            }
            val hasCustomLabel = !slotCfg.tapLabel.isNullOrBlank()
            val allowIcon = prefs.shortcutActionShowIcons && !hasCustomLabel
            val centerVectorIcon = when (tapAction) {
                is NumberRowAction.KeyAction -> if (allowIcon) ShortcutActionIcons.keyActionIcon(tapAction.actionId) else null
                is NumberRowAction.ToolbarAction -> if (allowIcon) ShortcutActionIcons.toolbarActionIcon(tapAction.buttonId) else null
                else -> null
            }
            val appBitmap = rememberAppIconBitmap(
                (tapAction as? NumberRowAction.LaunchApp)?.packageName?.takeIf { !hasCustomLabel },
            )
            val pluginBitmap = rememberPluginToolbarIconBitmap(
                (tapAction as? NumberRowAction.ToolbarAction)?.buttonId?.takeIf { allowIcon && centerVectorIcon == null },
            )
            val centerBitmapIcon = when (tapAction) {
                is NumberRowAction.LaunchApp -> appBitmap
                is NumberRowAction.ToolbarAction -> pluginBitmap
                else -> null
            }
            val menu = if (hasLongPress) null else KeyLongPressCatalog.digitMenu(key, index, keys.size)
            val resolvedDigit = remember(cfgVer, key, index, keys.size, menu, hasLongPress) {
                resolveDigitLongPress(
                    menu = menu,
                    savedOverride = if (hasLongPress) null
                    else KeysConfigHelper.longPressBubbleOverride(DIGIT_BUBBLE_SCOPE, digitBubbleKey(key)),
                )
            }
            val digitItems = if (hasLongPress) emptyList() else resolvedDigit.items
            val digitEditAction = rememberDigitLongPressEditAction(
                digit = key,
                defaultTexts = menu?.items.orEmpty(),
                enabled = !hasLongPress && !digitItems.isNullOrEmpty(),
            )
            SwipeableKeyButton(
                text = displayLabel,
                isTypingKey = key.singleOrNull()?.isDigit() == true,
                onClick = { dispatchNumberRowAction(tapAction, onInput, inputActions) },
                swipeText = activeUpSymbol.takeIf { showCorners },
                swipeDownKeyLabel = activeDownSymbol.takeIf { showCorners },
                swipeUpKeyLabel = activeUpSymbol.takeIf { showCorners },
                onSwipe = activeUpSymbol?.let { symbol -> { _: String -> onInput(symbol) } },
                onSwipeDown = activeDownSymbol?.let { symbol -> { _: String -> onInput(symbol) } },
                followSymbolSwipeDirection = true,
                badgeText = menu?.anchor,
                longPressItems = digitItems,
                longPressCenterItems = if (hasLongPress) emptyList() else resolvedDigit.centerItems,
                longPressFixedOrder = resolvedDigit.fixedOrder,
                longPressMenuFirst = !hasLongPress && resolvedDigit.items != null,
                onLongPressSelect = if (hasLongPress || digitItems.isNullOrEmpty()) null else onInput,
                onDirectLongPress = if (hasLongPress) {
                    { dispatchNumberRowAction(longPressAction, onInput, inputActions) }
                } else null,
                directLongPressLabel = longPressBubble,
                longPressTimeoutMillis = longPressMs,
                onLongPressEdit = digitEditAction,
                onSwipeStateChange = onSwipeStateChange,
                backgroundColor = keyBackgroundColor,
                textColor = keyTextColor,
                fontSize = labelFontSize,
                iconSizeDp = 18f,
                centerVectorIcon = centerVectorIcon,
                centerBitmapIcon = centerBitmapIcon,
                modifier = Modifier.weight((spans[index] * customStyle.widthScaleFor(numStyleId)).coerceAtLeast(0.35f)).testTag("number-row-key:$index"),
                onPress = { onKeyPressDown?.invoke(key) },
                onRelease = { onKeyRelease?.invoke(key) },
                shadowEnabled = shadowEnabled,
                shadowElevation = shadowElevation,
                shadowShapeRadius = shadowShapeRadius,
                styleKeyIdOverride = numStyleId,
            )
        }
    }
}
