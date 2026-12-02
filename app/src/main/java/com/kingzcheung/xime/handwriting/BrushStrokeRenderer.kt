package com.kingzcheung.xime.handwriting

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * 毛笔的全部可调数值，调参只改这里。
 * 带 _DP 的字段是长度，取用时乘屏幕密度；其余是无量纲系数或角度。
 */
internal object BrushInk {
    /** 重采样间距：越小轮廓越顺，代价是每笔的点数与路径段数。 */
    const val RESAMPLE_STEP_DP = 1.5f

    /** 速度与提按的指数平滑系数。 */
    const val SPEED_SMOOTH = 0.30f
    const val PRESS_SMOOTH = 0.35f

    /** 手指：速度按这个上限归一化，慢写与快写两端的提按系数。 */
    const val FINGER_SPEED_FULL = 1.6f
    const val FINGER_SLOW = 1.15f
    const val FINGER_FAST = 0.60f

    /** 手写笔：压力到提按系数的映射。 */
    const val STYLUS_PRESSURE_BASE = 0.55f
    const val STYLUS_PRESSURE_GAIN = 0.90f

    /** 起笔：占整笔弧长的比例、最长长度、包络起点。 */
    const val ENTRY_RATIO = 0.10f
    const val ENTRY_MAX_DP = 6f
    const val ENTRY_START = 0.72f

    /** 收笔：占整笔弧长的比例、最长长度、包络末端。 */
    const val EXIT_RATIO = 0.12f
    const val EXIT_MAX_DP = 8f
    const val EXIT_END = 0.10f

    /** 笔宽：dp 基准，毛笔相对钢笔的粗细增益，半宽下限占基准宽的比例。 */
    const val WIDTH_DP = 3.5f
    const val WIDTH_GAIN = 1.25f
    const val MIN_HALF_WIDTH_RATIO = 0.03f

    /** 急转：相邻两段夹角超过这个角度就改用两段法向的角平分线，外扩倍率封顶。 */
    const val TURN_ANGLE_DEG = 100f
    const val MITER_LIMIT = 2.5f

    /** 起点圆头用几段折线绕回来。 */
    const val START_CAP_SEGMENTS = 8

    /** 墨晕层：线宽与墨色不透明度倍数。 */
    const val HALO_WIDTH_DP = 1.6f
    const val HALO_ALPHA = 0.30f

    /**
     * 透明纸分离层：线宽写死为墨晕线宽加这个量，所以一定比墨晕宽，不会被墨晕盖掉；
     * 以及墨色不透明度倍数。
     */
    const val SEPARATION_EXTRA_DP = 2f
    const val SEPARATION_ALPHA = 0.45f
}

/**
 * 毛笔：一根笔画内部有粗细变化。起笔略顿，行笔按速度（手写笔再叠压力）提按，收笔出锋成尖，
 * 轮廓外再压一层低不透明度墨晕，边缘因此发软。
 *
 * 链路：去重 → 按弧长重采样 → 逐点速度（平滑）→ 提按系数（平滑）→ 起收笔包络 → 每点半宽
 * → 法向偏移出左右两串点 → 闭合成填充轮廓 → 分离层 / 墨晕层 / 实墨层。
 * 已完成笔迹的轮廓走 [StrokePathCache]，正在写的这一笔每帧重建。
 */
internal object BrushStrokeRenderer : StrokeStyleRenderer {

    override fun DrawScope.drawStrokes(
        strokes: List<List<StrokePoint>>,
        currentStroke: List<StrokePoint>,
        color: Color,
        penColor: Color,
        transparentPaper: Boolean,
        strokeAlphas: List<Float>?,
        params: StrokeStyleParams,
        cache: StrokePathCache?,
    ) {
        cache?.retainOnly(strokes)
        val metrics = BrushMetrics(this)
        val base = metrics.brushWidth(params.widthScale)
        // 手指与手写笔仍分开取色，留给以后单列笔色；现在调用点传进来的是同一个墨色。
        fun inkOf(stroke: List<StrokePoint>) = if (stroke.firstOrNull()?.pen == true) penColor else color
        fun draw(stroke: List<StrokePoint>, fade: Float, reusable: StrokePathCache?) {
            if (stroke.isEmpty()) return
            val source = inkOf(stroke)
            val ink = if (fade >= 1f) source else source.copy(alpha = source.alpha * fade)
            val dense = withoutDuplicates(stroke)
            if (dense.size <= 1) {
                drawBrushDot(dense.first(), ink, base)
                return
            }
            // 轮廓把笔宽烘焙在几何里，所以缓存键带上倍率：倍率变了，已完成的笔迹按新宽度重算。
            val cached = reusable?.pathFor(stroke, StrokeStyle.BRUSH, params.widthScale) {
                brushOutline(dense, metrics, base, params.widthScale)
            }
            val path = (cached ?: brushOutline(dense, metrics, base, params.widthScale)).path
            drawBrushLayers(path, ink, transparentPaper, metrics)
        }
        strokes.forEachIndexed { i, stroke -> draw(stroke, strokeAlphas?.getOrNull(i) ?: 1f, cache) }
        // 正在写的这一笔每帧都在长，路径不缓存。
        draw(currentStroke, 1f, null)
    }
}

/** 一帧里用到的 dp 长度先在这里换成像素，省得每个函数各自乘密度。 */
private class BrushMetrics(private val density: Density) {
    private fun dp(value: Float): Float = with(density) { value.dp.toPx() }

    val step = dp(BrushInk.RESAMPLE_STEP_DP)
    val entryMax = dp(BrushInk.ENTRY_MAX_DP)
    val exitMax = dp(BrushInk.EXIT_MAX_DP)
    val haloWidth = dp(BrushInk.HALO_WIDTH_DP)
    // 相加而不是分别取常量：分离层必须宽于墨晕，关系就写在算式里。
    val separationWidth = dp(BrushInk.HALO_WIDTH_DP + BrushInk.SEPARATION_EXTRA_DP)

    fun brushWidth(widthScale: Float): Float = dp(BrushInk.WIDTH_DP) * widthScale * BrushInk.WIDTH_GAIN
}

/** 去掉与前一点坐标完全相同的点；一笔全压在一起时只剩一个点。 */
private fun withoutDuplicates(points: List<StrokePoint>): List<StrokePoint> {
    if (points.size < 2) return points
    val out = ArrayList<StrokePoint>(points.size)
    out.add(points[0])
    for (i in 1 until points.size) {
        val point = points[i]
        val last = out[out.size - 1]
        if (point.x != last.x || point.y != last.y) out.add(point)
    }
    return out
}

/**
 * 按弧长等距重采样，时间与压感随弧长线性插值。
 * 首尾两点一定保留，末段不足一个间距时直接取终点，所以头尾不会缩。
 */
private fun resampleAlong(points: List<StrokePoint>, step: Float): List<StrokePoint> {
    if (points.size < 2 || step <= 0f) return points
    val count = points.size
    val along = FloatArray(count)
    for (i in 1 until count) along[i] = along[i - 1] + distance(points[i - 1], points[i])
    val total = along[count - 1]
    if (total <= 0f) return listOf(points.first())
    val steps = ceil(total / step).toInt().coerceAtLeast(1)
    val pen = points.first().pen
    val out = ArrayList<StrokePoint>(steps + 1)
    var segment = 0
    for (i in 0..steps) {
        val arc = (i * step).coerceAtMost(total)
        while (segment < count - 2 && along[segment + 1] < arc) segment++
        val a = points[segment]
        val b = points[segment + 1]
        val span = along[segment + 1] - along[segment]
        val f = if (span > 0f) ((arc - along[segment]) / span).coerceIn(0f, 1f) else 0f
        out.add(
            StrokePoint(
                x = a.x + (b.x - a.x) * f,
                y = a.y + (b.y - a.y) * f,
                timeMs = a.timeMs + ((b.timeMs - a.timeMs).toDouble() * f).roundToLong(),
                pen = pen,
                pressure = (a.pressure + (b.pressure - a.pressure) * f).coerceIn(0f, 1f),
            ),
        )
    }
    return out
}

/**
 * 逐点提按系数：慢写粗、快写细，手写笔再按压力取平均；速度与系数各做一次指数平滑。
 * 速度单位是 px/ms；时间差为 0 时沿用上一点速度，避免除零。
 */
private fun pressFactors(points: List<StrokePoint>): FloatArray {
    val count = points.size
    val pen = points.first().pen
    val speeds = FloatArray(count)
    for (i in 1 until count) {
        val dt = points[i].timeMs - points[i - 1].timeMs
        val raw = if (dt > 0) distance(points[i - 1], points[i]) / dt.toFloat() else speeds[i - 1]
        speeds[i] = speeds[i - 1] + BrushInk.SPEED_SMOOTH * (raw - speeds[i - 1])
    }
    val press = FloatArray(count)
    for (i in 0 until count) {
        val normalized = (speeds[i] / BrushInk.FINGER_SPEED_FULL).coerceIn(0f, 1f)
        val bySpeed = BrushInk.FINGER_SLOW - (BrushInk.FINGER_SLOW - BrushInk.FINGER_FAST) * normalized
        val raw = if (pen) {
            val byPressure = BrushInk.STYLUS_PRESSURE_BASE +
                BrushInk.STYLUS_PRESSURE_GAIN * points[i].pressure.coerceIn(0f, 1f)
            (bySpeed + byPressure) * 0.5f
        } else {
            bySpeed
        }
        press[i] = if (i == 0) raw else press[i - 1] + BrushInk.PRESS_SMOOTH * (raw - press[i - 1])
    }
    return press
}

/**
 * 每点半宽：基准宽 × 提按 × 起收笔包络 × 0.5，压到下限为止。
 * 起笔段从 0.72 爬到 1，收笔段从 1 落到 0.10，收笔因此自然出锋。
 */
private fun halfWidths(
    points: List<StrokePoint>,
    press: FloatArray,
    base: Float,
    entryMax: Float,
    exitMax: Float,
): FloatArray {
    val count = points.size
    val along = FloatArray(count)
    for (i in 1 until count) along[i] = along[i - 1] + distance(points[i - 1], points[i])
    val total = along[count - 1]
    val entry = (total * BrushInk.ENTRY_RATIO).coerceAtMost(entryMax)
    val exit = (total * BrushInk.EXIT_RATIO).coerceAtMost(exitMax)
    val exitFrom = total - exit
    val floor = base * BrushInk.MIN_HALF_WIDTH_RATIO
    val half = FloatArray(count)
    for (i in 0 until count) {
        var envelope = 1f
        if (entry > 0f && along[i] < entry) {
            envelope *= BrushInk.ENTRY_START + (1f - BrushInk.ENTRY_START) * (along[i] / entry)
        }
        if (exit > 0f && along[i] > exitFrom) {
            envelope *= 1f - (1f - BrushInk.EXIT_END) * ((along[i] - exitFrom) / exit)
        }
        half[i] = (base * press[i] * envelope * 0.5f).coerceAtLeast(floor)
    }
    return half
}

/**
 * 轮廓 Path：左侧偏移点正序、右侧偏移点逆序闭合成一圈，填充规则 NonZero。
 * 切线用中心差分，法向取切线左转 90 度；急转处改用前后两段法向的角平分线，并按 1/sin(半角) 外扩。
 * 起点补半个圆当圆头；终点半宽已被收笔包络压到下限，天然是尖的。
 */
private fun outlinePath(centers: Array<Offset>, half: FloatArray): Path {
    val count = centers.size
    val path = Path()
    if (count < 2) return path
    path.fillType = PathFillType.NonZero

    val dirs = Array(count - 1) { i -> unit(centers[i + 1] - centers[i]) }
    val straight = dirs.firstOrNull { it.getDistance() > 0f } ?: Offset(1f, 0f)
    for (i in dirs.indices) if (dirs[i].getDistance() <= 0f) dirs[i] = straight

    val normals = Array(count) { i ->
        val tangent = when (i) {
            0 -> dirs[0]
            count - 1 -> dirs[count - 2]
            else -> unit(centers[i + 1] - centers[i - 1]).let { if (it.getDistance() > 0f) it else dirs[i] }
        }
        leftNormal(tangent)
    }
    val miter = FloatArray(count) { 1f }
    val turnLimit = BrushInk.TURN_ANGLE_DEG * (PI.toFloat() / 180f)
    for (i in 1 until count - 1) {
        val before = dirs[i - 1]
        val after = dirs[i]
        val deviation = acos((before.x * after.x + before.y * after.y).coerceIn(-1f, 1f))
        if (deviation <= turnLimit) continue
        val bisector = leftNormal(before) + leftNormal(after)
        val length = bisector.getDistance()
        // 完全折返时角平分线退化，两侧点会重合，保留中心差分的法向即可。
        if (length <= 0f) continue
        val halfInterior = ((PI.toFloat() - deviation) * 0.5f).coerceAtLeast(0.01f)
        normals[i] = bisector / length
        miter[i] = (1f / sin(halfInterior)).coerceAtMost(BrushInk.MITER_LIMIT)
    }

    val start = centers[0]
    val normal0 = normals[0]
    val tangent0 = dirs[0]
    val half0 = half[0] * miter[0]
    // 从右侧起点绕过笔尖背面走到左侧起点，等价于在起点额外填一个半径等于起点半宽的圆。
    path.moveTo(start.x - normal0.x * half0, start.y - normal0.y * half0)
    for (k in 1..BrushInk.START_CAP_SEGMENTS) {
        val angle = PI.toFloat() * k / BrushInk.START_CAP_SEGMENTS
        path.lineTo(
            start.x - half0 * (normal0.x * cos(angle) + tangent0.x * sin(angle)),
            start.y - half0 * (normal0.y * cos(angle) + tangent0.y * sin(angle)),
        )
    }
    for (i in 1 until count) {
        val center = centers[i]
        val normal = normals[i]
        val offset = half[i] * miter[i]
        path.lineTo(center.x + normal.x * offset, center.y + normal.y * offset)
    }
    for (i in count - 1 downTo 0) {
        val center = centers[i]
        val normal = normals[i]
        val offset = half[i] * miter[i]
        path.lineTo(center.x - normal.x * offset, center.y - normal.y * offset)
    }
    path.close()
    return path
}

/**
 * 一笔毛笔的成品几何：轮廓、外框、样式记号，连同算它时用的 [widthScale]。整笔算一次，之后每帧只画。
 * 倍率记进条目，缓存才好判断改粗细之后这一笔要不要重算。
 */
private fun brushOutline(
    points: List<StrokePoint>,
    metrics: BrushMetrics,
    base: Float,
    widthScale: Float,
): CachedStrokePath {
    val dense = resampleAlong(points, metrics.step)
    val centers = Array(dense.size) { Offset(dense[it].x, dense[it].y) }
    val path = outlinePath(centers, halfWidths(dense, pressFactors(dense), base, metrics.entryMax, metrics.exitMax))
    return CachedStrokePath(path, path.getBounds(), StrokeStyle.BRUSH, widthScale)
}

/**
 * 三层，顺序固定：透明纸上的分离层、墨晕层、实墨层，都用该笔的淡出系数。
 * 分离层按墨色亮度取黑或白，与钢笔同一条判据。
 */
private fun DrawScope.drawBrushLayers(
    path: Path,
    ink: Color,
    transparentPaper: Boolean,
    metrics: BrushMetrics,
) {
    if (path.isEmpty) return
    if (transparentPaper) {
        val separation = if (ink.luminance() > .35f) Color.Black else Color.White
        drawPath(
            path,
            separation.copy(alpha = ink.alpha * BrushInk.SEPARATION_ALPHA),
            style = Stroke(metrics.separationWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
    // 轮廓外一圈低不透明度描边，边缘因此发软，像墨渗进纸里。
    drawPath(
        path,
        ink.copy(alpha = ink.alpha * BrushInk.HALO_ALPHA),
        style = Stroke(metrics.haloWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    // 实墨层：轮廓直接填充，填充规则是同一条路径上的 NonZero。
    drawPath(path, ink)
}

/** 单点笔迹：一个圆。手指恒取 1.0，手写笔按压力。 */
private fun DrawScope.drawBrushDot(point: StrokePoint, ink: Color, base: Float) {
    val press = if (point.pen) {
        BrushInk.STYLUS_PRESSURE_BASE + BrushInk.STYLUS_PRESSURE_GAIN * point.pressure.coerceIn(0f, 1f)
    } else {
        1f
    }
    drawCircle(ink, radius = base * 0.5f * press, center = Offset(point.x, point.y))
}

private fun distance(a: StrokePoint, b: StrokePoint): Float =
    hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()

/** 单位化；零长度留零向量，由调用方兜底。 */
private fun unit(vector: Offset): Offset {
    val length = vector.getDistance()
    return if (length > 0f) vector / length else Offset.Zero
}

/** 法向：切线左转 90 度。 */
private fun leftNormal(tangent: Offset) = Offset(-tangent.y, tangent.x)
