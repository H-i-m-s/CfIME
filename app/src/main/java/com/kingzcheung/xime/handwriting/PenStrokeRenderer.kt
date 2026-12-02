package com.kingzcheung.xime.handwriting

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * 钢笔：手指一笔固定粗细，叠渐变与外沿；手写笔按压感变粗细，实心不透明。
 * 每条笔迹的绘制参数与叠放顺序都在这里，与抽出样式之前逐字一致。
 */
internal object PenStrokeRenderer : StrokeStyleRenderer {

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
        val widthScale = params.widthScale
        val width = 3.5.dp.toPx() * widthScale
        val stylusBase = 2.8.dp.toPx() * widthScale
        // 手写笔的笔画单独取色，留给以后单列笔色；现在调用点传进来的是同一个墨色。
        fun inkOf(stroke: List<StrokePoint>) = if (stroke.firstOrNull()?.pen == true) penColor else color
        fun draw(stroke: List<StrokePoint>, fade: Float, reusable: StrokePathCache?) =
            if (stroke.firstOrNull()?.pen == true) drawSPenStroke(stroke, penColor, transparentPaper, fade, stylusBase)
            else drawPenStroke(stroke, inkOf(stroke).scaledAlpha(fade), width, transparentPaper, reusable, widthScale)
        strokes.forEachIndexed { i, stroke -> draw(stroke, strokeAlphas?.getOrNull(i) ?: 1f, cache) }
        // 正在写的这一笔每帧都在长，路径不缓存。
        draw(currentStroke, 1f, null)
    }
}

/** 只缩放不透明度，颜色本身不动；[scale] 为 1 时不构造新对象。 */
private fun Color.scaledAlpha(scale: Float): Color =
    if (scale >= 1f) this else copy(alpha = alpha * scale)

/** 压感宽度：轻触细、重压粗，与三星键盘的 S Pen 笔迹一致。 */
internal fun sPenWidthFactor(pressure: Float): Float = .45f + .85f * pressure.coerceIn(0f, 1f)

/** S Pen 笔迹：实心不透明，按压感逐段变粗细，不加渐变、外沿或内高光。 */
private fun DrawScope.drawSPenStroke(
    points: List<StrokePoint>,
    color: Color,
    transparentPaper: Boolean,
    fade: Float = 1f,
    base: Float,
) {
    if (points.isEmpty()) return
    val solid = color.copy(alpha = color.alpha * fade)
    if (points.size == 1) {
        drawCircle(solid, radius = base * sPenWidthFactor(points[0].pressure) / 2, center = Offset(points[0].x, points[0].y))
        return
    }
    val separation = if (solid.luminance() > .35f) Color.Black else Color.White
    for (pass in if (transparentPaper) 0..1 else 1..1) for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        val w = base * sPenWidthFactor((a.pressure + b.pressure) / 2)
        drawLine(if (pass == 0) separation.copy(alpha = .55f * fade) else solid, Offset(a.x, a.y), Offset(b.x, b.y),
            strokeWidth = if (pass == 0) w + 1.dp.toPx() else w, cap = StrokeCap.Round)
    }
}

/**
 * 一笔的平滑路径与它的外框。正在写的笔不走缓存，每帧就地算一次。
 * 几何本身与笔宽无关，[widthScale] 只跟着条目走，给缓存比对倍率用。
 */
private fun penPathOf(points: List<StrokePoint>, widthScale: Float): CachedStrokePath {
    val first = Offset(points.first().x, points.first().y)
    val path = Path().apply {
        moveTo(first.x, first.y)
        for (i in 1 until points.lastIndex) {
            val point = points[i]
            val next = points[i + 1]
            quadraticBezierTo(point.x, point.y, (point.x + next.x) / 2, (point.y + next.y) / 2)
        }
        lineTo(points.last().x, points.last().y)
    }
    // 外框只在这里取一次，渐变方向和肩部都拿它算。
    return CachedStrokePath(path, path.getBounds(), StrokeStyle.PEN, widthScale)
}

private fun DrawScope.drawPenStroke(
    points: List<StrokePoint>,
    color: Color,
    width: Float,
    transparentPaper: Boolean,
    cache: StrokePathCache?,
    widthScale: Float,
) {
    if (points.isEmpty()) return
    val first = Offset(points.first().x, points.first().y)
    if (points.size == 1) {
        drawCircle(color.copy(alpha = color.alpha * .72f), radius = width / 2, center = first)
        return
    }
    // 钢笔的路径不含笔宽，改倍率时跟着缓存键重算一次就行，多算这一下无害。
    val geometry = cache?.pathFor(points, StrokeStyle.PEN, widthScale) { penPathOf(it, widthScale) }
        ?: penPathOf(points, widthScale)
    val path = geometry.path
    val bounds = geometry.bounds
    // A bounding-box direction also works for closed loops where start == end.
    val start = bounds.topLeft
    val end = bounds.bottomRight.let { if ((it - start).getDistance() < 1f) start + Offset(1f, 1f) else it }
    if (transparentPaper) {
        // Only unknown host/image backgrounds get a narrow translucent separation layer.
        // Solid keyboard paper has no rim, black outline, highlight or glow.
        val separation = if (color.luminance() > .35f) Color.Black else Color.White
        drawPath(path, separation.copy(alpha = color.alpha * .55f),
            style = Stroke(width + 1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    // A low-alpha shoulder gives the edge a soft transition without a hard contour.
    // Compose Canvas uses anti-aliased Paint; render at the device density, never into a tiny bitmap.
    drawPath(path, color.copy(alpha = color.alpha * .14f),
        style = Stroke(width + 1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    val brush = Brush.linearGradient(
        0f to color.copy(alpha = color.alpha * .55f),
        .22f to color.copy(alpha = color.alpha * .92f),
        .72f to color.copy(alpha = color.alpha * .96f),
        1f to color.copy(alpha = color.alpha * .65f),
        start = start, end = end,
    )
    drawPath(path, brush, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    // A restrained inner tint separates the pen face from its shoulder, without a white rim.
    val center = lerp(color, Color.White, .16f)
    drawPath(path, center.copy(alpha = color.alpha * .16f),
        style = Stroke(width * .38f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
