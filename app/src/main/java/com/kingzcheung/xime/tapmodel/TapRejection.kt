package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.keyboard.NEIGHBOR_DISTANCE
import com.kingzcheung.xime.keyboard.keyDistance

/*
 * 「删掉重打」这一路负反馈要用到的两件纯几何：两颗键算不算挨着，以及一次落点怎么从原来那颗键挪到新键上。
 *
 * 为什么非要相邻才认：删掉之后打出来的字与刚删掉的那颗相隔好几颗、隔着一排，多半是改了主意或者本来拼错了词，
 * 不说明刚才那一下按歪了；拿它当负样本，教的是错的东西。重打同一个键也不算——那说明原来那次不是按歪，
 * 而是别的（候选不合适、多打了一下）。
 *
 * 两颗键用位置号（见 [TapOffsetData]）区分，不靠字母：相邻不相邻是两块矩形之间的事，与键帽上印了什么无关。
 * 相邻的口径与「邻键纠错」交给引擎的那张表同一个（keyDistance 配 NEIGHBOR_DISTANCE）：两处对「隔壁是哪颗」
 * 只能有一种说法，否则同一下点按，纠错认为它跑到了邻键，负反馈却认为它跑得太远、不认。
 */

/** 两个位置在键盘上算不算紧挨着。几何里缺一颗、或者量不出来时不算。 */
fun positionsAdjacent(a: Int, b: Int, rects: Map<Int, LetterKeyRect>): Boolean {
    if (a == b) return false
    val first = rects[a] ?: return false
    val second = rects[b] ?: return false
    // 量不出来的键没有位置可言，算出来的距离是无穷或 NaN，比较全为假，看起来像「不相邻」——不如在这里说清：
    // 没有几何就不产生样本。
    if (!first.measurable || !second.measurable) return false
    return keyDistance(first, second) <= NEIGHBOR_DISTANCE
}

/** 相对键中心、横向以键宽、纵向以键高归一化的一个偏移（往右、往下为正）。 */
data class KeyCenterOffset(val x: Float, val y: Float)

/**
 * 把落在 [from] 键里的一次点按（键内比例 [x]、[y]，左上角为 0）换算成相对 [to] 键中心的归一化偏移。
 *
 * 为什么不能直接复用原来那个偏移：那个偏移是按 [from] 的键心算的，方向也只对 [from] 成立。落在 f 键帽右侧的
 * 一下，在 g 键看来是偏左的——原样记到 g 名下，方向正好反过来，教的是相反的东西。所以先用 [from] 的矩形把落点
 * 还原成键盘上的绝对坐标，再按 [to] 的矩形重新算。两颗键只认矩形，不认它是哪颗键。
 *
 * 换算出来可能超过单键偏移上限：跨一颗键的误按，量本来就远大于同一颗键上的习惯偏移。这里不截断，截断留给结算
 * （[TapOffsetModel] 按配置里的 limit 压）——一条样本本身没错，错的是模型能表示的量。
 *
 * 任一颗键量不出来时给 null：没有位置就没有换算。
 */
fun offsetInKey(from: LetterKeyRect, to: LetterKeyRect, x: Float, y: Float): KeyCenterOffset? {
    if (!from.measurable || !to.measurable) return null
    val tapX = from.x + x * from.width
    val tapY = from.y + y * from.height
    return KeyCenterOffset(
        x = (tapX - to.centerX) / to.width,
        y = (tapY - to.centerY) / to.height,
    )
}
