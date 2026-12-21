package com.kingzcheung.xime.tapmodel

/**
 * 判定侧一次读到的全部东西：偏移快照、由它算出来的位移场、这张场属于哪一版键位、按哪个幂次摊的，
 * 以及观测计数与每颗键的样本数。
 *
 * 为什么要连偏移一起放着：场是从偏移算出来的，两者必须成对。结算先发布新的偏移、再拿同一份偏移
 * 算场，中间那一小段里偏移已经是新的、场还是旧的。封进同一份快照整体替换，读者就只会看到
 * 「旧偏移 + 旧场」或「新偏移 + 新场」，不会拿一个用旧统计算出来的场去挪新数据下的落点。
 *
 * 观测计数（样本、有数据的键数、丢弃、负样本、累计落点数）与每颗键的样本数也一并带上：看面板的人只读这一份，
 * 不必再去问模型哪个数该从哪儿取，也不会读到一半结算换了数据的半套数。
 *
 * 构造之后不再改变：结算侧每算完一批就整体换一份新的，读的人要么看到旧的、要么看到新的。
 */
class TapFieldSnapshot internal constructor(
    /** 与这张场同源的那份偏移。就是本轮结算刚发布的那份，与 [TapOffsetModel.snapshot] 是同一个对象。 */
    val offsets: TapOffsetSnapshot,
    /** 位移场。还没收到几何、或者收到几何之后还没结算过时为 null，判定退回纯几何（也就是不改判）。 */
    val field: TapField?,
    /**
     * 与这张场同源的几何（见 [TapFieldGeometry]）。只供面板算每颗键的判定区域中心（[tapFieldCenterOffsets]），
     * 判定路径不读它：判定用的几何是调用方另给的，这里只是把「这张场是按哪套键位量的」随快照带出去，
     * 让面板不必再去问模型或布局。还没收到几何时为 null。
     */
    val geometry: TapFieldGeometry?,
    /** 这张场是按哪一版键位算的；没有场时是 [NO_LAYOUT]。 */
    val layoutVersion: Int,
    /**
     * 满色对应的横向修正量（dp）：偏移上限（[TapOffsetConfig.limit]，占键宽的比例）按平均键宽换算成的长度。
     * 看面板的人把场里那一格的修正量除以它，就是这块颜色该多深；没有几何、也就没有场时是 0。
     */
    val fieldScaleX: Float,
    /** 全区有效样本数（四舍五入到整数）：攒了多少、被衰减掉多少，一个数看得出来。 */
    val globalSamples: Long,
    /** 有样本的键的个数（0..slots）：只按过三颗键的键盘，这里就是 3。 */
    val keysWithData: Int,
    /**
     * 每个位置自己的样本数（衰减后的加权条数），下标是位置号（见 [TapOffsetData.slots]）。构造时拷一份，
     * 发布之后不再变。它的长度也就是这份快照的位置数（[slots]）。
     */
    keySamples: FloatArray,
    /** 到目前为止被丢掉的记录条数（见 [TapOffsetModel.dropped]）。 */
    val drops: Long,
    /**
     * 到目前为止被「删掉重打」改对的次数（见 [TapOffsetModel.recordNegative]）。它是这套数据被人改对过多少次，
     * 跟着数据一起落盘、装载时从盘上恢复，不随装载归零（见 [TapOffsetData.negatives]）。
     */
    val negatives: Long,
    /**
     * 这套键盘一共攒下过多少下落点（见 [TapOffsetModel.totalTaps]）：每进一次统计就加一，**只增不减、不衰减**。
     *
     * 与 [globalSamples] 正好是一对：那一个是衰减后的加权量，回答「现在还记着多少」；它回答「一共攒过多少」。
     * 同样跟着数据落盘、装载时从盘上恢复，不随装载归零（见 [TapOffsetData.totalTaps]）。
     */
    val totalTaps: Long,
    /**
     * 这张场是按哪个幂次摊出来的（见 [TapOffsetConfig.fieldPower]）：面板上那条「柔和度」滑条的效果就落在这个
     * 幂次上（两者相加恒为 21，见 [com.kingzcheung.xime.settings.TapFieldCalibrationPreferences]），改它走
     * [TapOffsetModel.setFieldPower]，改完场按新幂次重算、随这份快照一起换出去。
     */
    val fieldPower: Float,
) {
    /** 拷一份：发布之后不再变，读的人放心用，也改不到结算那边去。 */
    val keySamples: FloatArray = keySamples.copyOf()

    /** 这套键盘有几个位置（26 / 14 / 17）：快照里那组样本数就是这个长度。 */
    val slots: Int get() = keySamples.size

    /** 位置 [position] 那颗键攒了多少样本（衰减后的加权条数）；越界给 0。界面用它分辨「哪颗键还没数据」。 */
    fun samples(position: Int): Float =
        if (position < 0 || position >= keySamples.size) 0f else keySamples[position]

    companion object {
        /**
         * 「没有布局」的版本号：没收到几何、场为空时用它占位。
         *
         * 取 [Int.MIN_VALUE] 而不是 0：版本号由调用方按自己的规则给，0 完全可能是一个真版本，
         * 拿它当哨兵会让观测时「没有场」与「版本 0 的场」写成同一个数。
         * 判定侧本来就不看这个值（场为空直接不改判），它只影响读数时能不能分辨。
         */
        const val NO_LAYOUT = Int.MIN_VALUE
    }
}
