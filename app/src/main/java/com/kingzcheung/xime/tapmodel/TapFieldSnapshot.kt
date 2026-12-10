package com.kingzcheung.xime.tapmodel

/**
 * 判定侧一次读到的全部东西：偏移快照、由它算出来的位移场、这张场属于哪一版键位，以及四个观测计数。
 *
 * 为什么要连偏移一起放着：场是从偏移算出来的，两者必须成对。结算先发布新的偏移、再拿同一份偏移
 * 算场，中间那一小段里偏移已经是新的、场还是旧的。封进同一份快照整体替换，读者就只会看到
 * 「旧偏移 + 旧场」或「新偏移 + 新场」，不会拿一个用旧统计算出来的场去挪新数据下的落点。
 *
 * 观测计数（样本、有数据的键数、丢弃、负样本）也一并带上：看面板的人只读这一份，不必再去问模型哪个
 * 数该从哪儿取，也不会读到一半结算换了数据的半套数。
 *
 * 构造之后不再改变：结算侧每算完一批就整体换一份新的，读的人要么看到旧的、要么看到新的。
 */
class TapFieldSnapshot internal constructor(
    /** 与这张场同源的那份偏移。就是本轮结算刚发布的那份，与 [TapOffsetModel.snapshot] 是同一个对象。 */
    val offsets: TapOffsetSnapshot,
    /** 位移场。还没收到几何、或者收到几何之后还没结算过时为 null，判定退回纯几何（也就是不改判）。 */
    val field: TapField?,
    /** 这张场是按哪一版键位算的；没有场时是 [NO_LAYOUT]。 */
    val layoutVersion: Int,
    /** 全区有效样本数（四舍五入到整数）：攒了多少、被衰减掉多少，一个数看得出来。 */
    val globalSamples: Long,
    /** 有样本的字母键个数（0..26）：只按过三颗键的键盘，这里就是 3。 */
    val keysWithData: Int,
    /** 到目前为止被丢掉的记录条数（见 [TapOffsetModel.dropped]）。 */
    val drops: Long,
    /**
     * 到目前为止被「删掉重打」改对的次数（见 [TapOffsetModel.recordNegative]）。它描述的是这套数据被人改对过
     * 多少次，不是统计本身，所以不落盘，换一套数据就归零。
     */
    val negatives: Long,
) {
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
