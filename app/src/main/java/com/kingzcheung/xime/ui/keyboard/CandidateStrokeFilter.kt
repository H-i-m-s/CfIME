package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * 候选笔画筛选的纯逻辑：打完拼音后用笔画把重码筛掉（哪个字起头是这几笔）。
 * 手势和界面在别处；这里只有码表、匹配、一笔轨迹的判定和笔形显示。
 */
internal class CandidateStrokeTable(private val codes: Map<String, List<String>>) {

    /**
     * 候选首字有没有以 [prefix] 这几笔起头；[prefix] 为空表示还没画，全都算匹配。
     * 多字候选只比首字：后面的字用户还没画，比了会把词全筛掉。
     */
    fun matches(text: String, prefix: String): Boolean {
        if (prefix.isEmpty()) return true
        if (text.isEmpty()) return false
        // 按码点取：扩展 B 以后的字是代理对，按 char 截会截成半个字符。
        val first = text.substring(0, Character.charCount(text.codePointAt(0)))
        val spellings = codes[first] ?: return false
        return spellings.any { code ->
            code.length >= prefix.length && prefix.indices.all { i ->
                val drawn = prefix[i]
                val written = code[i]
                written == drawn || drawn == 'N' && (written == 'n' || written == 'p')
            }
        }
    }

    companion object {
        /** 这份码表由 app/build-logic/tasks-stroke.gradle.kts 生成，随构建产物进 assets。 */
        private const val ASSET = "rime_chinese/stroke.dict.yaml"

        /** 四万多行，键盘每次重组都读一遍太浪费；读成功就常驻，读失败不记，下次还有机会。 */
        @Volatile private var cached: CandidateStrokeTable? = null

        /** 读不到（asset 缺、格式变了）返回 null，上层当作没有筛选，键盘照常能用。 */
        fun load(context: Context): CandidateStrokeTable? {
            cached?.let { return it }
            val parsed = runCatching {
                context.assets.open(ASSET).bufferedReader().useLines { parse(it) }
            }.getOrNull() ?: return null
            cached = parsed
            return cached
        }

        /**
         * 码表分三段：台湾标准笔顺（CNS11643）、「以下詞條繼承自原碼表…兼容大陸規範字形」、人手增加和超级笔画。
         * 一个字在大陆那段有笔顺时只用大陆的：草字头台湾写 丨一一丨（4 笔），大陆规范是 一丨丨，
         * 以前两种都算，点 丨 也出 薯蔬著菽（12-06 平板）。大陆那段没有这个字（两边一样，已去重）时照旧全用。
         */
        internal fun parse(lines: Sequence<String>): CandidateStrokeTable {
            val rows = HashMap<String, MutableList<String>>(1 shl 13)
            val mainland = HashMap<String, MutableList<String>>()
            var section = 0
            lines.forEach { line ->
                if (line.startsWith("#")) {
                    if ("繼承自原碼表" in line || "继承自原码表" in line) section = 1
                    else if ("人手增加" in line) section = 2
                    return@forEach
                }
                val text = line.substringBefore('\t')
                val code = line.substringAfter('\t', "").substringBefore('\t')
                // 只认五笔画编码，别的键位混进来会让匹配凭空多出候选。
                if (text.isEmpty() || code.isEmpty() || code.any { it !in "hspnz" }) return@forEach
                rows.getOrPut(text) { mutableListOf() }.add(code)
                if (section == 1) mainland.getOrPut(text) { mutableListOf() }.add(code)
            }
            rows.putAll(mainland)
            return CandidateStrokeTable(rows)
        }
    }
}

@Composable
internal fun rememberCandidateStrokeTable(): CandidateStrokeTable? {
    val context = LocalContext.current.applicationContext
    val table by produceState<CandidateStrokeTable?>(null, context) {
        value = withContext(Dispatchers.IO) { CandidateStrokeTable.load(context) }
    }
    return table
}

/**
 * 一笔轨迹算哪种笔画；判不出来返回 null。
 * [density] 用来把长度阈值跟着屏幕密度缩放，同一段手势在不同密度的机器上判成同一种。
 */
internal fun classifyCandidateStroke(points: List<Offset>, density: Float = 1f): Char? {
    if (points.size < 2) return null
    val start = points.first()
    val end = points.last()
    val dx = end.x - start.x
    val dy = end.y - start.y
    var path = 0f
    for (i in 1 until points.size) path += (points[i] - points[i - 1]).getDistance()
    // 手指几乎没动，方向全是噪声。
    if (path < 4f * density) return null
    val straight = (end - start).getDistance()
    // 走的路比首尾直线长出一大截才算拐弯，手抖的弯度不算折。
    if (path > straight * 1.35f && path - straight > 6f * density) return 'z'
    // 点常常又短又斜，只看倾角会把它判成竖或撇：短笔放宽倾角，拖长了（其实是竖）收紧。
    // 左下的短点记成 N：它也可能是撇的头，筛候选时两种都算。
    val minimumDotLean = if (path <= 32f * density) 0.15f else 0.25f
    if (path <= 64f * density && dy > 0f && abs(dy) >= abs(dx) * 0.4f && abs(dx) >= abs(dy) * minimumDotLean)
        return if (dx < 0f) 'N' else 'n'
    if (abs(dx) > abs(dy) * 1.6f) return 'h'
    if (abs(dy) > abs(dx) * 2.2f) return 's'
    // 剩下的都是斜笔：往左下是撇，往右下是点（捺）。
    return if (dx < 0f) 'p' else 'n'
}

/**
 * 在候选区上画一笔：按下后跟手拖动，抬手时把这一笔判成笔画回调出去；画的过程中另外报「正在画」和墨迹位置
 * （[onDrawing]、[onInk]，候选区据此让开滚动、画笔画提示）。[enabled] 为假时原样返回，不接管触摸。
 */
internal fun Modifier.candidateStrokeGesture(
    enabled: Boolean,
    onStroke: (Char) -> Unit,
    onDrawing: (Boolean) -> Unit = {},
    onInk: (Offset?) -> Unit = {},
): Modifier = if (!enabled) this else composed {
    val current = rememberUpdatedState(onStroke)
    val drawing = rememberUpdatedState(onDrawing)
    val ink = rememberUpdatedState(onInk)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Modifier.onGloballyPositioned { coordinates = it }.pointerInput(Unit) {
        val points = ArrayList<Offset>()
        fun append(point: Offset) {
            points.add(point)
            coordinates?.takeIf { it.isAttached }?.localToRoot(point)?.let { ink.value(it) }
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                ?: return@awaitEachGesture
            drawing.value(true)
            points.clear(); ink.value(null)
            append(down.position)
            append(start.position)
            try {
                val finished = drag(start.id) { change ->
                    change.historical.forEach { append(it.position) }
                    append(change.position)
                    change.consume()
                }
                if (finished) classifyCandidateStroke(points, density)?.let { current.value(it) }
            } finally {
                drawing.value(false); points.clear(); ink.value(null)
            }
        }
    }
}

/** 编码串转成候选栏上显示的笔形；N 是模糊读法，按点显示。 */
internal fun candidateStrokeLabel(code: String): String = code.map {
    when (it) {
        'h' -> '一'
        's' -> '丨'
        'p' -> '丿'
        'n', 'N' -> '丶'
        else -> '乛'
    }
}.joinToString("")

/**
 * 键盘滑动 › 笔画辅助（12-08）：打拼音时直接在键区上划一笔（横竖撇点折）筛当前候选字。
 * 在 Initial 阶段监听，移动超过 `max(touchSlop*2, 20dp)` 且按下未停顿过久才接管消费；
 * 普通点按打字、长按出角标、底排空格/Ctrl 按住不拦截。
 */
internal fun Modifier.keyboardStrokeAssistGesture(
    enabled: Boolean,
    onStroke: (Char) -> Unit,
    onDrawing: (Boolean) -> Unit = {},
    onInk: (Offset?) -> Unit = {},
): Modifier = if (!enabled) this else composed {
    val current = rememberUpdatedState(onStroke)
    val drawing = rememberUpdatedState(onDrawing)
    val ink = rememberUpdatedState(onInk)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Modifier.onGloballyPositioned { coordinates = it }.pointerInput(Unit) {
        val points = ArrayList<Offset>()
        fun append(point: Offset) {
            points.add(point)
            coordinates?.takeIf { it.isAttached }?.localToRoot(point)?.let { ink.value(it) }
        }
        awaitEachGesture {
            val first = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val down = first.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
            val boxHeight = size.height.toFloat()
            val boxWidth = size.width.toFloat()
            // 避开底排空格/Ctrl 起笔与右侧删除键区域起笔，避免抢走删除键上下滑清空和底排按住手势。
            if (boxHeight > 0f && down.position.y >= boxHeight * 0.78f) return@awaitEachGesture
            if (boxWidth > 0f && down.position.x >= boxWidth * 0.84f && down.position.y >= boxHeight * 0.48f) return@awaitEachGesture
            val downId = down.id
            val downPos = down.position
            val downUptime = down.uptimeMillis
            val claimPx = maxOf(viewConfiguration.touchSlop * 2f, 20f * density)
            var claimed = false
            points.clear()
            try {
                while (true) {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } > 1 && !claimed) return@awaitEachGesture
                    val change = event.changes.firstOrNull { it.id == downId } ?: break
                    if (!change.pressed) {
                        if (claimed) {
                            change.consume()
                            classifyCandidateStroke(points, density)?.let { current.value(it) }
                        }
                        break
                    }
                    val dist = (change.position - downPos).getDistance()
                    if (!claimed) {
                        if (change.uptimeMillis - downUptime > 180L && dist < claimPx) return@awaitEachGesture
                        if (dist >= claimPx) {
                            claimed = true
                            drawing.value(true)
                            ink.value(null)
                            append(downPos)
                        }
                    }
                    if (claimed) {
                        change.historical.forEach { append(it.position) }
                        append(change.position)
                        change.consume()
                    }
                }
            } finally {
                if (claimed) drawing.value(false)
                points.clear()
                ink.value(null)
            }
        }
    }
}
