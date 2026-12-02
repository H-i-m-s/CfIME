package com.kingzcheung.xime.handwriting

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import java.util.IdentityHashMap

/** 一笔算好的几何：路径连同它的外框。渐变方向、外沿宽度都靠外框，一并存下来免得每帧重算。 */
internal class CachedStrokePath(
    val path: Path,
    val bounds: Rect,
    val style: StrokeStyle,
)

/**
 * 已完成笔迹的路径缓存，按笔画对象的引用记账。
 *
 * 会话里每次改动只新建外层列表，没动的笔保留原来的点列表对象，所以按引用比对就能判断
 * 这一笔要不要重算：引用没变就复用，换了对象（新笔、撤回后重建的列表、擦除后剩下的笔）就重算。
 * [retainOnly] 每次绘制按当前还在的笔裁一遍，旧的路径不会留下来串画。
 *
 * 在 composition 之外无法 remember，所以由调用方创建并传进渲染入口。
 */
class StrokePathCache {
    private val entries = IdentityHashMap<List<StrokePoint>, CachedStrokePath>()
    private var lastStrokes: List<List<StrokePoint>>? = null

    internal fun pathFor(
        stroke: List<StrokePoint>,
        style: StrokeStyle,
        build: (List<StrokePoint>) -> CachedStrokePath,
    ): CachedStrokePath {
        val cached = entries[stroke]
        if (cached != null && cached.style == style) return cached
        return build(stroke).also { entries[stroke] = it }
    }

    /** 只留下这一轮还在的笔；清空、撤回、擦除之后旧路径一并丢掉。 */
    internal fun retainOnly(strokes: List<List<StrokePoint>>) {
        if (lastStrokes === strokes) return
        lastStrokes = strokes
        val iterator = entries.keys.iterator()
        while (iterator.hasNext()) {
            val key = iterator.next()
            if (!strokes.any { it === key }) iterator.remove()
        }
    }
}
