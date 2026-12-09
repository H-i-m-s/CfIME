package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 一次点按要不要改判成旁边的键：返回 null 表示不改判，否则是应当改判成的字母。
 *
 * [key] 是按下的那颗键的字母，[x]、[y] 是落点在这颗键里的比例（0..1，左上角为 0），
 * [rects] 是各字母键的矩形（键盘根坐标），[snapshot] 是当时发布的那份偏移快照，[enabled] 是开关。
 *
 * 纯函数：不读文件、不打日志、不加锁、不用协程；一次调用除了返回值不建对象，
 * 遍历只发生在几何里的字母上（最多 26 个）。偏移全在快照里算好了，这里不碰任何统计量，
 * 只剩两次距离计算（各自按键宽、键高归一化一次）。
 *
 * 依次是：
 * 1. 开关关着、不是 a-z 的字母键、几何里取不到这颗键，都不改；
 * 2. 两根轴的落点偏移都不到 [TapOffsetConfig.band] 就是键心附近的腹地，不改；
 * 3. 偏移大的那根轴定方向：横向取同一排里紧挨着的一颗，纵向取上（下）方那一排里中心横坐标
 *    最近的一颗，找不到就不改；
 * 4. 落点到两者「期望中心」（键中心 + 该键自己的偏移）的距离，邻键要近出
 *    [TapOffsetConfig.margin] 才改。
 *
 * 邻键必然与当前键不是同一个字母；两个字母落在同一颗键帽上时（合并键）两者距离一样，
 * 差不出 margin，也就不会改判。
 */
fun correctTap(
    key: Char,
    x: Float,
    y: Float,
    rects: Map<Char, LetterKeyRect>,
    snapshot: TapOffsetSnapshot,
    enabled: Boolean,
): Char? {
    // 只处理 26 键的字母：空格、标点、数字这些键没有左右邻键可言，一概不动。
    if (!enabled || key < 'a' || key > 'z') return null
    val cur = rects[key] ?: return null
    if (!cur.measurable) return null
    val nx = x - 0.5f
    val ny = y - 0.5f
    if (!nx.isFinite() || !ny.isFinite()) return null

    // 腹地：两根轴都没到边界带，说明这一下落在键心附近，手指没有往邻键去的意思。
    if (abs(nx) < snapshot.band && abs(ny) < snapshot.band) return null

    val next: Char? = if (abs(nx) >= abs(ny)) {
        // 横向偏得多：同一排里左右紧挨着的那一颗。
        sideBySide(rects, cur, right = nx > 0f)
    } else {
        // 纵向偏得多：只往落点偏的那一侧找排，跨到上面或下面才有意义。
        rowNearest(rects, cur, below = ny > 0f)
    }
    if (next == null) return null

    val nextRect = rects[next] ?: return null
    if (!nextRect.measurable) return null

    val tapX = cur.x + x * cur.width
    val tapY = cur.y + y * cur.height
    val currentDistance = expectedDistance(cur, snapshot.offsetX(key), snapshot.offsetY(key), tapX, tapY)
    val nextDistance = expectedDistance(nextRect, snapshot.offsetX(next), snapshot.offsetY(next), tapX, tapY)
    return if (currentDistance - nextDistance > snapshot.margin) next else null
}

/**
 * 同一排里、[cur] 左边或右边紧挨着的那颗键；到边了给 null。
 * 同一排按中心纵坐标差判断：差不到半格键高就是一排，换排的差着一整格。
 */
private fun sideBySide(rects: Map<Char, LetterKeyRect>, cur: LetterKeyRect, right: Boolean): Char? {
    var best: Char? = null
    var bestDistance = Float.MAX_VALUE
    for ((letter, rect) in rects) {
        if (letter < 'a' || letter > 'z' || !rect.measurable) continue
        if (abs(rect.centerY - cur.centerY) >= 0.5f * minOf(rect.height, cur.height)) continue
        val dx = rect.centerX - cur.centerX
        val forward = if (right) dx > 0f else dx < 0f
        if (!forward) continue
        val distance = abs(dx)
        if (distance < bestDistance) {
            best = letter
            bestDistance = distance
        }
    }
    return best
}

/**
 * [cur] 上方（[below] 为假）或下方那一排里，中心横坐标最近的一颗。没有别的排就给 null。
 *
 * 先在这一侧找出最近的那一排（中心纵坐标差最小的），再在那一排里挑横坐标最近的：
 * 同一排各键的中心纵坐标只差量测抖动，用半格键高把它们归到一起；横坐标一样近的再比纵向、
 * 最后比字母，结果不随遍历顺序变。
 */
private fun rowNearest(rects: Map<Char, LetterKeyRect>, cur: LetterKeyRect, below: Boolean): Char? {
    var nearestRow = Float.MAX_VALUE
    for ((letter, rect) in rects) {
        if (letter < 'a' || letter > 'z' || !rect.measurable) continue
        val dy = rect.centerY - cur.centerY
        val towards = if (below) dy > 0f else dy < 0f
        if (!towards) continue
        val distance = abs(dy)
        if (distance < nearestRow) nearestRow = distance
    }
    if (nearestRow == Float.MAX_VALUE) return null
    val sameRow = 0.5f * cur.height
    var best: Char? = null
    var bestDx = 0f
    var bestDy = 0f
    for ((letter, rect) in rects) {
        if (letter < 'a' || letter > 'z' || !rect.measurable) continue
        val dy = rect.centerY - cur.centerY
        val towards = if (below) dy > 0f else dy < 0f
        if (!towards) continue
        val vertical = abs(dy)
        if (abs(vertical - nearestRow) > sameRow) continue
        val dx = abs(rect.centerX - cur.centerX)
        val current = best
        val better = current == null || dx < bestDx ||
            (dx == bestDx && (vertical < bestDy || (vertical == bestDy && letter < current)))
        if (better) {
            best = letter
            bestDx = dx
            bestDy = vertical
        }
    }
    return best
}

/** 落点到一颗键的期望中心（键中心 + 它自己的偏移）的距离，单位是这颗键的宽、高。 */
private fun expectedDistance(rect: LetterKeyRect, offsetX: Float, offsetY: Float, tapX: Float, tapY: Float): Float =
    hypot((tapX - rect.centerX) / rect.width - offsetX, (tapY - rect.centerY) / rect.height - offsetY)
