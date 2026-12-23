package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 九键长按气泡：语义按内容判定，底部行的行号、居中和命中只看底部项数，不看 LETTER 的数量。
 */
class T9LongPressUnifiedTest {
    @Test fun `item kind is decided by content wherever the item sits`() {
        assertEquals(LongPressItemKind.LETTER, t9BubbleItemKind("a"))
        assertEquals(LongPressItemKind.LETTER, t9BubbleItemKind("Z"))
        assertEquals(LongPressItemKind.TEXT, t9BubbleItemKind("中"))
        assertEquals(LongPressItemKind.TEXT, t9BubbleItemKind("①"))
        assertEquals(LongPressItemKind.TEXT, t9BubbleItemKind("ab"))
        assertEquals(LongPressItemKind.TEXT, t9BubbleItemKind("ü"))

        val grid = KeyboardKeyMetrics.t9LongPressBubbleGrid(
            topItems = listOf("A", "中"),
            bottomItems = listOf("你好", "①", "B"),
        )
        // 顶部单个字母进拼音，底部汉字/符号直接上屏、单个字母进拼音，不按区域判语义。
        assertEquals(
            listOf(LongPressItemKind.LETTER, LongPressItemKind.TEXT, LongPressItemKind.TEXT,
                LongPressItemKind.TEXT, LongPressItemKind.LETTER),
            grid.kinds.filterIndexed { index, _ -> grid.items[index].isNotEmpty() },
        )
        // 顶部 2 项在 3 列里占 1 行，空位用空串占住；底部 3 项在最后一行。
        assertEquals(6, grid.items.size)
        assertEquals("", grid.items[2])
    }

    @Test fun `bottom row count controls columns rows and centering even with mixed content`() {
        val bottom = listOf("你好", "①", "A")
        val top = listOf("1", "2", "3", "4", "5", "6", "7", "8")
        val grid = KeyboardKeyMetrics.t9LongPressBubbleGrid(top, bottom)
        // 顶部 8 项 + 底部 3 项共 11 项：按总数走 4×3，列数下限取底部 3 项与 4 的较大值。
        assertEquals(4, grid.columns)
        assertEquals(3, grid.rows)
        assertEquals(3, grid.bottomCount)
        // 从行数和列数反推：底部 3 项在最后一行占 3 格，居中偏移半格；只有 1 个 LETTER 也不能按 1 项算。
        val (row, offset) = KeyboardKeyMetrics.t9BottomRowInfo(grid.bottomCount, grid.rows, grid.columns)
        assertEquals(2, row)
        assertEquals(0.5f, offset, 0.0001f)
        assertEquals(top.size, grid.items.indexOf("你好"))
        assertEquals("A", grid.items.last())
    }

    @Test fun `bottom row geometry is independent of how many letters are in the grid`() {
        // 底部只有一项、顶部有字母时，底部行仍按 1 项居中；不会把顶部的 LETTER 算进底部。
        val grid = KeyboardKeyMetrics.t9LongPressBubbleGrid(
            topItems = listOf("A", "B"),
            bottomItems = listOf("你好"),
        )
        assertEquals(1, grid.bottomCount)
        assertEquals(LongPressItemKind.LETTER, grid.kinds[0])
        val (row, offset) = KeyboardKeyMetrics.t9BottomRowInfo(grid.bottomCount, grid.rows, grid.columns)
        assertEquals(grid.rows - 1, row)
        val expectedOffset = (grid.columns - 1) / 2f
        assertEquals(expectedOffset, offset, 0.0001f)
    }

    @Test fun `bottom row hit test follows the centered bottom items not the letter count`() {
        val items = listOf("1", "2", "3", "4", "5", "6", "7", "8", "你好", "①", "A")
        val kinds = items.map(::t9BubbleItemKind)
        val grid = LongPressMenuGrid(
            left = 0f, top = 0f, width = 400f, height = 225f,
            cellWidth = 100f, cellHeight = 75f, columns = 4, rows = 3,
        )
        // 底部三项居中：中心分别在 1、2、3 格宽处。锚列 2、原地不动应命中中间那项「①」（索引 9）。
        assertEquals(9, KeyboardKeyMetrics.t9LongPressMenuIndex(
            items, dx = 0f, dy = 0f, anchorColumnF = 2f, grid = grid, kinds = kinds, bottomCount = 3))
        // 锚列 3 命中最后一项「A」（索引 10）。
        assertEquals(10, KeyboardKeyMetrics.t9LongPressMenuIndex(
            items, dx = 0f, dy = 0f, anchorColumnF = 3f, grid = grid, kinds = kinds, bottomCount = 3))
        // 往上移一行回到自定义区域，仍按格命中。
        assertEquals(1, KeyboardKeyMetrics.t9LongPressMenuIndex(
            items, dx = 0f, dy = -150f, anchorColumnF = 1f, grid = grid, kinds = kinds, bottomCount = 3))
    }

    @Test fun `grid shape keeps bottom row separate from top rows`() {
        assertEquals(4 to 3, KeyboardKeyMetrics.t9LongPressGridShape(topItems = 8, bottomItems = 3))
        assertEquals(3 to 3, KeyboardKeyMetrics.t9LongPressGridShape(topItems = 8, bottomItems = 0))
        assertEquals(7 to 1, KeyboardKeyMetrics.t9LongPressGridShape(topItems = 0, bottomItems = 7))
        assertEquals(5 to 1, KeyboardKeyMetrics.t9LongPressGridShape(topItems = 0, bottomItems = 5))
        // 底部项数只放一行，行数由列数（底部项数下限）决定。
        assertEquals(4 to 3, KeyboardKeyMetrics.t9LongPressGridShape(topItems = 8, bottomItems = 4))
    }
}
