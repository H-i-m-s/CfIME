package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.handwriting.INK_FADE_FLOOR
import com.kingzcheung.xime.handwriting.INK_FADE_MS
import com.kingzcheung.xime.handwriting.INK_FADE_STEP
import com.kingzcheung.xime.handwriting.KeyboardHandwritingTracker
import com.kingzcheung.xime.handwriting.KeyboardHandwritingTracker.Decision
import com.kingzcheung.xime.handwriting.StrokePoint
import com.kingzcheung.xime.handwriting.inkFadeAlpha
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 从 down 起最多寄放这么多点；超出丢最旧的。慢手写字很多，但首笔接管只需要一小段起笔。 */
private const val MAX_CACHED_POINTS = 512

/** 字母区首笔被判成上下滑候选后等这么久，没有下一笔就发符号。 */
private const val KEYBOARD_HANDWRITING_SWIPE_HOLD_MS = 120L

/** 笔迹线宽（固定值，落在 4.dp 到 6.dp 之间），只按密度换算，不随手速变化。 */
private val KEYBOARD_INK_WIDTH = 5.dp

/** 待定判定的计时任务。待定那一笔不画出来（输符号时不能先闪一道笔迹），所以这里只留任务句柄。 */
internal class KeyboardHandwritingPending {
    /** 等 120ms 的那个任务；外部（换输入框、开始拼音）要能把它一起取消。 */
    var job: Job? = null

    /** 丢掉待定：连定时任务一起取消，否则符号会打到新输入框或拼音组合里。 */
    fun cancel() {
        job?.cancel()
        job = null
    }
}

/**
 * 这一笔像不像某个字母键的上下滑。锥体只给手写用（滑行是纯滑行）：
 * 竖直位移不到一个键高时只认 18°，够一个键高才放宽到 30°。
 * [bounds] 只用它的高度（一个键的高度），宽高比不参与。
 */
private fun looksLikeVerticalSwipe(down: Offset, up: Offset, bounds: Rect): Boolean {
    val dy = up.y - down.y
    val dx = up.x - down.x
    if (abs(dy) <= 0f) return false
    val allowTan = if (abs(dy) >= bounds.height) LEAF_FAR_TAN else LEAF_NEAR_TAN
    return abs(dx) <= abs(dy) * allowTan
}

/**
 * 键盘上的手写触摸：在 Initial 阶段观察字母区的触摸（先于按键），
 * 判定（[KeyboardHandwritingTracker]）没说要接管时一律放行。
 *
 * 首笔接管后也不马上消费：按键要照旧判方向、照旧弹上下滑预览（用户 11-25，和没开手写时一样）。
 * 手写只在抬手那一刻决缝：这一下算字就消费抬手（按键看到已消费直接退出，预览跟着清），算符号就不挡，
 * 让按键自己执行上下滑。会话开始之后的笔画例外，down 就消费，按键完全收不到。
 * 字母区的首笔有一小段待定：接管的那一刻不立刻写会话，点先攒着但不画（输符号时不能先闪一道笔迹）。
 * 抬手时看这一笔的形状——像某个字母键的上下滑就等 [KEYBOARD_HANDWRITING_SWIPE_HOLD_MS]：
 * 这期间落了下一笔就是接着写字（这一笔并入会话），一直没落就发那个键自己的符号，这一笔作废。
 * 不像上下滑的抬手即确认手写。会话确定之后的笔画不再待定，直接归手写。
 *
 * 与 [glideTyping] 同层：两者都只看不挡，谁先判定成立谁消费这一批事件。同一区域同时挂两份时，
 * 先消费的一方会让另一方看到 isConsumed，但本 modifier 不据此放弃判定（tracker 也不看消费状态），
 * 所以两个手势仍可能各自成立，见文件末尾的说明。
 *
 * 只跟一根手指：记住 down 的 pointerId，其他手指的按下与移动一概不喂给 tracker；
 * 这根手指抬起后本次手势结束，不把跟踪权交给另一根手指。
 *
 * 坐标不做任何换算，直接用这一节点内的本地坐标；书写区/保留键的判定 lambda 必须与这一节点同一坐标系。
 *
 * @param enabled 关掉时整个 modifier 直接返回，不装 pointerInput。
 * @param tracker 判定核心，跨手势持有会话状态；本 modifier 只在判成上下滑时调用它的 [KeyboardHandwritingTracker.endSession]。
 * @param session 手写会话，笔迹与识别流程都在里面。
 * @param pending 待定判定的计时任务（那一笔不画，只在取消或超时时用）。
 * @param swipeTargets 字母键自己登记的上下滑目标表，抬手时按按下点查表。
 * @param rootOrigin 键盘体本地坐标到 [swipeTargets]/letterGeometry 坐标的平移（与 glideTyping 的 rootOrigin 同一个来源）。
 * @param onSessionEnd 本次手势确曾接管过手写、且这一次接管收尾时调用一次（正常抬手、中断、待定超时都算）。
 */
internal fun Modifier.keyboardHandwriting(
    enabled: Boolean,
    tracker: KeyboardHandwritingTracker,
    session: HandwritingInputSession,
    pending: KeyboardHandwritingPending,
    swipeTargets: LetterSwipeTargets?,
    rootOrigin: () -> Offset,
    onSessionEnd: () -> Unit = {},
): Modifier {
    if (!enabled) return this
    return pointerInput(tracker, session, pending, swipeTargets) {
        // 待定的那一笔必须活在「两次手势之间」：下一笔的 down 进来时才谈得上把它并进会话。
        // 所以这几个变量和那个定时任务放在 awaitEachGesture 外面；coroutineScope 让它们与 pointerInput 同生共死。
        coroutineScope {
            val gestureScope = this
            var pendingPoints: MutableList<StrokePoint>? = null
            var pendingTarget: LetterSwipeTarget? = null
            var pendingDown: Offset? = null
            /** 按下点所在键的矩形（只用高度）：待定期间判“是不是已经滑出银杏叶”。 */
            var pendingBounds: Rect? = null

            /** 丢掉待定的一笔：没写进会话，笔迹也一起收掉。 */
            fun dropPending() {
                pendingPoints = null
                pendingTarget = null
                pendingDown = null
                pendingBounds = null
                pending.cancel()
            }

            /**
             * 待定的一笔确认为手写：整批写进会话，返回这一笔的 token，由调用方决定何时 end
             * （确认之后立刻提交，所以这里不 end）。
             */
            fun confirmPending(): Int? {
                val points = pendingPoints ?: return null
                dropPending()
                if (points.isEmpty()) return null
                val token = session.begin(points.first())
                if (points.size > 1) session.moveAll(token, points.drop(1))
                return token
            }

            try {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // 上一笔还在待定：这一笔落下来了，说明刚才那笔是手写（120ms 内接着写）。
                    // 走一次和正常手势结束一样的收尾，再按会话中的笔画处理这一笔。
                    if (pendingPoints != null) {
                        val confirmed = confirmPending()
                        if (confirmed != null) session.end(confirmed, cancelled = false)
                        onSessionEnd()
                    }
                    val id = down.id
                    // down 之前没有历史，先记下按下点：首笔接管时这一笔要连起笔一起补进会话。
                    val cache = ArrayDeque<StrokePoint>(64)
                    var token = -1
                    var claimed = false
                    // 这一笔从一开始就属于已有会话（tracker 在 down 就 Claim）：这类笔画全程消费，按键收不到。
                    // 首笔不消费：按键要判方向、弹预览，手写到抬手才接手（见文件头说明）。
                    var ownsEvents = false
                    // 这一笔的手写收尾有没有着落（会话已 end，或已交给待定的定时任务）。
                    // 没着落就说明事件流在中间被系统截断了。
                    var settled = false

                    fun cachePoint(point: StrokePoint) {
                        cache.addLast(point)
                        while (cache.size > MAX_CACHED_POINTS) cache.removeFirst()
                    }

                    /**
                     * 首笔接管：把从 down 起寄放的点整批补进会话。第一个点开新的一笔（拿到 token），其余一次追加。
                     * 补完清空寄放区，此后这一段不再缓存。
                     */
                    fun openStroke() {
                        if (cache.isEmpty()) return
                        token = session.begin(cache.first())
                        val rest = cache.drop(1)
                        cache.clear()
                        if (rest.isNotEmpty()) session.moveAll(token, rest)
                    }

                    /**
                     * 按顺序喂一批采样点。这条轨迹还没被接管时逐点判：某个点判定为 Claim 就把攒下的点转成待定
                     * （先不写会话，抬手时看形状再定归属），这一批剩下的点也一并收进待定。
                     * 已经在待定里的，整批只收不写；已经接管过的，整批一次追加。
                     */
                    fun feed(points: List<StrokePoint>) {
                        if (points.isEmpty()) return
                        val pending = pendingPoints
                        if (pending != null) {
                            // 待定中：只收集，不写会话，也不画（输符号时不能先闪一道笔迹）
                            pending.addAll(points)
                            // 轨迹已经明显不是上下滑：立刻确认手写，笔迹跟着手指出来，不等抬手（用户 11-25）。
                            val downAt = pendingDown
                            val bounds = pendingBounds
                            if (downAt != null && bounds != null) {
                                val last = points[points.lastIndex]
                                if (!looksLikeVerticalSwipe(downAt, Offset(last.x, last.y), bounds)) {
                                    val confirmed = confirmPending()
                                    if (confirmed != null) {
                                        token = confirmed
                                        claimed = true
                                    }
                                }
                            }
                            return
                        }
                        if (claimed) {
                            session.moveAll(token, points)
                            return
                        }
                        for (index in points.indices) {
                            val point = points[index]
                            cachePoint(point)
                            if (tracker.move(point.x, point.y, point.timeMs) != Decision.Claim) continue
                            claimed = true
                            // 接管那一刻先看方向：竖直笔才进待定（不画，等抬手定归属），
                            // 横、撇、点立即开笔，书写过程中照常跟手（用户 11-25）。
                            // 阈值必须和抬手的 looksLikeVerticalSwipe 一致：竖向不到一个键高只认 18°，
                            // 否则偏角 18°~30° 的笔画会“待定不画、抬手又判成手写”，凭空闪一笔。
                            val dx = point.x - down.position.x
                            val dy = point.y - down.position.y
                            val keyHeight = swipeTargets?.at(
                                Offset(down.position.x + rootOrigin().x, down.position.y + rootOrigin().y)
                            )?.bounds?.height
                            val allowTan = if (keyHeight != null && abs(dy) >= keyHeight) LEAF_FAR_TAN else LEAF_NEAR_TAN
                            val verticalCandidate = abs(dy) > 0f && abs(dx) <= abs(dy) * allowTan
                            if (verticalCandidate) {
                                val turned = ArrayList(cache)
                                cache.clear()
                                if (index + 1 < points.size) turned.addAll(points.subList(index + 1, points.size))
                                pendingPoints = turned
                                pendingDown = Offset(down.position.x, down.position.y)
                                pendingBounds = swipeTargets?.at(
                                    Offset(down.position.x + rootOrigin().x, down.position.y + rootOrigin().y)
                                )?.bounds
                            } else {
                                openStroke()
                                if (index + 1 < points.size) session.moveAll(token, points.subList(index + 1, points.size))
                            }
                            return
                        }
                    }

                    val downDecision = tracker.down(down.position.x, down.position.y, down.uptimeMillis)
                    cachePoint(StrokePoint(down.position.x, down.position.y, down.uptimeMillis, false, 1f))
                    // 会话中这一笔落在字母区（tracker 直接 Claim）：down 就消费掉，按键连按下高亮都不该有。
                    if (downDecision == Decision.Claim) {
                        claimed = true
                        ownsEvents = true
                        openStroke()
                        down.consume()
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            // 只认按下时记住的那根手指；它不在这一批里就等下一批。
                            val change = event.changes.firstOrNull { it.id == id } ?: continue
                            // 一帧内的中间点各自带时刻：串成整批都用最后一个时刻会抹平速度，慢写时判定阈值也会失真。
                            val batch = ArrayList<StrokePoint>(change.historical.size + 1)
                            change.historical.forEach { sample ->
                                batch += StrokePoint(sample.position.x, sample.position.y, sample.uptimeMillis, false, 1f)
                            }
                            batch += StrokePoint(change.position.x, change.position.y, change.uptimeMillis, false, 1f)
                            feed(batch)
                            // 只有已经在会话里的笔画才逐批消费；首笔让按键继续判方向、弹预览。
                            if (ownsEvents) change.consume()
                            if (change.pressed) continue
                            // 首笔：这一下归手写（已攒成一笔或进了待定）就收下抬手，
                            // 按键看到已消费直接退出，顺手把预览清掉。
                            if (claimed) change.consume()
                            // 抬手：先把这一组点喂进去（短笔画可能这时才越过阈值），再问 tracker。
                            val upClaim = tracker.up(change.uptimeMillis) == Decision.Claim
                            if (pendingPoints != null) {
                                // 这一笔还在待定：抬手定归属。
                                val up = change.position
                                val downAt = pendingDown ?: Offset(down.position.x, down.position.y)
                                val root = Offset(downAt.x + rootOrigin().x, downAt.y + rootOrigin().y)
                                val target = swipeTargets?.at(root)
                                // 方向按抬手点与按下点比；这个方向没有闭包就当不成上下滑，宁可当手写。
                                var action: (() -> Unit)? = null
                                if (target != null) {
                                    val bounds = Rect(0f, 0f, target.bounds.width, target.bounds.height)
                                    if (looksLikeVerticalSwipe(downAt, up, bounds)) {
                                        action = if (up.y < downAt.y) target.onUp else target.onDown
                                    }
                                }
                                val swipe = action
                                if (swipe != null) {
                                    // 上下滑候选：等满 120ms，没有下一笔就发这个键自己的符号。
                                    // 收尾交给定时任务（settled），中断与丢弃由 dropPending 兜底。
                                    pendingPoints = null
                                    pendingTarget = target
                                    pendingDown = downAt
                                    pending.job = gestureScope.launch {
                                        delay(KEYBOARD_HANDWRITING_SWIPE_HOLD_MS)
                                        // 到点了下一笔还没落：这一笔不算手写，符号上屏，会话不写这一笔。
                                        // 状态已经被人清过（dropPending 会先 cancel 这个任务，这里只是兜底）就不发。
                                        if (pendingTarget == null) return@launch
                                        pendingPoints = null
                                        pendingTarget = null
                                        pendingDown = null
                                        pending.job = null
                                        swipe.invoke()
                                        tracker.endSession()
                                        onSessionEnd()
                                    }
                                } else {
                                    // 不像上下滑：立刻确认手写并提交这一笔
                                    val confirmed = confirmPending()
                                    if (confirmed != null) session.end(confirmed, cancelled = false)
                                    onSessionEnd()
                                }
                                settled = true
                                break
                            }
                            if (upClaim) {
                                change.consume()
                                // 会话早在前面几笔就开着、这一笔又落在保留键上再滑出去：token 还没拿到，补一次接管。
                                if (!claimed) {
                                    claimed = true
                                    openStroke()
                                }
                                session.end(token, cancelled = false)
                            } else if (claimed) {
                                // 判成点按：这一笔作废，按键照常收到 up 执行点按。
                                session.end(token, cancelled = true)
                            }
                            if (claimed) onSessionEnd()
                            settled = true
                            break
                        }
                    } finally {
                        // 事件流被系统截断（输入法窗口失去焦点之类）：已经开笔的不能留在会话里，按取消收尾；
                        // 还在待定的那一笔没写进会话，直接丢掉（笔迹跟着清）。
                        if (!settled && claimed) {
                            if (pendingPoints != null) dropPending() else session.end(token, cancelled = true)
                            onSessionEnd()
                        }
                        cache.clear()
                    }
                }
            } finally {
                // pointerInput 被重启或摘掉：待定的那一笔不会有下文了，笔迹不能留在键盘上。
                dropPending()
            }
        }
    }
}

/**
 * 键盘上的笔迹层：把手写会话里已完成的笔画、正在写的一笔按相邻点连线画出来。
 * 只读会话状态，不做任何会话操作；笔迹变了只重画，不重组。
 *
 * 待定判定的那一笔刻意不画：手指竖直推一下到底是输入符号还是写字的竖笔，判定前分不出来，
 * 先画一道再抹掉会闪（用户 11-25）。宁可让以竖开头的第一笔在确认手写后才出现。
 *
 * 笔迹淡出与手写页共用同一套参数和算法（见 [inkFadeAlpha]），开关也是同一个「笔迹随时间变淡」，
 * 键盘手写不另设开关。当前这一笔始终满浓度。
 */
@Composable
internal fun KeyboardHandwritingOverlay(
    session: HandwritingInputSession,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val widthPx = with(LocalDensity.current) { KEYBOARD_INK_WIDTH.toPx() }
    val fadeEnabled = LocalKeyboardInputPreferences.current.handwritingInkFade
    val fadeProgress = remember { mutableFloatStateOf(0f) }
    val born = remember { mutableStateListOf<Float>() }
    LaunchedEffect(session.strokes.size) {
        while (born.size > session.strokes.size) born.removeAt(born.lastIndex)
        if (born.size < session.strokes.size) {
            // 新笔抬手：先记下它落笔时的进度，再让整片立刻掉一层（与手写页同一手法）
            while (born.size < session.strokes.size) born.add(fadeProgress.floatValue)
            if (fadeEnabled) fadeProgress.floatValue += INK_FADE_STEP
        }
        if (session.strokes.isEmpty()) fadeProgress.floatValue = 0f
    }
    LaunchedEffect(fadeEnabled, session.phase, session.strokes.size) {
        // 手指按着书写时整个进度冻结；落笔/抬手的 phase 变化会重启这个 effect
        if (!fadeEnabled || session.phase == HandwritingPhase.WRITING) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (session.strokes.isNotEmpty()) {
            val oldest = born.minOrNull() ?: break
            if (fadeProgress.floatValue - oldest >= 1f - INK_FADE_FLOOR) break
            withFrameNanos { now ->
                // 按实际帧间隔推进，高刷屏上也保持同一速率
                if (lastFrameNanos != 0L) {
                    fadeProgress.floatValue += ((now - lastFrameNanos) / 1_000_000f) / INK_FADE_MS
                }
                lastFrameNanos = now
            }
        }
    }
    Canvas(modifier) {
        val current = session.currentStroke
        val progress = fadeProgress.floatValue
        session.strokes.forEachIndexed { index, stroke ->
            val alpha = if (fadeEnabled) inkFadeAlpha(progress, born.getOrElse(index) { progress }, INK_FADE_FLOOR) else 1f
            drawKeyboardStroke(stroke, widthPx, color, alpha)
        }
        // 待定那一笔不画（见上）：输符号时不能先闪一道笔迹。
        drawKeyboardStroke(current, widthPx, color, 1f)
    }
}

/** 相邻点之间一段一段画，圆头；只有一个点的一笔没有线段，不画。[alpha] 为 1 时不构造新颜色。 */
private fun DrawScope.drawKeyboardStroke(
    stroke: List<StrokePoint>,
    widthPx: Float,
    color: Color,
    alpha: Float = 1f,
) {
    if (stroke.size < 2) return
    val ink = if (alpha >= 1f) color else color.copy(alpha = color.alpha * alpha)
    for (index in 1 until stroke.size) {
        val from = stroke[index - 1]
        val to = stroke[index]
        drawLine(
            color = ink,
            start = Offset(from.x, from.y),
            end = Offset(to.x, to.y),
            strokeWidth = widthPx,
            cap = StrokeCap.Round,
        )
    }
}
