package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.settings.ClearFlowLayout
import com.kingzcheung.xime.settings.LetterFrameTemplate
import com.kingzcheung.xime.settings.RailKeyRole
import com.kingzcheung.xime.settings.RailSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 工作室侧栏预览与布局缩略图的纯 JVM 契约：槽高对齐、角色映射、五排缩略盒模型。 */
class RailStudioPreviewModelTest {
    @Test
    fun railPreviewSlotHeightsSpanRowsAndAlignBottomEdges() {
        val frame = LetterFrameTemplate.CLEARFLOW_GRID
        val fiveRows = listOf(50, 50, 50, 50, 50)
        assertEquals(listOf(50, 50, 103, 50), railPreviewSlotHeightsDp(fiveRows, frame.railSlots(RailSide.LEFT)))
        assertEquals(listOf(103, 103, 50), railPreviewSlotHeightsDp(fiveRows, frame.railSlots(RailSide.RIGHT)))

        for (rowHeights in listOf(fiveRows, listOf(44, 52, 47, 58, 40))) {
            for (side in RailSide.entries) {
                val slots = frame.railSlots(side)
                val slotHeights = railPreviewSlotHeightsDp(rowHeights, slots)
                val slotsTotal = slotHeights.sum() + 3 * (slotHeights.size - 1)
                val rowsTotal = rowHeights.sum() + 3 * (rowHeights.size - 1)
                assertEquals(rowsTotal, slotsTotal)
                var cursor = 0
                var slotBottom = 0
                slots.forEachIndexed { index, slot ->
                    if (index > 0) slotBottom += 3
                    slotBottom += slotHeights[index]
                    cursor += slot.rowSpan
                    val rowBottom = rowHeights.take(cursor).sum() + 3 * (cursor - 1)
                    assertEquals(rowBottom, slotBottom)
                }
            }
        }
        // 行数不足时按 50dp 兜底，不越界。
        assertEquals(listOf(50), railPreviewSlotHeightsDp(emptyList(), listOf(frame.railSlots(RailSide.LEFT).first())))
    }

    @Test
    fun railPreviewRoleSpecMapsRolesAndSymbolSlot() {
        val expected = mapOf(
            RailKeyRole.SHIFT to (KeyFunctionTarget.SHIFT to "shift"),
            RailKeyRole.LANGUAGE to (KeyFunctionTarget.LANGUAGE to "language"),
            RailKeyRole.SPACE to (KeyFunctionTarget.SPACE to "space"),
            RailKeyRole.BACKSPACE to (KeyFunctionTarget.DELETE to "delete"),
            RailKeyRole.ENTER to (KeyFunctionTarget.ENTER to "enter"),
        )
        expected.forEach { (role, pair) ->
            val spec = railPreviewRoleSpec(role, symbolSlot = 0)
            assertEquals(pair.first, spec.target)
            assertEquals(pair.second, spec.styleKeyId)
            assertTrue(spec.label.isNotEmpty())
        }
        val number0 = railPreviewRoleSpec(RailKeyRole.SYMBOL_PANEL, 0)
        assertEquals(KeyFunctionTarget.NUMBER, number0.target)
        assertEquals("number", number0.styleKeyId)
        assertTrue(number0.label.isNotEmpty())
        val symbol1 = railPreviewRoleSpec(RailKeyRole.SYMBOL_PANEL, 1)
        assertEquals(KeyFunctionTarget.SYMBOL, symbol1.target)
        assertEquals("symbol", symbol1.styleKeyId)
        assertTrue(symbol1.label.isNotEmpty())
        val number2 = railPreviewRoleSpec(RailKeyRole.SYMBOL_PANEL, 2)
        assertEquals(KeyFunctionTarget.NUMBER, number2.target)
        assertEquals("number", number2.styleKeyId)
    }

    @Test
    fun miniatureRailBoxesCoverFrameWithoutOverlap() {
        val preset = ClearFlowLayout.preset
        val merged = preset.merge("q")
        for (layout in listOf(preset, merged)) {
            val model = miniatureRailBoxes(layout)
            assertEquals(8f, model.unitWidth, 1e-3f)
            assertEquals(5f, model.unitHeight, 1e-3f)
            assertTrue(model.boxes.all { box ->
                box.left >= -1e-3f && box.top >= -1e-3f &&
                    box.left + box.width <= 8f + 1e-3f && box.top + box.height <= 5f + 1e-3f
            })
            val rails = model.boxes.filter { it.isRail }
            assertEquals(7, rails.size)
            val leftRails = rails.filter { it.left < 1f }
            val rightRails = rails.filter { it.left >= 7f }
            assertEquals(4, leftRails.size)
            assertEquals(3, rightRails.size)
            assertTrue(leftRails.all { it.left >= -1e-3f && it.left + it.width <= 1f + 1e-3f })
            assertTrue(rightRails.all { it.left >= 7f - 1e-3f && it.left + it.width <= 8f + 1e-3f })
            val central = model.boxes.filterNot { it.isRail }
            assertTrue(central.all { it.left >= 1f - 1e-3f && it.left + it.width <= 7f + 1e-3f })
            val rows = central.groupBy { it.top.toInt() }
            assertEquals(5, rows.size)
            rows.values.forEach { row ->
                val sorted = row.sortedBy { it.left }
                var previousEnd = 1f - 0.02f
                sorted.forEach { box ->
                    assertTrue(box.left >= previousEnd - 0.02f)
                    previousEnd = box.left + box.width
                }
                assertEquals(6f, sorted.sumOf { it.width.toDouble() }.toFloat(), 0.02f)
            }
        }
        // 合并 qw 后仍 5 排且每排铺满中央 6 列，合并键宽 2。
        val mergedModel = miniatureRailBoxes(merged)
        val firstRow = mergedModel.boxes.filter { !it.isRail && it.top == 0f }.sortedBy { it.left }
        assertEquals(listOf("!", "qw", "c", "j", "?"), firstRow.map { it.label })
        assertEquals(2f, firstRow.first { it.label == "qw" }.width, 0.02f)
    }
}
