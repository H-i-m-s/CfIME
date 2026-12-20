package com.kingzcheung.xime.tapmodel

/**
 * 一份落点统计：每颗键三份原始累加量（样本数、横向和、纵向和），加上全区的同一组，以及这份统计属于哪套键盘
 * （[fingerprint]）与它有几颗键（[slots]）。
 *
 * 键按**位置号**索引，不按字母：位置号是这颗键的第一个字母在**来源那套**标准排布里是第几颗（见 tapFieldPositions）
 * ——二十六键零到二十五、十四键零到十三、十七键零到十六。偏移说的是「手指按在这个位置上习惯往哪边偏」，
 * 与键帽上印着哪个字母无关；按位置记，换一种字母排列还是同一颗键、同一份数据，一颗键两个字母也只有一个位置。
 *
 * 槽位数随根变（26 / 14 / 17，见 tapFieldSlots），所以每份数据自己带着 [slots]，数组形状由它算出来（[sizeOf]）。
 * 组帧：全区三份在前，然后每个位置三份，位置号越大越靠后。
 *
 * 存的是原始量，不是算好的偏移：偏移一旦落盘就把样本数丢掉了，读回来也没法接着累加；收缩与衰减都在运行时
 * 按当前参数重算。
 *
 * 样本、偏移、纠正次数（[negatives]）与累计落点数（[totalTaps]）一起落盘（见 [TapOffsetStore]），装载时一并恢复；
 * 丢弃条数不在其中——它只说这一次驻留期间缓冲满丢了多少条，不是这份数据的属性。
 *
 * 数组下标是这份数据对外的形状——结算时按它取数，写文件、读文件也按它排。所以放在这里，
 * 而不是各自在模型和文件读写里各写一遍。
 */
class TapOffsetData private constructor(
    /** 这套键盘有几个位置（26 / 14 / 17）。 */
    val slots: Int,
    /** 这份统计属于哪套键盘（见 [tapLayoutFingerprint]）；还没装载过时为 null。 */
    val fingerprint: String?,
    /** 原始累加量，下标见 [samplesIndex] 与 [GLOBAL_SAMPLES] 那一组常量。 */
    val stats: DoubleArray,
    /**
     * 这份统计被改对过多少次（删掉重打产生的负样本，见 [TapOffsetModel.recordNegative]）。
     *
     * 它是这份数据的一部分：跟着数据一起存盘，装载时原样恢复，不随装载归零；换一套键盘各算各的。
     */
    val negatives: Long,
    /**
     * 这套键盘一共攒下过多少下落点：每收下一条样本加一（缓冲满被丢掉的那一条也算，负样本走的是同一条路，
     * 见 [TapOffsetModel.record]），**只增不减、不衰减**。
     *
     * 与 [stats] 里那一组「样本数」不是一回事：那一组按半衰期打折、收敛在一个常数附近，回答「现在还记着多少」；
     * 它回答「一共记过多少」。
     *
     * 和 [negatives] 一样是这份数据的一部分：跟着数据一起存盘，装载时原样恢复，不随装载归零；
     * 换一套键盘各算各的，清空数据（装进一份空数据）才归零。
     */
    val totalTaps: Long,
) {
    init {
        // 负数说明哪里算错了（这两个计数只会加一，装载的是盘上的数），在这里就拒掉，别让它们渗进面板与下一次落盘。
        require(negatives >= 0L) { "negatives: $negatives" }
        require(totalTaps >= 0L) { "totalTaps: $totalTaps" }
    }

    companion object {
        /** 全区三份：样本数、横向和、纵向和，排在最前面。 */
        const val GLOBAL_SAMPLES = 0
        const val GLOBAL_SUMS_X = 1
        const val GLOBAL_SUMS_Y = 2

        /** 全区占几个格。 */
        const val GLOBAL_SIZE = 3

        /** 一颗键占三份：样本数、横向和、纵向和。 */
        const val SLOT_SIZE = 3

        /** 这份数据要多少个格。 */
        fun sizeOf(slots: Int): Int = GLOBAL_SIZE + slots * SLOT_SIZE

        /** 位置 [position] 的样本数落在哪儿。 */
        fun samplesIndex(position: Int): Int = GLOBAL_SIZE + position * SLOT_SIZE

        /** 位置 [position] 的横向和落在哪儿。 */
        fun sumsXIndex(position: Int): Int = samplesIndex(position) + 1

        /** 位置 [position] 的纵向和落在哪儿。 */
        fun sumsYIndex(position: Int): Int = samplesIndex(position) + 2

        /**
         * 用一份统计构造，数组在这里拷走一份，之后两边互不影响。
         *
         * 非有限值没有意义（采样时已经拦掉了，衰减与收缩也只会产出有限数），真要有就是哪里算错了，
         * 在这里就拦下来，免得 NaN 渗进统计后再也判不出结果。
         */
        fun of(
            slots: Int,
            fingerprint: String?,
            stats: DoubleArray,
            negatives: Long = 0L,
            totalTaps: Long = 0L,
        ): TapOffsetData {
            require(slots > 0) { "slots: $slots" }
            require(stats.size == sizeOf(slots)) { "stats.size: ${stats.size}, slots: $slots" }
            require(stats.all { it.isFinite() }) { "统计里有非有限值" }
            return TapOffsetData(slots, fingerprint, stats.copyOf(), negatives, totalTaps)
        }

        /** 一份空统计：还没有任何数据，样本数与两个和都是 0，算出来的偏移也就全是 0，纠正次数与累计落点数同样是 0。 */
        fun empty(
            slots: Int,
            fingerprint: String?,
            negatives: Long = 0L,
            totalTaps: Long = 0L,
        ): TapOffsetData =
            TapOffsetData(slots, fingerprint, DoubleArray(sizeOf(slots)), negatives, totalTaps)
    }
}
