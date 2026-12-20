package com.kingzcheung.xime.handwriting

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.perf.KeyboardHandwritingTrace
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 起手点所在的区域。决定这一笔归手写还是归按键。
 *
 * 分区的理由：字母区写字是主要用途，手写优先；控制行（空格、删除、回车、语言、符号）的
 * 上下滑、长按、滑动删字是既有手势，按键优先；删除键上不允许起笔，否则连"滑动删字"都做不了。
 */
enum class HandwritingRegion {
    /** 字母区：手写优先，累计路程达到 [KeyboardHandwritingTracker.Config.letterThresholdDp] 即接管。 */
    LETTER,

    /** 控制行（功能键那一行）：按键优先，会话开始前整笔归按键。 */
    CONTROL_ROW,

    /** 删除键：禁止起笔，永不接管。 */
    DELETE_KEY,

    /** 第一笔不能起笔的功能键（Shift、!@#、123、地球、回车）：会话开始前归按键，写字途中算笔画。 */
    FUNCTION_KEY,
}

/**
 * 键盘手写的判定核心：只回答"这一批触摸事件该不该被手写接管"，不碰识别、不碰绘制、不碰 Compose。
 *
 * 采用零延迟方案：所有事件默认放行给按键（返回 [Decision.Pass]），本类只在一旁观察同一条轨迹；
 * 一旦条件成立就返回 [Decision.Claim]，由调用方 consume 这一批事件并把轨迹点交给手写会话。
 *
 * 首笔的判定是"先减后加"。
 *
 * 减法（让路给按键）：够竖直向上立刻整笔归按键，上滑符号照常出。够竖直向下、且按下还没满
 * [Config.candidateWindowMs] 的，进入候选：既不接管也不让路，事件继续放给按键（按键照常显示下滑预览），
 * 笔迹一笔不画。候选只会被三件事结束 —— 方向偏出竖直、按下超过窗口、抬手。
 *
 * 加法（接管写字）：离开候选、或者本来就不是候选的笔画，累计路程达到 [Config.letterThresholdDp] 就接管。
 * 所以绕圈、拐弯这类轨迹会在离开候选后因为路程涨得快而立刻接管，不会丢笔画。
 *
 * 候选里抬手时，这一笔归按键的下滑。形状上和写一竖无法区分，试过用收笔减速去分，但真实下滑滑到位以后
 * 手指都会停一下再抬，四十毫秒的停顿阈值把大部分真下滑误判成了写字，所以不再用减速判据。
 * 结果放在 [candidateOnUp]，调用方据此决定这一笔归手写还是归按键。
 *
 * 候选之外，够竖直向下、纵向位移达到 [Config.shortVerticalMinRows] 个键高、又没累计到接管路程的短竖，
 * 抬手时记在 [shortVerticalOnUp]：调用方把它补画成一竖；其余未接管也未让给按键的笔画按点按处理。
 *
 * 区域（由 [regionAt] 在 down 点给出）决定优先级，状态转移（down / move / up）如下：
 *
 * | 状态 | 区域 | down | move | up |
 * | --- | --- | --- | --- | --- |
 * | Idle（无笔画、无会话） | LETTER | 进 Judging，Pass | Pass（此时还不判定） | Pass |
 * | Idle | CONTROL_ROW / DELETE_KEY / FUNCTION_KEY | 整笔归按键，Pass | Pass | Pass |
 * | Judging | LETTER | 按新起笔重新判定，Pass | 竖直向上 → 整笔归按键（回 Idle）；竖直向下且未超候选窗口 → 候选，Pass；否则累计路程，达阈值 → Claim 进 Writing | 从未 Claim → 回 Idle，Pass；候选归按键、够长的竖直短竖进 [shortVerticalOnUp]（补画）、其余按点按处理 |
 * | Judging | 其他区域 | 放弃本次判定，整笔归按键，回 Idle，Pass | Pass | Pass |
 * | Writing | LETTER / CONTROL_ROW / FUNCTION_KEY | Claim，记入笔画 | Claim | Claim（提交这一笔） |
 * | Writing | DELETE_KEY | Pass，整笔归按键，不记入笔画 | Pass | Pass（这一笔不提交） |
 *
 * 会话开始前，底排只有空格、逗号句号能起笔；Shift、!@#、123、地球、回车归按键。
 * 会话开始后，除了删除键，其余都能作为下一笔的起笔点。会话中竖直向下的笔画不进候选，直接算字。
 *
 * 抑制期（见 [suppressAfterInput]）内的 down 是上表的例外：不管当时在 Idle、Judging 还是 Writing，
 * 都整笔归按键，down 返回 [Decision.Pass]，后续 move / up 一路放行，Writing 里也不记入笔画、抬手不提交。
 * 抑制只改这一笔的归属，不结束已有会话：Writing 会话在抑制结束后照旧是同一字的后续笔画。
 *
 * 会话的开始是"首笔接管"，结束只能由外部调用 [endSession]（识别完成、清空笔迹、切换页面等时机）。
 *
 * 坐标一律是键盘节点本地坐标的 Float；书写区与区域由构造参数以 lambda 传入，方便按布局尺寸现算。
 *
 * 多指：本类只维护一条轨迹。调用方必须按 pointerId 过滤，只把主指的事件喂进来。
 *
 * @param config 判定参数，见 [Config]。距离以 dp 给出，内部按 [density] 换算成像素。
 * @param density 密度，用于把 dp 阈值换算成像素，与触摸坐标同一量纲。
 * @param writingArea 书写区判定（键盘坐标），起手点在这里面才进入 Judging。
 * @param regionAt 起手点区域判定（键盘节点本地坐标，与 [down]/[move]/[up] 同一坐标系）；删除键永不起笔。
 */
internal class KeyboardHandwritingTracker(
    private val config: Config,
    private val density: Density,
    /** 按键实际键高（像素）：每次判定现读，与滑行一样拿键盘上量到的键高空算倍数。取不到时退回 46dp。 */
    private val keyHeightPx: () -> Float,
    private val writingArea: (x: Float, y: Float) -> Boolean,
    private val regionAt: (x: Float, y: Float) -> HandwritingRegion = { _, _ -> HandwritingRegion.LETTER },
) {
    /**
     * 判定参数。
     *
     * @param letterThresholdDp 接管阈值：累计路程达到该值即接管。40 是用户 12-02 从 32 调上来的。
     * @param judgeWindowMs 长按窗口：按下超过该时长仍未接管，整笔归按键（算长按或拖拽）。
     * @param candidateWindowMs 向下候选窗口：够竖直向下的笔画在这个时长内不进手写，留给按键的下滑。
     *   200 是键盘手写自己的值（用户 11-28）；滑行的 FLICK_HOLD_MS 仍是 260，两个不要混。
     * @param suppressAfterInputMs 候选上屏后的抑制窗口：这段时间内落下的笔画整笔归按键。
     *   用户 12-02 的要求：打完字、候选刚上屏时手指在键盘上轻微横滑，不该被当成一个字的第一笔。
     *   这个功能自己的值（同月从 100 调到 125，用户 12-08 再要求改成 200），与 [judgeWindowMs]、
     *   [candidateWindowMs] 及滑行的时长互不相关，不要混用。
     */
    data class Config(
        val letterThresholdDp: Float = 40f,
        val judgeWindowMs: Long = 300L,
        val candidateWindowMs: Long = 200L,
        val suppressAfterInputMs: Long = 200L,
        /** 起步跨度（几个键高）：纵向跨过这么多才轮得到计时，同滑行拿 spanY 比 MIN_SPAN_KEYS。 */
        val spanRows: Float = 0.75f,
        /** 下拉候选的上限（几个键高）：超过这么多行就是写字。同滑行的 MIN_ROWS。 */
        val candidateRows: Float = 1.8f,
        /**
         * 抬手补画的短竖至少要走的纵向位移（几个键高），与 [spanRows]、[candidateRows] 同量纲。
         *
         * 0.4 的依据：按 46dp 键高约 18dp，高于点按抖动的幅度，比笔画输入 16dp 的最小笔画稍长；
         * 小于 [spanRows] 0.75，保证补画区与下拉候选区不重叠。
         */
        val shortVerticalMinRows: Float = 0.4f,
    )

    /**
     * 判定结果。含义只有三种：
     * - [Continue]：不消费，继续观察。目前实现不返回它，保留给调用方与后续细化。
     * - [Claim]：调用方应 consume 这一批事件，并把轨迹点喂给手写会话。
     * - [Pass]：不消费，交给按键。
     */
    enum class Decision { Continue, Claim, Pass }

    private enum class State { Idle, Judging, Writing }

    private var state = State.Idle

    /** 会话是否已开启；等价于处于 Writing。 */
    val inSession: Boolean
        get() = state == State.Writing

    /**
     * 抬手时这一笔是否还在"向下候选"里。
     *
     * 为真说明这一笔够竖直向下、又在候选窗口内结束。形状上无法和写一竖区分，归给按键的下滑。
     */
    var candidateOnUp: Boolean = false
        private set

    /**
     * 抬手时这一笔是否已经整笔归按键（向上让路、长按否决、控制行起笔）。
     *
     * 为真说明手写层主动放行了这一笔，调用方不得再把它补画成笔画，否则上滑会被画成一道。
     */
    var strokeToKeysOnUp: Boolean = false
        private set

    /**
     * 抬手时这一笔是不是要补画的短竖：够竖直向下、纵向位移达到 [Config.shortVerticalMinRows] 个键高、
     * 且不是下拉候选。
     *
     * 为真说明这是没滑到下拉候选距离的竖直短竖，调用方应把它补画成一竖；其余未接管也未让给按键的笔画按点按处理。
     */
    var shortVerticalOnUp: Boolean = false
        private set

    /** 阈值在构造时换算一次，判定途中不再做 dp 换算。 */
    private val letterThresholdPx: Float = with(density) { config.letterThresholdDp.dp.toPx() }
    /** 键高：每次判定读一次，取不到时用 46dp 兜底。 */
    private fun rowPx(): Float = keyHeightPx().takeIf { it > 0f } ?: with(density) { 46.dp.toPx() }

    /** 够竖直向下：向上的位移为正、斜率绝对值大于 2（横向抖动不算）。 */
    private fun steepDown(dx: Float, dy: Float): Boolean = dy > 0f && abs(dy) > 2f * abs(dx)

    // ---- 当前这一笔的观察量 ----
    /** 本笔按下点。 */
    private var downX = 0f
    private var downY = 0f
    /** 本笔按下时刻（与 [move]/[up] 的 time 同一时间基准，通常是 MotionEvent 的 eventTime）。 */
    private var downTime = 0L
    /** 本笔上一个采样点，用于累加路程。 */
    private var lastX = 0f
    private var lastY = 0f
    private var lastTime = 0L
    /** 本笔累计路程：相邻采样点的 hypot 之和，重复点 hypot 为 0 天然不计入。 */
    private var pathPx = 0f
    /** 这一笔此刻是不是"向下候选"：够竖直向下、还没超窗口、也还没被否决。 */
    private var candidate = false
    /** 候选一旦离开就不可逆：这一笔从此按普通笔画走加法。 */
    private var candidateAborted = false
    /** 本笔整段归按键。 */
    private var strokeToKeys = false
    /** 抑制到哪个时刻：down 的 time 早于它，这一笔整笔归按键。0 表示不抑制。 */
    private var suppressUntilMs = 0L

    /**
     * 按下。任何状态下都会重置单笔观察量，并按 [regionAt] 取区域。
     *
     * - Idle：区域是字母区且在书写区内 → 进入 Judging；否则整笔归按键。
     * - Judging：上一笔没等到 up 就来了新的 down（up 丢了），按新起笔重新判定。
     * - Writing：落在删除键 → 整笔归按键；其余 → Claim。
     *
     * Idle / Judging 的 down 从不返回 Claim：按键需要先拿到 down，点按才有可能成立；判定从 move 才真正开始。
     */
    fun down(x: Float, y: Float, time: Long): Decision {
        resetStroke()
        candidateOnUp = false
        strokeToKeysOnUp = false
        shortVerticalOnUp = false
        downX = x
        downY = y
        downTime = time
        lastX = x
        lastY = y
        lastTime = time
        // 候选上屏后的抑制窗口：这一笔整笔归按键，手写完全不碰（用户 12-02）。
        // 必须放在 resetStroke() 之后，那里会把 strokeToKeys 清零。
        if (time < suppressUntilMs) {
            strokeToKeys = true
            // 只改这一笔的归属，不结束已有会话：Writing 保持 Writing，Judging 退回 Idle。
            if (state == State.Judging) state = State.Idle
            if (KeyboardHandwritingTrace.ENABLED) {
                KeyboardHandwritingTrace.suppressHit(suppressUntilMs - time)
                // 抑制期内没取区域（也不该为了记日志去取）。
                KeyboardHandwritingTrace.judgeDown("pass", "suppressed", inSession)
            }
            return Decision.Pass
        }
        val region = regionAt(x, y)
        val decision = when (state) {
            State.Idle -> {
                // 控制行与删除键整笔归按键：空格、标点的上下滑、长按、滑动删字都先给按键（用户 11-25）。
                if (region != HandwritingRegion.LETTER || !writingArea(x, y)) {
                    strokeToKeys = true
                } else {
                    state = State.Judging
                }
                Decision.Pass
            }
            State.Judging -> {
                if (region != HandwritingRegion.LETTER || !writingArea(x, y)) {
                    strokeToKeys = true
                    state = State.Idle
                }
                Decision.Pass
            }
            State.Writing -> {
                if (region == HandwritingRegion.DELETE_KEY) {
                    // 删除键整段放行，写作途中不抢“滑动删字”。
                    strokeToKeys = true
                    Decision.Pass
                } else {
                    // 写法途中落到空格、标点、回车也算这一笔（用户 11-25）。
                    Decision.Claim
                }
            }
        }
        if (KeyboardHandwritingTrace.ENABLED) {
            KeyboardHandwritingTrace.judgeDown(decision.name.lowercase(), region.name.lowercase(), inSession)
        }
        return decision
    }

    /**
     * 移动。三个状态的分支见类注释的转移表。
     *
     * Judging 与整笔归按键的 move 都返回 Pass 而不是 [Decision.Continue]：按键层（滑行输入、上下滑选符号、
     * 滑动删字）需要继续收到 move 才能维持手势，返回 Continue 会让人误以为这些点可以丢。
     */
    fun move(x: Float, y: Float, time: Long): Decision = when (state) {
        State.Idle -> {
            lastX = x
            lastY = y
            lastTime = time
            Decision.Pass
        }
        State.Judging -> judgeMove(x, y, time)
        State.Writing -> writingMove(x, y, time)
    }

    /**
     * 抬起。time 与 down 同一时间基准。
     *
     * Judging 里从未接管的一笔：候选里抬手的归按键的下滑，记在 [candidateOnUp]；
     * 够竖直向下、纵向位移达到 [Config.shortVerticalMinRows] 个键高但不是下拉候选的短竖记在 [shortVerticalOnUp]，
     * 由调用方补画成一竖；其余按点按处理。
     */
    fun up(time: Long): Decision = when (state) {
        State.Idle -> {
            strokeToKeysOnUp = strokeToKeys
            shortVerticalOnUp = false
            resetStroke()
            Decision.Pass
        }
        State.Judging -> {
            strokeToKeysOnUp = strokeToKeys
            candidateOnUp = candidate && !candidateAborted
            val dx = lastX - downX
            val dy = lastY - downY
            shortVerticalOnUp = !strokeToKeys && !candidateOnUp && steepDown(dx, dy) &&
                dy >= rowPx() * config.shortVerticalMinRows
            state = State.Idle
            resetStroke()
            Decision.Pass
        }
        State.Writing -> {
            val toKeys = strokeToKeys
            strokeToKeysOnUp = toKeys
            shortVerticalOnUp = false
            resetStroke()
            if (toKeys) Decision.Pass else Decision.Claim
        }
    }

    /**
     * 事件流中断（被系统取消、输入法窗口被抢焦点等）。
     *
     * 当前这一笔作废：Judging 退回 Idle，Writing 里只清掉单笔状态，会话本身不结束。
     */
    fun cancel() {
        resetStroke()
        if (state == State.Judging) state = State.Idle
    }

    /** 结束会话：回到 Idle，清空单笔状态。 */
    fun endSession() {
        state = State.Idle
        resetStroke()
    }

    /**
     * 开启一次抑制：从 [nowMs] 起 [Config.suppressAfterInputMs] 内落下的笔画整笔归按键。
     *
     * 调用方在候选上屏那一刻调用。时间基准与 [down]/[move]/[up] 一致（Android 上是
     * SystemClock.uptimeMillis()，即 MotionEvent 的 eventTime）；本类不依赖 Android，当前时间由外部传入。
     *
     * 抑制期内已经落下的一笔不受后续时间影响：整笔走完都归按键，不会在窗口过后回头交给手写。
     */
    fun suppressAfterInput(nowMs: Long) {
        suppressUntilMs = nowMs + config.suppressAfterInputMs
        if (KeyboardHandwritingTrace.ENABLED) {
            KeyboardHandwritingTrace.suppressOpen(config.suppressAfterInputMs, state.name.lowercase())
        }
    }

    /**
     * 首笔判定的顺序，任何一步命中就整个函数返回：
     *
     * 1. 整笔已经归按键：只更新采样点，Pass。
     * 2. 够竖直向上（斜率绝对值大于 2）：整笔归按键，上滑符号照常出，Pass。
     * 3. 够竖直向下、按下没超过候选窗口：先观察，一律 Pass。这一笔此刻既不接管也不让路，
     *    事件继续流给按键，笔迹不画。纵向位移过 [Config.candidateMinDistanceDp] 才标成候选（抬手归按键）；
     *    没到就始终只是观察，抬手时归手写（写字的一竖就是这个长度）。
     * 4. 按住超过长按窗口：算长按或拖拽，整笔归按键，Pass。
     * 5. 累计路程达到阈值：接管。
     */
    private fun judgeMove(x: Float, y: Float, time: Long): Decision {
        if (strokeToKeys) {
            lastX = x
            lastY = y
            lastTime = time
            return Decision.Pass
        }
        val dx = x - downX
        val dy = y - downY
        // 向上让路：写字没有只往上的一笔，这条和之前一致。
        if (dy < 0f && abs(dy) > 2f * abs(dx)) {
            strokeToKeys = true
            state = State.Idle
            return Decision.Pass
        }
        // 先累加路程：观察期间也照常累加，离开观察时路程已经是累计值。
        pathPx += hypot(x - lastX, y - lastY)
        lastX = x
        lastY = y
        lastTime = time

        // 竖直向下：先要跨够 0.75 个键高才轮得到计时（与滑行拿 spanY 比 MIN_SPAN_KEYS 同理）。
        // 没跨够的继续观察、不接管；跨够后：不到 1.8 行的算下拉候选，超过 1.8 行的算写字。
        val row = rowPx()
        if (steepDown(dx, dy) &&
            time - downTime <= config.candidateWindowMs && !candidateAborted
        ) {
            if (dy < row * config.spanRows) return Decision.Pass
            if (dy < row * config.candidateRows) {
                candidate = true
                return Decision.Pass
            }
            // 超过 1.8 行：笔画已经写到这个长度，不可能是下拉角标。
            candidate = false
        }
        if (candidate) candidateAborted = true

        // 按住太久才开始移动：长按或拖拽，不是写字。
        if (time - downTime > config.judgeWindowMs) {
            strokeToKeys = true
            state = State.Idle
            return Decision.Pass
        }
        if (pathPx >= letterThresholdPx) {
            state = State.Writing
            return Decision.Claim
        }
        return Decision.Pass
    }

    private fun writingMove(x: Float, y: Float, time: Long): Decision {
        lastX = x
        lastY = y
        lastTime = time
        // 整笔归按键（删除键起笔、滑出去的上下滑）就一路放行；其余都已有会话，直接 Claim。
        return if (strokeToKeys) Decision.Pass else Decision.Claim
    }

    private fun resetStroke() {
        downX = 0f
        downY = 0f
        downTime = 0L
        lastX = 0f
        lastY = 0f
        lastTime = 0L
        pathPx = 0f
        candidate = false
        candidateAborted = false
        strokeToKeys = false
    }
}
