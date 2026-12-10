package com.kingzcheung.xime.tapmodel

/**
 * 判定侧看到的全部信息：每个位置（见 [TapOffsetData]）的横向、纵向偏移（已收缩、已截断），全区的值，
 * 以及判定要用的两个门槛。
 *
 * 位置号是这颗键的第一个字母在来源那套标准排布里是第几颗，与字母无关：判定出的结果也是位置号，字母只在最后一刻才回到画面上
 * （见按键侧那张键表）。
 *
 * 构造好以后不再改变——结算侧每算完一批就整体换一份新的，读的人要么看到旧的、要么看到新的，
 * 不会看到算到一半的状态。偏移按键宽（横）、键高（纵）归一化，往右、往下为正。
 */
class TapOffsetSnapshot internal constructor(
    /** 组帧：全区横向、全区纵向，然后每个位置横向、纵向各一个。 */
    private val offsets: FloatArray,
    /** 腹地半径：两轴都不到它就是键心附近，永不改判（见 [TapOffsetConfig.band]）。 */
    val band: Float,
    /** 邻键要比当前键近出这么多才改判（见 [TapOffsetConfig.margin]）。 */
    val margin: Float,
) {
    /** 这份快照有几个位置。 */
    val slots: Int get() = (offsets.size - GLOBAL_SIZE) / OFFSET_SIZE

    /** 位置 [position] 的横向偏移；越界给 0。 */
    fun offsetX(position: Int): Float =
        if (position < 0 || position >= slots) 0f else offsets[indexOf(position)]

    /** 位置 [position] 的纵向偏移；越界给 0。 */
    fun offsetY(position: Int): Float =
        if (position < 0 || position >= slots) 0f else offsets[indexOf(position) + 1]

    /** 全区的横向偏移：这颗键还没有自己的样本时，键层退回它。 */
    val keyboardX: Float get() = offsets[GLOBAL_X]

    /** 全区的纵向偏移。 */
    val keyboardY: Float get() = offsets[GLOBAL_Y]

    internal companion object {
        /** 全区两个数排在最前面。 */
        const val GLOBAL_SIZE = 2

        /** 每个位置两个数：横向、纵向。 */
        const val OFFSET_SIZE = 2

        const val GLOBAL_X = 0
        const val GLOBAL_Y = 1

        /** 这份快照要多少个格。 */
        fun sizeOf(slots: Int): Int = GLOBAL_SIZE + slots * OFFSET_SIZE

        /** 位置 [position] 的横向偏移落在哪儿（纵向就在下一个）。 */
        fun indexOf(position: Int): Int = GLOBAL_SIZE + position * OFFSET_SIZE
    }
}
