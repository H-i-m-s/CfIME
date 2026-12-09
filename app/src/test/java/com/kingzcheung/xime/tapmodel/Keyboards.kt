package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect

/**
 * 测试用的键位。键 100×100，上排从 x=0 起，中排缩进半格、下排缩进一格半：
 * 上排 10 颗、中排 9 颗、下排 7 颗，和 26 键拼音的排法一致。
 */
internal object Keyboards {
    private const val SIZE = 100f

    /** 行间留 30 的缝（行距 130）：纵向距离比半格键高大，纵向改判不了。 */
    fun qwerty(): Map<Char, LetterKeyRect> = rows(top = 0f, middle = 130f, bottom = 260f)

    /** 行贴行（行距 = 键高）：纵向也能改判。 */
    fun touching(): Map<Char, LetterKeyRect> = rows(top = 0f, middle = 100f, bottom = 200f)

    private fun rows(top: Float, middle: Float, bottom: Float): Map<Char, LetterKeyRect> {
        val rects = LinkedHashMap<Char, LetterKeyRect>()
        fun place(letters: String, y: Float, startX: Float) {
            letters.forEachIndexed { i, c -> rects[c] = LetterKeyRect(startX + i * SIZE, y, SIZE, SIZE) }
        }
        place("qwertyuiop", top, 0f)
        place("asdfghjkl", middle, 50f)
        place("zxcvbnm", bottom, 150f)
        return rects
    }
}
