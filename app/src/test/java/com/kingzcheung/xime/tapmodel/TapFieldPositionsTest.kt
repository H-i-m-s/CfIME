package com.kingzcheung.xime.tapmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 位置号的编法（见 [tapFieldPositions]）：**来源那套**的标准排布展平，行从上到下、行内从左到右，一颗键一个号，
 * 从 0 起；当前布局的每颗键拿它第一个字母去查。
 *
 * 验收里那几条就落在这一份测试上：合并两颗键后位置号不移位；换一种字母排列当它自己的来源时，位置号指向同一颗
 * 物理键；来源自己也是合并布局时按它合并后的键数算。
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
     * 同一份行结构换个字母排列，两家各当自己的来源：号跟着位置走，不跟着字母走。qwerty 的 q 与 shuffle 过的 p
     * 在同一颗物理键上，于是拿到同一个号——二十六键的几套排列能共用一份数据，靠的就是这一条。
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

    /**
     * 验收第一例：二十六键合并两颗键（把 a 与 s 合成一颗）。位置号按来源那套的标准排布算——合并后的那颗键
     * 仍是它第一个字母的位置，被合并掉的那个字母的位置空着，后面的键一位都不动。
     */
    @Test
    fun mergingTwoKeysLeavesEveryOtherNumberWhereItWas() {
        val source = tapFieldPositions(qwerty)
        // 当前布局是标准排列，只把 a 与 s 合成一颗：二十五颗键，每颗拿自己第一个字母去来源里查。
        val keys = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p",
            "as", "d", "f", "g", "h", "j", "k", "l", "z", "x", "c", "v", "b", "n", "m")
        val positions = keys.mapNotNull { key -> source[key.first()] }
        assertEquals("每颗键都该查到位置", keys.size, positions.size)
        // a 那一颗（10）还在原处，s 的 11 空着，紧接着的 d 仍是 12、底排的 m 仍是 25：后面的键一位都没动。
        assertEquals((0..10).toList() + (12..25).toList(), positions)
        assertFalse("被合并掉的字母不该有自己的键", keys.any { it.first() == 's' })
        assertEquals(25, positions.size)
    }

    /**
     * 验收第二例：换一种字母排列（Colemak 这类）当它自己的来源时，位置号按它自己的标准排布算，指向的是同一颗
     * 物理键。Colemak 顶排第三颗是 f，QWERTY 顶排第三颗是 e——同一个位置，位置号都是 2。
     */
    @Test
    fun anotherArrangementAsItsOwnSourcePointsAtTheSamePhysicalKey() {
        val colemak = rows("qwfpgjluy;", "arstdhneio", "zxcvbkm")
        // 行里的分号不是字母键，不占号，也不把后面的键推歪。
        assertEquals(2, tapFieldPositions(colemak).getValue('f'))
        assertEquals(2, tapFieldPositions(qwerty).getValue('e'))
        assertEquals(
            "位置 2 记的就是那颗物理键上的习惯",
            tapFieldPositions(qwerty).getValue('e'),
            tapFieldPositions(colemak).getValue('f'),
        )
    }

    /**
     * 来源自己也是合并布局：按它合并后的键数算位置，合并键取组里第一个字母去查。十四条位置就到一个十四键键盘，
     * 组里第二个字母不占号，也就查不到。
     */
    @Test
    fun aMergedSourceCountsItsOwnKeys() {
        val fourteenSource = tapFieldPositions(
            listOf(
                listOf("qw", "er", "ty", "ui", "op"),
                listOf("as", "df", "gh", "jk", "l"),
                listOf("zx", "cv", "bn", "m"),
            ),
        )
        assertEquals(14, fourteenSource.size)
        assertEquals(0, fourteenSource.getValue('q'))
        assertEquals(5, fourteenSource.getValue('a'))
        assertEquals(13, fourteenSource.getValue('m'))
        assertNull("组里第二个字母没有位置，也就查不到", fourteenSource['w'])
        assertNull(fourteenSource['r'])
    }
}
