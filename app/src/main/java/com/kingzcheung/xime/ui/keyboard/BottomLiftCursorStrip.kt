package com.kingzcheung.xime.ui.keyboard

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.ui.theme.LocalMaterialPalette
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeoutOrNull

/** 留白高到这个程度才放得下左右快捷按钮（再矮就还是纯留白）。 */
internal const val BOTTOM_LIFT_ACTION_MIN_HEIGHT_DP = 28
/** 按钮热区宽度；高度占满整条留白。 */
private const val BOTTOM_LIFT_BUTTON_WIDTH_DP = 54f
/** 图标最大边长；留白更矮时按留白高度的 72% 缩。 */
private const val BOTTOM_LIFT_ICON_MAX_DP = 24f

/**
 * 这个动作有没有「长按另做一件事」，有的话提示气泡写什么。
 * 语言键弹系统输入法或语言方案列表，剪贴板长按直接进常用语；
 * 切换输入法、常用语、语音、表情、收起键盘都没有长按。
 */
internal fun BottomLiftAction.longPressHint(languageKeyImePicker: Boolean): String? = when (this) {
    BottomLiftAction.LANGUAGE -> if (languageKeyImePicker) "长按切换系统输入法" else "长按切换语言列表"
    BottomLiftAction.CLIPBOARD -> "长按进入常用语"
    BottomLiftAction.IME_SWITCH, BottomLiftAction.FAVORITES, BottomLiftAction.VOICE,
    BottomLiftAction.EMOJI, BottomLiftAction.HIDE_KEYBOARD -> null
}

/** 这个功能在留白条上画的图标：键盘上的按钮与设置页的预览、气泡共用，换样式只改这一处。 */
internal val BottomLiftAction.bottomLiftIcon: ImageVector
    get() = when (this) {
        BottomLiftAction.LANGUAGE -> Icons.Default.Language
        // 和硬件键盘工具栏那个「展开屏幕键盘」同一枚键盘图标。
        BottomLiftAction.IME_SWITCH -> Icons.Default.Keyboard
        BottomLiftAction.CLIPBOARD -> ToolbarButton.CLIPBOARD.icon
        // 和剪贴板面板顶栏那个「常用语」入口同一枚星形。
        BottomLiftAction.FAVORITES -> Icons.Default.Star
        BottomLiftAction.VOICE -> ToolbarButton.VOICE.icon
        // 和工具栏上的表情按钮同一枚图标。
        BottomLiftAction.EMOJI -> ToolbarButton.EMOJI.icon
        BottomLiftAction.HIDE_KEYBOARD -> Icons.Default.KeyboardHide
    }

/** 一个已经确定画在哪一侧的按钮：图标、无障碍描述、测试标记和要做的事。 */
private class BottomLiftSlot(
    val icon: ImageVector,
    val contentDescription: String,
    val testTag: String,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)?,
)

/**
 * 固定键盘的底部留白（「调节键盘」里往上拖出来的那一条）。
 * - 高度达到 [BOTTOM_LIFT_ACTION_MIN_HEIGHT_DP] 且开关开着、左右两个动作都有回调时，左右各显示一个轻按钮，
 *   直接沿用键盘底色，不加额外背景色块。
 * - 打开「底部留白滑动移动光标」后，在这一条上左右滑动移动光标，按住 Shift 滑是扩选（同长按空格）；
 *   按住不动约 1 秒进选字、振一下，接着左右滑就是选中文字（11-27 他：长按要另一种反馈，时间稍长）；
 *   [KeyboardInputPreferences.bottomLiftCursorLongPressSelect] 关着时不设这个时限。
 *   点一下或竖着滑什么都不做，和以前一样。关着时就是原来的空白（用户 10-31 要求，默认关）。
 *   按钮显示时，左右两头各让出「[sidePaddingDp] + 按钮宽」，从按钮上起手的滑动交给按钮自己。
 * 每一格走的是和空格同一条移光标路径（拖动中只读一次输入框，排着的格子合并执行）。
 */
@Composable
internal fun BottomLiftSpacer(
    heightDp: Int,
    cursorEnabled: Boolean,
    onCursorMove: ((Int) -> Unit)?,
    actionsVisible: Boolean = false,
    actionsEnabled: Boolean = true,
    leftAction: BottomLiftAction = BottomLiftAction.LANGUAGE,
    rightAction: BottomLiftAction = BottomLiftAction.CLIPBOARD,
    /** 按钮离键盘左右两侧的边距（dp），来自设置项「两侧边距」。 */
    sidePaddingDp: Int = DEFAULT_BOTTOM_LIFT_SIDE_PADDING,
    leftActive: Boolean = false,
    rightActive: Boolean = false,
    textColor: Color = Color.Unspecified,
    accentColor: Color = Color.Unspecified,
    onSwitchLanguage: (() -> Unit)? = null,
    onOpenLanguageList: (() -> Unit)? = null,
    /** 切换输入法：弹系统的输入法选择器（和语言键「弹系统输入法」同一个回调）。 */
    onSwitchIme: (() -> Unit)? = null,
    onOpenClipboard: (() -> Unit)? = null,
    /**
     * 打开剪贴板面板并落在常用语（常用语空着就照常落历史）：剪贴板按钮的长按与「常用语」按钮的点击共用这一个入口。
     * null 时这两处都不出现。
     */
    onOpenFavorites: (() -> Unit)? = null,
    onToggleVoice: (() -> Unit)? = null,
    /** 打开表情面板（和工具栏那一枚同一个浮层入口）。 */
    onOpenEmoji: (() -> Unit)? = null,
    onHideKeyboard: (() -> Unit)? = null,
    onLeftButtonBounds: ((Rect) -> Unit)? = null,
    onRightButtonBounds: ((Rect) -> Unit)? = null,
) {
    com.kingzcheung.xime.perf.PerfProbe.recompose(com.kingzcheung.xime.perf.PerfProbe.RECOMPOSE_LIFT)
    if (heightDp <= 0) {
        ClearBottomLiftButtonBounds(onLeftButtonBounds, onRightButtonBounds)
        return
    }
    fun resolveSlot(action: BottomLiftAction, side: String): BottomLiftSlot? = when (action) {
        BottomLiftAction.LANGUAGE -> onSwitchLanguage?.let { click ->
            BottomLiftSlot(action.bottomLiftIcon, BottomLiftAction.LANGUAGE.label, "bottom-lift-$side-language",
                onClick = click, onLongClick = onOpenLanguageList)
        }
        BottomLiftAction.IME_SWITCH -> onSwitchIme?.let { click ->
            BottomLiftSlot(action.bottomLiftIcon, BottomLiftAction.IME_SWITCH.label, "bottom-lift-$side-ime-switch",
                onClick = click, onLongClick = null)
        }
        BottomLiftAction.CLIPBOARD -> onOpenClipboard?.let { click ->
            BottomLiftSlot(action.bottomLiftIcon, BottomLiftAction.CLIPBOARD.label, "bottom-lift-$side-clipboard",
                onClick = click, onLongClick = onOpenFavorites)
        }
        BottomLiftAction.FAVORITES -> onOpenFavorites?.let { click ->
            BottomLiftSlot(action.bottomLiftIcon, BottomLiftAction.FAVORITES.label, "bottom-lift-$side-favorites",
                onClick = click, onLongClick = null)
        }
        BottomLiftAction.VOICE -> onToggleVoice?.let { click ->
            BottomLiftSlot(action.bottomLiftIcon, BottomLiftAction.VOICE.label, "bottom-lift-$side-voice",
                onClick = click, onLongClick = null)
        }
        BottomLiftAction.EMOJI -> onOpenEmoji?.let { click ->
            BottomLiftSlot(action.bottomLiftIcon, BottomLiftAction.EMOJI.label, "bottom-lift-$side-emoji",
                onClick = click, onLongClick = null)
        }
        BottomLiftAction.HIDE_KEYBOARD -> onHideKeyboard?.let { click ->
            BottomLiftSlot(action.bottomLiftIcon, BottomLiftAction.HIDE_KEYBOARD.label, "bottom-lift-$side-hide",
                onClick = click, onLongClick = null)
        }
    }
    val leftSlot = resolveSlot(leftAction, "left")
    val rightSlot = resolveSlot(rightAction, "right")
    // 三个条件一起才算「有按钮」：留白够高、开关开着、左右两个动作都有可执行的回调。
    val showButtons = actionsVisible && heightDp >= BOTTOM_LIFT_ACTION_MIN_HEIGHT_DP &&
        leftSlot != null && rightSlot != null
    val base = Modifier.fillMaxWidth().height(heightDp.dp)
    // 滑动的排除区跟着边距走：从「边距 + 按钮宽」起手的滑动归按钮自己。
    val sidePadding = sidePaddingDp.coerceIn(BOTTOM_LIFT_SIDE_PADDING_MIN, BOTTOM_LIFT_SIDE_PADDING_MAX)
    val excludedSideDp = if (showButtons) (sidePadding + BOTTOM_LIFT_BUTTON_WIDTH_DP).dp else 0.dp
    val cursorModifier = rememberBottomLiftCursorModifier(cursorEnabled, onCursorMove, excludedSideDp)
    if (!showButtons) {
        ClearBottomLiftButtonBounds(onLeftButtonBounds, onRightButtonBounds)
        Spacer(base.then(cursorModifier))
        return
    }
    val inactiveTint = (if (textColor.isSpecified) textColor else LocalContentColor.current).copy(alpha = 0.78f)
    val accent = if (accentColor.isSpecified) accentColor
        else LocalMaterialPalette.current?.accent ?: MaterialTheme.colorScheme.primary
    val iconSize = minOf(BOTTOM_LIFT_ICON_MAX_DP, heightDp * 0.72f).dp
    // 按键区底缘自己还有约 10dp 留白（键盘栅格底距加键帽内边距），按钮下侧补同样的量，
    // 图标才落在底排按键和屏幕底边中间；留白本来就矮时不能把它挤出按钮之外。
    val bottomInset = minOf(KeyboardGridBottomMargin.value + 2f,
        (heightDp - iconSize.value - 4f).coerceAtLeast(0f)).dp
    Box(base.then(cursorModifier)) {
        Row(
            modifier = Modifier.fillMaxSize().padding(
                start = sidePadding.dp, end = sidePadding.dp, bottom = bottomInset),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomLiftActionButton(leftSlot, leftActive, actionsEnabled, iconSize, inactiveTint, accent,
                onLeftButtonBounds)
            BottomLiftActionButton(rightSlot, rightActive, actionsEnabled, iconSize, inactiveTint, accent,
                onRightButtonBounds)
        }
    }
}

/** 没有按钮时把两侧位置报成空矩形：键盘那边据此不弹提示、也不给按钮让出滑动区间。 */
@Composable
private fun ClearBottomLiftButtonBounds(
    onLeftButtonBounds: ((Rect) -> Unit)?,
    onRightButtonBounds: ((Rect) -> Unit)?,
) {
    // 用 SideEffect 而不是 DisposableEffect：位置回调每次重组都是新实例，拿它当键会反复重启、
    // 与按钮回写的真实位置来回覆盖。这里只负责把位置拨回空值，值相同就不会再引发重组。
    SideEffect {
        onLeftButtonBounds?.invoke(Rect.Zero)
        onRightButtonBounds?.invoke(Rect.Zero)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BottomLiftActionButton(
    slot: BottomLiftSlot,
    active: Boolean,
    enabled: Boolean,
    iconSize: Dp,
    tint: Color,
    accentColor: Color,
    onBounds: ((Rect) -> Unit)?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    // 亮着时图标底下垫一圈主色圆环，图标本身换主色；没亮就只有图标，不留色块。
    val rippleSize = (iconSize.value + 12f).dp
    Box(
        modifier = Modifier
            .testTag(slot.testTag)
            .width(BOTTOM_LIFT_BUTTON_WIDTH_DP.dp)
            .fillMaxHeight()
            .onGloballyPositioned { coords -> onBounds?.invoke(coords.boundsInRoot()) }
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onLongClick = slot.onLongClick,
                onClick = slot.onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(rippleSize)
                .clip(CircleShape)
                .then(if (active) Modifier.background(accentColor.copy(alpha = 0.20f)) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = slot.icon,
                contentDescription = slot.contentDescription,
                tint = if (active) accentColor else tint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * 整条底栏（共用底栏 [KeyboardBottomRow]）上的滑动移光标：从按钮上起手的滑动归按钮自己。
 * 排除区间按调用方报上来的按钮实际边界算（[buttonsInRoot]，root 坐标）：按钮重排、增减、换宽后跟着变，
 * 重排后按钮不在两头也不会误让位。一块都还没量到（回调给空列表）就不排除，整条底栏照常能移光标。
 */
@Composable
internal fun Modifier.bottomLiftCursor(
    onCursorMove: (Int) -> Unit,
    buttonsInRoot: (() -> List<Rect>)? = null,
): Modifier = rememberBottomLiftCursorModifier(true, onCursorMove, buttonsInRoot = buttonsInRoot)

/**
 * 排除区间有两个来源：调用方报了按钮实际边界（[buttonsInRoot]，root 坐标）就按每块矩形逐块排除，
 * 让位量跟着按钮实际位置与宽度走；没报时两端各让 [excludedSideDp]，这是 [BottomLiftSpacer] 自己画两个
 * 固定宽按钮的口径，那里按钮宽度由本文件的布局定死，不随重排变。
 */
@Composable
private fun rememberBottomLiftCursorModifier(
    cursorEnabled: Boolean,
    onCursorMove: ((Int) -> Unit)?,
    excludedSideDp: Dp = 0.dp,
    buttonsInRoot: (() -> List<Rect>)? = null,
): Modifier {
    if (!cursorEnabled || onCursorMove == null) return Modifier
    val prefs = LocalKeyboardInputPreferences.current
    val currentMove by rememberUpdatedState(onCursorMove)
    // 按钮矩形是 root 坐标，按下的位置是这一条以内的本地坐标：记住这一条的 root 左边缘，判断时相加对齐。
    val currentButtons by rememberUpdatedState(buttonsInRoot)
    val measuredButtons = buttonsInRoot != null
    var originX by remember { mutableFloatStateOf(0f) }
    val trackOrigin = if (measuredButtons) Modifier.onGloballyPositioned { originX = it.positionInRoot().x } else Modifier
    val cursorUnitPx = rememberCursorUnitPx()
    val view = LocalView.current
    val rootView = view.rootView
    // 「长按 1 秒进入选字」开着才给判定设时限；关着就一直等到横滑或松手。
    val longPressSelect = prefs.bottomLiftCursorLongPressSelect
    return Modifier.testTag("bottom-lift-cursor").then(trackOrigin).pointerInput(
        prefs.cursorStepDp, prefs.cursorSwipeLines, longPressSelect, cursorUnitPx, excludedSideDp, measuredButtons
    ) {
        val fallbackStepPx = prefs.cursorStepDp * cursorUnitPx
        val excludedSidePx = excludedSideDp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // 按钮占着的地方：从按钮上起手的滑动归按钮自己，这里整段不接。
            // 按实际边界排时一块都没量到就是空列表，什么都不排除，不会让整条底栏滑不动。
            val onButton = if (measuredButtons) {
                val downInRootX = originX + down.position.x
                currentButtons?.invoke()?.any { downInRootX in it.left..it.right } == true
            } else {
                excludedSidePx > 0f &&
                    (down.position.x < excludedSidePx || down.position.x > size.width - excludedSidePx)
            }
            if (onButton) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            val steps = CursorStepAccumulator(fallbackStepPx)
            var lastX = down.position.x
            var started = BottomLiftPhase.IDLE
            try {
                // 先等：横着滑过 slop → 移光标；按满 [BOTTOM_LIFT_SELECT_MS] 没动 → 选字；
                // 松手、被别人用掉、先竖着走 → 什么都不做。这里只判档，不画任何东西。
                // 关了「长按 1 秒进入选字」就没有这个时限，按住多久都只是等着。
                val decided = awaitBottomLiftPhase(down, slop, longPressSelect) { lastX = it }
                if (decided == BottomLiftPhase.IDLE) return@awaitEachGesture
                started = decided
                // 进哪一档振一下：移光标是轻的「哒」，进选字用长按那一下。按住期间没有进度提示，
                // 这一下就是告诉人「已经进选字了」的唯一反馈。
                view.performHapticFeedback(if (decided == BottomLiftPhase.SELECT) HapticFeedbackConstants.LONG_PRESS
                    else HapticFeedbackConstants.CLOCK_TICK)
                SpaceCursorShift.begin(select = decided == BottomLiftPhase.SELECT)
                CursorLineMetrics.request()
                if (decided == BottomLiftPhase.CURSOR) {
                    steps.stepPx = lineCursorStepPx(rootView.width / 2f, prefs.cursorSwipeLines,
                        CursorLineMetrics.charsPerLine, fallbackStepPx, cursorUnitPx)
                    // 越过 slop 的这一下就走第一格：快速一拖可能直接抬手，等下一个事件就一格也不动。
                    val n = steps.startDrag(lastX - down.position.x, slop)
                    if (n != 0) {
                        currentMove(n)
                        SpaceAfterCursorGuard.mark(down.uptimeMillis)
                    }
                }
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) {
                        SpaceAfterCursorGuard.mark(change.uptimeMillis)
                        break
                    }
                    steps.stepPx = lineCursorStepPx(rootView.width / 2f, prefs.cursorSwipeLines,
                        CursorLineMetrics.charsPerLine, fallbackStepPx, cursorUnitPx)
                    val n = steps.move(change.position.x - lastX)
                    lastX = change.position.x
                    if (n != 0) {
                        currentMove(n)
                        SpaceAfterCursorGuard.mark(change.uptimeMillis)
                    }
                }
            } finally {
                if (started != BottomLiftPhase.IDLE) SpaceCursorShift.end()
            }
        }
    }
}

/**
 * 按下之后先定下这一段手势走哪一档：横着滑过 [slop] → [BottomLiftPhase.CURSOR]，越过 slop 的那一点交给 [onCursorStart]
 * （第一格从按下处算到那里，之后的位移从那里接着量）；松手、被别人用掉、先竖着走 → [BottomLiftPhase.IDLE]。
 * [selectOnHold] 开着时，按满 [BOTTOM_LIFT_SELECT_MS] 没动 → [BottomLiftPhase.SELECT]；
 * 关着就不设这个时限，一直等到横滑或松手，按住多久都还是等着。这里只判档，不画任何东西，也不振。
 */
private suspend fun AwaitPointerEventScope.awaitBottomLiftPhase(
    down: PointerInputChange,
    slop: Float,
    selectOnHold: Boolean,
    onCursorStart: (Float) -> Unit,
): BottomLiftPhase {
    if (!selectOnHold) return awaitCursorOrIdle(down, slop, onCursorStart)
    return withTimeoutOrNull(BOTTOM_LIFT_SELECT_MS) { awaitCursorOrIdle(down, slop, onCursorStart) }
        ?: BottomLiftPhase.SELECT
}

/** 等这一下的结果：横滑过 [slop] 算移光标，松手、被别人用掉、先竖着走都算无事发生。 */
private suspend fun AwaitPointerEventScope.awaitCursorOrIdle(
    down: PointerInputChange,
    slop: Float,
    onCursorStart: (Float) -> Unit,
): BottomLiftPhase {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
            ?: return BottomLiftPhase.IDLE
        if (!change.pressed || change.isConsumed) return BottomLiftPhase.IDLE
        val dx = change.position.x - down.position.x
        val dy = change.position.y - down.position.y
        // 先竖着走的不是移光标（比如从这里往上划），放手不管。
        if (abs(dy) > slop && abs(dy) > abs(dx)) return BottomLiftPhase.IDLE
        if (abs(dx) > slop) {
            change.consume()
            onCursorStart(change.position.x)
            return BottomLiftPhase.CURSOR
        }
    }
}

/** 一条留白按钮的提示：写什么、锚在哪个按钮上（root 坐标）、测试标记。 */
internal class BottomLiftHint(
    val text: String,
    val anchorInRoot: Rect,
    val testTag: String,
)

/**
 * 留白按钮上方的提示气泡：每条按锚点矩形中心水平居中、锚点上方 4dp 排布，
 * 超出左右边界就在 6dp 边距内钳制，竖直方向同样钳制。铺满所在的那一层覆盖盒，层级压在面板之上。
 */
@Composable
internal fun BottomLiftHintPills(
    hints: List<BottomLiftHint>,
    hostBoundsInRoot: Rect,
    textColor: Color,
) {
    val shown = hints.filter { it.text.isNotEmpty() && it.anchorInRoot != Rect.Zero }
    if (shown.isEmpty() || hostBoundsInRoot == Rect.Zero) return
    val density = LocalDensity.current
    val gapPx = with(density) { 4.dp.toPx() }
    val marginPx = with(density) { 6.dp.toPx() }
    // 底色是键盘文字色，文字就按它的亮度取黑或白，深浅主题都看得清。
    val fgColor = if (textColor.luminance() > 0.5f) Color.Black else Color.White
    val bgColor = textColor.copy(alpha = 0.95f)
    Layout(
        // 不依赖调用处的 Box 接收者：自己铺满所在的那一层，父盒是什么就画在什么范围内。
        modifier = Modifier.fillMaxSize().zIndex(22f),
        content = {
            shown.forEach { hint ->
                Text(
                    text = hint.text,
                    color = fgColor,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .shadow(4.dp, RoundedCornerShape(8.dp))
                        .clip(RoundedCornerShape(8.dp))
                        .background(bgColor)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag(hint.testTag),
                )
            }
        },
    ) { measurables, constraints ->
        val maxWidth = (constraints.maxWidth - (marginPx * 2f).roundToInt()).coerceAtLeast(1)
        val childConstraints = Constraints(maxWidth = maxWidth, maxHeight = constraints.maxHeight)
        val placeables = measurables.map { it.measure(childConstraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val minX = marginPx.roundToInt()
            placeables.forEachIndexed { index, placeable ->
                val anchor = shown[index].anchorInRoot
                val centerX = anchor.left + anchor.width / 2f - hostBoundsInRoot.left
                val anchorTop = anchor.top - hostBoundsInRoot.top
                val maxX = (constraints.maxWidth - placeable.width - minX).coerceAtLeast(minX)
                val x = (centerX - placeable.width / 2f).roundToInt().coerceIn(minX, maxX)
                val y = (anchorTop - placeable.height - gapPx).roundToInt()
                    .coerceIn(minX, (constraints.maxHeight - placeable.height - minX).coerceAtLeast(minX))
                placeable.place(x, y)
            }
        }
    }
}
