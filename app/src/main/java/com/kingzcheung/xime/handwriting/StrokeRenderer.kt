package com.kingzcheung.xime.handwriting

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** A pen, not a variable-radius marker. Width is density independent and bounded on tablets. */
fun DrawScope.renderStrokes(
    strokes: List<List<StrokePoint>>,
    currentStroke: List<StrokePoint>,
    color: Color,
    transparentPaper: Boolean = false,
    penColor: Color = color,
    /** 与 [strokes] 下标对齐的不透明度；null 表示全部 1。正在写的 [currentStroke] 始终是 1。 */
    strokeAlphas: List<Float>? = null,
) {
    val width = 3.5.dp.toPx()
    // 手写笔的笔画用 S Pen 蓝色，手指书写保持主题墨色。
    fun inkOf(stroke: List<StrokePoint>) = if (stroke.firstOrNull()?.pen == true) penColor else color
    fun draw(stroke: List<StrokePoint>, fade: Float) =
        if (stroke.firstOrNull()?.pen == true) drawSPenStroke(stroke, penColor, transparentPaper, fade)
        else drawPenStroke(stroke, inkOf(stroke).scaledAlpha(fade), width, transparentPaper)
    strokes.forEachIndexed { i, stroke -> draw(stroke, strokeAlphas?.getOrNull(i) ?: 1f) }
    draw(currentStroke, 1f)
}

/** 笔迹淡出：抬手时整片先掉 [INK_FADE_STEP]（讯飞抬手那一下），之后每帧按 [INK_FADE_MS] 匀速走，到 [INK_FADE_FLOOR] 停。 */
internal const val INK_FADE_STEP = 0.19f
internal const val INK_FADE_MS = 1050f
internal const val INK_FADE_FLOOR = 0.25f

/**
 * 笔迹淡出：停笔后所有笔迹按同一速率变淡，落笔时进度冻结。
 * [born] 是这一笔落笔时的进度，所以新笔总是满浓度，老笔保持它当时的浓度。
 */
internal fun inkFadeAlpha(progress: Float, born: Float, minAlpha: Float = 0.25f): Float =
    (1f - (progress - born)).coerceIn(minAlpha, 1f)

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
) {
    if (points.isEmpty()) return
    val base = 2.8.dp.toPx()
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

private fun DrawScope.drawPenStroke(points: List<StrokePoint>, color: Color, width: Float, transparentPaper: Boolean) {
    if (points.isEmpty()) return
    val first = Offset(points.first().x, points.first().y)
    if (points.size == 1) {
        drawCircle(color.copy(alpha = color.alpha * .72f), radius = width / 2, center = first)
        return
    }
    val path = Path().apply {
        moveTo(first.x, first.y)
        for (i in 1 until points.lastIndex) {
            val point = points[i]
            val next = points[i + 1]
            quadraticBezierTo(point.x, point.y, (point.x + next.x) / 2, (point.y + next.y) / 2)
        }
        lineTo(points.last().x, points.last().y)
    }
    val bounds = path.getBounds()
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
    val center = androidx.compose.ui.graphics.lerp(color, Color.White, .16f)
    drawPath(path, center.copy(alpha = color.alpha * .16f),
        style = Stroke(width * .38f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
