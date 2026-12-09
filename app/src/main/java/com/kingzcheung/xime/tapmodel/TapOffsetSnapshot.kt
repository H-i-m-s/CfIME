package com.kingzcheung.xime.tapmodel

/**
 * 判定侧看到的全部信息：每颗键的横向、纵向偏移（已收缩、已截断），全区的值，以及判定要用的两个门槛。
 *
 * 构造好以后不再改变——结算侧每算完一批就整体换一份新的，读的人要么看到旧的、要么看到新的，
 * 不会看到算到一半的状态。偏移按键宽（横）、键高（纵）归一化，往右、往下为正。
 */
class TapOffsetSnapshot internal constructor(
    private val offsets: FloatArray,
    /** 腹地半径：两轴都不到它就是键心附近，永不改判（见 [TapOffsetConfig.band]）。 */
    val band: Float,
    /** 邻键要比当前键近出这么多才改判（见 [TapOffsetConfig.margin]）。 */
    val margin: Float,
) {
    /** [letter] 的横向偏移；不在 a-z 里时给 0。 */
    fun offsetX(letter: Char): Float = if (letter < 'a' || letter > 'z') 0f else offsets[letter - 'a']

    /** [letter] 的纵向偏移；不在 a-z 里时给 0。 */
    fun offsetY(letter: Char): Float = if (letter < 'a' || letter > 'z') 0f else offsets[KEY_Y + (letter - 'a')]

    /** 全区的横向偏移：键还没有自己的样本时，键层退回它。 */
    val keyboardX: Float get() = offsets[GLOBAL_X]

    /** 全区的纵向偏移。 */
    val keyboardY: Float get() = offsets[GLOBAL_Y]

    internal companion object {
        /** 54 个数：26 颗键的横向、26 颗键的纵向、全区横向、全区纵向。 */
        const val SIZE = 54
        const val KEY_Y = 26
        const val GLOBAL_X = 52
        const val GLOBAL_Y = 53
    }
}
