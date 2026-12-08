package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.handwriting.HandwritingRegion
import com.kingzcheung.xime.handwriting.KeyboardHandwritingTracker
import com.kingzcheung.xime.handwriting.KeyboardHandwritingTracker.Decision

/** 一笔至少走这么远才算笔画：比这短的多数是点按时的抖动，判出来的方向全是噪声。 */
private val MIN_STROKE_PATH = 16.dp

/**
 * 笔画输入手势在键盘层要量的两样东西，都是布局回调里写、手势协程里读，不引发重组：
 * - [coordinates] 手势节点自己的坐标：手指位置靠它换算成键盘根坐标画墨迹，也靠它换算回字母区的坐标系。
 * - [width] / [height] 同一块区域的宽高：九键没有手写那套区域数据，按比例划区要靠它。
 */
internal class KeyboardStrokeGeometry {
    var coordinates: LayoutCoordinates? = null
    var width = 0f
    var height = 0f
}

/**
 * 删除键这一按下的笔画删除状态。
 *
 * 笔画删光以后，同一次按下（含长按连删、横滑连删）不再接着删编码：再按下去删的是打着拼音的字，
 * 而用户这一下明明只是在收尾笔画。抬手后下一次按下才恢复删编码。
 */
internal class StrokeDeletePress {
    var spent = false
}

/**
 * 整块键盘上的笔画输入：有候选时在按键区画一笔，按这一笔的起笔笔形（横竖撇点折）把重码候选筛掉。
 *
 * 骨架跟键盘手写那份（KeyboardHandwriting.kt）一样：Initial 阶段观察、不消费、只跟按下那一根手指，
 * 判定成立（[KeyboardHandwritingTracker] 返回 Claim）才 consume，之后整批事件归自己。
 *
 * 两处不同：
 * - 每一笔抬手就算完（调 [KeyboardHandwritingTracker.endSession]），下一笔重新从起笔判起。
 *   不这么做的话第二笔会当成会话里的下一笔直接接管，连往上滑都不让。
 * - 判定用另一套参数（接管距离 12dp，写笔画不需要手写那么长），另外额外一道门槛：路径不到 [MIN_STROKE_PATH]
 *   的不算一笔，免得点按时手指一抖就在候选栏上多出一个笔形。
 *
 * 没判定成立之前一个事件都不消费：键照常按下高亮，下滑符号照常跟着手指预览。屏幕上也不画墨迹，
 * 判定成立才把这一笔从起笔处整段补画出来。
 *
 * @param enabled 关掉时整个 modifier 直接返回，不装 pointerInput。
 * @param tracker 判定核心，和键盘手写那个同一个类、不同实例。
 * @param geometry 手势节点的坐标与尺寸，由本 modifier 自己的布局回调写。
 * @param onInkPoint 新增一个墨迹点（键盘根坐标）；null 表示擦掉这一笔。复用空格起笔那份笔迹列表。
 * @param onStroke 一笔画完交出判定的笔形。
 */
internal fun Modifier.keyboardStrokeInput(
    enabled: Boolean,
    tracker: KeyboardHandwritingTracker,
    geometry: KeyboardStrokeGeometry,
    onInkPoint: (Offset?) -> Unit,
    onStroke: (Char) -> Unit,
): Modifier {
    if (!enabled) return this
    return this
        .onGloballyPositioned {
            geometry.coordinates = it
            geometry.width = it.size.width.toFloat()
            geometry.height = it.size.height.toFloat()
        }
        .pointerInput(tracker, geometry) {
            val minPathPx = MIN_STROKE_PATH.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val id = down.id
                // 从按下起攒点：判定成立时要用整段轨迹补画墨迹，也要按整段路程判笔形。
                val points = ArrayList<Offset>(64)
                points += down.position
                var claimed = false
                var settled = false

                fun ink(point: Offset) {
                    val node = geometry.coordinates?.takeIf { it.isAttached } ?: return
                    onInkPoint(node.localToRoot(point))
                }

                // 接管：把按下以来攒的点整段补画出来，屏幕上的这一笔从起笔处就连着。
                fun startInk() {
                    onInkPoint(null)
                    points.forEach { ink(it) }
                }

                fun pathLength(): Float {
                    var path = 0f
                    for (index in 1 until points.size) path += (points[index] - points[index - 1]).getDistance()
                    return path
                }

                tracker.down(down.position.x, down.position.y, down.uptimeMillis)
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        // 只认按下时记住的那根手指。
                        val change = event.changes.firstOrNull { it.id == id } ?: continue
                        // 一帧里的中间点各自带时刻：合成一个点会把速度和方向抹平，判定阈值也会失真。
                        val batch = ArrayList<Pair<Offset, Long>>(change.historical.size + 1)
                        change.historical.forEach { batch += it.position to it.uptimeMillis }
                        batch += change.position to change.uptimeMillis
                        for ((position, uptime) in batch) {
                            points += position
                            if (claimed) {
                                ink(position)
                            } else if (tracker.move(position.x, position.y, uptime) == Decision.Claim) {
                                claimed = true
                                startInk()
                            }
                        }
                        // 判定成立就遮断按键层：这一下已经算画笔画，不该再出字或出符号。
                        if (claimed) change.consume()
                        if (change.pressed) continue
                        // 抬手：这一笔到此为止。路径太短的当点按时的抖动，不算一笔。
                        var ch: Char? = null
                        if (claimed) {
                            if (pathLength() >= minPathPx) ch = classifyCandidateStroke(points, density)
                            onInkPoint(null)
                        }
                        // 一笔一判：不结束会话的话，第二笔会被当成同一会话里的下一笔直接接管。
                        tracker.endSession()
                        settled = true
                        if (ch != null) onStroke(ch)
                        break
                    }
                } finally {
                    // 事件流被系统截断（输入法窗口失焦之类）：墨迹和判定状态都不留在键盘上。
                    if (!settled && claimed) onInkPoint(null)
                    tracker.endSession()
                    points.clear()
                }
            }
        }
}

/**
 * 26 键的起手区域：沿用键盘手写那套判定（删除键、功能键、控制行都不起笔，空格和标点算字母区）。
 *
 * 那套区域表是相对键盘本体节点量的，而这个手势挂在键盘外沿那一层，中间差着左右留白和上下留白，
 * 所以先把手指位置换算到本体节点，再交给它判。
 */
internal fun keyboardStrokeRegionAt(
    areas: KeyboardHandwritingAreas,
    geometry: KeyboardStrokeGeometry,
    x: Float,
    y: Float,
): HandwritingRegion {
    val body = areas.keyboard?.takeIf { it.isAttached }
    val node = geometry.coordinates?.takeIf { it.isAttached }
    if (body != null && node != null && body != node) {
        // 经由根坐标中转：两层之间隔着一圈留白，两个方向（上去、再下来）都是明确的。
        val local = body.localPositionOf(node, Offset(x, y))
        return keyboardHandwritingRegionAt(areas, local.x, local.y)
    }
    return keyboardHandwritingRegionAt(areas, x, y)
}

/**
 * 九键的起手区域：按比例划。横向前 18%、横向后 22%、纵向底 24% 之外的都归按键自己
 * （左栏符号与 !@#、右栏删除/重输/回车、底排 123/空格/语言），只有中间那块字母区能起笔。
 * 右栏最上面那格是删除键，落在那里一律算删除键，和 26 键一样永不接管。
 */
internal fun nineKeyStrokeRegionAt(width: Float, height: Float, x: Float, y: Float): HandwritingRegion {
    if (width <= 0f || height <= 0f) return HandwritingRegion.LETTER
    val fx = x / width
    val fy = y / height
    if (fx in 0.18f..0.78f && fy <= 0.76f) return HandwritingRegion.LETTER
    return if (fx > 0.78f && fy < 0.34f) HandwritingRegion.DELETE_KEY else HandwritingRegion.FUNCTION_KEY
}

/**
 * 删除键按住后横滑的那一段：按拖动量一次退几步，每步问一次 [backspace]，它说「不归我」就停。
 * 笔画那一层删的是笔画，手写那一层删的是没确认的字。
 *
 * 两边都是「删掉就要不回来」，所以只认往回删（正数那一侧），往右拖不能反过来补回去。拖动量往回缩时
 * 已经删掉的个数不回退，和「删除拖拽会话」本来是绝对距离这一套不同——那边删的是字，能放回去。
 */
internal fun steppedDeleteDrag(backspace: () -> Boolean): DeleteDragSession {
    var deleted = 0
    return DeleteDragSession(move = { signed ->
        while (signed > deleted && backspace()) deleted++
    }, finish = {})
}
