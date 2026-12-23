package com.kingzcheung.xime.tapmodel

import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow

/**
 * 一颗键喂给 [rasterizeTapField] 的参数，坐标与尺寸都是 dp（键盘根坐标）。
 *
 * [offsetX]、[offsetY] 是收缩、截断之后的比例形式偏移：横向以这颗键的键宽为 1、纵向以键高为 1，
 * 与判定侧手上那份（[TapOffsetSnapshot]）同源。换算成 dp 必须乘各自的键宽、键高，
 * 否则窄键与宽键会按同一个像素量平移，宽键上的习惯偏移被放大成一个键帽。
 */
data class TapFieldKey(
    /** 这颗键在这套布局里的位置号（见 [TapOffsetData]）。计算里用不到它，只用它把列表排成确定的顺序（理由见 [rasterizeTapField]）。 */
    val position: Int,
    /** 键中心横坐标（dp，键盘根坐标）。 */
    val centerX: Float,
    /** 键中心纵坐标（dp，键盘根坐标）。 */
    val centerY: Float,
    /** 键宽（dp）。 */
    val width: Float,
    /** 键高（dp）。 */
    val height: Float,
    /** 横向偏移，以键宽为 1，往右为正。 */
    val offsetX: Float,
    /** 纵向偏移，以键高为 1，往下为正。 */
    val offsetY: Float,
)

/**
 * 把每颗键的偏移摊成整张键盘上连续的一层修正量，按固定格距采成一张小表（[TapField]）。
 *
 * 每颗键先换算成平面位移和典型落点：
 * ```
 * Δ = (offsetX × 键宽, offsetY × 键高)     这颗键的习惯落在哪里（相对键心，dp）
 * s = 键中心 + Δ                           典型落点
 * ```
 * 再对每个格中心 p 按距离加权，权重对着典型落点而不是键中心算：
 * ```
 * w = 1 / |p - s| 的 power 次方
 * D(p) = (Σ w × Δ) / (Σ w)
 * ```
 * 权重对着典型落点算，是因为 p 正好落在一颗键的典型落点上时，它的权重发散到压过其余所有键，
 * D 精确等于这颗键的位移；对着键中心算，最该被信任的那个位置反而权重一般，插出来的值处处偏小。
 * 这个「精确插值」是整套方案的核心性质，不能换成对权重的任何改动，比如加个常数再去算平均——
 * 加了常数，权重就不再发散，典型落点处也只剩一个四不像的平均值。power 越大越接近硬边界
 * （只有最近的键说了算），越小越平缓；判定按键的落点正是靠它挪到习惯的位置上去。
 *
 * 限幅按离 p 最近的那颗键（按键中心算，不是按典型落点——偏移大时典型落点已经离开这颗键的键帽，
 * 拿它挑「最近的键」会挑到别人头上）的键宽、键高，压到四分之一以内。
 *
 * 退化情况一律有确定的结果，不抛异常：键列表为空时整张表全零；某个 |p - s| 为 0 时按
 * [MIN_DISTANCE] 顶替（除零会得到无穷大的权重，一格的四个累加量全被它污染）；权重和为零
 * 或不是有限数时该格取零。
 *
 * 纯函数：不读快照、不碰存盘、不加锁、不建线程、不分配除了结果以外的东西，电脑上能直接测。
 * 一次调用要对每格数过每颗键（带一次求幂），所以它只在后台的结算节奏上跑，按键线程只查表。
 *
 * 键按位置号排一遍再算：权重和是浮点加法，累加顺序不同会带来末位差异，同一份输入换个列表顺序
 * 却得到两张不完全一样的表，排查起来没有尽头；排完也让「最近的键」在距离相同时有确定的胜者。
 */
fun rasterizeTapField(
    /**
     * 这套几何的版本号，由调用方给：原样带进结果，判定时拿它跟当前布局比，见 [TapField.layoutVersion]。
     * 这里不校验也不使用它，任一个整数都行。
     */
    layoutVersion: Int,
    /**
     * 这套几何本身的签名（见 [TapFieldGeometry.geometrySignature]）：和 [layoutVersion] 一样由调用方给，
     * 原样带进结果，判定时一起比（见 [correctTapByField]）。这里不校验也不使用它。
     */
    geometrySignature: String,
    /** 参与计算的键。位置号不重复且非负，宽高必须是有限的正数，见 [requireKeyUsable]。 */
    keys: List<TapFieldKey>,
    /** 键盘区左边界（dp，键盘根坐标）。 */
    left: Float,
    /** 键盘区上边界（dp）。 */
    top: Float,
    /** 键盘区右边界（dp）。 */
    right: Float,
    /** 键盘区下边界（dp）。 */
    bottom: Float,
    /** 格距（dp）：表的疏密。小一点更贴合、插值残留的误差更小，大一点省内存也省算。 */
    spacing: Float,
    /** 幂次（正数）：越大越接近「只有最近的键说了算」。 */
    power: Float,
): TapField {
    require(left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()) {
        "键盘区: $left, $top, $right, $bottom"
    }
    // 宽高为零的键盘区一个格都切不出来，反向的矩形连格中心在哪儿都说不清。
    require(right > left && bottom > top) { "键盘区: $left, $top, $right, $bottom" }
    require(spacing.isFinite() && spacing > 0f) { "spacing: $spacing" }
    require(power.isFinite() && power > 0f) { "power: $power" }
    for (key in keys) requireKeyUsable(key)
    // 同一个位置给两遍等于把它的权重算两倍，排序后也会撞在一起，那不是「两颗键」而是一份错数据。
    require(keys.distinctBy { it.position }.size == keys.size) { "键列表里有重复的位置号" }

    val columns = cellsAcross(right - left, spacing)
    val rows = cellsAcross(bottom - top, spacing)
    // 两个正数相乘可能溢出成负数，那样数组长度会直接抛 NegativeArraySizeException，
    // 报错的地方离真正的原因（格距太小、键盘区太大）很远，先在这里拦一道。
    val cells = columns.toLong() * rows
    require(cells <= Int.MAX_VALUE.toLong()) { "格数: $columns × $rows" }
    val xs = FloatArray(cells.toInt())
    val ys = FloatArray(cells.toInt())

    val sorted = keys.sortedBy { it.position }
    val count = sorted.size
    // 每颗键的换算只做一遍，格循环里只查这几个数组：位移、典型落点、两轴的限幅都跟格无关。
    val shiftX = FloatArray(count)
    val shiftY = FloatArray(count)
    val landingX = FloatArray(count)
    val landingY = FloatArray(count)
    val centerX = FloatArray(count)
    val centerY = FloatArray(count)
    val limitX = DoubleArray(count)
    val limitY = DoubleArray(count)
    for (i in 0 until count) {
        val key = sorted[i]
        shiftX[i] = key.offsetX * key.width
        shiftY[i] = key.offsetY * key.height
        landingX[i] = key.centerX + shiftX[i]
        landingY[i] = key.centerY + shiftY[i]
        centerX[i] = key.centerX
        centerY[i] = key.centerY
        limitX[i] = (LIMIT_RATIO * key.width).toDouble()
        limitY[i] = (LIMIT_RATIO * key.height).toDouble()
    }

    val exponent = power.toDouble()
    for (row in 0 until rows) {
        val py = top + (row + 0.5f) * spacing
        for (column in 0 until columns) {
            val px = left + (column + 0.5f) * spacing
            var weightSum = 0.0
            var weightedX = 0.0
            var weightedY = 0.0
            var nearestCenter = Double.MAX_VALUE
            var clampX = 0.0
            var clampY = 0.0
            for (i in 0 until count) {
                val distance = max(hypot(px - landingX[i], py - landingY[i]), MIN_DISTANCE)
                val weight = 1.0 / distance.toDouble().pow(exponent)
                weightSum += weight
                weightedX += weight * shiftX[i]
                weightedY += weight * shiftY[i]
                val toCenter = hypot(px - centerX[i], py - centerY[i])
                if (toCenter < nearestCenter) {
                    nearestCenter = toCenter.toDouble()
                    clampX = limitX[i]
                    clampY = limitY[i]
                }
            }
            // 权重和为零（距离太远，全都下溢成 0）或算爆成无穷大时，这一格没有可信的值，留 0：
            // 0 的含义是「这里不修正」，插值照常做，判定只是不改判；留 NaN 则会让整条判定链失去结果。
            if (!weightSum.isFinite() || weightSum <= 0.0) continue
            val index = row * columns + column
            xs[index] = (weightedX / weightSum).coerceIn(-clampX, clampX).toFloat()
            ys[index] = (weightedY / weightSum).coerceIn(-clampY, clampY).toFloat()
        }
    }
    return TapField(layoutVersion, geometrySignature, left, top, spacing, columns, rows, xs, ys)
}

/**
 * 一条边要切多少格：[extent] ÷ [spacing] 向上取整，至少 1。
 *
 * 向上取整而不是向下：向下会在最后不到一格的边角里放不下格中心，判定落到那里只能拿相邻格硬顶，
 * 而那一片往往正好是 q、p 这种贴边的键。多出一列（行）的中心落到边界之外不到一格，
 * 查表时钳住下标即可，代价只是一格。
 */
private fun cellsAcross(extent: Float, spacing: Float): Int {
    val count = ceil(extent.toDouble() / spacing.toDouble())
    // 格距可以小到 0.01，边可以长到上千，除出来能超出 Int 的范围；那已经不是一张「小表」了。
    require(count >= 1.0 && count <= Int.MAX_VALUE.toDouble()) { "格数: $count" }
    return count.toInt()
}

/** 一颗键的参数能不能用来算：位置号不是负数、任何一项不是有限数、宽高不是正数，都直接拒掉。 */
private fun requireKeyUsable(key: TapFieldKey) {
    require(key.position >= 0) { "position: ${key.position}" }
    require(key.centerX.isFinite() && key.centerY.isFinite()) { "中心: ${key.centerX}, ${key.centerY}" }
    require(key.width.isFinite() && key.width > 0f && key.height.isFinite() && key.height > 0f) {
        "键宽高: ${key.width}, ${key.height}"
    }
    require(key.offsetX.isFinite() && key.offsetY.isFinite()) { "偏移: ${key.offsetX}, ${key.offsetY}" }
}

/**
 * 格中心与某个典型落点重合时的距离下限（dp）。
 *
 * 权重是 1/d 的 power 次方，d 为 0 时是无穷大，一格的四个累加量会被它一起变成 NaN 或无穷。
 * 用 1e-4 dp 顶替：远小于任何一次量测的分辨率，顶替之后这颗键的权重仍然压倒其余键，
 * 「精确插值」那一步照样成立；也小不到让 1/d 的幂次溢出，即使 power 取到几十。
 */
private const val MIN_DISTANCE = 1e-4f

/**
 * 限幅比例：每格的修正量不超过离它最近的键的键宽（高）的四分之一。
 *
 * 权重都是正的，插值结果本就是各键位移的凸组合、不会越出它们的范围，所以这条压得住的只有一种情形：
 * 主导插值的那颗键比离 p 最近的键更宽。宽键的习惯偏移按窄键的四分之一算就超了，
 * 照原样挪过去会把窄键的键心也吃掉。上限取四分之一，与 [TapOffsetConfig.limit] 同值，
 * 单键与插值两处不会一个允许偏半格、另一个只允许偏四分之一。
 */
private const val LIMIT_RATIO = 0.25f
