package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.settings.CustomKeyboardLayout
import com.kingzcheung.xime.settings.RailKeyRole
import com.kingzcheung.xime.settings.RailSide
import com.kingzcheung.xime.settings.RailSlot
import com.kingzcheung.xime.ui.keyboard.AnchorSlot
import com.kingzcheung.xime.ui.keyboard.LetterSlot
import com.kingzcheung.xime.ui.keyboard.planRailFrameRow

/** 工作室侧栏预览里一个槽位对应的功能键目标、皮肤键名与键面文字。 */
internal data class RailPreviewRoleSpec(
    val target: KeyFunctionTarget,
    val styleKeyId: String,
    val label: String,
)

/**
 * 侧栏槽位在工作室示意图里的高度（dp）：按 [RailSlot.rowSpan] 累加对应中央行高，并补上跨行之间的键缝。
 * 行数不足时按 50dp 兜底，与中央行 `getOrElse { 50 }` 的取值一致，槽与所跨最后一行的底边严格对齐。
 */
internal fun railPreviewSlotHeightsDp(
    rowHeightsDp: List<Int>,
    slots: List<RailSlot>,
    gapDp: Int = 3,
): List<Int> {
    var cursor = 0
    return slots.map { slot ->
        val span = slot.rowSpan.coerceAtLeast(1)
        val height = (0 until span).sumOf { offset -> rowHeightsDp.getOrElse(cursor + offset) { 50 } } +
            gapDp * (span - 1)
        cursor += span
        height
    }
}

/**
 * 侧栏槽位的角色映射。符号面板槽按实盘同一算法选出的 [symbolSlot] 决定进符号页还是数字页：
 * slot 1 是 `!@#`，0 或紧凑底排的 2 是 `123`。
 */
internal fun railPreviewRoleSpec(role: RailKeyRole, symbolSlot: Int): RailPreviewRoleSpec = when (role) {
    RailKeyRole.SHIFT -> RailPreviewRoleSpec(KeyFunctionTarget.SHIFT, "shift", "⇧")
    RailKeyRole.LANGUAGE -> RailPreviewRoleSpec(KeyFunctionTarget.LANGUAGE, "language", "语")
    RailKeyRole.SPACE -> RailPreviewRoleSpec(KeyFunctionTarget.SPACE, "space", "空格")
    RailKeyRole.BACKSPACE -> RailPreviewRoleSpec(KeyFunctionTarget.DELETE, "delete", "⌫")
    RailKeyRole.ENTER -> RailPreviewRoleSpec(KeyFunctionTarget.ENTER, "enter", "↵")
    RailKeyRole.SYMBOL_PANEL ->
        if (symbolSlot == 1) RailPreviewRoleSpec(KeyFunctionTarget.SYMBOL, "symbol", "!@#")
        else RailPreviewRoleSpec(KeyFunctionTarget.NUMBER, "number", "123")
}

/** 缩略图里一格键的矩形，坐标单位是单位键宽/排高，原点在左上。 */
internal data class MiniatureRailBox(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val label: String,
    val isRail: Boolean,
)

/** 侧栏布局缩略图的完整盒模型：总宽高与所有格子。 */
internal data class MiniatureRailLayout(
    val unitWidth: Float,
    val unitHeight: Float,
    val boxes: List<MiniatureRailBox>,
)

private fun miniatureRailLabel(role: RailKeyRole): String = when (role) {
    RailKeyRole.SHIFT -> "⇧"
    RailKeyRole.LANGUAGE -> "语"
    RailKeyRole.SPACE -> ""
    RailKeyRole.SYMBOL_PANEL -> "123"
    RailKeyRole.BACKSPACE -> "⌫"
    RailKeyRole.ENTER -> "↵"
}

/**
 * 把带侧栏外框的布局摊成缩略图矩形：整个平面为 `bodyColumns × bodyRowUnits`（ClearFlow 为 8 × 5）。
 * 左栏占 `0..leftRailWidthUnits`，中央占 `centralColumns`，右栏占余下宽度；中央每排的槽位由
 * [planRailFrameRow] 决定（含四角锚点与合并键归一后的份数），行内游标从 0 累加槽宽，正好铺满中央列数。
 */
internal fun miniatureRailBoxes(layout: CustomKeyboardLayout): MiniatureRailLayout {
    val frame = layout.frame
    val boxes = ArrayList<MiniatureRailBox>()
    val rightRailLeft = frame.leftRailWidthUnits + frame.centralColumns
    for (side in RailSide.entries) {
        val left = if (side == RailSide.LEFT) 0f else rightRailLeft
        val width = if (side == RailSide.LEFT) frame.leftRailWidthUnits else frame.rightRailWidthUnits
        var top = 0f
        frame.railSlots(side).forEach { slot ->
            val height = slot.rowSpan.toFloat()
            boxes += MiniatureRailBox(left, top, width, height, miniatureRailLabel(slot.role), isRail = true)
            top += height
        }
    }
    val rows = layout.typingRows()
    for (rowIndex in 0 until frame.letterRowCount) {
        val cells = rows.getOrElse(rowIndex) { emptyList() }
        var cursor = 0f
        planRailFrameRow(layout, rowIndex, cells).forEach { slot ->
            val label = when (slot) {
                is LetterSlot -> slot.key
                is AnchorSlot -> slot.anchor.text
            }
            boxes += MiniatureRailBox(
                left = frame.leftRailWidthUnits + cursor,
                top = rowIndex.toFloat(),
                width = slot.weight,
                height = 1f,
                label = label,
                isRail = false,
            )
            cursor += slot.weight
        }
    }
    return MiniatureRailLayout(frame.bodyColumns, frame.bodyRowUnits, boxes)
}
