package com.kingzcheung.xime.ui.keyboard

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.core.graphics.withSave
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.keyboard.KeyboardDimensions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val BubbleBodyHeight = KeyboardDimensions.BubbleHeightDown
private val BubbleCornerRadius = KeyboardDimensions.BubbleCornerRadius
private val BubbleScreenMargin = KeyboardKeyMetrics.LongPressMenuMargin

private val bubblePath = Path()
private val bubbleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
private val bubbleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG)
private val bubbleMeasurePaint = Paint(Paint.ANTI_ALIAS_FLAG)
private val bubbleBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
private val bubbleLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
private val bubbleIconPaint = Paint()
private val SHADOW_COLOR = android.graphics.Color.argb(0x26, 0, 0, 0)

data class BubbleDrawData(
    val boxLeft: Float,
    val boxTop: Float,
    val pathBodyLeft: Float,
    val pathBodyWidth: Float,
    val pointerLeftInBox: Float,
    val keyWidthPx: Float,
    val bodyHeightPx: Float,
    val pointerHeightPx: Float,
    val cornerRadiusPx: Float,
    val isLeftFlush: Boolean,
    val isRightFlush: Boolean,
    val bgColor: Int,
    val textColor: Int,
    val displayText: String?,
    val isLongPressMode: Boolean,
    val longPressItems: List<String>,
    val selectedLongPressIndex: Int,
    val bodyWidth: Float,
    val textStartX: Float,
    val keyLabelTypeface: Typeface,
    val shadowRadiusPx: Float,
    val textSizePx: Float,
    val selectedFontSizePx: Float,
    val normalFontSizePx: Float,
    val selectedBgRadiusPx: Float,
    val longPressIconBitmaps: List<Bitmap> = emptyList(),
    /** 长按菜单几列几行（单行时 [columns] = 项数、[rows] = 1）。 */
    val columns: Int = 1,
    val rows: Int = 1,
    /** 每格多大（像素）；[cellHeightPx] 是一行气泡主体的高度（网格每格的高度，单行时等于 [bodyHeightPx]）。 */
    val cellWidthPx: Float = 0f,
    val cellHeightPx: Float = 0f,
    /** 动画中的高亮格子（单位是格，可在两格之间）；静止时是 [selectedLongPressIndex] 对应的列、行。 */
    val selectedCellX: Float = (selectedLongPressIndex % columns.coerceAtLeast(1)).toFloat(),
    val selectedCellY: Float = (selectedLongPressIndex / columns.coerceAtLeast(1)).toFloat(),
    val accentArgb: Int = 0xFF8F73E2.toInt(),
    val gapPx: Float = 0f,
    /** 字母行行号（-1 = 没有字母行）和它在格里居中的浮点偏移；见 [longPressItemCenterX]。 */
    val letterRow: Int = -1,
    val letterRowOffset: Float = 0f,
    /** 长按选项从按键气泡展开的进度：0 是按键上方的圆气泡，1 是完整的长按菜单。 */
    val reveal: Float = 1f,
    /** 整个气泡的透明度，出现和松手淡出用。 */
    val alpha: Float = 1f,
)

/**
 * 第 [index] 项中心的 x（单位：格宽，0 是网格左边）。
 * 字母行（[letterRow]）按 [letterRowOffset] 居中，可以落在半格上；其他行就是本格的中间。
 */
internal fun longPressItemCenterX(index: Int, columns: Int, letterRow: Int, letterRowOffset: Float): Float {
    val cols = columns.coerceAtLeast(1)
    val column = index % cols
    val row = index / cols
    return if (letterRow >= 0 && row == letterRow) letterRowOffset + column + 0.5f else column + 0.5f
}

/** 按压气泡抬起后的滞留时长：随抬起瞬间消失看不清键位提示（主流输入法约 50~80ms），取中值。 */
private const val PRESS_BUBBLE_RELEASE_DELAY_MS = 60L

/**
 * 各布局共享的气泡状态持有器。
 *
 * 封装"按压气泡抬起后短暂滞留"逻辑：抬起瞬间不清空状态，而是保留气泡内容与位置
 * [PRESS_BUBBLE_RELEASE_DELAY_MS] 毫秒再消失；期间任意新手势（新键按压/滑动/长按）
 * 会立即取消滞留并切换为新气泡，快速连打无延迟感。
 * 仅对按压气泡滞留——滑动选择与长按选择的气泡在松手时语义上已结束（候选已提交），立即消失。
 */
class SwipeBubbleController(
    private val scope: CoroutineScope,
    showPressBubble: Boolean = false,
) {
    private var pressBubbleEnabled = showPressBubble
    var state by mutableStateOf(SwipeState())
        private set
    var keyBounds by mutableStateOf(Rect(0f, 0f, 0f, 0f))
        private set
    private var releaseJob: Job? = null
    private var overlappingPress = false
    internal var onPreviewChanged: ((SwipeState, Rect) -> Unit)? = null
    /** 这次清空是按键气泡松手停留走完（可以淡出），不是拂动、关开关这类要立即清掉的。 */
    internal var clearedAfterRelease = false
        private set

    private fun publish(value: SwipeState, bounds: Rect = keyBounds) {
        if (state == value && keyBounds == bounds) return
        state = value
        keyBounds = bounds
        onPreviewChanged?.invoke(value, bounds)
    }

    fun dispose() {
        releaseJob?.cancel()
        releaseJob = null
        overlappingPress = false
    }

    fun setPressBubbleEnabled(enabled: Boolean) {
        if (pressBubbleEnabled == enabled) return
        pressBubbleEnabled = enabled
        if (!enabled && state.isPressed && !state.isLongPress && !state.isSwiping) {
            dispose()
            publish(SwipeState())
        }
    }

    fun update(newState: SwipeState, bounds: Rect) {
        val gestureActive = newState.isSwiping || newState.isPressed || newState.isLongPress
        // The old finger can lift while the next key is still held. Its release
        // must not move the preview back or start a timer for the new finger.
        if (!gestureActive && newState.keyFlick == null &&
            (releaseJob != null || (overlappingPress && keyBounds != bounds))) return
        // A vertical flick is rendered inside its key, including below the commit
        // threshold. Clear an existing tap bubble immediately instead of delaying it.
        if (newState.keyFlick != null) {
            dispose()
            publish(SwipeState())
            return
        }
        // 默认关闭时，普通按下/抬起不能让整个键盘重组或启动延迟协程。
        // 拂动/长按是选择反馈，仍需显示；退出这些反馈时只清一次状态。
        if (!pressBubbleEnabled && !newState.isSwiping && !newState.isLongPress) {
            dispose()
            if (state.isSwiping || state.isLongPress || state.isPressed) publish(SwipeState())
            return
        }
        if (newState.isPressed && state.isPressed && bounds != keyBounds && releaseJob == null)
            overlappingPress = true
        if (!gestureActive) overlappingPress = false
        releaseJob?.cancel()
        releaseJob = null
        val prev = state
        if (!gestureActive &&
            prev.isPressed && prev.pressedText != null &&
            !prev.isSwiping && !prev.isLongPress
        ) {
            releaseJob = scope.launch {
                delay(PRESS_BUBBLE_RELEASE_DELAY_MS)
                releaseJob = null
                clearedAfterRelease = true
                try { publish(SwipeState()) } finally { clearedAfterRelease = false }
            }
            return
        }
        publish(newState, bounds)
    }
}

@Composable
fun rememberSwipeBubbleController(): SwipeBubbleController {
    val scope = rememberCoroutineScope()
    val showPressBubble = LocalKeyboardInputPreferences.current.showPressBubble
    val controller = remember(scope) { SwipeBubbleController(scope, showPressBubble) }
    SideEffect { controller.setPressBubbleEnabled(showPressBubble) }
    DisposableEffect(controller) { onDispose { controller.dispose() } }
    return controller
}

@Composable
fun rememberSwipeBubbleDrawData(
    swipeState: SwipeState,
    keyBounds: Rect,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    accentColor: Color = Color(0xFF8F73E2),
    keyWidth: Float,
    keyboardWidth: Float,
): BubbleDrawData? {
    val context = LocalContext.current
    val showPressBubble = LocalKeyboardInputPreferences.current.showPressBubble
    if (swipeState.keyFlick != null) return null
    if (!swipeState.isSwiping && !(showPressBubble && swipeState.isPressed) && !swipeState.isLongPress) return null

    val textColor = (if (swipeState.isDanger) Color.White else keyTextColor).toArgb()
    val longPressIconBitmaps = remember(swipeState.longPressDrawableIds, textColor) {
        swipeState.longPressDrawableIds.mapNotNull { id ->
            val drawable = context.resources.getDrawable(id, context.theme)?.mutate() ?: return@mapNotNull null
            drawable.setTint(textColor)
            val w = drawable.intrinsicWidth.coerceAtLeast(1)
            val h = drawable.intrinsicHeight.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val bmpCanvas = android.graphics.Canvas(bitmap)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(bmpCanvas)
            bitmap
        }
    }

    val inputPrefs = LocalKeyboardInputPreferences.current
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val keyTextScale = inputPrefs.keyTextScale * (customStyle.activeTypography().keyTextScale ?: 1f)
    val keyCornerRadiusDp = LocalKeyCornerRadius.current.value
    return measureSwipeBubble(swipeState, keyBounds, keyBackgroundColor, keyTextColor, accentColor,
        keyWidth, keyboardWidth, LocalDensity.current, bubbleReferenceHeightDp(), longPressIconBitmaps,
        textScale = keyTextScale, keyCornerRadiusDp = keyCornerRadiusDp)
}

@Composable
internal fun bubbleReferenceHeightDp() =
    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) 44f else 56f

/**
 * 气泡主体（一行）的高度，像素：`KeyboardDimensions.BubbleHeightDown` 按键帽大小放大。
 * 气泡自己画（[measureSwipeBubble]）和长按菜单的网格、往上推触发编辑的距离（[KeyButton]）用同一份。
 */
internal fun bubbleBodyHeightPx(density: Density, keyHeightPx: Float, referenceHeightDp: Float): Float =
    with(density) { BubbleBodyHeight.toPx() } * bubbleScaleFor(density, keyHeightPx, referenceHeightDp)

/** 气泡底边离按键顶边的空，像素；同一个放大。 */
internal fun bubbleGapPx(density: Density, keyHeightPx: Float, referenceHeightDp: Float): Float =
    with(density) { 6.dp.toPx() } * bubbleScaleFor(density, keyHeightPx, referenceHeightDp)

/** 气泡随键帽放大的倍数（和 [measureSwipeBubble] 同一个数）。 */
internal fun bubbleScaleFor(density: Density, keyHeightPx: Float, referenceHeightDp: Float): Float =
    adaptiveBubbleScale(adaptiveKeyContentScale(keyHeightPx / density.density, referenceHeightDp))

internal fun measureSwipeBubble(swipeState: SwipeState, keyBounds: Rect, keyBackgroundColor: Color,
    keyTextColor: Color, accentColor: Color, keyWidth: Float, keyboardWidth: Float, density: Density,
    referenceHeightDp: Float, longPressIconBitmaps: List<Bitmap> = emptyList(),
    keyLabelTypeface: Typeface = AppFonts.keyLabelTypeface,
    textScale: Float = 1f,
    keyCornerRadiusDp: Float = BubbleCornerRadius.value): BubbleDrawData? {
    val isLongPressMode = swipeState.isLongPress && swipeState.longPressItems.isNotEmpty()
    val displayText = if (isLongPressMode) null
        else if (swipeState.isPressed) swipeState.pressedText
        else swipeState.swipeText
    if (!isLongPressMode && displayText.isNullOrEmpty()) return null

    val contentScale = adaptiveKeyContentScale(
        keyHeightDp = keyBounds.height / density.density,
        referenceHeightDp = referenceHeightDp,
    )
    val bubbleScale = adaptiveBubbleScale(contentScale)
    // 一行候选的高度（[BubbleBodyHeight] 按键帽放大）：单行气泡的主体高度，网格里就是每格的高度。
    val bodyHeightPx = bubbleBodyHeightPx(density, keyBounds.height, referenceHeightDp)
    // 尖端完整覆盖按下的按键（与按键同高），宽体锚定按键顶部悬在上方（见 boxTop）。
    // 全部基于真实按键 bounds 计算，不再用 KeyHeight 估算值——
    // 键盘高度被调大时估算失准，宽体会下沉进按键被手指挡住。
    val pointerHeightPx = keyBounds.height
    val baseCornerDp = keyCornerRadiusDp.coerceIn(BubbleCornerRadius.value, 13f)
    val cornerRadiusPx = with(density) { baseCornerDp.dp.toPx() } * bubbleScale
    val screenMarginPx = with(density) { BubbleScreenMargin.toPx() }
    val keyWidthPx = keyWidth
    // Same look as the kana flick disc: a single choice is a round bubble, several form a capsule.
    val minBodyWidthPx = bodyHeightPx
    val shadowRadiusPx = with(density) { (if (isLongPressMode) 8.dp else 4.dp).toPx() } * bubbleScale

    val accentArgb = accentColor.toArgb()
    val isDarkTheme = keyTextColor == Color(0xFFE8EAED)
    val bgColor = (if (swipeState.isDanger) {
        if (swipeState.isSwipeDown) Color(0xFF1A73E8) else Color(0xFFD93025)
    } else keyBackgroundColor).toArgb()
    val textColor = (if (swipeState.isDanger) Color.White else keyTextColor).toArgb()
    val effectiveTextScale = textScale.coerceIn(0.8f, 1.5f)

    bubbleMeasurePaint.textSize = with(density) { 16.sp.toPx() } * bubbleScale * effectiveTextScale

    // 浮窗与日语假名圆盘同样悬在按键上方留一点空隙；按键区只保留顶部的小三角指向浮窗。
    val gapPx = bubbleGapPx(density, keyBounds.height, referenceHeightDp)
    // 长按菜单的格子（四项以内单行，五项起网格），和手指选中用同一份（[KeyboardKeyMetrics.longPressMenuGrid]）。
    val grid = KeyboardKeyMetrics.longPressMenuGrid(keyBounds.left, keyWidthPx, swipeState.longPressItems.size,
        swipeState.longPressDrawableIds.isNotEmpty(), keyboardWidth, screenMarginPx, bodyHeightPx, gapPx,
        shape = swipeState.longPressGridShape, cellWidthPx = swipeState.longPressCellWidth)
    // 九键的字母行（有 LETTER 项时）：行号和半格居中偏移。
    val (letterRow, letterRowOffset) = KeyboardKeyMetrics.t9LetterRowInfo(
        swipeState.longPressItemKinds, grid.columns)
    val bodyHeight = if (isLongPressMode) grid.height else bodyHeightPx
    // A single long-press choice (the digit of a nine-key flick key) is the round bubble too.
    val bodyWidth = if (isLongPressMode && swipeState.longPressItems.size == 1 && swipeState.longPressDrawableIds.isEmpty()) {
        maxOf(bubbleMeasurePaint.measureText(swipeState.longPressItems.first()) + with(density) { 20.dp.toPx() } * bubbleScale, minBodyWidthPx)
    } else if (isLongPressMode) {
        grid.width
    } else {
        maxOf(bubbleMeasurePaint.measureText(displayText!!) + with(density) { 20.dp.toPx() } * bubbleScale, minBodyWidthPx)
    }

    val textSizePx = with(density) { 16.sp.toPx() } * bubbleScale * effectiveTextScale
    val selectedFontSizePx = with(density) { (if (isLongPressMode) 21.sp else 20.sp).toPx() } * bubbleScale * effectiveTextScale
    val normalFontSizePx = with(density) { 16.sp.toPx() } * bubbleScale * effectiveTextScale
    val selectedBgRadiusPx = with(density) { 6.dp.toPx() } * bubbleScale

    val pointerCenterX = keyBounds.left + keyBounds.width / 2f
    val bodyLeft = if (isLongPressMode && swipeState.longPressItems.size > 1) grid.left
    else (pointerCenterX - bodyWidth / 2f).coerceIn(
        screenMarginPx,
        maxOf(screenMarginPx, keyboardWidth - bodyWidth - screenMarginPx)
    )
    val bodyRight = bodyLeft + bodyWidth
    val pointerLeft = pointerCenterX - keyWidthPx / 2f
    val boxLeft = minOf(bodyLeft, pointerLeft)
    val boxTop = keyBounds.top - bodyHeight - gapPx
    val bodyLeftInBox = bodyLeft - boxLeft
    val pointerLeftInBox = pointerLeft - boxLeft
    val pathBodyLeft = bodyLeftInBox
    val pathBodyWidth = bodyWidth

    val paddingPx = with(density) { 10.dp.toPx() } * bubbleScale

    return BubbleDrawData(
        boxLeft = boxLeft,
        boxTop = boxTop,
        pathBodyLeft = pathBodyLeft,
        pathBodyWidth = pathBodyWidth,
        pointerLeftInBox = pointerLeftInBox,
        keyWidthPx = keyWidthPx,
        bodyHeightPx = bodyHeight,
        pointerHeightPx = pointerHeightPx + gapPx,
        cornerRadiusPx = cornerRadiusPx,
        isLeftFlush = false,
        isRightFlush = false,
        bgColor = bgColor,
        textColor = textColor,
        displayText = displayText,
        isLongPressMode = isLongPressMode,
        longPressItems = swipeState.longPressItems,
        selectedLongPressIndex = swipeState.selectedLongPressIndex,
        columns = if (isLongPressMode) grid.columns else 1,
        rows = if (isLongPressMode) grid.rows else 1,
        // 单项（九键数字、单个候选）是一个圆气泡，宽度是量出来的字宽，不算一格宽。
        cellWidthPx = if (isLongPressMode && grid.columns > 1) grid.cellWidth else bodyWidth,
        cellHeightPx = if (isLongPressMode) grid.cellHeight else bodyHeight,
        bodyWidth = bodyWidth,
        textStartX = bodyLeftInBox + paddingPx,
        keyLabelTypeface = keyLabelTypeface,
        shadowRadiusPx = shadowRadiusPx,
        textSizePx = textSizePx,
        selectedFontSizePx = selectedFontSizePx,
        normalFontSizePx = normalFontSizePx,
        selectedBgRadiusPx = selectedBgRadiusPx,
        longPressIconBitmaps = longPressIconBitmaps,
        accentArgb = accentArgb,
        gapPx = gapPx,
        // 九键：字母行居中（可以落在半格上），绘制和高亮都按这个偏移算。
        letterRow = letterRow,
        letterRowOffset = letterRowOffset,
    )
}

fun DrawScope.drawSwipeBubble(data: BubbleDrawData) {
    drawIntoCanvas { paintSwipeBubble(it.nativeCanvas, data) }
}

internal fun paintSwipeBubble(canvas: android.graphics.Canvas, data: BubbleDrawData) {
    val alpha = data.alpha.coerceIn(0f, 1f)
    if (alpha <= 0f) return
    canvas.withSave {
        canvas.translate(data.boxLeft, data.boxTop)

        // 选项按完整的格子排，画出来的底板从按键上方的圆气泡长到整个菜单（[BubbleDrawData.reveal]）：
        // 单行是横向长开；多行（网格）时高度也跟着往上长，从贴在按键上的那一行开始。
        val fullLeft = data.pathBodyLeft
        val fullRight = fullLeft + data.pathBodyWidth
        val reveal = data.reveal.coerceIn(0f, 1f)
        val rowHeight = if (data.cellHeightPx > 0f) data.cellHeightPx else data.bodyHeightPx
        val startWidth = minOf(rowHeight, data.pathBodyWidth)
        val startCenter = bubbleRevealStartCenter(data.pointerLeftInBox + data.keyWidthPx / 2f, fullLeft, fullRight, startWidth)
        val bodyLeft = lerp(startCenter - startWidth / 2f, fullLeft, reveal)
        val bodyRight = lerp(startCenter + startWidth / 2f, fullRight, reveal)
        // 底边固定在按键上方（和三角形对得上），往上长高；单行时高度本来就只有一行，和以前一样。
        val bodyBottom = data.bodyHeightPx
        val bodyTop = bodyBottom - lerp(rowHeight, data.bodyHeightPx, reveal)
        val radius = minOf(rowHeight, bodyBottom - bodyTop) / 2f
        bubbleFillPaint.color = fade(data.bgColor, alpha)
        if (data.isLongPressMode) {
            bubbleFillPaint.setShadowLayer(
                data.shadowRadiusPx * 0.75f,
                0f,
                data.shadowRadiusPx * 0.22f,
                fade(android.graphics.Color.argb(0x46, 0, 0, 0), alpha),
            )
        } else {
            bubbleFillPaint.setShadowLayer(data.shadowRadiusPx, 0f, 0f, fade(SHADOW_COLOR, alpha))
        }
        canvas.drawRoundRect(bodyLeft, bodyTop, bodyRight, bodyBottom, radius, radius, bubbleFillPaint)

        // 长按胶囊依靠键盘压暗遮罩与实心高亮圆对齐锚点，不再画脱离的小三角；仅普通单键按压浮标保留指向尖角。
        val keyTop = data.bodyHeightPx + data.gapPx
        if (!data.isLongPressMode && data.pointerHeightPx > data.gapPx + 1f) {
            val keyCenter = data.pointerLeftInBox + data.keyWidthPx / 2f
            val halfBase = minOf(data.keyWidthPx, data.pointerHeightPx - data.gapPx) * 0.16f
            val depth = halfBase * 1.06f
            bubblePath.rewind()
            bubblePath.moveTo(keyCenter - halfBase, keyTop)
            bubblePath.lineTo(keyCenter, keyTop + depth)
            bubblePath.lineTo(keyCenter + halfBase, keyTop)
            bubblePath.close()
            bubbleBgPaint.color = fade(withAlpha(data.accentArgb, 0x99), alpha)
            canvas.drawPath(bubblePath, bubbleBgPaint)
        }

        if (data.isLongPressMode) {
            val columns = data.columns.coerceAtLeast(1)
            val rows = data.rows.coerceAtLeast(1)
            val cellWidth = if (data.cellWidthPx > 0f) data.cellWidthPx else data.pathBodyWidth / data.longPressItems.size
            val cellHeight = rowHeight
            canvas.save()
            // 展开中只露出已经长出来的那一段（网格是从下往上长的）。
            canvas.clipRect(bodyLeft, bodyTop, bodyRight, bodyBottom)
            // 展开过半才显出选项，免得字挤在窄条里。
            val itemsAlpha = alpha * ((reveal - 0.30f) / 0.70f).coerceIn(0f, 1f)
            val cellX = data.selectedCellX.coerceIn(0f, (columns - 1).toFloat())
            val cellY = data.selectedCellY.coerceIn(0f, (rows - 1).toFloat())
            // 下滑离开选择区（[KeyGestureActions.longPressCancelBelow]）：一项都不高亮，松手不输入。
            val noneSelected = data.selectedLongPressIndex < 0

            // Gboard 式实心主题强调色大圆（与胶囊端帽同心留约 6dp 呼吸边），随手指在格子上平滑位移。
            val discArgb = withAlpha(data.accentArgb, 0xFF)
            val discRadius = minOf(cellHeight * 0.38f, cellWidth * 0.55f)
            bubbleBgPaint.color = fade(discArgb, if (noneSelected) 0f else itemsAlpha)
            if (!noneSelected) canvas.drawCircle(fullLeft + (cellX + 0.5f) * cellWidth, (cellY + 0.5f) * cellHeight,
                discRadius, bubbleBgPaint)

            val onAccentArgb = contrastOnAccent(discArgb)
            val restingTextArgb = withAlpha(data.textColor, 0xE6)

            data.longPressItems.forEachIndexed { index, item ->
                // 空串是格子里的空位（九键字母行两边的留空）：不画字，也不占高亮。
                if (item.isEmpty()) return@forEachIndexed
                val row = index / columns
                // 字母行可能按半格居中（九键）：字、图标都画在项的中心上；其他行就是本格中间。
                val itemCenter = longPressItemCenterX(index, columns, data.letterRow, data.letterRowOffset)
                val centerX = fullLeft + itemCenter * cellWidth
                val itemLeft = centerX - cellWidth / 2f
                val cellCenterY = (row + 0.5f) * cellHeight
                // 1 = 高亮正停在这一项，0 = 离开一格以上；颜色、字号与字重跟随实心高亮圆连续插值。
                val emphasis = if (noneSelected) 0f else (1f - kotlin.math.hypot(cellX - (itemCenter - 0.5f), cellY - row)).coerceIn(0f, 1f)
                if (data.longPressIconBitmaps.isNotEmpty() && index < data.longPressIconBitmaps.size) {
                    val icon = data.longPressIconBitmaps[index]
                    val iconSize = cellHeight * 0.44f
                    val iconLeft = itemLeft + (cellWidth - iconSize) / 2f
                    val iconTop = cellCenterY - iconSize / 2f
                    bubbleIconPaint.alpha = (itemsAlpha * 255f).toInt().coerceIn(0, 255)
                    bubbleIconPaint.colorFilter = android.graphics.PorterDuffColorFilter(
                        blendArgb(restingTextArgb, onAccentArgb, emphasis),
                        android.graphics.PorterDuff.Mode.SRC_IN,
                    )
                    canvas.drawBitmap(
                        icon, null,
                        android.graphics.RectF(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize),
                        bubbleIconPaint
                    )
                    bubbleIconPaint.colorFilter = null
                } else {
                    val superscriptScale = if (item.length == 1 && item[0] in SUPERSCRIPT_DIGITS) 1.26f else 1f
                    bubbleLabelPaint.color = fade(blendArgb(restingTextArgb, onAccentArgb, emphasis), itemsAlpha)
                    bubbleLabelPaint.textSize = lerp(data.normalFontSizePx, data.selectedFontSizePx, emphasis) * superscriptScale
                    bubbleLabelPaint.textAlign = Paint.Align.CENTER
                    bubbleLabelPaint.isFakeBoldText = emphasis >= 0.45f
                    bubbleLabelPaint.typeface = data.keyLabelTypeface
                    val textY = cellCenterY - (bubbleLabelPaint.fontMetrics.ascent + bubbleLabelPaint.fontMetrics.descent) / 2f
                    canvas.drawText(item, centerX, textY, bubbleLabelPaint)
                }
            }
            canvas.restore()
        } else if (data.displayText != null) {
            canvas.save()
            canvas.clipRect(bodyLeft, bodyTop, bodyRight, bodyBottom)
            bubbleTextPaint.color = fade(data.textColor, alpha)
            bubbleTextPaint.textSize = data.selectedFontSizePx
            bubbleTextPaint.textAlign = Paint.Align.CENTER
            bubbleTextPaint.typeface = data.keyLabelTypeface
            bubbleTextPaint.isFakeBoldText = true
            val textCenterX = fullLeft + data.pathBodyWidth / 2f
            val textY = data.bodyHeightPx / 2f - (bubbleTextPaint.fontMetrics.ascent + bubbleTextPaint.fontMetrics.descent) / 2f
            canvas.drawText(data.displayText, textCenterX, textY, bubbleTextPaint)
            canvas.restore()
        }
    }
}

/**
 * 气泡展开起点（按键上方的圆气泡）的中心，夹在整条 [fullLeft]..[fullRight] 里。
 * 单个字的按键气泡、滑动符号气泡本身就是圆的，起点宽度等于整条，两头算出来理论上相等；
 * 但 fullLeft 不是 0 时（最左边的 Q 键气泡被挪进屏幕边距，或按键比气泡宽）浮点舍入会让右界比左界小一点点，
 * coerceIn 遇到这种空区间直接抛异常，画气泡时整个输入法闪退（11-11 荣耀 WIN 用户按 Q 闪退）。右界不小于左界。
 */
internal fun bubbleRevealStartCenter(pointerCenter: Float, fullLeft: Float, fullRight: Float, startWidth: Float): Float {
    val lowest = fullLeft + startWidth / 2f
    val highest = fullRight - startWidth / 2f
    return pointerCenter.coerceIn(lowest, maxOf(lowest, highest))
}

private fun lerp(start: Float, stop: Float, fraction: Float) = if (fraction >= 1f) stop else start + (stop - start) * fraction

/** 按 [alpha] 再乘一次透明度；alpha 为 1 时原样返回，静止时画法与以前完全相同。 */
private fun fade(argb: Int, alpha: Float): Int =
    if (alpha >= 1f) argb else withAlpha(argb, ((argb ushr 24) * alpha).toInt().coerceIn(0, 255))

private fun withAlpha(argb: Int, alpha: Int): Int = (argb and 0x00FFFFFF) or (alpha shl 24)

private const val SUPERSCRIPT_DIGITS = "⁰¹²³⁴⁵⁶⁷⁸⁹"

/** 实心强调色圆盘上的高对比文字颜色：按 WCAG 线性相对亮度判定，中饱和蓝/青/紫圆盘配纯白字，高明度浅圆盘配深黑字。 */
internal fun contrastOnAccent(accentArgb: Int): Int {
    val lum = androidx.core.graphics.ColorUtils.calculateLuminance(accentArgb)
    return if (lum > 0.48) 0xFF0F141A.toInt() else 0xFFFFFFFF.toInt()
}

private fun blendArgb(from: Int, to: Int, t: Float): Int {
    val f = t.coerceIn(0f, 1f)
    if (f <= 0f) return from
    if (f >= 1f) return to
    val a = (android.graphics.Color.alpha(from) + (android.graphics.Color.alpha(to) - android.graphics.Color.alpha(from)) * f).toInt()
    val r = (android.graphics.Color.red(from) + (android.graphics.Color.red(to) - android.graphics.Color.red(from)) * f).toInt()
    val g = (android.graphics.Color.green(from) + (android.graphics.Color.green(to) - android.graphics.Color.green(from)) * f).toInt()
    val b = (android.graphics.Color.blue(from) + (android.graphics.Color.blue(to) - android.graphics.Color.blue(from)) * f).toInt()
    return android.graphics.Color.argb(a, r, g, b)
}
