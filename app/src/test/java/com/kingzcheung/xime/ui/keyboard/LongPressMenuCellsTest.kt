package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 长按出七八个变音字母时的格子：每格多宽多高、按位移选第几项（用户 11-15：挪一点就到头了；11-24：改成 1:1 位移）。
 */
class LongPressMenuCellsTest {
    // 手机竖屏 26 键：一行十个键，每键 100 px，键盘 1000 px，选项条离边 10 px。
    private val key = 100f
    private val keyboard = 1000f
    private val margin = 10f

    private fun cells(keyLeft: Float, count: Int, icons: Boolean = false, width: Float? = keyboard) =
        KeyboardKeyMetrics.longPressMenuCells(keyLeft, key, count, icons, width, margin)

    @Test
    fun eightAccentsBecomeThreeByThreeOneKeyPerCell() {
        // 拼音 26 键的 u（第 7 个键）长按：u U ū ú ǔ ù û ü 八项 → 3×3，一格一个键宽（11-15：以前八项挤在一个键宽里）。
        val g = grid(count = 8)
        assertEquals(3, g.columns)
        assertEquals(3, g.rows)
        assertEquals(key, g.cellWidth, 0.01f)
        assertEquals(300f, g.width, 0.01f)
        // 按键在 600..700，网格宽三个键、以它为中心：500..800。
        assertEquals(500f, g.left, 0.01f)
        // 手指在按键中间按下：锚在中间一列，不动时选最后一行中间那格。
        val anchor = KeyboardKeyMetrics.longPressAnchorColumn(650f, g)
        assertEquals(1, anchor)
        assertEquals(7, KeyboardKeyMetrics.longPressMenuIndex(0f, 0f, anchor, g, 8))
        // 往上一格高换到中间一行，再一格高到最上面一行；往右一格宽换到最后一列。
        assertEquals(4, KeyboardKeyMetrics.longPressMenuIndex(0f, -g.cellHeight, anchor, g, 8))
        assertEquals(1, KeyboardKeyMetrics.longPressMenuIndex(0f, -2 * g.cellHeight, anchor, g, 8))
        assertEquals(2, KeyboardKeyMetrics.longPressMenuIndex(g.cellWidth, -2 * g.cellHeight, anchor, g, 8))
    }

    @Test
    fun aVeryWideGridShrinksToTheKeyboardButKeepsCellsEven() {
        // 项特别多、键盘又不宽：网格压到键盘宽，格宽等比缩，不会画到键盘外面。
        val narrow = 500f
        val g = KeyboardKeyMetrics.longPressMenuGrid(100f, key, 40, false, narrow, margin, 60f, 6f)
        assertEquals(narrow - 2 * margin, g.width, 0.01f)
        assertEquals(g.width / g.columns, g.cellWidth, 0.01f)
        assertTrue(g.left >= margin - 0.01f && g.left + g.width <= narrow - margin + 0.01f)
    }

    @Test
    fun withoutKeyboardWidthTheMenuIsCentredOnTheKey() {
        val c = cells(keyLeft = 0f, count = 3, width = null)
        assertEquals(-100f, c.left, 0.01f)
        // 不知道键盘宽时不往里挪；锚列照样按格子算。
        val g = KeyboardKeyMetrics.longPressMenuGrid(0f, key, 3, false, null, margin, 60f, 6f)
        assertEquals(-100f, g.left, 0.01f)
        assertEquals(1, KeyboardKeyMetrics.longPressAnchorColumn(50f, g))
    }

    @Test
    fun twoCornerSymbolsKeepTheOldFeel() {
        // 上下角标两项：仍从第一项起，往右过四分之一键换第二项，往左不动。
        assertEquals(0, longPressIndexByKeyWidth(0f, key, 2))
        assertEquals(0, longPressIndexByKeyWidth(24f, key, 2))
        assertEquals(1, longPressIndexByKeyWidth(26f, key, 2))
        assertEquals(1, longPressIndexByKeyWidth(400f, key, 2))
        assertEquals(0, longPressIndexByKeyWidth(-100f, key, 2))
        // 单项（九键数字）只有一项。
        assertEquals(0, longPressIndexByKeyWidth(300f, key, 1))
    }

    @Test
    fun iconMenusUseOneCellPerIcon() {
        val c = cells(keyLeft = 400f, count = 3, icons = true)
        assertEquals(300f, c.width, 0.01f)
        assertEquals(300f, c.left, 0.01f)
    }

    // ─── 网格（五项起，用户 11-24）───

    @Test
    fun gridShapePrefersASquareRootOfTwoRectangle() {
        // 四项以内还是单行；五项起挑 |列/行 - √2| 最小、并列时空格少、再并列行少。
        val expected = mapOf(
            1 to (1 to 1), 2 to (2 to 1), 3 to (3 to 1), 4 to (4 to 1),
            5 to (3 to 2), 6 to (3 to 2), 7 to (3 to 3), 8 to (3 to 3), 9 to (3 to 3),
            10 to (4 to 3), 11 to (4 to 3), 12 to (4 to 3), 15 to (5 to 3),
        )
        for ((count, shape) in expected) {
            assertEquals("$count 项的网格", shape, KeyboardKeyMetrics.longPressGridShape(count))
        }
        // 再多也不会比一行还窄：列总不少于行，格数够装下所有项。
        for (count in 1..40) {
            val (columns, rows) = KeyboardKeyMetrics.longPressGridShape(count)
            assertTrue("$count 项：列 $columns 不少于行 $rows", columns >= rows)
            assertTrue("$count 项：装得下", columns * rows >= count)
        }
    }

    private fun grid(count: Int, keyLeft: Float = 600f, icons: Boolean = false) =
        KeyboardKeyMetrics.longPressMenuGrid(keyLeft, key, count, icons, keyboard, margin,
            cellHeightPx = 60f, gapPx = 6f)

    @Test
    fun fiveOrMoreItemsBecomeAGridOfOneKeyPerCell() {
        val g = grid(count = 10)
        assertEquals(4, g.columns)
        assertEquals(3, g.rows)
        // 一格一个键宽、一格高 = 气泡主体高度；整块 4×3。
        assertEquals(key, g.cellWidth, 0.01f)
        assertEquals(60f, g.cellHeight, 0.01f)
        assertEquals(400f, g.width, 0.01f)
        assertEquals(180f, g.height, 0.01f)
        // 气泡悬在按键上方：顶边是负的（网格高 + 底下的空）。
        assertEquals(-186f, g.top, 0.01f)
        // 以按键为中心（键在 600..700，中心 650），夹在键盘左右边距里。
        assertEquals(450f, g.left, 0.01f)
        // 四项以内还是单行。
        assertEquals(1, grid(count = 4).rows)
        assertEquals(4, grid(count = 4).columns)
    }

    @Test
    fun everyCellIsReachedByWalkingUpFromTheAnchor() {
        // 3..12 项：按下点落在某格中间 → 锚列就是那一列；从最下面一行往上走 (行数-1-行) 个格高就选到那一格。
        for (count in 3..12) {
            val g = grid(count = count)
            for (column in 0 until g.columns) {
                val anchor = KeyboardKeyMetrics.longPressAnchorColumn(g.left + (column + 0.5f) * g.cellWidth, g)
                assertEquals("count=$count column=$column", column, anchor)
                for (row in 0 until g.rows) {
                    val up = -(g.rows - 1 - row) * g.cellHeight
                    // 越过项数的空格取最后一个有效项。
                    val expected = (row * g.columns + column).coerceAtMost(count - 1)
                    assertEquals("count=$count cell=($column,$row)",
                        expected, KeyboardKeyMetrics.longPressMenuIndex(0f, up, anchor, g, count))
                }
            }
            // 网格一直在键盘里。
            assertTrue("count=$count", g.left >= margin - 0.01f && g.left + g.width <= keyboard - margin + 0.01f)
        }
    }

    @Test
    fun eachStepIsOneCellWhateverTheGridSize() {
        // 1:1：换一行就是一个格高、换一列就是一个格宽；行数不同的两个网格，往上换一行的步长一样。
        val three = grid(count = 10)   // 4×3
        val two = grid(count = 6)      // 3×2
        assertEquals(3, three.rows)
        assertEquals(2, two.rows)
        assertEquals(60f, three.cellHeight, 0.01f)
        assertEquals(60f, two.cellHeight, 0.01f)
        // 三行：不动是最后一行，一个格高换到中间一行，再一个到第一行。
        assertEquals(8, KeyboardKeyMetrics.longPressMenuIndex(0f, 0f, 0, three, 10))
        assertEquals(4, KeyboardKeyMetrics.longPressMenuIndex(0f, -three.cellHeight, 0, three, 10))
        assertEquals(0, KeyboardKeyMetrics.longPressMenuIndex(0f, -2 * three.cellHeight, 0, three, 10))
        // 两行：同样一个格高（60）换一行。
        assertEquals(3, KeyboardKeyMetrics.longPressMenuIndex(0f, 0f, 0, two, 6))
        assertEquals(0, KeyboardKeyMetrics.longPressMenuIndex(0f, -two.cellHeight, 0, two, 6))
        // 不到半格不动，过半格才换。
        assertEquals(8, KeyboardKeyMetrics.longPressMenuIndex(0f, -0.4f * three.cellHeight, 0, three, 10))
        assertEquals(4, KeyboardKeyMetrics.longPressMenuIndex(0f, -0.6f * three.cellHeight, 0, three, 10))
        // 横向同理：一格宽换一列。最后一行只有两格，再往右落到空格上取最后一个有效项。
        assertEquals(9, KeyboardKeyMetrics.longPressMenuIndex(three.cellWidth, 0f, 0, three, 10))
        assertEquals(9, KeyboardKeyMetrics.longPressMenuIndex(2 * three.cellWidth, 0f, 0, three, 10))
    }

    @Test
    fun emptyCellsInTheLastRowFallBackToTheLastItem() {
        // 10 项装 4×3：最后一行后两格是空的，站在那两列往上走也取最后一个有效项。
        val g = grid(count = 10)
        assertEquals(9, KeyboardKeyMetrics.longPressMenuIndex(0f, 0f, 2, g, 10))
        assertEquals(9, KeyboardKeyMetrics.longPressMenuIndex(0f, 0f, 3, g, 10))
    }

    @Test
    fun goingPastTheEdgesIsClamped() {
        val g = grid(count = 10)
        // 往上、往左过头夹在第一行 / 第一列；往下、往右过头夹在最后一行 / 最后一列。
        assertEquals(0, KeyboardKeyMetrics.longPressMenuIndex(-5000f, -5000f, 0, g, 10))
        assertEquals(8, KeyboardKeyMetrics.longPressMenuIndex(-5000f, 5000f, 0, g, 10))
        assertEquals(9, KeyboardKeyMetrics.longPressMenuIndex(5000f, 0f, 3, g, 10))
        // 锚列本身越界时也夹住（气泡被屏幕边挪开了，按下点可能在网格外）。
        assertEquals(0, KeyboardKeyMetrics.longPressAnchorColumn(g.left - 500f, g))
        assertEquals(g.columns - 1, KeyboardKeyMetrics.longPressAnchorColumn(g.left + g.width + 500f, g))
    }

    @Test
    fun aSingleRowMenuKeepsSteppingOneCellPerWidth() {
        // 四项以内还是一条单行：往上推不换行（那条留给编辑），横向走一格宽换一列。
        val single = grid(count = 4)
        assertEquals(1, single.rows)
        assertEquals(4, single.columns)
        val anchor = KeyboardKeyMetrics.longPressAnchorColumn(single.left + 1.5f * single.cellWidth, single)
        assertEquals(1, anchor)
        assertEquals(1, KeyboardKeyMetrics.longPressMenuIndex(0f, 0f, anchor, single, 4))
        assertEquals(2, KeyboardKeyMetrics.longPressMenuIndex(single.cellWidth, 0f, anchor, single, 4))
        assertEquals(0, KeyboardKeyMetrics.longPressMenuIndex(-single.cellWidth, 0f, anchor, single, 4))
        // 纵向没有行可换：推多高都还是那一行，选中项不变。
        assertEquals(1, KeyboardKeyMetrics.longPressMenuIndex(0f, -500f, anchor, single, 4))
        assertEquals(1, KeyboardKeyMetrics.longPressMenuIndex(0f, 500f, anchor, single, 4))
    }

    @Test
    fun theEditThresholdBacksOffOneAndAHalfBubblesAboveTheTopRow() {
        // 这个网格的格高就是一个气泡高（60）。
        val bubble = 60f
        // 单行：就是三个气泡高。
        assertEquals(180f, KeyboardKeyMetrics.longPressEditThresholdPx(bubble, grid(count = 4)), 0.01f)
        // 三行：2×60 + 1.5×60 = 210，比 180 远，隔着一格半。
        assertEquals(210f, KeyboardKeyMetrics.longPressEditThresholdPx(bubble, grid(count = 10)), 0.01f)
        // 四行继续推远：3×60 + 90 = 270。
        assertEquals(270f, KeyboardKeyMetrics.longPressEditThresholdPx(bubble, grid(count = 20)), 0.01f)
        // 没有网格（两项角标那种）：就是三个气泡高。
        assertEquals(180f, KeyboardKeyMetrics.longPressEditThresholdPx(bubble, null), 0.01f)
    }
}
