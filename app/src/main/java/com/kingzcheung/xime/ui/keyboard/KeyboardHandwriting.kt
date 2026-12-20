package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.kingzcheung.xime.handwriting.HandwritingEngine
import com.kingzcheung.xime.handwriting.HandwritingStrokeFx
import com.kingzcheung.xime.handwriting.INK_FADE_FLOOR
import com.kingzcheung.xime.handwriting.INK_FADE_MS
import com.kingzcheung.xime.handwriting.INK_FADE_STEP
import com.kingzcheung.xime.handwriting.KeyboardHandwritingTracker
import com.kingzcheung.xime.handwriting.KeyboardHandwritingTracker.Decision
import com.kingzcheung.xime.handwriting.OverlappedHandwritingRecognizer
import com.kingzcheung.xime.handwriting.StrokePathCache
import com.kingzcheung.xime.handwriting.StrokePoint
import com.kingzcheung.xime.handwriting.StrokeStyleParams
import com.kingzcheung.xime.handwriting.inkFadeAlpha
import com.kingzcheung.xime.handwriting.renderStrokes
import com.kingzcheung.xime.perf.KeyboardHandwritingTrace
import com.kingzcheung.xime.settings.InputLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 从 down 起最多寄放这么多点；超出丢最旧的。慢手写字很多，但首笔接管只需要一小段起笔。 */
private const val MAX_CACHED_POINTS = 512

/** 从字母键起手，累计走满这么多键宽才算键盘手写。 */
internal const val KEYBOARD_HANDWRITING_CLAIM_KEYS = 1.5f

/**
 * 键盘上手写的一轮：笔画、识别、候选去向。
 *
 * 键上的手写（中文 26 键、九键等）走 [keyboardHandwriting] 判手势、[KeyboardHandwritingOverlay] 画笔迹、
 * [KeyboardHandwritingRecognizer] 认字，不经这一类；留着它给「键盘上用笔写字」（见 `penKeyboardInk`）的外层：
 * 外层只取这一轮的会话 [session]、能不能起笔 [canStart] 与墨色。
 */
internal class KeyboardInk(
    val session: HandwritingInputSession,
    /** 现在能不能起第一笔（没在打拼音）；起笔以后的笔画不再问它。 */
    val canStart: () -> Boolean,
    val inkColor: Color,
    /** 手指在字母键上写（键上滑动选了「手写」，KeyboardLayout 接）。 */
    val fingers: Boolean = true,
    /** 笔在任何键盘上写（「键盘上用笔写字」，KeyboardView 键区外层接，见 penKeyboardInk）；开着时笔迹由外层画，笔不归手指那条路。 */
    val pen: Boolean = false,
    /** S Pen 笔迹色（与手写板统一，不再退回手指白/粉墨色）。 */
    val penColor: Color = inkColor,
)

/** 「键盘上用笔写字」的外层（见 penKeyboardInk）读当前这一轮键盘手写；没开键盘手写时为 null。 */
internal val LocalKeyboardInk = staticCompositionLocalOf<KeyboardInk?> { null }

/**
 * 键盘上的手写触摸：在 Initial 阶段观察字母区的触摸（先于按键），判定没说要接管时一律放行。
 *
 * 首笔走"先减后加"（见 [KeyboardHandwritingTracker] 的注释）：
 *
 * 够竖直向上，手写立刻退出，按键把上滑符号打出去。够竖直向下、又在候选窗口内的，这一笔进候选：
 * 既不接管也不挡，事件继续流给按键，所以下滑预览、角标跟着手指移动都和没开手写时一样，屏幕上也没有笔画。
 * 候选一旦离开（方向偏出竖直、或者窗口到了），就按普通笔画算，累计路程到阈值就接管，把候选期间
 * 缓存的轨迹整段补画出来。
 *
 * 候选里抬手，这一笔归按键的下滑：笔迹一笔没画，缓存丢掉，抬手留给按键自己执行。
 * 试过用收笔减速去区分写字，但真实下滑滑到位之后手指都会停一下再抬，四十毫秒的停顿阈值把大部分
 * 真下滑误判成了写字，所以不再看减速。
 *
 * 与 [glideTyping] 同层：两者都只看不挡，谁先判定成立谁消费这一批事件。同一区域同时挂两份时，
 * 先消费的一方会让另一方看到 isConsumed，但本 modifier 不据此放弃判定（tracker 也不看消费状态）。
 *
 * 只跟一根手指：记住 down 的 pointerId，其他手指一概不喂给 tracker。
 *
 * 坐标不做任何换算，直接用这一节点内的本地坐标。
 *
 * @param enabled 关掉时整个 modifier 直接返回，不装 pointerInput。
 * @param tracker 判定核心，跨手势持有会话状态。
 * @param session 手写会话，笔迹与识别流程都在里面。
 * @param onSessionEnd 本次手势确曾接管过手写、且这一次接管收尾时调用一次（正常抬手、中断都算）。
 */
internal fun Modifier.keyboardHandwriting(
    enabled: Boolean,
    tracker: KeyboardHandwritingTracker,
    session: HandwritingInputSession,
    onSessionEnd: () -> Unit = {},
    ignorePen: Boolean = false,
): Modifier {
    if (!enabled) return this
    return pointerInput(tracker, session, ignorePen) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // 键盘上用笔写字开着时，笔的事件由键区外层统一处理（penKeyboardInk）：
            // 这一层只接手指，免得同一支笔被两套会话各认一次。
            if (ignorePen && down.type.isPen()) return@awaitEachGesture
            val id = down.id
            // down 之前没有历史，先记下按下点：首笔接管时这一笔要连起笔一起补进会话。
            val cache = ArrayDeque<StrokePoint>(64)
            var token = -1
            var claimed = false
            // 这一笔的手写收尾有没有着落。没着落就说明事件流在中间被系统截断了。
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
             * 按顺序喂一批采样点。还没被接管时逐点判：某个点判定为 Claim 就把它和之前的点整批补进会话（开笔），
             * 这一批剩下的点一次追加。已经接管过的，整批一次追加。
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
                    if (KeyboardHandwritingTrace.ENABLED) KeyboardHandwritingTrace.judgeClaim("move")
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
                if (KeyboardHandwritingTrace.ENABLED) KeyboardHandwritingTrace.judgeClaim("down")
                openStroke()
                down.consume()
            }
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    // 只认按下时记住的那根手指；它不在这一批里就等下一批。
                    val change = event.changes.firstOrNull { it.id == id } ?: continue
                    // 一帧内的中间点各自带时刻：串成整批都用最后一个时刻会抹平速度，判定阈值也会失真。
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
                    val upClaim = tracker.up(change.uptimeMillis) == Decision.Claim
                    if (KeyboardHandwritingTrace.ENABLED) {
                        KeyboardHandwritingTrace.judgeUp(upClaim, tracker.candidateOnUp, tracker.strokeToKeysOnUp)
                    }
                    when {
                        upClaim -> {
                            change.consume()
                            // 会话早在前面几笔就开着、这一笔又落在保留键上再滑出去：token 还没拿到，补一次接管。
                            if (!claimed) {
                                claimed = true
                                openStroke()
                            }
                            session.end(token, cancelled = false)
                            onSessionEnd()
                        }
                        // 候选里抬手：滑够了下滑的距离，这一笔归按键。笔迹一笔没画，缓存丢掉，抬手留给按键执行。
                        tracker.candidateOnUp -> cache.clear()
                        // 这一笔已经整笔归按键（向上让路、长按否决、控制行起笔）：不能补画，否则上滑会被画成一道。
                        tracker.strokeToKeysOnUp -> cache.clear()
                        // 竖直向下、走了够长一截的短竖（还不到下拉候选的距离）：补画出来并抢下抬手，按键不出符号。
                        // 其余未被接管也未让给按键的笔画落空，按点按处理：缓存丢掉，按键照常收到 up 出字母。
                        tracker.shortVerticalOnUp && !claimed -> {
                            claimed = true
                            if (KeyboardHandwritingTrace.ENABLED) KeyboardHandwritingTrace.judgeClaim("up_fill")
                            openStroke()
                            change.consume()
                            session.end(token, cancelled = false)
                            onSessionEnd()
                        }
                        // 判成点按：这一笔作废，按键照常收到 up 执行点按。
                        claimed -> {
                            session.end(token, cancelled = true)
                            onSessionEnd()
                        }
                    }
                    settled = true
                    break
                }
            } finally {
                // 事件流被系统截断（输入法窗口失去焦点之类）：已经开笔的不能留在会话里，按取消收尾。
                if (!settled && claimed) {
                    session.end(token, cancelled = true)
                    onSessionEnd()
                }
                cache.clear()
            }
        }
    }
}

/**
 * 键盘上的笔迹层：把会话里已完成的笔画、正在写的一笔交给统一渲染入口画出来。
 * 只读会话状态，不做任何会话操作；笔迹变了只重画，不重组。
 *
 * 样式、颜色、粗细倍率都与手写板同源（同一组偏好、同一个 [renderStrokes]），基准粗细也一样，
 * 键盘手写不再有自己的固定线宽。
 *
 * 接管之前的那一小段刻意不画：候选期间点还只在 modifier 的寄放区里，没进会话。
 * 所以下滑时屏幕上不会先出现一道笔画，快滑完再看形状才决定归属。
 *
 * 笔迹淡出与手写页共用同一套参数和算法（见 [inkFadeAlpha]），开关也是同一个「笔迹随时间变淡」，
 * 键盘手写不另设开关。当前这一笔始终满浓度。
 */
@Composable
internal fun KeyboardHandwritingOverlay(
    session: HandwritingInputSession,
    color: Color,
    modifier: Modifier = Modifier,
    /**
     * 正在组合时不画笔迹。
     *
     * 误触手写之后接着打字，旧的笔画留在会话里没人清，就会压在键盘上。组合状态的通知在值快速翻转时
     * 会被合并，只留下最后一个值，清空那一步可能整个跳掉。这里改成绘制时现读，每真要画一帧就判一次，
     * 不依赖那个通知。传 State 而不是 Boolean：在绘制阶段读值只触发重绘，不会重组整个组件。
     */
    hiddenWhileComposing: androidx.compose.runtime.State<Boolean>? = null,
) {
    // 已完成笔迹的路径缓存：画布在 DrawScope 里 remember 不了，得在 composition 里拿着再传进去。
    val strokePaths = remember { StrokePathCache() }
    // 样式与粗细倍率直接用偏好值，和手写板是同一组键。
    val inkStyle = LocalKeyboardInputPreferences.current.handwritingInkStyle
    val inkParams = StrokeStyleParams(widthScale = LocalKeyboardInputPreferences.current.handwritingInkWidth)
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
        // 组合中就一笔不画：此时的键盘属于拼音，手写墨迹不该压在上面。
        if (hiddenWhileComposing?.value == true) return@Canvas
        val progress = fadeProgress.floatValue
        renderStrokes(
            strokes = session.strokes,
            currentStroke = session.currentStroke,
            color = color,
            // 这一层压在键帽上，下面是键盘自己的底色，不是未知的宿主背景，不要分隔层。
            transparentPaper = false,
            strokeAlphas = if (fadeEnabled) {
                session.strokes.indices.map { index ->
                    inkFadeAlpha(progress, born.getOrElse(index) { progress }, INK_FADE_FLOOR)
                }
            } else null,
            cache = strokePaths,
            style = inkStyle,
            params = inkParams,
        )
    }
}

/** 键盘上手写的笔迹，画在键帽上面；不接触摸。 */
@Composable
internal fun KeyboardInkOverlay(ink: KeyboardInk, modifier: Modifier = Modifier) {
    val session = ink.session
    Canvas(modifier) {
        if (!session.hasInk) return@Canvas
        renderStrokes(session.strokes, session.currentStroke, ink.inkColor, transparentPaper = true, penColor = ink.penColor)
    }
}

/**
 * 建一轮键盘上手写（给 [KeyboardInk] 的调用方，如「键盘上用笔写字」）：按当前语言（中/英/日）统一调度识别，
 * 停顿时间和「边写边识别」跟手写板同一组设置；结果和按键交给 [onRecognition]、[onKey]（同手写板的写法）。
 */
@Composable
internal fun rememberKeyboardInk(
    sessionKey: Any,
    canStart: () -> Boolean,
    inkColor: Color,
    onNewCharacter: () -> Unit,
    onRecognition: (List<OverlappedHandwritingRecognizer.Segment>) -> Unit,
    onPreview: (List<OverlappedHandwritingRecognizer.Segment>) -> Unit,
    onKey: (String) -> Unit,
    /** 候选队列末尾还没上屏的那个字（停顿后接着写同一个字，见 HandwritingJoin）。 */
    pendingTail: () -> OverlappedHandwritingRecognizer.Segment? = { null },
    fingers: Boolean = true,
    pen: Boolean = false,
    penColor: Color = inkColor,
    language: InputLanguage = InputLanguage.CHINESE,
): KeyboardInk {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val prefs = LocalKeyboardInputPreferences.current
    val pauseMs by rememberUpdatedState((prefs.handwritingPauseSeconds * 1000).toLong())
    val early by rememberUpdatedState(prefs.handwritingRecognizeWhileWriting)
    val newCharacter by rememberUpdatedState(onNewCharacter)
    val result by rememberUpdatedState(onRecognition)
    val preview by rememberUpdatedState(onPreview)
    val key by rememberUpdatedState(onKey)
    val start by rememberUpdatedState(canStart)
    val tail by rememberUpdatedState(pendingTail)
    val activeLang by rememberUpdatedState(language)
    val mutex = remember { Mutex() }
    val session = remember(scope, sessionKey, language) {
        HandwritingInputSession(scope, { pauseMs },
            recognize = { strokes ->
                recognizeForLanguage(context, activeLang, strokes, pauseMs, mutex, if (activeLang == InputLanguage.CHINESE) tail() else null)
            },
            onNewCharacter = {
                // 落笔就先把模型加载上（键盘收起后会卸载），同手写板（11-23）。
                scope.launch(Dispatchers.IO) {
                    HandwritingEngine.warmUp(context, activeLang)
                    if (activeLang == InputLanguage.JAPANESE && com.kingzcheung.xime.handwriting.CyInkJaRecognizer.isAvailable(context)) {
                        com.kingzcheung.xime.handwriting.CyInkJaRecognizer.ensureLoaded(context)
                    }
                    if (activeLang == InputLanguage.ENGLISH && com.kingzcheung.xime.handwriting.FormulaRecognizer.isAvailable(context)) {
                        com.kingzcheung.xime.handwriting.FormulaRecognizer.ensureLoaded(context)
                    }
                }
                newCharacter()
            },
            onRecognition = { result(it) }, onKey = { key(it) },
            recognizeEarly = { early && activeLang != InputLanguage.ENGLISH }, onPreview = { preview(it) },
            guard = HandwritingTouchGuard { android.os.SystemClock.uptimeMillis() })
    }
    androidx.compose.runtime.DisposableEffect(session) { onDispose { session.clear() } }
    return remember(session, inkColor, penColor, fingers, pen) { KeyboardInk(session, { start() }, inkColor, fingers, pen, penColor) }
}

/** 按当前输入语言（中文/英文/日语）统一识别：S Pen 笔写、输入框直接用笔写共用同一管线。 */
internal suspend fun recognizeForLanguage(
    context: Context,
    language: InputLanguage,
    strokes: List<List<StrokePoint>>,
    pauseMs: Long,
    mutex: Mutex,
    previous: OverlappedHandwritingRecognizer.Segment? = null,
): List<OverlappedHandwritingRecognizer.Segment> = when (language) {
    InputLanguage.ENGLISH -> recognizeEnglishInk(context, strokes, pauseMs, mutex)
    InputLanguage.JAPANESE -> recognizeJapaneseInk(context, strokes, pauseMs, mutex)
    else -> recognizeChinese(context, strokes, pauseMs, mutex, previous)
}

internal suspend fun recognizeEnglishInk(
    context: Context,
    strokes: List<List<StrokePoint>>,
    pauseMs: Long,
    mutex: Mutex,
): List<OverlappedHandwritingRecognizer.Segment> {
    val gaps = HandwritingStrokeFx.windowGaps(strokes).map { it * OverlappedHandwritingRecognizer.GAP_SPLIT_MS / pauseMs.coerceAtLeast(1L) }
    return mutex.withLock {
        withContext(Dispatchers.Default) {
            val points = strokes.map { stroke -> stroke.map { it.x to it.y } }
            if (com.kingzcheung.xime.handwriting.EnglishWordRecognizer.isAvailable(context)) {
                val chunk = com.kingzcheung.xime.handwriting.EnglishWordSpacing().next(points)
                val words = com.kingzcheung.xime.handwriting.EnglishWordRecognizer.recognizeWords(context, points, chunk.words)
                if (words.isNotEmpty()) {
                    return@withContext listOf(
                        OverlappedHandwritingRecognizer.Segment(
                            0, strokes.size,
                            words.map { (w, s) -> com.kingzcheung.xime.handwriting.HandwritingCandidate(w, s) },
                        ),
                    )
                }
            }
            HandwritingEngine.initialize(context, InputLanguage.ENGLISH)
            OverlappedHandwritingRecognizer(
                maxSegments = 12, maxStrokesPerSegment = 4, sideBySide = true, lettersApart = true,
                letterCost = OverlappedHandwritingRecognizer.MODEL_LETTER_COST,
            ).recognize(points, gaps) { seg, topK ->
                ensureActive()
                HandwritingEngine.predict(seg, topK, InputLanguage.ENGLISH)
            }.segments
        }
    }
}

internal suspend fun recognizeJapaneseInk(
    context: Context,
    strokes: List<List<StrokePoint>>,
    pauseMs: Long,
    mutex: Mutex,
): List<OverlappedHandwritingRecognizer.Segment> {
    val gaps = HandwritingStrokeFx.windowGaps(strokes).map { it * OverlappedHandwritingRecognizer.GAP_SPLIT_MS / pauseMs.coerceAtLeast(1L) }
    return mutex.withLock {
        withContext(Dispatchers.Default) {
            val points = strokes.map { stroke -> stroke.map { it.x to it.y } }
            OverlappedHandwritingRecognizer(maxSegments = 12, japaneseSideBySide = true).recognize(points, gaps) { seg, k ->
                ensureActive()
                com.kingzcheung.xime.handwriting.HandwritingTemplates.recognize(
                    context, com.kingzcheung.xime.handwriting.HandwritingTemplates.Script.KANA, seg, k, remember = false,
                ).map { (text, score) ->
                    com.kingzcheung.xime.handwriting.HandwritingCandidate(text, (2f * score - 1f).coerceAtLeast(0.0001f))
                }
            }.segments
        }
    }
}

/** 中文叠写识别（输入框上用笔写；含 CyInk-Zh 与中英混写兜底）。 */
internal suspend fun recognizeChinese(
    context: Context, strokes: List<List<StrokePoint>>, pauseMs: Long, mutex: Mutex,
    previous: OverlappedHandwritingRecognizer.Segment? = null,
): List<OverlappedHandwritingRecognizer.Segment> {
    val gaps = HandwritingStrokeFx.windowGaps(strokes).map { it * OverlappedHandwritingRecognizer.GAP_SPLIT_MS / pauseMs.coerceAtLeast(1L) }
    return mutex.withLock {
        withContext(Dispatchers.Default) {
            HandwritingEngine.initialize(context, InputLanguage.CHINESE)
            val points = strokes.map { stroke -> stroke.map { it.x to it.y } }
            val useCyInkZh = com.kingzcheung.xime.handwriting.CyInkZhRecognizer.isAvailable(context)
            if (useCyInkZh) {
                val rawSegments = com.kingzcheung.xime.handwriting.CyInkZhRecognizer.recognizeUnified(
                    context = context,
                    strokes = points,
                    topK = 10,
                    filter = { cands ->
                        com.kingzcheung.xime.settings.CharacterSwitchLists.withoutHidden(context, cands) { it.char }
                    },
                    checkActive = { ensureActive() },
                )
                val segments = com.kingzcheung.xime.handwriting.EnglishWordRecognizer.maybeRescueMixedChinese(context, points, rawSegments)
                val firstText = segments.firstOrNull()?.candidates?.firstOrNull()?.char.orEmpty()
                val isSingleHan = firstText.length == 1 && com.kingzcheung.xime.handwriting.HandwritingCandidatePolicy.isHanCharacter(firstText)
                val joinTail = if (isSingleHan) previous else null
                return@withContext com.kingzcheung.xime.handwriting.HandwritingJoin.join(
                    joinTail, points,
                    com.kingzcheung.xime.handwriting.HandwritingParts.suggest(context, segments),
                    OverlappedHandwritingRecognizer.DEFAULT_MAX_STROKES_PER_SEGMENT,
                ) { ink ->
                    ensureActive()
                    com.kingzcheung.xime.settings.CharacterSwitchLists.withoutHidden(
                        context,
                        com.kingzcheung.xime.handwriting.CyInkZhRecognizer.recognizeSingle(context, ink, 8),
                    ) { it.char }
                }
            }
            fun predict(seg: List<List<Pair<Float, Float>>>, topK: Int): List<com.kingzcheung.xime.handwriting.HandwritingCandidate> {
                ensureActive()
                return com.kingzcheung.xime.settings.CharacterSwitchLists.withoutHidden(context,
                    HandwritingEngine.predict(seg, topK, InputLanguage.CHINESE)) { it.char }
            }
            val rawSegments = OverlappedHandwritingRecognizer(hanWideRatio = OverlappedHandwritingRecognizer.HAN_WIDE_RATIO)
                .recognize(points, gaps, predictFn = { seg, topK -> predict(seg, topK) }).segments
            val segments = com.kingzcheung.xime.handwriting.EnglishWordRecognizer.maybeRescueMixedChinese(context, points, rawSegments)
            val firstText = segments.firstOrNull()?.candidates?.firstOrNull()?.char.orEmpty()
            val isSingleHan = firstText.length == 1 && com.kingzcheung.xime.handwriting.HandwritingCandidatePolicy.isHanCharacter(firstText)
            com.kingzcheung.xime.handwriting.HandwritingJoin.join(
                if (isSingleHan) previous else null, points, segments,
                OverlappedHandwritingRecognizer.DEFAULT_MAX_STROKES_PER_SEGMENT,
            ) { predict(it, 8) }
        }
    }
}
