package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect

/**
 * 测试用的键位。键 100×100，上排从 x=0 起，中排缩进半格、下排缩进一格半：
 * 上排 10 颗、中排 9 颗、下排 7 颗，和 26 键拼音的排法一致。
 */
internal object Keyboards {
    private const val SIZE = 100f
    private const val TOP = "qwertyuiop"
    private const val MIDDLE = "asdfghjkl"
    private const val BOTTOM = "zxcvbnm"

    /**
     * 这套键位的位置号（字母 → 号）：用的是生产那一套规则（[tapFieldPositions]），行从上到下、
     * 行内从左到右，一颗键一个号。测试里也走同一条路，免得自己另写一套把号排歪。
     */
    val positions: Map<Char, Int> = tapFieldPositions(
        listOf(TOP, MIDDLE, BOTTOM).map { row -> row.map { it.toString() } },
    )

    /** 行间留 30 的缝（行距 130）：纵向距离比半格键高大，纵向改判不了。 */
    fun qwerty(): Map<Char, LetterKeyRect> = rows(top = 0f, middle = 130f, bottom = 260f)

    /** 行贴行（行距 = 键高）：纵向也能改判。 */
    fun touching(): Map<Char, LetterKeyRect> = rows(top = 0f, middle = 100f, bottom = 200f)

    /** 同一套键位换成位置号作键：几何、判定、负反馈收的都是这一种。 */
    fun byPosition(rects: Map<Char, LetterKeyRect>): Map<Int, LetterKeyRect> =
        rects.mapKeys { positions.getValue(it.key) }

    fun qwertyPositions(): Map<Int, LetterKeyRect> = byPosition(qwerty())

    fun touchingPositions(): Map<Int, LetterKeyRect> = byPosition(touching())

    private fun rows(top: Float, middle: Float, bottom: Float): Map<Char, LetterKeyRect> {
        val rects = LinkedHashMap<Char, LetterKeyRect>()
        fun place(letters: String, y: Float, startX: Float) {
            letters.forEachIndexed { i, c -> rects[c] = LetterKeyRect(startX + i * SIZE, y, SIZE, SIZE) }
        }
        place(TOP, top, 0f)
        place(MIDDLE, middle, 50f)
        place(BOTTOM, bottom, 150f)
        return rects
    }
}
