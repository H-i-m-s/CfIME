package com.kingzcheung.xime.tapmodel

import kotlin.math.floor
import kotlin.math.hypot

/**
 * 一颗键的判定区域中心相对它几何中心的比例位移：横向以键宽、纵向以键高为 1，往右、往下为正。
 *
 * 面板上每颗键中间那个圆点画的就是这两个数（见 TapFieldPanelScreen）：点落在正中，说明判定划给这颗键的
 * 那一块正好以键的几何中心为中心；偏向右下，说明那一块整体偏向了右下。
 */
data class TapFieldCenterOffset(val dx: Float, val dy: Float) {
    companion object {
        /** 区域中心与几何中心重合：没有几何，或者这颗键一个采样点也没分到。 */
        val Zero = TapFieldCenterOffset(0f, 0f)
    }
}

/**
 * 采样间距的默认值（dp）：键一般 30~50 dp 见方，2 dp 一格已经细到平均下来看不出取整的偏差，
 * 整块键盘区也切不出几万个点。
 */
const val TAP_FIELD_CENTER_SPACING = 2f

/**
 * 每颗键的判定区域中心：把这把键盘的几何按 [spacing] 铺满采样点，逐点走与打字完全相同的判定
 * （[correctTapByField]），把最终判给每颗键的点收起来求平均，得到这块区域的中心，再换算成相对这颗键
 * 几何中心的比例位移（[TapFieldCenterOffset]）。
 *
 * 为什么要逐点走一遍判定，而不是拿学到的偏移直接画：偏移只是场里的原料，一颗键实际拿到哪些落点还由
 * 腹地、领先量、邻键的场一起说了算，最后那块区域也不一定以键心为中心。逐点判出来的中心才是键盘
 * 真正在做的事——圆点画在哪儿，用户按在那儿附近才会被算作这颗键。
 *
 * 判定流程本身一点不动：这里只是把 [correctTapByField] 在几何上铺开跑一遍，返回 null（不改判）的点
 * 归给按下的那颗几何最近键，于是场为空、或者场的布局版本或几何签名对不上时，判定处处不改，区域中心自动退回
 * 纯几何判定的中心。判定传的几何签名取 [TapFieldGeometry.geometrySignature]（不重新算），与场里带的那份同源。
 *
 * 纯函数：不依赖 Android / Compose，不读盘、不加锁、不起线程，电脑上能直接测。一次调用要把整块
 * 键盘区按 [spacing] 铺满点，每个点再走一遍判定，只在面板的后台协程里跑，不在组合期或按键路径上跑。
 *
 * 结果里只有字母位置（位置号 < [TAP_FIELD_BOUNDARY_POSITION_BASE]）有，与 `geometry.rects` 里的字母键一致；
 * 只划界的非字母键不进返回表。一个采样点都没分到的键给 (0, 0)：面板上它仍要画一个点，给零就是留在正中；
 * 返回表里漏掉它，等于让面板那边再补一次同样的默认值。没有几何时返回空表。位移不夹取到 ±0.5：
 * 区域中心可能落到格子外（贴边的键一头被键盘区外框切掉，中心会偏向有邻键的那一侧），超出格子的部分
 * 由面板现有的裁剪切掉。
 *
 * 几何含只划界的非字母键（位置号 >= [TAP_FIELD_BOUNDARY_POSITION_BASE]）时，逐点先在含划界键的几何里找
 * 最近的键：划界键最近的点直接跳过（不计入任何字母的票仓，也不调 [correctTapByField]——真实打字按在功能键上
 * 根本不会进字母校准改判）；剩下的点按原逻辑累加。这样边缘字母外侧属于 Shift / 删除 / 空格 / 标点的区域
 * 不再被算进字母的判定区域，圆点不再被外拉。
 */
fun tapFieldCenterOffsets(
    snapshot: TapFieldSnapshot,
    spacing: Float = TAP_FIELD_CENTER_SPACING,
): Map<Int, TapFieldCenterOffset> {
    require(spacing.isFinite() && spacing > 0f) { "采样间距: $spacing" }
    val geometry = snapshot.geometry ?: return emptyMap()

    val positions = geometry.rects.keys.toIntArray()
    val rects = geometry.rects.values.toTypedArray()
    val indexOfPosition = HashMap<Int, Int>(positions.size)
    for (i in positions.indices) indexOfPosition[positions[i]] = i

    val xs = sampleCenters(geometry.left, geometry.right, spacing)
    val ys = sampleCenters(geometry.top, geometry.bottom, spacing)

    val sumX = DoubleArray(rects.size)
    val sumY = DoubleArray(rects.size)
    val hits = IntArray(rects.size)

    for (py in ys) {
        for (px in xs) {
            var nearest = 0
            var nearestDistance = Float.MAX_VALUE
            // 遍历顺序就是 geometry.rects 的顺序，严格小于才换：与判定里挑「最近的键」同一把尺子、同一种平局处理。
            for (i in rects.indices) {
                val rect = rects[i]
                val distance = hypot((px - rect.centerX) / rect.width, (py - rect.centerY) / rect.height)
                if (distance < nearestDistance) {
                    nearest = i
                    nearestDistance = distance
                }
            }
            val rect = rects[nearest]
            // 最近的是只划界的非字母键：这个点不属于任何字母的判定区域，也不调改判，直接跳过。
            if (positions[nearest] >= TAP_FIELD_BOUNDARY_POSITION_BASE) continue
            // 落点比例允许超出 0..1：相邻键那边伸过来的点就落在外面，判定本来就是按比例接的。
            val x = (px - rect.x) / rect.width
            val y = (py - rect.y) / rect.height
            val corrected = correctTapByField(
                key = positions[nearest],
                x = x,
                y = y,
                rects = geometry.rects,
                field = snapshot.field,
                layoutVersion = snapshot.layoutVersion,
                geometrySignature = geometry.geometrySignature,
                band = snapshot.offsets.band,
                margin = snapshot.offsets.margin,
                enabled = true,
            )
            // 改判结果只会是字母位置（划界键在上面已拦成 null）：防守一手，划界号不计。
            if (corrected != null && corrected >= TAP_FIELD_BOUNDARY_POSITION_BASE) continue
            val assigned = if (corrected == null) nearest else indexOfPosition[corrected] ?: continue
            sumX[assigned] += px.toDouble()
            sumY[assigned] += py.toDouble()
            hits[assigned]++
        }
    }

    val centers = LinkedHashMap<Int, TapFieldCenterOffset>(rects.size)
    for (i in rects.indices) {
        if (positions[i] >= TAP_FIELD_BOUNDARY_POSITION_BASE) continue
        val rect = rects[i]
        val center = if (hits[i] == 0) {
            TapFieldCenterOffset.Zero
        } else {
            val centerX = (sumX[i] / hits[i]).toFloat()
            val centerY = (sumY[i] / hits[i]).toFloat()
            TapFieldCenterOffset((centerX - rect.centerX) / rect.width, (centerY - rect.centerY) / rect.height)
        }
        centers[positions[i]] = center
    }
    return centers
}

/**
 * 一条边上的采样格中心：格数按 [spacing] 向下取整、至少一格，格距按实际范围平均分，于是每个点都落在
 * [start, end] 之内，整条边也铺得满。不向上取整：那样最后一格的中心会落到边界外，键盘边缘那一片的
 * 权重白多算一截（场光栅化是那么做的，因为它查表时把下标钳在边上，多一格不碍事；这里是给判定投票，
 * 边界外的点不该算进任何一颗键的平均里）。
 */
private fun sampleCenters(start: Float, end: Float, spacing: Float): FloatArray {
    val extent = end - start
    val cells = floor(extent.toDouble() / spacing.toDouble()).coerceAtLeast(1.0)
    require(cells <= Int.MAX_VALUE.toDouble()) { "采样数: $cells" }
    val step = extent.toDouble() / cells
    return FloatArray(cells.toInt()) { start + ((it + 0.5) * step).toFloat() }
}
