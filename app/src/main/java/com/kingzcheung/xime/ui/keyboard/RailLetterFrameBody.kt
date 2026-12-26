package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import com.kingzcheung.xime.keyboard.GestureAction
import com.kingzcheung.xime.settings.CustomKeyboardLayout
import com.kingzcheung.xime.settings.FrameAnchor
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.LetterFrameTemplate
import com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig
import com.kingzcheung.xime.settings.RailKeyRole
import com.kingzcheung.xime.settings.RailSide
import com.kingzcheung.xime.settings.RailSlot
import kotlin.math.abs

/** 带侧栏外框的字母行里的一格：字母键（可含合并键）或四角固定锚点。 */
internal sealed interface RailFrameCellSlot {
    /** 这一格在本行里占的份数，按中央列宽计。 */
    val weight: Float
}

/** 字母格：[weight] 来自 [CustomKeyboardLayout.rowWidths] 的归一结果，合并键按字母数占份数。 */
internal data class LetterSlot(val key: String, override val weight: Float) : RailFrameCellSlot

/** 锚点格：占一列，[FrameAnchor.text] 是键面符号。 */
internal data class AnchorSlot(val anchor: FrameAnchor, override val weight: Float = 1f) : RailFrameCellSlot

private const val RAIL_PLAN_EPSILON = 0.01f

/**
 * 把一排字母格和这一排的锚点排成中央区的槽序列（总份数等于外框的 centralColumns）。
 *
 * 行被锚点切成若干段：每段宽度 = 下一锚点的 `startColumn` 减当前列游标，字母按 [CustomKeyboardLayout.rowWidths]
 * 的归一宽度顺序填段，单字母占 1 份、合并键占 2 份（`rowWidths` 归一后总和恒等于本排字母总占位 4 或 6）。
 * 以 ClearFlow 第一排为例：锚点在第 0 列与第 5 列，列 0 先放锚点、列 1–4 宽 4 正好放下 `q w c j`，
 * 列 5 放锚点；即使把 `q` 与 `w` 合并成 `qw`（占 2 份）或手动调宽，字母区总份数仍归一到 4、整行仍恰好铺满 6 列。
 *
 * 草稿或非法行（锚点错位、字母填不满或多余、总份数不等于 centralColumns）时退回按顺序摆放字母再放锚点的安全排布，
 * 不抛异常；正常渲染前布局已由 [LetterFrameTemplate.isValidRows] 约束，不会走到兜底。
 */
internal fun planRailFrameRow(
    layout: CustomKeyboardLayout,
    rowIndex: Int,
    cells: List<String>,
): List<RailFrameCellSlot> {
    val frame = layout.frame
    val widths = layout.rowWidths(cells)
    val anchors = frame.anchors.filter { it.rowIndex == rowIndex }.sortedBy { it.startColumn }
    val slots = ArrayList<RailFrameCellSlot>(cells.size + anchors.size)
    var letterIndex = 0
    var cursor = 0
    var valid = true
    for (anchor in anchors) {
        val segment = anchor.startColumn - cursor
        if (segment < 0) { valid = false; break }
        val next = fillSegment(slots, cells, widths, letterIndex, segment.toFloat())
        if (next < 0) { valid = false; break }
        letterIndex = next
        slots += AnchorSlot(anchor)
        cursor = anchor.startColumn + 1
    }
    if (valid) {
        val tail = frame.centralColumns - cursor
        val next = if (tail < 0) -1 else fillSegment(slots, cells, widths, letterIndex, tail.toFloat())
        if (next != cells.size) valid = false
    }
    val total = slots.sumOf { it.weight.toDouble() }.toFloat()
    if (!valid || abs(total - frame.centralColumns) > RAIL_PLAN_EPSILON) {
        val fallback = ArrayList<RailFrameCellSlot>(cells.size + anchors.size)
        cells.forEachIndexed { index, key -> fallback += LetterSlot(key, widths.getOrElse(index) { 1f }) }
        anchors.forEach { fallback += AnchorSlot(it) }
        return fallback
    }
    return slots
}

/** 从 [from] 起取字母填满 [budget] 份宽度；正好填满返回下一个字母下标，填不满或超出返回 -1。 */
private fun fillSegment(
    slots: MutableList<RailFrameCellSlot>,
    cells: List<String>,
    widths: List<Float>,
    from: Int,
    budget: Float,
): Int {
    var filled = 0f
    var index = from
    while (filled < budget - RAIL_PLAN_EPSILON && index < cells.size) {
        val weight = widths.getOrElse(index) { 1f }
        if (filled + weight > budget + RAIL_PLAN_EPSILON) return -1
        slots += LetterSlot(cells[index], weight)
        filled += weight
        index++
    }
    return if (abs(filled - budget) <= RAIL_PLAN_EPSILON) index else -1
}

/**
 * 侧栏每个槽位的高度权重：按它跨过的连续 [RailSlot.rowSpan] 行累加 [rowWeights]。
 * 结果与 [rowWeights] 一一对齐（每侧列表顺序同 [LetterFrameTemplate.railSlots]），
 * 因此左右栏每侧权重之和都等于 [rowWeights] 之和，栏槽与中央行共用同一套高度分配，边界严格对齐。
 */
internal fun railSlotRowWeights(
    layout: CustomKeyboardLayout,
    rowWeights: List<Float>,
): Map<RailSide, List<Float>> {
    val frame = layout.frame
    return RailSide.entries.associateWith { side ->
        var cursor = 0
        frame.railSlots(side).map { slot ->
            val weight = (cursor until cursor + slot.rowSpan).sumOf { index ->
                (rowWeights.getOrNull(index) ?: 0f).toDouble()
            }.toFloat()
            cursor += slot.rowSpan
            weight
        }
    }
}

/**
 * 锚点键在中文全角/英文半角下实际提交的字符：英文或半角原样送出，中文全角把 `! ? , .` 换成全角标点
 * （`,` 全角是 `，`，`.` 全角是中文句号 `。`，与底排空格两侧标点的全角口径一致）。
 */
internal fun frameAnchorCommitText(text: String, isAsciiMode: Boolean, fullWidth: Boolean): String {
    if (isAsciiMode || !fullWidth) return text
    return when (text) {
        "!" -> "！"
        "?" -> "？"
        "," -> "，"
        "." -> "。"
        else -> text
    }
}

/** 外框锚点键 `!` 长按气泡在长按作用域里的保留键名。 */
internal const val FRAME_BANG_BUBBLE_KEY = "anchor.bang"

/** 外框锚点键 `?` 长按气泡在长按作用域里的保留键名。 */
internal const val FRAME_QUESTION_BUBBLE_KEY = "anchor.question"

/**
 * 外框四角锚点键长按气泡的保留键名：`,` `.` 与底排逗号、句号键共用同一份保留键，
 * 从而与底排共享用户保存的候选覆盖（未保存覆盖时各自仍用自己算出的默认条）；
 * `!` `?` 各有独立保留键，其余文本退回按文本命名的稳定键。
 */
internal fun frameAnchorBubbleKey(text: String): String = when (text) {
    "," -> BOTTOM_COMMA_BUBBLE_KEY
    "." -> BOTTOM_PERIOD_BUBBLE_KEY
    "!" -> FRAME_BANG_BUBBLE_KEY
    "?" -> FRAME_QUESTION_BUBBLE_KEY
    else -> "anchor.$text"
}

/** 外框锚点键长按气泡编辑浮窗右上角显示的键名（与 [frameAnchorBubbleKey] 的保留键一一对应）。 */
internal fun frameAnchorBubbleTitle(text: String): String = when (text) {
    "," -> bottomPunctuationTitle("comma")
    "." -> bottomPunctuationTitle("period")
    "!" -> "感叹号键"
    "?" -> "问号键"
    else -> "锚点键"
}

/**
 * 带侧栏外框的实盘字母区（ClearFlow 五排）：左栏、中央字母区（含四角锚点）、右栏。
 *
 * 中央每排用 [planRailFrameRow] 决定字母与锚点顺序与份数；左右栏槽位高度来自 [railSlotRowWeights]，
 * 与中央行权重相同，栏槽跨两排时底边正好贴住中央第二排底边。各角色键（Shift、语言、空格、符号面板、
 * 删除、回车）由调用方通过 [roleSlot] 提供，复用底排既有实现与落点登记。
 *
 * 合并键拆分：与标准三排一致，只有「按住 Shift 拖动」或「按住符号键当 Ctrl」时才拆；但侧栏模板五排都拆
 * （不沿用标准三排只拆前 3 排的索引边界），拆开后每半格权重仍按 [planRailFrameRow] 归一，整行份数不变。
 *
 * [isVoicePlaceholder] 为真（语音模式且未固定）时中央格画半透明占位、不响应打字；侧栏占位由 [roleSlot] 自己处理。
 * 字母槽的份数在 [planRailFrameRow] 给出的基准上再乘一层 SCOPE_CUSTOM 的皮肤单键宽度倍率
 * （`widthScaleFor`，按小写键名），与标准行 [KeyboardRowWithConfig] 同一规则；锚点不参与。
 */
@Composable
internal fun RailLetterFrameBody(
    layout: CustomKeyboardLayout,
    rows: List<List<String>>,
    modifier: Modifier = Modifier,
    splitMerged: Boolean = false,
    isVoicePlaceholder: Boolean = false,
    isShifted: Boolean = false,
    isAsciiMode: Boolean = false,
    config: KeyboardRowConfig,
    longPressKeyMap: Map<String, String> = emptyMap(),
    onKeyPress: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)? = null,
    onKeyRelease: ((String) -> Unit)? = null,
    swipeDownHintsEnabled: Boolean = true,
    swipeUpHintsEnabled: Boolean = true,
    onCommitText: ((String) -> Unit)? = null,
    onGestureAction: ((GestureAction, String) -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    /** 锚点键提交通道，与底排标点同一套全角/半角判定（[KeyboardLayout] 的 commitPunctuation）。 */
    commitPunctuation: (String) -> Unit,
    directEnglishPunctuation: Boolean,
    japanesePunctuation: Boolean,
    /** 侧栏角色键内容；侧栏宽度权重由本组件给出，内容只需填满传入的 Modifier。 */
    roleSlot: @Composable (RailSide, RailSlot, Modifier) -> Unit,
) {
    val frame = layout.frame
    val customKeyStyle = LocalKeyCustomStyleConfig.current
    val displayRows = remember(rows, splitMerged, frame.letterRowCount) {
        val source = rows.take(frame.letterRowCount)
        if (!splitMerged) source else source.map { row ->
            row.flatMap { key ->
                if (key.length == 2 && key.all { it.lowercaseChar() in 'a'..'z' }) listOf(key.take(1), key.drop(1))
                else listOf(key)
            }
        }
    }
    val rowCells = remember(displayRows, frame.letterRowCount) {
        List(frame.letterRowCount) { index -> displayRows.getOrNull(index).orEmpty() }
    }
    // 五排模板没有四排皮肤行高的对应项，各行等高；左右栏与中央行共用这份权重，边界严格对齐。
    val rowWeights = remember(frame.letterRowCount) { List(frame.letterRowCount) { 1f } }
    val railWeights = remember(layout, frame, rowWeights) { railSlotRowWeights(layout, rowWeights) }
    Row(modifier = modifier.fillMaxWidth().fillMaxHeight()) {
        RailSideColumn(RailSide.LEFT, frame, railWeights, roleSlot)
        Column(Modifier.weight(frame.centralColumns.toFloat()).fillMaxHeight()) {
            rowCells.forEachIndexed { rowIndex, cells ->
                Row(Modifier.fillMaxWidth().weight(rowWeights[rowIndex])) {
                    val slots = remember(layout, rowIndex, cells, splitMerged) {
                        planRailFrameRow(layout, rowIndex, cells)
                    }
                    slots.forEachIndexed { cellIndex, cell ->
                        val slotWeight = when (cell) {
                            is LetterSlot -> cell.weight * customKeyStyle.widthScaleFor(cell.key.lowercase())
                            is AnchorSlot -> cell.weight
                        }
                        val slotModifier = Modifier.weight(slotWeight.coerceAtLeast(0.001f))
                        // 外框四角锚点（标点）也是只划界的非字母键：语音占位时同样当占位格划界。
                        val cellModifier = if (cell is AnchorSlot) slotModifier.reportTapBoundary(
                            "railframe:r$rowIndex:c$cellIndex", cell.anchor.text,
                        ) else slotModifier
                        if (isVoicePlaceholder) {
                            DummyKeyButton(
                                backgroundColor = config.keyBackgroundColor.copy(alpha = 0.5f),
                                modifier = cellModifier,
                            )
                        } else when (cell) {
                            is LetterSlot -> LetterKeyCap(
                                key = cell.key,
                                modifier = cellModifier.testTag("qwerty-key:${cell.key}"),
                                longPressKey = longPressKeyMap[cell.key] ?: cell.key,
                                isShifted = isShifted,
                                isAsciiMode = isAsciiMode,
                                config = config,
                                onKeyPress = onKeyPress,
                                onKeyPressDown = onKeyPressDown,
                                onKeyRelease = onKeyRelease,
                                swipeDownHintsEnabled = swipeDownHintsEnabled,
                                swipeUpHintsEnabled = swipeUpHintsEnabled,
                                onCommitText = onCommitText,
                                onGestureAction = onGestureAction,
                                onSwipeStateChange = onSwipeStateChange,
                            )
                            is AnchorSlot -> FrameAnchorKey(
                                anchor = cell.anchor,
                                gridColumns = frame.centralColumns,
                                modifier = cellModifier.testTag("frame-anchor:${cell.anchor.text}"),
                                isAsciiMode = isAsciiMode,
                                swipeUpHintsEnabled = swipeUpHintsEnabled,
                                swipeDownHintsEnabled = swipeDownHintsEnabled,
                                commitPunctuation = commitPunctuation,
                                directEnglishPunct = directEnglishPunctuation,
                                japaneseBottomPunct = japanesePunctuation,
                                config = config,
                                onKeyPressDown = onKeyPressDown,
                                onKeyRelease = onKeyRelease,
                                onSwipeStateChange = onSwipeStateChange,
                            )
                        }
                    }
                }
            }
        }
        RailSideColumn(RailSide.RIGHT, frame, railWeights, roleSlot)
    }
}

/** 一侧功能栏：列宽取模板的侧栏宽度，槽位按 [railSlotRowWeights] 的高度权重自上而下排。 */
@Composable
private fun RowScope.RailSideColumn(
    side: RailSide,
    frame: LetterFrameTemplate,
    railWeights: Map<RailSide, List<Float>>,
    roleSlot: @Composable (RailSide, RailSlot, Modifier) -> Unit,
) {
    val slots = frame.railSlots(side)
    val widthUnits = if (side == RailSide.LEFT) frame.leftRailWidthUnits else frame.rightRailWidthUnits
    if (slots.isEmpty() || widthUnits <= 0f) return
    val weights = railWeights[side].orEmpty()
    Column(Modifier.weight(widthUnits).fillMaxHeight()) {
        slots.forEachIndexed { index, slot ->
            // 同一组角色键 lambda 会左右栏、多个槽位复用：划界标识在外面按侧与槽位序号拼，
            // 不在 lambda 里写固定串，否则左右/多槽会共享一个 slotKey 互相覆盖。
            val roleModifier = Modifier.fillMaxSize()
                .reportTapBoundary("rail:${side.name.lowercase()}:$index", railRoleLabel(slot.role))
            Box(Modifier.weight(weights.getOrElse(index) { slot.rowSpan.toFloat() }).fillMaxWidth()
                .testTag("rail-slot:${side.name.lowercase()}:$index")) {
                roleSlot(side, slot, roleModifier)
            }
        }
    }
}

/** 侧栏角色键在设置页示意图里的短标签。 */
private fun railRoleLabel(role: RailKeyRole): String = when (role) {
    RailKeyRole.SHIFT -> "上档"
    RailKeyRole.LANGUAGE -> "语言"
    RailKeyRole.SPACE -> "空格"
    RailKeyRole.SYMBOL_PANEL -> "符号"
    RailKeyRole.BACKSPACE -> "删除"
    RailKeyRole.ENTER -> "回车"
}

/**
 * 外框四角锚点键（`! ? , .`）：点按按全角/半角送出对应标点，上滑/下滑给出另一宽度或其他标点，
 * 长按弹出底排同款标点菜单（[KeyLongPressCatalog.bottomPunctuationMenu]）；`,` `.` 还复用底排标点覆盖
 * （[KeysConfigHelper.bottomPunctuationValues]），菜单项经与底排相同的 [commitPunctuation] 上屏。
 * 锚点不承担分词（没有音节分隔副标），下滑仅在配置了显式覆盖或菜单约定下有内容。
 * 长按气泡候选与底排标点一致支持用户覆盖与上推编辑（[resolveBottomPunctuationLongPress]、
 * [rememberBottomPunctuationEditAction]）：`,` `.` 与底排逗号、句号键共享保留键与覆盖，`!` `?` 各自独立。
 */
@Composable
private fun FrameAnchorKey(
    anchor: FrameAnchor,
    gridColumns: Int,
    modifier: Modifier,
    isAsciiMode: Boolean,
    swipeUpHintsEnabled: Boolean,
    swipeDownHintsEnabled: Boolean,
    commitPunctuation: (String) -> Unit,
    directEnglishPunct: Boolean,
    japaneseBottomPunct: Boolean,
    config: KeyboardRowConfig,
    onKeyPressDown: ((String) -> Unit)?,
    onKeyRelease: ((String) -> Unit)?,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)?,
) {
    val customKeyStyle = LocalKeyCustomStyleConfig.current
    val keyPrefs = LocalKeyboardInputPreferences.current
    val punctCfgVer by KeysConfigHelper.configVersion.collectAsState()
    val punctuationFull = LocalKeyboardPunctuation.current?.full ?: !isAsciiMode
    val fullWidth = punctuationFull && !directEnglishPunct
    val punctId = when (anchor.text) {
        "," -> "comma"
        "." -> "period"
        else -> "anchor:${anchor.text}"
    }
    val isBottomPunct = anchor.text == "," || anchor.text == "."
    val (tapOverride, upOverride, downOverride) = if (isBottomPunct) remember(
        punctCfgVer, punctId, directEnglishPunct, japaneseBottomPunct,
    ) {
        KeysConfigHelper.bottomPunctuationValues(punctId, directEnglishPunct, japaneseBottomPunct)
    } else Triple(null, null, null)
    val defaultPrimary = when {
        !directEnglishPunct && fullWidth && anchor.text == "," && japaneseBottomPunct -> "、"
        else -> frameAnchorCommitText(anchor.text, directEnglishPunct, fullWidth)
    }
    val primaryText = tapOverride?.takeIf { it.isNotEmpty() } ?: defaultPrimary
    // 与底排两个标点键都在时一样：非英文时上下滑给出另一种宽度的同一个符号，英文时没有副字符。
    val defaultUp = when {
        directEnglishPunct -> null
        anchor.text == "," -> if (fullWidth) "," else "，"
        anchor.text == "." -> if (fullWidth) "." else "。"
        anchor.text == "!" -> if (fullWidth) "!" else "！"
        anchor.text == "?" -> if (fullWidth) "?" else "？"
        else -> null
    }
    val upText = (upOverride ?: defaultUp)?.ifEmpty { null }
    val downText = downOverride?.ifEmpty { null }
    val rightSide = anchor.startColumn * 2 >= gridColumns
    val longPressMenu = remember(primaryText, upText, rightSide, directEnglishPunct) {
        KeyLongPressCatalog.bottomPunctuationMenu(
            primary = primaryText,
            alternate = upText.orEmpty(),
            rightSide = rightSide,
            asciiMode = directEnglishPunct,
        )
    }
    // 长按气泡保留键与编辑作用域：作用域口径与字母键盘底排标点键一致（当前布局的中/英文槽位）。
    val editScope = KeysConfigHelper.currentLongPressScope(directEnglishPunct)
    val bubbleKey = frameAnchorBubbleKey(anchor.text)
    val bubbleTitle = frameAnchorBubbleTitle(anchor.text)
    val resolvedLongPress = remember(punctCfgVer, bubbleKey, editScope, longPressMenu) {
        resolveBottomPunctuationLongPress(
            defaultItems = longPressMenu.items,
            defaultCenterItems = longPressMenu.centerItems,
            defaultFixedOrder = true,
            savedOverride = KeysConfigHelper.longPressBubbleOverride(editScope, bubbleKey),
        )
    }
    val editAction = rememberBottomPunctuationEditAction(
        key = bubbleKey,
        english = directEnglishPunct,
        defaultTexts = longPressMenu.items,
        titleKeyLabel = bubbleTitle,
        enabled = !resolvedLongPress.items.isNullOrEmpty(),
        scope = editScope,
    )
    val keyUpHints = customKeyStyle.resolveUpCornerVisible(punctId, swipeUpHintsEnabled)
    val keyDownHints = customKeyStyle.resolveDownCornerVisible(punctId, swipeDownHintsEnabled)
    // 主副字符已按全角/半角写定并原样上屏；键面不能再转一次（同底排标点键）。
    CompositionLocalProvider(LocalKeyboardPunctuation provides null) {
        SwipeableKeyButton(
            layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
            followSymbolSwipeDirection = !upOverride.isNullOrEmpty() || downOverride != null ||
                !keyPrefs.bottomPunctuationSwipeUp,
            keepSymbolSwipeOnLongPress = keyPrefs.bottomPunctuationSwipeUp,
            text = primaryText,
            onClick = { commitPunctuation(primaryText) },
            backgroundColor = config.keyBackgroundColor,
            textColor = config.keyTextColor,
            modifier = modifier,
            swipeText = upText?.takeIf { keyUpHints },
            symbolInputText = upText,
            onSwipe = upText?.let { text -> { _ -> commitPunctuation(text) } },
            swipeDownText = downText,
            symbolInputDownText = downText,
            swipeDownKeyLabel = downText?.takeIf { keyDownHints },
            onSwipeDown = downText?.let { text -> { _ -> commitPunctuation(text) } },
            onSwipeStateChange = onSwipeStateChange,
            onPress = { onKeyPressDown?.invoke(primaryText) },
            onRelease = { onKeyRelease?.invoke(primaryText) },
            onLongPressSelect = { label -> commitPunctuation(label) },
            onLongPressEdit = editAction,
            longPressItems = resolvedLongPress.items,
            longPressCenterItems = resolvedLongPress.centerItems,
            longPressFixedOrder = resolvedLongPress.fixedOrder,
            longPressMenuFirst = true,
            longPressTimeoutMillis = keyPrefs.symbolLongPressMs,
            shadowEnabled = config.shadowEnabled,
            shadowElevation = config.shadowElevation,
            shadowShapeRadius = config.shadowShapeRadius,
        )
    }
}
