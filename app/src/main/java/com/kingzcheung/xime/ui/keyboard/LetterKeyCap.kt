package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.keyboard.GestureAction
import com.kingzcheung.xime.settings.DisplayMode
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig

/**
 * 一颗字母键（点按、上下滑、角标、长按气泡、落点登记全在这里）。
 *
 * 标准字母行（[KeyboardRowWithConfig]）与带侧栏外框的字母行（[RailLetterFrameBody]）共用这一份：
 * 手势、长按项与键帽样式只写一遍，两条渲染路径不会走岔。位置、宽度与测试标签由调用方在 [modifier] 里给，
 * 这里只管键本身；字母实测矩形由 [SwipeableKeyButton] 内部按 `text`/`letterGroup` 登记到
 * [LocalLetterGeometry]，调用方负责在镜像键（分体右半补上的 G）外面提供 null 的几何。
 */
@Composable
internal fun LetterKeyCap(
    key: String,
    /** 由调用方拼好的位置修饰符（权重、测试标签等）。 */
    modifier: Modifier,
    /** 长按气泡按这个键查：合并键拆开显示时指回原合并键（[longPressOriginalKeyMap]）。 */
    longPressKey: String,
    isShifted: Boolean,
    isAsciiMode: Boolean,
    config: KeyboardRowConfig,
    onKeyPress: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    onKeyRelease: ((String) -> Unit)?,
    swipeDownHintsEnabled: Boolean,
    swipeUpHintsEnabled: Boolean,
    onCommitText: ((String) -> Unit)?,
    onGestureAction: ((GestureAction, String) -> Unit)?,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)?,
    edgeContentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val customKeyStyle = LocalKeyCustomStyleConfig.current
    val keyUpHints = customKeyStyle.resolveUpCornerVisible(key, swipeUpHintsEnabled)
    val keyDownHints = customKeyStyle.resolveDownCornerVisible(key, swipeDownHintsEnabled)
    // 「按键符号」给这个键设的上下滑动作（如 Z X C V 预设）：角标写动作名，动作由 SwipeableKeyButton 套用。
    val (boundUpLabel, boundDownLabel) = letterSwipeCornerLabels(key)
    val rawSwipeUpLabel = boundUpLabel ?: KeysConfigHelper.getSwipeUpLabel(key, isAsciiMode)
    val disableHiddenUpCorner = cornerSwipeDisabled(
        LocalKeyboardInputPreferences.current.hideCornerDisablesSwipe, keyUpHints, !rawSwipeUpLabel.isNullOrEmpty())
    val swipeUpText = if (keyUpHints && !disableHiddenUpCorner) rawSwipeUpLabel else null
    val swipeUpAction = KeysConfigHelper.getSwipeUpAction(key, isAsciiMode)
    val swipeUpDisplay = if (boundUpLabel != null) DisplayMode.BOTH else KeysConfigHelper.getSwipeUpDisplay(key, isAsciiMode)
    val swipeUpKeyLabel =
        if (swipeUpDisplay != DisplayMode.BUBBLE && keyUpHints) swipeUpText else ""
    val swipeUpCommitValue = KeysConfigHelper.getSwipeUpCommitValue(key, isAsciiMode)
    val swipeDownRaw = KeysConfigHelper.getKeyGesture(key, isAsciiMode)?.swipeDown
    val swipeDownLabel = swipeDownRaw?.label?.takeIf { it.isNotEmpty() }
    val swipeDownAction = swipeDownRaw?.action
    val swipeDownValue = swipeDownRaw?.value
    val swipeDownDisplay = swipeDownRaw?.display ?: DisplayMode.BOTH
    val swipeDownBubbleText =
        if (swipeDownDisplay != DisplayMode.KEY && keyDownHints) swipeDownLabel else null
    val disableHiddenDownCorner = cornerSwipeDisabled(
        LocalKeyboardInputPreferences.current.hideCornerDisablesSwipe, keyDownHints, swipeDownLabel != null || boundDownLabel != null)

    // 长按选项（只有这一段按原合并键，点按、上下滑与键宽仍用显示键）
    val longPressConfig = KeysConfigHelper.getKeyGesture(longPressKey, isAsciiMode)?.longPress
    // 长按气泡的项、排在手下的项都按输入记忆一份：每次组合都新建列表，按键组件就会一直判定参数变了，
    // 整块键盘每按一键重刷一遍（见 [letterMenuCenterItems]）。
    val longPressAccentLetters = KeysConfigHelper.longPressLetters(isAsciiMode)
    val longPressDisplay = (longPressConfig?.display ?: "key").takeIf {
        letterLongPressMenuAllowed(longPressKey, LocalKeyboardInputPreferences.current.letterLongPressMenu ||
            LocalLetterGlide.current || longPressAccentLetters.isNotEmpty()) } ?: "key"
    val longPressLabels = remember(longPressKey, isShifted, longPressDisplay, longPressConfig, longPressAccentLetters) {
        if (longPressDisplay == "bubble") {
            longPressConfig?.values?.map { longPressShownLabel(it.label, isShifted, longPressAccentLetters) }?.filter { it.isNotEmpty() }
                ?.ifEmpty { null }
        } else null
    }
    val longPressCenterItems = remember(longPressKey, longPressLabels, isShifted, longPressAccentLetters) {
        letterMenuCenterItems(longPressKey, longPressLabels, isShifted, longPressAccentLetters)
    }
    // 非字母键（中排分号、撇号、注音等）接上长按气泡覆盖与上推编辑；纯字母键原样返回。
    val rowLongPress = resolveRowLongPressWithEdit(
        key = longPressKey,
        english = isAsciiMode,
        currentLabels = longPressLabels,
        currentCenterItems = longPressCenterItems,
    )
    val longPressGestureMap = if (longPressDisplay == "bubble") {
        longPressConfig?.values?.associateBy { longPressShownLabel(it.label, isShifted, KeysConfigHelper.longPressLetters(isAsciiMode)) }
    } else null

    // 键帽显示文本
    val rawCommitValue = KeysConfigHelper.getKeyCommitValue(key, isAsciiMode)
    val commitValue = com.kingzcheung.xime.rime.MergedLetterInput.tapValue(
        key, rawCommitValue, LocalFourteenKeyLayout.current, isShifted)
    val displayText = KeysConfigHelper.getKeyDisplayLabel(key, isAsciiMode,
        isShifted || LocalKeyboardInputPreferences.current.uppercaseKeyLabels).let { semicolonKeyLabel(key, isAsciiMode, it) }.let { longVowelKeyLabel(key, it, LocalLongVowelOnL.current) }

    val onClick = remember(key, commitValue, onKeyPress) { { onKeyPress(commitValue) } }
    val onPress: (() -> Unit)? = remember(key, onKeyPressDown) { { onKeyPressDown?.invoke(key); Unit } }
    val onRelease: (() -> Unit)? = remember(key, onKeyRelease) { { onKeyRelease?.invoke(key); Unit } }
    val onSwipeDown: ((String) -> Unit)? = if (!disableHiddenDownCorner && swipeDownAction != null && swipeDownAction != GestureAction.NONE && swipeDownLabel != null) {
        remember(key, onKeyPress, onGestureAction, onCommitText, swipeDownAction, swipeDownValue, swipeDownLabel) {
            val label = swipeDownLabel
            { _: String ->
                if (swipeDownAction == GestureAction.COMMIT) {
                    (onCommitText ?: onKeyPress)(swipeDownValue?.ifEmpty { label } ?: label)
                } else {
                    onGestureAction?.invoke(
                        swipeDownAction,
                        swipeDownValue?.ifEmpty { label } ?: label)
                }
                Unit
            }
        }
    } else null
    val onLongPressSelect: ((String) -> Unit)? = remember(longPressKey, longPressGestureMap, onGestureAction, onCommitText, onKeyPress) { { selectedLabel: String ->
        val gesture = longPressGestureMap?.get(selectedLabel)
        if (gesture != null && gesture.action != GestureAction.COMMIT) {
            onGestureAction?.invoke(
                gesture.action!!,
                gesture.value.ifEmpty { selectedLabel })
        } else {
            // 气泡里显示的是 Shift 后的大写（È），送出的仍是原字母（è），大小写照点按一样由 Shift 决定。
            commitLongPressChoice(gesture?.label ?: selectedLabel, onCommitText, onKeyPress, KeysConfigHelper.longPressLetters(isAsciiMode))
        }
        Unit
    } }

    SwipeableKeyButton(
        layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
        followSymbolSwipeDirection = true,
        text = displayText,
        letterGroup = if (isShifted) key.uppercase() else key,
        onLetterSelection = onKeyPress,
        onClick = onClick,
        backgroundColor = config.keyBackgroundColor,
        textColor = config.keyTextColor,
        modifier = modifier,
        edgeContentPadding = edgeContentPadding,
        swipeText = swipeUpText,
        accentLongPressPriority = longPressLabels != null && KeysConfigHelper.longPressLetters(isAsciiMode).isNotEmpty(),
        symbolInputText = if (disableHiddenUpCorner) null else symbolInputValue(swipeUpCommitValue, swipeUpAction),
        symbolInputDownText = if (disableHiddenDownCorner) null else symbolInputValue(swipeDownLabel, swipeDownAction),
        swipeDownText = if (disableHiddenDownCorner) null else swipeDownBubbleText,
        swipeUpKeyLabel = swipeUpKeyLabel,
        swipeDownKeyLabel = boundDownLabel?.takeIf { keyDownHints }
            ?: if ((swipeDownDisplay == DisplayMode.KEY || swipeDownDisplay == DisplayMode.BOTH) && keyDownHints) swipeDownLabel else null,
        onSwipe = if (!disableHiddenUpCorner && swipeUpCommitValue != null && swipeUpAction != GestureAction.NONE) { {
            if (swipeUpAction == null || swipeUpAction == GestureAction.COMMIT) {
                (onCommitText ?: onKeyPress)(swipeUpCommitValue)
            } else {
                onGestureAction?.invoke(swipeUpAction, swipeUpCommitValue)
            }
            Unit
        } } else null,
        onSwipeDown = onSwipeDown,
        onSwipeStateChange = onSwipeStateChange,
        onPress = onPress,
        onRelease = onRelease,
        onLongPressSelect = onLongPressSelect,
        longPressItems = rowLongPress.items,
        longPressCenterItems = rowLongPress.centerItems,
        onLongPressEdit = rowLongPress.editAction,
        fontSize = config.fontSize,
        swipeFontSize = config.swipeFontSize,
        shadowEnabled = config.shadowEnabled,
        shadowElevation = config.shadowElevation,
        shadowShapeRadius = config.shadowShapeRadius,
    )
}
