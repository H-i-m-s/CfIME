package com.kingzcheung.xime.tapmodel

/**
 * 一份落点统计：81 个原始累加量，以及这份统计属于哪套键盘（[fingerprint]）。
 *
 * 存的是原始量，不是算好的偏移：每颗键的样本数、横向和、纵向和，加上全区的同一组。
 * 收缩与衰减都在运行时按当前参数重算，偏移一旦落盘就把样本数丢掉了，读回来也没法接着累加。
 *
 * 数组下标是这份数据对外的形状——结算时按它取数，写文件、读文件也按它排。所以放在这里，
 * 而不是各自在模型和文件读写里各写一遍。
 */
class TapOffsetData private constructor(
    /** 这份统计属于哪套键盘（见 [tapLayoutFingerprint]）；还没装载过时为 null。 */
    val fingerprint: String?,
    /** 81 个原始累加量，下标见 [KEY_SAMPLES] 与 [GLOBAL_SAMPLES] 那几组常量。 */
    val stats: DoubleArray,
) {
    companion object {
        const val LETTERS = 26
        const val KEY_SAMPLES = 0
        const val KEY_SUMS_X = KEY_SAMPLES + LETTERS
        const val KEY_SUMS_Y = KEY_SUMS_X + LETTERS
        const val GLOBAL_SAMPLES = KEY_SUMS_Y + LETTERS
        const val GLOBAL_SUMS_X = GLOBAL_SAMPLES + 1
        const val GLOBAL_SUMS_Y = GLOBAL_SUMS_X + 1

        /** 键层 26 × 3 份，全区 3 份。 */
        const val SIZE = GLOBAL_SUMS_Y + 1

        /**
         * 用一份统计构造，数组在这里拷走一份，之后两边互不影响。
         *
         * 非有限值没有意义（采样时已经拦掉了，衰减与收缩也只会产出有限数），真要有就是哪里算错了，
         * 在这里就拦下来，免得 NaN 渗进统计后再也判不出结果。
         */
        fun of(fingerprint: String?, stats: DoubleArray): TapOffsetData {
            require(stats.size == SIZE) { "stats.size: ${stats.size}" }
            require(stats.all { it.isFinite() }) { "统计里有非有限值" }
            return TapOffsetData(fingerprint, stats.copyOf())
        }

        /** 一份空统计：还没有任何数据，样本数与两个和都是 0，算出来的偏移也就全是 0。 */
        fun empty(fingerprint: String?): TapOffsetData = TapOffsetData(fingerprint, DoubleArray(SIZE))
    }
}
