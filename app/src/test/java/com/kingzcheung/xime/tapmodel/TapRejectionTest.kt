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
 * 前者只认同一排左右紧挨，后者上下也挨着。
 */
class TapRejectionTest {

    private val wide = Keyboards.qwerty()
    private val tight = Keyboards.touching()

    @Test
    fun sameRowNeighboursAreAdjacent() {
        assertTrue(lettersAdjacent('f', 'g', wide))
        assertTrue(lettersAdjacent('g', 'f', wide))
        assertTrue(lettersAdjacent('q', 'w', wide))
    }

    /** 隔着一颗键的两颗不算挨着：那多半是改主意或者拼错词，不说明刚才按歪了。 */
    @Test
    fun oneKeyApartIsNotAdjacent() {
        assertFalse(lettersAdjacent('f', 'h', wide))
        assertFalse(lettersAdjacent('d', 'g', wide))
    }

    /** 重打同一个字母不说明按歪，不算。 */
    @Test
    fun sameLetterIsNotAdjacent() {
        assertFalse(lettersAdjacent('f', 'f', wide))
    }

    /** 行贴行时正上下与斜对角都算挨着；隔一排的不算。行间留缝的那套键位纵向不相邻。 */
    @Test
    fun stackedNeighboursFollowTheRowGap() {
        assertTrue(lettersAdjacent('f', 'r', tight))
        assertTrue(lettersAdjacent('f', 't', tight))
        assertFalse(lettersAdjacent('f', 'e', tight))
        assertFalse(lettersAdjacent('f', 'r', wide))
    }

    /** 没有几何、缺一颗键、键量不出来：都当作不相邻，一个样本也不该产生。 */
    @Test
    fun unmeasurableGeometryIsNotAdjacent() {
        assertFalse(lettersAdjacent('f', 'g', emptyMap()))
        assertFalse(lettersAdjacent('f', 'g', wide - 'g'))
        assertFalse(lettersAdjacent('f', 'g', wide + ('g' to LetterKeyRect(450f, 130f, 0f, 100f))))
        assertFalse(lettersAdjacent('f', ';', wide))
    }

    /**
     * 验收里的那一例：落在 f 键帽右侧的一下，删掉重打成 g。在 g 看来那一下偏左，所以记给 g 的横向偏移是负的。
     * f 的右边缘离 g 的键心正好半个键宽多一个键缝（这里键缝为 0），横向偏移就是 −0.6。
     */
    @Test
    fun aTapOnTheRightOfFIsLeftOfG() {
        val offset = requireNotNull(offsetInKey(wide.getValue('f'), wide.getValue('g'), 0.9f, 0.5f))
        assertTrue("横向偏移 ${offset.x}", offset.x < 0f)
        assertEquals(-0.6f, offset.x, 1e-4f)
        assertEquals(0f, offset.y, 1e-4f)
    }

    /** 反过来也一样：落在 g 左侧的一下，在 f 看来偏右。方向不能反过来。 */
    @Test
    fun aTapOnTheLeftOfGIsRightOfF() {
        val offset = requireNotNull(offsetInKey(wide.getValue('g'), wide.getValue('f'), 0.1f, 0.5f))
        assertEquals(0.6f, offset.x, 1e-4f)
    }

    /** 同一颗键里的落点换算出来就是老规矩：键内比例减 0.5。 */
    @Test
    fun sameKeyKeepsTheUsualOffset() {
        val f = wide.getValue('f')
        val offset = requireNotNull(offsetInKey(f, f, 0.9f, 0.2f))
        assertEquals(0.4f, offset.x, 1e-4f)
        assertEquals(-0.3f, offset.y, 1e-4f)
    }

    /** 跨一颗键的落点会超出单键偏移上限：这里不截断，截断留给结算——一条样本本身没有错。 */
    @Test
    fun crossKeyOffsetsAreNotClampedHere() {
        val offset = requireNotNull(offsetInKey(wide.getValue('f'), wide.getValue('g'), 0.95f, 0.5f))
        assertTrue("横向偏移 ${offset.x}", offset.x < -TapOffsetConfig().limit)
    }

    @Test
    fun unmeasurableGeometryGivesNoOffset() {
        val f = wide.getValue('f')
        assertNull(offsetInKey(f, LetterKeyRect(450f, 130f, 0f, 100f), 0.5f, 0.5f))
        assertNull(offsetInKey(LetterKeyRect(0f, 0f, Float.NaN, 100f), f, 0.5f, 0.5f))
    }
}
