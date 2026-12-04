package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 流式网格的两处纯算法：怎么切行（[expressionFlowRows]）、一条占几格（[expressionFlowSpan]）。 */
class ExpressionFlowGridTest {

    @Test
    fun rowsFillUpAndCloseAsSoonAsTheLineIsFull() {
        // 三条三格正好九格：一行。
        assertEquals(listOf(0 until 3), expressionFlowRows(listOf(3, 3, 3), 9))
        // 五条两格：前四条塞满八格，第五条另起一行。
        assertEquals(listOf(0 until 4, 4 until 5), expressionFlowRows(listOf(2, 2, 2, 2, 2), 9))
    }

    @Test
    fun leftoverSpaceAtTheRowEndStaysEmpty() {
        // 两条四格共八格，一行还剩一格，不硬塞也不补占位。
        assertEquals(listOf(0 until 2), expressionFlowRows(listOf(4, 4), 9))
    }

    @Test
    fun aSpanThatNoLongerFitsWrapsToTheNextRow() {
        assertEquals(listOf(0 until 1, 1 until 2), expressionFlowRows(listOf(5, 5), 9))
        // 三格 + 三格 + 四格 = 十格：第三条换行。
        assertEquals(listOf(0 until 2, 2 until 3), expressionFlowRows(listOf(3, 3, 4), 9))
    }

    @Test
    fun aSpanWiderThanTheRowIsClampedToTheWholeRow() {
        assertEquals(listOf(0 until 1), expressionFlowRows(listOf(12), 9))
        assertEquals(listOf(0 until 1, 1 until 2), expressionFlowRows(listOf(12, 1), 9))
    }

    @Test
    fun aSpanOfZeroOrLessCountsAsOneCell() {
        assertEquals(listOf(0 until 3), expressionFlowRows(listOf(0, 0, 0), 3))
        assertEquals(listOf(0 until 1), expressionFlowRows(listOf(-2), 4))
    }

    @Test
    fun noSpansMeansNoRows() {
        assertTrue(expressionFlowRows(emptyList(), 9).isEmpty())
    }

    @Test
    fun nonPositiveColumnsMeansNoRows() {
        assertTrue(expressionFlowRows(listOf(1, 1, 1), 0).isEmpty())
        assertTrue(expressionFlowRows(listOf(1), -3).isEmpty())
    }

    @Test
    fun aSpanEqualToTheColumnsTakesItsOwnRow() {
        assertEquals(listOf(0 until 1, 1 until 2), expressionFlowRows(listOf(9, 9), 9))
        assertEquals(listOf(0 until 1, 1 until 2), expressionFlowRows(listOf(9, 1), 9))
    }

    @Test
    fun everySpanLandsInExactlyOneRowInOrder() {
        val spans = listOf(1, 4, 2, 7, 9, 1, 1, 3, 5, 2, 0)
        val rows = expressionFlowRows(spans, 9)
        assertEquals(spans.indices.toList(), rows.flatMap { it.toList() })
    }

    @Test
    fun spanCountsWholeCellsAndStaysWithinTheRow() {
        // 一格 100px、缝 2px、两侧内边距 12px：一格能放下的最宽是 100 - 12 = 88px。
        assertEquals(1, expressionFlowSpan(0f, 100f, 2f, 12f, 8))
        assertEquals(1, expressionFlowSpan(88f, 100f, 2f, 12f, 8))
        assertEquals(2, expressionFlowSpan(89f, 100f, 2f, 12f, 8))
        // 再宽也只占满整行，不越界。
        assertEquals(8, expressionFlowSpan(10_000f, 100f, 2f, 12f, 8))
        assertEquals(1, expressionFlowSpan(10_000f, 100f, 2f, 12f, 0))
    }
}
