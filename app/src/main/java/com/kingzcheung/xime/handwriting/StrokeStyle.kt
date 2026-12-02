package com.kingzcheung.xime.handwriting

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/** 笔迹样式。一条样式一套画法；后续的毛笔在这里加项，由 [renderer] 分发。 */
enum class StrokeStyle {
    PEN,
    BRUSH,
}

/** 样式参数。[widthScale] 是整体粗细倍率，1.0 就是原来的粗细。 */
data class StrokeStyleParams(
    val widthScale: Float = 1f,
)

/**
 * 笔迹样式渲染器。手指与手写笔两条分支都留在实现里，入口只认这个接口。
 * [cache] 只给已完成笔迹用：同一笔的对象没换就复用它的路径；正在写的笔每帧重建。
 */
interface StrokeStyleRenderer {
    fun DrawScope.drawStrokes(
        strokes: List<List<StrokePoint>>,
        currentStroke: List<StrokePoint>,
        color: Color,
        penColor: Color,
        transparentPaper: Boolean,
        strokeAlphas: List<Float>?,
        params: StrokeStyleParams,
        cache: StrokePathCache?,
    )
}

internal fun StrokeStyle.renderer(): StrokeStyleRenderer = when (this) {
    StrokeStyle.PEN -> PenStrokeRenderer
    StrokeStyle.BRUSH -> BrushStrokeRenderer
}
