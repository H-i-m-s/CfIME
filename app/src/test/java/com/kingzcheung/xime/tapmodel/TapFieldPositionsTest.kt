package com.kingzcheung.xime.tapmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 位置号的编法（见 [tapFieldPositions]）：行从上到下、行内从左到右，一颗键一个号，从 0 起。
 *
 * 验收里那两条就落在这一份测试上：同一种行结构换个字母排列，同一个物理位置还是同一个号（数据因此能共用）；
 * 一颗键上两个字母只算一个位置。
 */
class TapFieldPositionsTest {

    private fun rows(vararg row: String): List<List<String>> = row.map { line -> line.map { it.toString() } }

    private val qwerty = rows("qwertyuiop", "asdfghjkl", "zxcvbnm")

    /** 另一种二十六键排列：行结构与 qwerty 一样（10 / 9 / 7），只是字母换了地方。 */
    private val shuffled = rows("poiuytrewq", "lkjhgfdsa", "mnbvcxz")

    @Test
    fun numbersRunRowByRow() {
        val positions = tapFieldPositions(qwerty)
        assertEquals(0, positions.getValue('q'))
        assertEquals(9, positions.getValue('p'))
        assertEquals(10, positions.getValue('a'))
        assertEquals(18, positions.getValue('l'))
        assertEquals(19, positions.getValue('z'))
        assertEquals(25, positions.getValue('m'))
        assertEquals(26, positions.size)
    }

    /**
     * 同一份行结构换个字母排列：号跟着位置走，不跟着字母走。qwerty 的 q 与 shuffle 过的 p 在同一颗物理键上，
     * 于是拿到同一个号——二十六键的几套排列能共用一份数据，靠的就是这一条。
     */
    @Test
    fun anotherArrangementKeepsTheSameNumberForTheSamePlace() {
        val standard = tapFieldPositions(qwerty)
        val other = tapFieldPositions(shuffled)
        assertEquals(standard.size, other.size)
        assertEquals(standard.getValue('q'), other.getValue('p'))
        assertEquals(standard.getValue('p'), other.getValue('q'))
        assertEquals(standard.getValue('a'), other.getValue('l'))
        assertEquals(standard.getValue('m'), other.getValue('z'))
    }

    /** 合并键只占一个号，第二个字母不进来：一颗键一个位置，也就一份数据。 */
    @Test
    fun aMergedKeyTakesOneNumberOnly() {
        val fourteen = tapFieldPositions(
            listOf(
                listOf("qw", "er", "ty", "ui", "op"),
                listOf("as", "df", "gh", "jk", "l"),
                listOf("zx", "cv", "bn", "m"),
            ),
        )
        assertEquals(14, fourteen.size)
        assertEquals(0, fourteen.getValue('q'))
        assertEquals(1, fourteen.getValue('e'))
        assertEquals(13, fourteen.getValue('m'))
        assertFalse("第二个字母不该占号", 'w' in fourteen)
        // 十七键十七个位置：行里怎么排，号就编到几。
        assertEquals(
            17,
            tapFieldPositions(
                listOf(
                    listOf("q", "we", "rt", "yu", "i", "op"),
                    listOf("a", "sd", "fg", "h", "jk", "l"),
                    listOf("z", "xc", "v", "bn", "m"),
                ),
            ).size,
        )
    }

    /** 不是字母的项不算键，也不占号：占了号会把后面所有键的号推歪一位，而那一歪是静默的。 */
    @Test
    fun nonLetterEntriesAreSkippedWithoutTakingANumber() {
        val positions = tapFieldPositions(listOf(listOf("a", "，", "b"), listOf("l;")))
        assertEquals(2, positions.size)
        assertEquals(0, positions.getValue('a'))
        assertEquals(1, positions.getValue('b'))
    }
}
