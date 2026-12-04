package com.kingzcheung.xime.ui.menubar

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/** Stable item identity and viewport coordinates keep a dragged card under the finger.
 * The list moves intervening items, rather than exchanging two card contents. */
@Stable
internal class DragOrderState(val list: LazyListState, initial: List<String>, val save: (List<String>) -> Unit) {
    var order by mutableStateOf(initial)
    var dragging by mutableStateOf<String?>(null)
        private set
    private var original = initial
    private var hasMoved = false
    private var top by mutableFloatStateOf(0f)
    private var grabOffset = 0f
    val translation: Float get() = top - (list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == dragging }?.offset?.toFloat() ?: top)

    fun start(id: String, localY: Float? = null) {
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        original = order; hasMoved = false; dragging = id; top = item.offset.toFloat(); grabOffset = localY ?: item.size / 2f
    }
    fun drag(delta: Float) { hasMoved = hasMoved || delta != 0f; top += delta; moveAcrossCards() }

    /** 换位判定用的锚点：手指在列表里的位置，夹到可视区内。
     * 手指越过上下边界后锚点停在边界上，还能命中首尾那一行，换位不会因为手指出界而中断。
     * edgeSpeed 用的是未夹紧的真实位置，滚动曲线不受影响。 */
    private fun anchorY(): Float {
        val info = list.layoutInfo
        return (top + grabOffset).coerceIn(info.viewportStartOffset.toFloat(), info.viewportEndOffset.toFloat())
    }

    private fun moveAcrossCards() {
        val id = dragging ?: return
        val from = order.indexOf(id)
        if (from < 0) return
        val rows = list.layoutInfo.visibleItemsInfo.filter { it.key != id && it.key in order }
        if (rows.isEmpty()) return
        val anchor = anchorY()
        // 锚点压在哪一行，就一帧把被拖行整段搬到那一行的位置，不逐格推进，手指走得快也不掉队。
        // 锚点落在被拖行自己留下的空档里时，退到离它最近的一行。
        val hit = rows.firstOrNull { anchor >= it.offset && anchor <= it.offset + it.size }
            ?: rows.minByOrNull { if (anchor < it.offset) it.offset - anchor else anchor - it.offset - it.size }
            ?: return
        val to = order.indexOf(hit.key)
        if (to < 0 || to == from) return
        // 越过目标行中线才换，免得在两家交界处来回抖。
        val middle = hit.offset + hit.size / 2f
        val crossed = if (to > from) anchor >= middle else anchor <= middle
        // 被拖行自己的槽一旦离开可视区就会被回收，指针手势随之作废、顺序被打回原样。
        // 到这一步不再等中线，先把它挪回可见区。
        if (!crossed && heldSlotVisible()) return
        order = order.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** 被拖行此刻的槽位是否还和可视区相交。读的是实时布局：槽位已不在列表里，说明它被滚出了视口。 */
    private fun heldSlotVisible(): Boolean {
        val id = dragging ?: return true
        val info = list.layoutInfo
        val slot = info.visibleItemsInfo.firstOrNull { it.key == id } ?: return false
        return slot.offset < info.viewportEndOffset && slot.offset + slot.size > info.viewportStartOffset
    }
    fun edgeSpeed(edge: Float): Float {
        if (dragging == null || !hasMoved) return 0f
        val info = list.layoutInfo
        val pointer = top + grabOffset
        return when {
            pointer < info.viewportStartOffset + edge && canScrollToward(first = true) ->
                -((info.viewportStartOffset + edge - pointer) / edge).coerceIn(0f, 1f)
            pointer > info.viewportEndOffset - edge && canScrollToward(first = false) ->
                ((pointer - info.viewportEndOffset + edge) / edge).coerceIn(0f, 1f)
            else -> 0f
        }
    }
    /** Edge scrolling stops once the end of the sortable cards is on screen. Scrolling on into the
     * rows after them (e.g. the disabled schemes) pushed the held card's slot off screen; the list then
     * disposed it, the gesture was cancelled and the card jumped back (user 11-02). */
    private fun canScrollToward(first: Boolean): Boolean {
        val key = (if (first) order.firstOrNull() else order.lastOrNull()) ?: return false
        val info = list.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return true
        return if (first) item.offset < info.viewportStartOffset
            else item.offset + item.size > info.viewportEndOffset
    }
    suspend fun scroll(pixels: Float) { list.scrollBy(pixels); moveAcrossCards() }
    fun finish() { if (dragging == null) return; dragging = null; if (order != original) save(order) }
    fun cancel() { if (dragging == null) return; dragging = null; order = original }
}

@Composable
internal fun rememberDragOrder(ids: List<String>, onSave: (List<String>) -> Unit): DragOrderState {
    val list = rememberLazyListState()
    val save by rememberUpdatedState(onSave)
    val state = remember(list) { DragOrderState(list, ids) { save(it) } }
    LaunchedEffect(ids) {
        if (state.dragging != null && ids.toSet() != state.order.toSet()) state.cancel()
        if (state.dragging == null) state.order = ids
    }
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    val speed = with(LocalDensity.current) { 600.dp.toPx() }
    LaunchedEffect(state.dragging, edge) {
        if (state.dragging == null) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (state.dragging != null) {
            val now = withFrameNanos { it }
            val seconds = ((now - previous) / 1e9f).coerceAtMost(.05f)
            previous = now
            val direction = state.edgeSpeed(edge)
            if (direction != 0f) state.scroll(direction * speed * seconds)
        }
    }
    return state
}

@Composable
internal fun LazyItemScope.dragOrderItem(state: DragOrderState, id: String, enabled: Boolean = true): Modifier {
    val active = state.dragging == id
    val offset by animateFloatAsState(if (active) state.translation else 0f,
        animationSpec = if (active) snap() else spring(), label = "cardDrop")
    // 拖着的卡片在绘制时现算位移：换位那一帧卡片已排到新位置，组合时算的位移还是旧位置的，
    // 会差一张卡片高，看着一闪一抽（#130）。松手后照旧用 offset 弹回。
    return Modifier.animateItem(placementSpec = if (active) null else spring())
        .zIndex(if (active) 1f else 0f)
        .graphicsLayer {
            translationY = if (state.dragging == id) state.translation else offset
            shadowElevation = if (active) 8.dp.toPx() else 0f
        }
        .then(if (enabled) Modifier.reorderOnLongPress(
            onStart = { state.start(id, it.y) }, onDrag = state::drag,
            onEnd = { if (state.dragging == id) state.finish() },
            onCancel = { if (state.dragging == id) state.cancel() }) else Modifier)
}
