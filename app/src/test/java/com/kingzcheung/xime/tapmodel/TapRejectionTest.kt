package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 删掉重打要用的两件纯几何：两颗键算不算挨着，一次落点怎么从原来那颗键挪到新键上。
 *
 * 键位用 [Keyboards.qwerty]（键 100 × 100，行间留 30 的缝）与 [Keyboards.touching]（行贴行）：
 * 前者只认同一排左右紧挨，后者上下也挨着。相邻与否只看位置对应的矩形，不看字母——测试里虽然用字母
 * 指代键（[pos]），进函数的是位置号。
 */
class TapRejectionTest {

    private val wide = Keyboards.qwertyPositions()
    private val tight = Keyboards.touchingPositions()

    @Test
    fun sameRowNeighboursAreAdjacent() {
        assertTrue(positionsAdjacent(pos('f'), pos('g'), wide))
        assertTrue(positionsAdjacent(pos('g'), pos('f'), wide))
        assertTrue(positionsAdjacent(pos('q'), pos('w'), wide))
    }

    /** 隔着一颗键的两颗不算挨着：那多半是改主意或者拼错词，不说明刚才按歪了。 */
    @Test
    fun oneKeyApartIsNotAdjacent() {
        assertFalse(positionsAdjacent(pos('f'), pos('h'), wide))
        assertFalse(positionsAdjacent(pos('d'), pos('g'), wide))
    }

    /** 重打同一颗键不说明按歪，不算。 */
    @Test
    fun sameKeyIsNotAdjacent() {
        assertFalse(positionsAdjacent(pos('f'), pos('f'), wide))
    }

    /** 行贴行时正上下与斜对角都算挨着；隔一排的不算。行间留缝的那套键位纵向不相邻。 */
    @Test
    fun stackedNeighboursFollowTheRowGap() {
        assertTrue(positionsAdjacent(pos('f'), pos('r'), tight))
        assertTrue(positionsAdjacent(pos('f'), pos('t'), tight))
        assertFalse(positionsAdjacent(pos('f'), pos('e'), tight))
        assertFalse(positionsAdjacent(pos('f'), pos('r'), wide))
    }

    /** 没有几何、缺一颗键、键量不出来：都当作不相邻，一个样本也不该产生。 */
    @Test
    fun unmeasurableGeometryIsNotAdjacent() {
        assertFalse(positionsAdjacent(pos('f'), pos('g'), emptyMap()))
        assertFalse(positionsAdjacent(pos('f'), pos('g'), wide - pos('g')))
        assertFalse(positionsAdjacent(pos('f'), pos('g'), wide + (pos('g') to LetterKeyRect(450f, 130f, 0f, 100f))))
        // 不在几何里的号（标点、功能键那种）：一样不算。
        assertFalse(positionsAdjacent(pos('f'), 99, wide))
    }

    /**
     * 验收里的那一例：落在 f 键帽右侧的一下，删掉重打成 g。在 g 看来那一下偏左，所以记给 g 的横向偏移是负的。
     * f 的右边缘离 g 的键心正好半个键宽多一个键缝（这里键缝为 0），横向偏移就是 −0.6。
     */
    @Test
    fun aTapOnTheRightOfFIsLeftOfG() {
        val offset = requireNotNull(
            offsetInKey(wide.getValue(pos('f')), wide.getValue(pos('g')), 0.9f, 0.5f),
        )
        assertTrue("横向偏移 ${offset.x}", offset.x < 0f)
        assertEquals(-0.6f, offset.x, 1e-4f)
        assertEquals(0f, offset.y, 1e-4f)
    }

    /** 反过来也一样：落在 g 左侧的一下，在 f 看来偏右。方向不能反过来。 */
    @Test
    fun aTapOnTheLeftOfGIsRightOfF() {
        val offset = requireNotNull(
            offsetInKey(wide.getValue(pos('g')), wide.getValue(pos('f')), 0.1f, 0.5f),
        )
        assertEquals(0.6f, offset.x, 1e-4f)
    }

    /** 同一颗键里的落点换算出来就是老规矩：键内比例减 0.5。 */
    @Test
    fun sameKeyKeepsTheUsualOffset() {
        val f = wide.getValue(pos('f'))
        val offset = requireNotNull(offsetInKey(f, f, 0.9f, 0.2f))
        assertEquals(0.4f, offset.x, 1e-4f)
        assertEquals(-0.3f, offset.y, 1e-4f)
    }

    /** 跨一颗键的落点会超出单键偏移上限：这里不截断，截断留给结算——一条样本本身没有错。 */
    @Test
    fun crossKeyOffsetsAreNotClampedHere() {
        val offset = requireNotNull(
            offsetInKey(wide.getValue(pos('f')), wide.getValue(pos('g')), 0.95f, 0.5f),
        )
        assertTrue("横向偏移 ${offset.x}", offset.x < -TapOffsetConfig().limit)
    }

    @Test
    fun unmeasurableGeometryGivesNoOffset() {
        val f = wide.getValue(pos('f'))
        assertNull(offsetInKey(f, LetterKeyRect(450f, 130f, 0f, 100f), 0.5f, 0.5f))
        assertNull(offsetInKey(LetterKeyRect(0f, 0f, Float.NaN, 100f), f, 0.5f, 0.5f))
    }
}
