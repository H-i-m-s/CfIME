package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.keyboard.LetterKeyRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 判定用的字母键矩形表：长度换成 dp，同一位置只留第一个字母。
 *
 * 合并键（十四键、十七键）上两颗字母登记的是同一个矩形。两张字母坐标完全重合时，判定找「最近的键」
 * 必然判成平局，于是永远不改判——所以这张表里一颗键只能有一个字母。
 */
class TapFieldRectsTest {

    /** 十四键头一排的排法：qw、er 是合并键，l 单独一颗。 */
    private fun fourteenKeyRects(): Map<Char, LetterKeyRect> = linkedMapOf(
        'q' to LetterKeyRect(0f, 0f, 200f, 100f),
        'w' to LetterKeyRect(0f, 0f, 200f, 100f),
        'e' to LetterKeyRect(200f, 0f, 200f, 100f),
        'r' to LetterKeyRect(200f, 0f, 200f, 100f),
        'l' to LetterKeyRect(400f, 0f, 200f, 100f),
    )

    @Test
    fun twoLettersOnOneKeyKeepTheFirst() {
        val keys = tapFieldRectsOf(fourteenKeyRects(), pixelsPerDp = 2f)
        assertEquals(setOf('q', 'e', 'l'), keys.keys)
        assertFalse("第二个字母不该留在表里", 'w' in keys || 'r' in keys)
        // 位置只剩三处：一颗键一个。
        assertEquals(3, keys.values.toSet().size)
        // 像素换成 dp：200 × 100 的键，密度 2 就是 100 × 50。
        assertEquals(100f, keys.getValue('q').width, 0f)
        assertEquals(50f, keys.getValue('q').height, 0f)
        assertEquals(200f, keys.getValue('l').x, 0f)    }

    @Test
    fun nonLetterKeysAndUnmeasurableRectsAreSkipped() {
        val rects = linkedMapOf<Char, LetterKeyRect>(
            ';' to LetterKeyRect(0f, 0f, 100f, 100f),
            'a' to LetterKeyRect(0f, 0f, 0f, 0f),
            'b' to LetterKeyRect(100f, 0f, 100f, 100f),
        )
        val keys = tapFieldRectsOf(rects, pixelsPerDp = 1f)
        assertEquals(setOf('b'), keys.keys)
    }
}
