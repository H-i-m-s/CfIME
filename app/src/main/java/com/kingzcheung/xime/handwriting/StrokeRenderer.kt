package com.kingzcheung.xime.handwriting

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * 笔迹入口：按 [style] 挑渲染器，其余参数原样转交。
 * [cache] 是已完成笔迹的路径缓存，得由调用方在 composition 里 remember 持有；[DrawScope] 里 remember 不了。
 */
fun DrawScope.renderStrokes(
    strokes: List<List<StrokePoint>>,
    currentStroke: List<StrokePoint>,
    color: Color,
    transparentPaper: Boolean = false,
    penColor: Color = color,
    /** 与 [strokes] 下标对齐的不透明度；null 表示全部 1。正在写的 [currentStroke] 始终是 1。 */
    strokeAlphas: List<Float>? = null,
    cache: StrokePathCache? = null,
    style: StrokeStyle = StrokeStyle.PEN,
    params: StrokeStyleParams = StrokeStyleParams(),
) {
    // 接口方法是挂在 DrawScope 上的成员扩展：样式提供派发方，画布提供扩展方。
    val scope = this
    with(style.renderer()) {
        scope.drawStrokes(strokes, currentStroke, color, penColor, transparentPaper, strokeAlphas, params, cache)
    }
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
