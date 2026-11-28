package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiGridReflowTest {
    @Test
    fun bandCoversTwoRowsAtTheUsualPitch() {
        // 两个 36dp 的浮键加间隙和边距是 80dp：40dp 排 + 2dp 间距压住两排，60dp 的插件格子也还是两排。
        assertEquals(2, EmojiGridReflow.trailingRows(80f, 42f))
        assertEquals(2, EmojiGridReflow.trailingRows(80f, 66f))
        assertEquals(1, EmojiGridReflow.trailingRows(80f, 100f))
        assertEquals(0, EmojiGridReflow.trailingRows(0f, 42f))
    }

    @Test
    fun notchFilesTheLastColumnOfTheBandIntoOneTrailingRow() {
        val items = (1..20).toList()
        val plain = EmojiGridReflow.rows(items, columns = 9, trailingRows = 2, notch = false)
        assertEquals(listOf(9, 9, 2), plain.map { it.size })

        val notched = EmojiGridReflow.rows(items, columns = 9, trailingRows = 2, notch = true)
        // 最后两排各让出最右一格，让出来的两个接到末尾一排的左边。
        assertEquals(listOf(9, 8, 2, 1), notched.map { it.size })
        assertEquals(items, notched.flatten().sorted())
        assertTrue("末尾那排不能在最后一列", notched.last().size < 9)
    }

    @Test
    fun everyFullRowInTheBandLetsOneCellOut() {
        val items = (1..18).toList()
        val notched = EmojiGridReflow.rows(items, columns = 9, trailingRows = 2, notch = true)
        assertEquals(listOf(8, 8, 2), notched.map { it.size })
        assertEquals(items, notched.flatten().sorted())
    }

    @Test
    fun shortLastRowStaysAndOnlyTheFullOneLetsOut() {
        // 最后一排没排满时本来就躲开了最右一列，只让上一排的那一格出来。
        val items = (1..17).toList()
        val notched = EmojiGridReflow.rows(items, columns = 9, trailingRows = 2, notch = true)
        assertEquals(listOf(8, 8, 1), notched.map { it.size })
        assertEquals(items, notched.flatten().sorted())
    }

    @Test
    fun tooFewColumnsNeverNotch() {
        // 只有三列时末尾那一排会占满三格，自己就落进最右一列：不如整页照旧。
        val items = (1..7).toList()
        assertEquals(listOf(3, 3, 1), EmojiGridReflow.rows(items, 3, 2, notch = true).map { it.size })
    }

    @Test
    fun notchingKeepsEveryEmoji() {
        for (count in 1..40) {
            val items = (1..count).toList()
            val notched = EmojiGridReflow.rows(items, 9, 2, notch = true)
            assertEquals("$count 个表情不能丢", items, notched.flatten().sorted())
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
    fun notchWaitsForTheEndAndReleasesOnlyAfterOneRowBack() {
        val pitch = 42
        val max = 118
        // 滑到末尾、停稳才让位；还在滑动时不让。
        assertTrue(EmojiGridReflow.shouldNotch(false, max, max, pitch, settled = true))
        assertFalse(EmojiGridReflow.shouldNotch(false, max, max, pitch, settled = false))
        assertFalse(EmojiGridReflow.shouldNotch(false, max - 10, max, pitch, settled = true))
        // 让了位以后，往回滑不足一排仍然留着（这时撤掉会被拉回去，页面会跳）。
        assertTrue(EmojiGridReflow.shouldNotch(true, max - 1, max, pitch, settled = false))
        assertTrue(EmojiGridReflow.shouldNotch(true, max - pitch + 1, max, pitch, settled = false))
        // 滑够一排才恢复，正好落在不会跳的位置。
        assertFalse(EmojiGridReflow.shouldNotch(true, max - pitch, max, pitch, settled = false))
        // 让位后新多出来的那一排滚进来，位置超过原来的末尾也不撤。
        assertTrue(EmojiGridReflow.shouldNotch(true, max + pitch, max, pitch, settled = true))
    }

    @Test
    fun contentThatFitsNeverNotches() {
        assertFalse(EmojiGridReflow.shouldNotch(false, 0, 0, 42, settled = true))
    }
}
