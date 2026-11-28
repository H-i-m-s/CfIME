package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiGridReflowTest {
    @Test
    fun bandCoversTwoRowsAtTheUsualPitch() {
        // 两个浮键加中间空隙就是两排表情：52dp 的排、54dp 排距下盖住两排，排距再小也还是两排。
        assertEquals(2, EmojiGridReflow.trailingRows(106f, 54f))
        assertEquals(2, EmojiGridReflow.trailingRows(2 * 40f + 2f, 42f))
        assertEquals(1, EmojiGridReflow.trailingRows(54f, 100f))
        assertEquals(0, EmojiGridReflow.trailingRows(0f, 42f))
    }

    @Test
    fun onlyTheCoveredCellsGiveWay() {
        // 20 个表情、9 列：满排的三排里，只有底部两排的最后一格被浮键压住（第 18 个）；
        // 最后一排本来就没排满，它的最后一格不在最右一列，不用动。
        val items = (1..20).toList()
        assertEquals(listOf(9, 9, 2), EmojiGridReflow.rows(items, 9, 2, notch = false).map { it.size })

        val notched = EmojiGridReflow.rows(items, 9, 2, notch = true)
        assertEquals(listOf(9, 8, 3), notched.map { it.size })
        assertEquals("只有被压住的那一格动了", (1..9) + (10..17), notched.dropLast(1).flatten())
        assertEquals("让出来的格子填进末尾空位", listOf(19, 20, 18), notched.last())
    }

    @Test
    fun aShortLastRowTakesTheReleasedCell() {
        // 最后一排 8 个、空着的正是第 9 列（被浮键压着）：那一格只能新起一排，填在左边。
        val items = (1..17).toList()
        val notched = EmojiGridReflow.rows(items, 9, 2, notch = true)
        assertEquals(listOf(8, 8, 1), notched.map { it.size })
        assertEquals(9, notched.last().single())
    }

    @Test
    fun aNewRowStartsOnlyWhenTheLastOneIsFull() {
        // 18 个刚好两满排：让出来的两格不能把最后一排填到 9，否则又有一格被压住，只能新起一排。
        val items = (1..18).toList()
        val notched = EmojiGridReflow.rows(items, 9, 2, notch = true)
        assertEquals(listOf(8, 8, 2), notched.map { it.size })
        assertEquals(listOf(9, 18), notched.last())
        assertEquals(items.toSet(), notched.flatten().toSet())
    }

    @Test
    fun nothingEverLandsInTheCoveredColumn() {
        // 不论多少个表情，底部两排都不能有第 9 列：那一列被浮键压着。
        val columns = 9
        for (count in 1..60) {
            val items = (1..count).toList()
            val rows = EmojiGridReflow.rows(items, columns, 2, notch = true)
            rows.takeLast(2).forEachIndexed { index, row ->
                assertTrue("$count 个表情时末尾第 ${index + 1} 排有 $row", row.size < columns)
            }
        }
    }

    @Test
    fun releasedCellsKeepTheirOrder() {
        val items = (1..22).toList()
        val notched = EmojiGridReflow.rows(items, 9, 2, notch = true)
        assertEquals(listOf(9, 8, 5), notched.map { it.size })
        assertEquals(listOf(19, 20, 21, 22, 18), notched.last())
        assertEquals(items.toSet(), notched.flatten().toSet())
    }

    @Test
    fun tooFewColumnsNeverNotch() {
        // 只有三列时末尾那排会占满，自己就落进最右一列：不如整页照旧。
        val items = (1..7).toList()
        assertEquals(listOf(3, 3, 1), EmojiGridReflow.rows(items, 3, 2, notch = true).map { it.size })
    }

    @Test
    fun notchingKeepsEveryEmoji() {
        for (count in 1..40) {
            val items = (1..count).toList()
            val notched = EmojiGridReflow.rows(items, 9, 2, notch = true)
            assertEquals("$count 个表情不能丢", items.toSet(), notched.flatten().toSet())
            assertEquals("$count 个表情不能多", count, notched.sumOf { it.size })
        }
    }

    @Test
    fun scrollRoomCountsRowsPitchAndGap() {
        // 十排 42px、可见 300px：内容 10*42-2=418，能滚 118。
        assertEquals(118, EmojiGridReflow.maxScroll(10, 42, 2, 300))
        // 撑不满一屏时没得滚。
        assertEquals(0, EmojiGridReflow.maxScroll(3, 42, 2, 300))
    }

    @Test
    fun openingWithoutScrollingNeverNotches() {
        val max = 118
        // 一打开就停在末尾（长内容还没滑过）：不让位；左右切页同样不算滑过。
        assertFalse(EmojiGridReflow.shouldNotch(false, max, max, 42, settled = true, scrolled = false))
        assertFalse(EmojiGridReflow.shouldNotch(false, 0, max, 42, settled = true, scrolled = false))
        // 用户真的滑到末尾停下才让。
        assertTrue(EmojiGridReflow.shouldNotch(false, max, max, 42, settled = true, scrolled = true))
    }

    @Test
    fun notchWaitsForTheEndAndReleasesOnlyAfterOneRowBack() {
        val pitch = 42
        val max = 118
        // 滑到末尾、停稳才让位；还在甩的时候不让。
        assertTrue(EmojiGridReflow.shouldNotch(false, max, max, pitch, settled = true, scrolled = true))
        assertFalse(EmojiGridReflow.shouldNotch(false, max, max, pitch, settled = false, scrolled = true))
        assertFalse(EmojiGridReflow.shouldNotch(false, max - 10, max, pitch, settled = true, scrolled = true))
        // 让了位以后，往回滑不足一排仍然留着（这时撤掉会被拉回去，页面会跳）。
        assertTrue(EmojiGridReflow.shouldNotch(true, max - 1, max, pitch, settled = false, scrolled = true))
        assertTrue(EmojiGridReflow.shouldNotch(true, max - pitch + 1, max, pitch, settled = false, scrolled = true))
        // 滑够一排才恢复，正好落在不会跳的位置。
        assertFalse(EmojiGridReflow.shouldNotch(true, max - pitch, max, pitch, settled = false, scrolled = true))
        // 让位后新多出来的那一排滚进来，位置超过原来的末尾也不撤。
        assertTrue(EmojiGridReflow.shouldNotch(true, max + pitch, max, pitch, settled = true, scrolled = true))
    }

    @Test
    fun contentThatFitsNeverNotches() {
        // 撑不满一屏：右下角压不到格子，就算滑过、停稳也不让。
        assertFalse(EmojiGridReflow.shouldNotch(false, 0, 0, 42, settled = true, scrolled = true))
        assertFalse(EmojiGridReflow.shouldNotch(false, 0, 0, 42, settled = true, scrolled = false))
    }
}
