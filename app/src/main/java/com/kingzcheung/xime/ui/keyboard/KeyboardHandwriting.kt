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

/** 从 down 起最多寄放这么多点；超出丢最旧的。慢手写字很多，但首笔接管只需要一小段起笔。 */
private const val MAX_CACHED_POINTS = 512

/** 向下的一笔抬手后等这么久，没有下一笔就把它让给按键的上下滑。 */
private const val KEYBOARD_HANDWRITING_SWIPE_GRACE_MS = 200L

/** 笔迹线宽（固定值，落在 4.dp 到 6.dp 之间），只按密度换算，不随手速变化。 */
private val KEYBOARD_INK_WIDTH = 5.dp

/**
 * 挂起中的一笔：抬手时已经写进会话，等 [KEYBOARD_HANDWRITING_SWIPE_GRACE_MS] 看有没有下一笔。
 * 没等到就撤销这一笔，调 [target] 自己的下滑闭包。
 */
private class KeyboardHandwritingSwipeWait(
    val token: Int,
    val target: LetterSwipeTarget,
    var job: Job? = null,
) {
    fun cancel() {
        job?.cancel()
        job = null
    }
}

/**
 * 「够竖直向下」那一笔的挂起位，一个实例就够（同一时刻只有一笔在等）。
 *
 * 状态住在 [keyboardHandwriting] 的 pointerInput 里（要跨手势存活），这里只给外部一个收场的口子：
 * 换输入框、开始拼音、识别收尾时调 [cancel]，否则那一笔会一直悬在会话里。
 */
internal class KeyboardHandwritingSwipeHold {
    /** 由 [keyboardHandwriting] 装上；没挂起的那一笔时也是空操作。 */
    internal var onCancel: (() -> Unit)? = null

    /** 取消定时任务，并按「确认是字」把挂起的那一笔提交掉。 */
    fun cancel() {
        onCancel?.invoke()
    }
}

/**
 * 键盘上的手写触摸：在 Initial 阶段观察字母区的触摸（先于按键），
 * 判定（[KeyboardHandwritingTracker]）没说要接管时一律放行。
 *
 * 首笔只看三件事：累计路程、是不是纯竖直向上、按下后过了多久。判定成立的那一个点起整笔归手写：
 * 那一点所在的一批事件 consume 掉，之后每一批都 consume，按键看到已消费就退出——上下滑预览的气泡
 * 不会一直跟着手指拖到抬手。判成按键的那一笔（竖直向上、按下超过判定窗口、控制行/删除键起手）全程放行，
 * 上滑符号照常由按键执行。会话开始之后的笔画在 down 就 Claim，按键完全收不到。
 *
 * 唯一挂起的情形是「够竖直向下」的那一笔（[KeyboardHandwritingTracker.verticalDownCandidate]）：
 * 它和写一竖形状完全一样，只能按时间分。抬手时手写层先收下事件、不提交笔迹，等
 * [KEYBOARD_HANDWRITING_SWIPE_GRACE_MS]：这期间落了下一笔就是字，这一笔照常提交；一直没落就把它撤销，
 * 再调这个键自己的下滑闭包（[LetterSwipeTarget.onDown]）把角标打出去。抬手那一刻正是按键执行下滑的时刻，
 * 先放给按键就再也等不了这 200 毫秒（符号已经上屏），所以抬手事件由手写层消费、下滑由手写层代发。
 * 其余方向抬手即确认，不挂起。
 *
 * 与 [glideTyping] 同层：两者都只看不挡，谁先判定成立谁消费这一批事件。同一区域同时挂两份时，
 * 先消费的一方会让另一方看到 isConsumed，但本 modifier 不据此放弃判定（tracker 也不看消费状态），
 * 所以两个手势仍可能各自成立，见文件末尾的说明。
 *
 * 只跟一根手指：记住 down 的 pointerId，其他手指的按下与移动一概不喂给 tracker；
 * 这根手指抬起后本次手势结束，不把跟踪权交给另一根手指。
 *
 * 坐标不做任何换算，直接用这一节点内的本地坐标；书写区/区域的判定 lambda 必须与这一节点同一坐标系。
 *
 * @param enabled 关掉时整个 modifier 直接返回，不装 pointerInput。
 * @param tracker 判定核心，跨手势持有会话状态。
 * @param session 手写会话，笔迹与识别流程都在里面。
 * @param swipeTargets 字母键自己登记的上下滑目标表，挂起超时时按按下点查表代发下滑。
 * @param rootOrigin 键盘体本地坐标到 [swipeTargets] 坐标的平移（与 glideTyping 的 rootOrigin 同一个来源）。
 * @param swipeHold 挂起状态的外部收场口（换输入框、开始拼音时清），不传就只靠手势自己收尾。
 * @param onSessionEnd 本次手势确曾接管过手写、且这一次接管收尾时调用一次（正常抬手、中断、挂起超时都算）。
 */
internal fun Modifier.keyboardHandwriting(
    enabled: Boolean,
    tracker: KeyboardHandwritingTracker,
    session: HandwritingInputSession,
    swipeTargets: LetterSwipeTargets?,
    rootOrigin: () -> Offset,
    swipeHold: KeyboardHandwritingSwipeHold? = null,
    onSessionEnd: () -> Unit = {},
): Modifier {
    if (!enabled) return this
    return pointerInput(tracker, session, swipeTargets, swipeHold) {
        // 挂起的那一笔要活在两次手势之间：下一笔的 down 进来才知道刚才那笔算不算字。
        // coroutineScope 让它的定时任务与 pointerInput 同生共死，重启就一起取消。
        coroutineScope {
            val gestureScope = this
            var swipeWait: KeyboardHandwritingSwipeWait? = null

            /** 挂起的那一笔按「确认是字」收掉：取消定时任务、提交笔迹。 */
            fun confirmSwipeWait() {
                val waiting = swipeWait ?: return
                swipeWait = null
                waiting.cancel()
                session.end(waiting.token, cancelled = false)
                onSessionEnd()
            }

            // 外部时机（换输入框、开始拼音）要能收掉挂起的一笔，否则它会一直悬着。
            val cancelHook = { confirmSwipeWait() }
            swipeHold?.onCancel = cancelHook
            try {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // 上一笔还在等：这一笔落下来了，说明刚才那笔是字（挂起期间接着写），提交它再按会话中的笔画处理。
                    confirmSwipeWait()
                    val id = down.id
                    // down 之前没有历史，先记下按下点：首笔接管时这一笔要连起笔一起补进会话。
                    val cache = ArrayDeque<StrokePoint>(64)
                    var token = -1
                    var claimed = false
                    // 这一笔的手写收尾有没有着落（会话已 end，或已交给挂起的那 200 毫秒）。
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
                     * 按顺序喂一批采样点。这条轨迹还没被接管时逐点判：某个点判定为 Claim 就把它和它之前的点整批
                     * 补进会话（开笔），这一批剩下的点一次追加。已经接管过的，整批一次追加。
                     */
                    fun feed(points: List<StrokePoint>) {
                        if (points.isEmpty()) return
                        if (claimed) {
                            session.moveAll(token, points)
                            return
                        }
                        for (index in points.indices) {
                            val point = points[index]
                            cachePoint(point)
                            if (tracker.move(point.x, point.y, point.timeMs) != Decision.Claim) continue
                            claimed = true
                            openStroke()
                            if (index + 1 < points.size) session.moveAll(token, points.subList(index + 1, points.size))
                            return
                        }
                    }

                    val downDecision = tracker.down(down.position.x, down.position.y, down.uptimeMillis)
                    cachePoint(StrokePoint(down.position.x, down.position.y, down.uptimeMillis, false, 1f))
                    // 会话中这一笔落在字母区（tracker 直接 Claim）：down 就消费掉，按键连按下高亮都不该有。
                    if (downDecision == Decision.Claim) {
                        claimed = true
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
                            // 判定成立就遮断按键层：这一下已经算手写，上下滑预览的气泡不该再跟着手指拖到抬手。
                            if (claimed) change.consume()
                            if (change.pressed) continue
                            // 抬手：这一组点上面已经喂进去了（短笔画可能这时才越过阈值），再问 tracker 这一笔算不算。
                            // 方向要在 up 之前读：up 会把单笔观察量（含这个标记）清掉。
                            val downCandidate = tracker.verticalDownCandidate
                            val upClaim = tracker.up(change.uptimeMillis) == Decision.Claim
                            if (upClaim) {
                                change.consume()
                                // 会话早在前面几笔就开着、这一笔又落在保留键上再滑出去：token 还没拿到，补一次接管。
                                if (!claimed) {
                                    claimed = true
                                    openStroke()
                                }
                                // 够竖直向下、又正好落在某个键身上：抬手先不提交，挂起看有没有下一笔。
                                val target = if (downCandidate) {
                                    val point = Offset(down.position.x + rootOrigin().x, down.position.y + rootOrigin().y)
                                    swipeTargets?.at(point)?.takeIf { it.onDown != null }
                                } else null
                                if (target != null) {
                                    val waiting = KeyboardHandwritingSwipeWait(token, target)
                                    waiting.job = gestureScope.launch {
                                        delay(KEYBOARD_HANDWRITING_SWIPE_GRACE_MS)
                                        // 到点了下一笔还没落：这一笔不算手写，撤销它，替按键把这个键的下滑动作执行掉。
                                        session.end(waiting.token, cancelled = true)
                                        target.onDown?.invoke()
                                        // 这一下是手势不是字：判定状态一起回 Idle。否则会话还开着，紧接着再滑一下
                                        // 会被当成会话中的笔画直接画出来，第一次滑完到会话自动收尾之间都滑不出符号。
                                        tracker.endSession()
                                        if (swipeWait === waiting) swipeWait = null
                                        onSessionEnd()
                                    }
                                    swipeWait = waiting
                                } else {
                                    session.end(token, cancelled = false)
                                    onSessionEnd()
                                }
                            } else if (claimed) {
                                // 判成点按：这一笔作废，按键照常收到 up 执行点按。
                                session.end(token, cancelled = true)
                                onSessionEnd()
                            }
                            settled = true
                            break
                        }
                    } finally {
                        // 事件流被系统截断（输入法窗口失去焦点之类）：已经开笔的不能留在会话里，按取消收尾。
                        // 已经交给挂起那一笔的（settled）不动，由挂起自己或下一次手势收尾。
                        if (!settled && claimed) {
                            session.end(token, cancelled = true)
                            onSessionEnd()
                        }
                        cache.clear()
                    }
                }
            } finally {
                // pointerInput 被重启或摘掉：挂起的那一笔不再有下文，按「确认是字」收尾，别让笔迹悬着。
                confirmSwipeWait()
                if (swipeHold?.onCancel === cancelHook) swipeHold.onCancel = null
            }
        }
    }
}

/**
 * 键盘上的笔迹层：把手写会话里已完成的笔画、正在写的一笔按相邻点连线画出来。
 * 只读会话状态，不做任何会话操作；笔迹变了只重画，不重组。
 *
 * 接管之前的那一小段刻意不画：判定没成立时点还只在 modifier 的寄放区里，没进会话，
 * 画出来再抹掉会闪（用户 11-25）。所以第一笔在判定成立时才出现。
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
