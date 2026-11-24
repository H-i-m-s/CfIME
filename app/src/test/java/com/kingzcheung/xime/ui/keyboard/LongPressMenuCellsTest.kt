package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 长按出七八个变音字母时，每格按画出来的格宽选，起点是手指下那格（用户 11-15：挪一点就到头了）。 */
class LongPressMenuCellsTest {
    // 手机竖屏 26 键：一行十个键，每键 100 px，键盘 1000 px，选项条离边 10 px。
    private val key = 100f
    private val keyboard = 1000f
    private val margin = 10f

    private fun cells(keyLeft: Float, count: Int, icons: Boolean = false, width: Float? = keyboard) =
        KeyboardKeyMetrics.longPressMenuCells(keyLeft, key, count, icons, width, margin)

    @Test
    fun eightAccentsOnUStepOneKeyWidePerItem() {
        // 拼音 26 键的 u（第 7 个键）长按：u U ū ú ǔ ù û ü 八项。
        val u = cells(keyLeft = 600f, count = 8)
        // 整条八个键宽，碰右边往里挪。
        assertEquals(800f, u.width, 0.01f)
        assertEquals(keyboard - 800f - margin, u.left, 0.01f)
        assertEquals(key, u.cellWidth, 0.01f)
        // 长按到点时手指在键中间：选的是它正上方那格，不是第一项。
        val start = KeyboardKeyMetrics.longPressMenuIndex(650f, u, 8)
        assertEquals(4, start)
        // 往右挪三分之一个键还在原来那格；以前八项挤在一个键宽里，这一下就跳两三格。
        assertEquals(start, KeyboardKeyMetrics.longPressMenuIndex(683f, u, 8))
        assertTrue(longPressIndexByKeyWidth(33f, key, 8) >= 2)
        // 挪一个键宽正好换一格。
        assertEquals(start + 1, KeyboardKeyMetrics.longPressMenuIndex(750f, u, 8))
        assertEquals(start - 1, KeyboardKeyMetrics.longPressMenuIndex(550f, u, 8))
        // 往左挪四个键才到第一项。
        assertEquals(0, KeyboardKeyMetrics.longPressMenuIndex(650f - 4 * key, u, 8))
        assertEquals(1, KeyboardKeyMetrics.longPressMenuIndex(650f - 3 * key, u, 8))
    }

    @Test
    fun everyDrawnCellIsChosenUnderItsCentre() {
        for (count in 3..11) for (keyIndex in 0..9) {
            val c = cells(keyLeft = keyIndex * key, count = count)
            for (i in 0 until count) {
                val centre = c.left + (i + 0.5f) * c.cellWidth
                assertEquals("count=$count key=$keyIndex item=$i", i, KeyboardKeyMetrics.longPressMenuIndex(centre, c, count))
            }
            // 条一直在键盘里。
            assertTrue(c.left >= margin - 0.01f && c.left + c.width <= keyboard - margin + 0.01f)
        }
    }

    @Test
    fun widestMenuShrinksToKeyboardButNotToOneKey() {
        // 拼音 a 有十一项，比一行还宽：压到键盘宽，每格仍接近一个键宽。
        val a = cells(keyLeft = 50f, count = 11)
        assertEquals(keyboard - 2 * margin, a.width, 0.01f)
        assertTrue(a.cellWidth > key * 0.85f)
        assertEquals(margin, a.left, 0.01f)
    }

    @Test
    fun fingerPastTheEndsStaysOnTheLastItem() {
        val u = cells(keyLeft = 600f, count = 8)
        assertEquals(0, KeyboardKeyMetrics.longPressMenuIndex(-500f, u, 8))
        assertEquals(7, KeyboardKeyMetrics.longPressMenuIndex(5000f, u, 8))
    }

    @Test
    fun withoutKeyboardWidthTheMenuIsCentredOnTheKey() {
        val c = cells(keyLeft = 0f, count = 3, width = null)
        assertEquals(-100f, c.left, 0.01f)
        assertEquals(1, KeyboardKeyMetrics.longPressMenuIndex(50f, c, 3))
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
    fun gridCellsAreHitUnderTheirCentres() {
        val g = grid(count = 10)
        for (index in 0 until 10) {
            val column = index % 4
            val row = index / 4
            val x = g.left + (column + 0.5f) * g.cellWidth
            val y = g.top + (row + 0.5f) * g.cellHeight
            assertEquals("第 $index 项", index, KeyboardKeyMetrics.longPressMenuIndex(x, y, g, 10))
        }
    }

    @Test
    fun emptyCellsInTheLastRowFallBackToTheLastItem() {
        // 10 项装 4×3：第二行最后两格是空的，落在上面取最后一个有效项。
        val g = grid(count = 10)
        val lastRow = g.top + 2.5f * g.cellHeight
        assertEquals(9, KeyboardKeyMetrics.longPressMenuIndex(g.left + 2.5f * g.cellWidth, lastRow, g, 10))
        assertEquals(9, KeyboardKeyMetrics.longPressMenuIndex(g.left + 3.5f * g.cellWidth, lastRow, g, 10))
    }

    @Test
    fun aFingerBelowTheGridTakesTheLastRow() {
        // 刚长按、气泡刚出来时手指还在按键上（网格下方）：列按 x 算，行取最后一行，和以前横向滑选连着。
        val g = grid(count = 10)
        assertEquals(8, KeyboardKeyMetrics.longPressMenuIndex(g.left + 0.5f * g.cellWidth, 400f, g, 10))
        // 第三列落在那行的空格上：取最后一个有效项（9）。
        assertEquals(9, KeyboardKeyMetrics.longPressMenuIndex(g.left + 2.5f * g.cellWidth, 400f, g, 10))
        // 手指在网格上方也一样夹在行内。
        assertEquals(0, KeyboardKeyMetrics.longPressMenuIndex(g.left + 0.5f * g.cellWidth, -5000f, g, 10))
    }
}
