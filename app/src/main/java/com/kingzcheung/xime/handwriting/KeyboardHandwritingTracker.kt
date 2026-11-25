package com.kingzcheung.xime.handwriting

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

/**
 * 起手点所在的区域。决定这一笔归手写还是归按键，也决定首笔判定的阈值。
 *
 * 分区的理由：字母区写字是主要用途，手写优先；控制行（空格、删除、回车、语言、符号）的
 * 上下滑、长按、滑动删字是既有手势，按键优先；删除键上不允许起笔，否则连"滑动删字"都做不了。
 */
enum class HandwritingRegion {
    /** 字母区：手写优先，阈值 [KeyboardHandwritingTracker.Config.letterThresholdDp]。 */
    LETTER,

    /** 控制行（功能键那一行）：按键优先，阈值抬到 [KeyboardHandwritingTracker.Config.controlRowThresholdDp]，短手势一律归按键。 */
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
 * 一旦条件成立就返回 [Decision.Claim]，由调用方 consume 这批事件并把轨迹点交给手写会话，
 * 此后（Writing）会话内的笔画全部归手写，不受按键的上下滑等手势干扰。
 * 因此本类**不接收、也不关心**事件是否已被消费——Judging 期间绝不因"外部已经吃掉事件"而放弃判定。
 *
 * 区域（由 [regionAt] 在 down 点给出）决定优先级，状态转移（down / move / up）如下：
 *
 * | 状态 | 区域 | down | move | up |
 * | --- | --- | --- | --- | --- |
 * | Idle（无笔画、无会话） | LETTER | 进 Judging，Pass | Pass（此时还不判定） | Pass |
 * | Idle | CONTROL_ROW / DELETE_KEY / FUNCTION_KEY | 整笔归按键，Pass | Pass | Pass |
 * | Judging（首笔判定中） | LETTER | 按新起笔重新判定，Pass | 累计路径长度，达阈值 → Claim 进 Writing；首次离开 slop 时已按住超过 [Config.holdMs] → 放弃回 Idle，Pass；否则 Pass | 从未 Claim → 回 Idle，Pass（按键按点按处理） |
 * | Judging | CONTROL_ROW / DELETE_KEY / FUNCTION_KEY | 放弃本次判定，整笔归按键，回 Idle，Pass | Pass | Pass |
 * | Writing（会话中） | LETTER / CONTROL_ROW / FUNCTION_KEY | Claim，记入笔画 | Claim | Claim（提交这一笔） |
 * | Writing | DELETE_KEY | Pass，整笔归按键，不记入笔画 | Pass | Pass（这一笔不提交） |
 *
 * 会话开始前，底排只有空格、逗号句号能起笔；Shift、!@#、123、地球、回车归按键（用户 11-25）。
 * 会话开始后，除了删除键，其余都能作为下一笔的起笔点（用户 11-25：“盘”最下面那一横要从空格起笔）。
 *
 * 会话的开始是"首笔接管"（Judging 里达到阈值的那一刻），会话的结束只能由外部调用 [endSession]
 * （识别完成、清空笔迹、切换页面等时机）。
 *
 * 坐标一律是键盘节点本地坐标的 Float；书写区与区域由构造参数以 lambda 传入，方便按布局尺寸现算。
 *
 * 多指：本类只维护一条轨迹。调用方必须按 pointerId 过滤，只把主指的事件喂进来；
 * 若第二指的 down 也传进来，会覆盖当前笔的状态。
 *
 * @param config 判定参数，见 [Config]。阈值以 dp 给出，内部按 [density] 换算成 px。
 * @param density 密度，用于把 [Config] 里的 dp 阈值换算成像素，与触摸坐标同一量纲。
 * @param writingArea 书写区判定（键盘坐标），起手点在这里面才进入 Judging。
 * @param regionAt 起手点区域判定（键盘节点本地坐标，与 [down]/[move]/[up] 同一坐标系）；删除键永不起笔。
 */
internal class KeyboardHandwritingTracker(
    private val config: Config,
    private val density: Density,
    private val writingArea: (x: Float, y: Float) -> Boolean,
    private val regionAt: (x: Float, y: Float) -> HandwritingRegion = { _, _ -> HandwritingRegion.LETTER },
) {
    /**
     * 判定参数。两个阈值单位 dp（按 [density] 换算），[touchSlopPx] 与触摸坐标同量纲，[holdMs] 单位毫秒。
     *
     * @param touchSlopPx 触摸抖动容差：距按下点不超过该值视为没移动，用于"首次离开 slop"与长按判定。
     * @param holdMs 长按阈值：Judging 里首次离开 slop 时按住时长已超过该值，视为长按后拖拽手势而不是写字。
     * @param letterThresholdDp 字母区接管阈值：累计路径长度达到该值即接管。
     * @param controlRowThresholdDp 控制行接管阈值。控制行在会话开始前一律归按键（见类注释），
     *   这个值目前已不会被读到，保留给以后放宽“控制行也能起笔”时用。
     */
    data class Config(
        val touchSlopPx: Float,
        val holdMs: Long = 300L,
        val letterThresholdDp: Float = 32f,
        val controlRowThresholdDp: Float = 80f,
    )

    /**
     * 判定结果。含义只有三种：
     * - [Continue]：不消费，继续观察。目前实现不返回它（见 [move] 注释），保留给调用方与后续细化。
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
     * 本次首笔接管时，外部需要回填从 down 起的缓存点；返回本次是否刚刚接管。
     * 在接管那一刻置真（此时 [move] 返回 Claim），下一次 [down] 或 [endSession] 清零。
     */
    var justClaimed: Boolean = false
        private set

    /** 两个阈值在构造时换算一次，判定途中不再做 dp 换算。 */
    private val letterThresholdPx: Float = with(density) { config.letterThresholdDp.dp.toPx() }
    private val controlRowThresholdPx: Float = with(density) { config.controlRowThresholdDp.dp.toPx() }

    // ---- 当前这一笔的观察量 ----
    /** 本笔按下点。 */
    private var downX = 0f
    private var downY = 0f
    /** 本笔按下时刻（与 [move]/[up] 的 time 同一时间基准，通常是 MotionEvent 的 eventTime）。 */
    private var downTime = 0L
    /** 本笔上一个采样点，用于累加路径长度。 */
    private var lastX = 0f
    private var lastY = 0f
    /** 本笔累计路径长度：相邻采样点的 hypot 之和，重复点 hypot 为 0 天然不计入。 */
    private var pathPx = 0f
    /** 本笔是否已经离开过 slop 圆；"首次移动"只看第一次越界，之后不再重复做长按判定。 */
    private var crossedSlop = false
    /** 本笔是否已被接管。 */
    private var strokeClaimed = false
    /** 本笔起手点所在区域，down 时记下；判定阈值按它取，Writing 分支也看它。 */
    private var strokeRegion = HandwritingRegion.LETTER
    /** 本笔整段归按键：down 落在删除键（任何状态），或 Writing 中落在控制行/删除键。 */
    private var strokeToKeys = false

    /**
     * 按下。任何状态下都会重置单笔观察量，并按 [regionAt] 取区域。
     *
     * - Idle：区域是字母区/控制行且在书写区内 → 进入 Judging；否则整笔归按键，留在 Idle。
     * - Judging：上一笔没等到 up 就来了新的 down（up 丢了），按新起笔重新判定。
     * - Writing：落在字母区 → Claim，这一笔记入笔画；落在控制行或删除键 → 整笔归按键，返回 Pass。
     *
     * Idle / Judging 的 down 从不返回 Claim：按键需要先拿到 down，点按才有可能成立；判定从 move 才真正开始。
     */
    fun down(x: Float, y: Float, time: Long): Decision {
        resetStroke()
        downX = x
        downY = y
        downTime = time
        lastX = x
        lastY = y
        justClaimed = false
        val region = regionAt(x, y)
        strokeRegion = region
        return when (state) {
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
                    strokeClaimed = true
                    Decision.Claim
                }
            }
        }
    }

    /**
     * 移动。三个状态的分支见类注释的转移表。
     *
     * Judging 与整笔归按键的 move 都返回 Pass 而不是 [Decision.Continue]：
     * 按键层（滑行输入、上下滑选符号、滑动删字）需要继续收到 move 才能维持手势，返回 Continue 会让人误以为
     * 这些点可以丢。Continue 因此当前不被返回。
     */
    fun move(x: Float, y: Float, time: Long): Decision = when (state) {
        State.Idle -> {
            lastX = x
            lastY = y
            Decision.Pass
        }
        State.Judging -> judgeMove(x, y, time)
        State.Writing -> writingMove(x, y)
    }

    /**
     * 抬起。time 与 down 同一时间基准。
     *
     * Writing 里整笔归按键的那一笔在 up 返回 Pass（不提交），Claim 的照旧提交；
     * Judging 里从未接管的按点按处理。时长不参与这里的放行判断：长按删除、长按空格移光标都由区域决定归属。
     */
    fun up(time: Long): Decision = when (state) {
        State.Idle -> {
            resetStroke()
            Decision.Pass
        }
        State.Judging -> {
            // 走到这里说明整笔都没达到阈值（达到阈值的那一刻就已经进了 Writing），按点按处理。
            state = State.Idle
            resetStroke()
            Decision.Pass
        }
        State.Writing -> {
            val toKeys = strokeToKeys
            resetStroke()
            if (toKeys) Decision.Pass else Decision.Claim
        }
    }

    /**
     * 事件流中断（被系统取消、输入法窗口被抢焦点等）。
     *
     * 当前这一笔作废：Judging 退回 Idle，Writing 里只清掉单笔状态（整笔归按键的标记一并清掉），会话本身不结束——
     * 会话只由 [endSession] 结束，已画的笔迹与识别流程不因一次中断而被丢弃。
     */
    fun cancel() {
        resetStroke()
        if (state == State.Judging) state = State.Idle
    }

    /** 结束会话：回到 Idle，清空单笔状态。 */
    fun endSession() {
        state = State.Idle
        resetStroke()
        justClaimed = false
    }

    private fun judgeMove(x: Float, y: Float, time: Long): Decision {
        if (strokeToKeys) {
            lastX = x
            lastY = y
            return Decision.Pass
        }
        val distFromDown = hypot(x - downX, y - downY)
        if (!crossedSlop && distFromDown > config.touchSlopPx) {
            crossedSlop = true
            // 第一次真正离开 slop 时已经按住超过 holdMs：长按后拖拽（长按符号、长按空格移光标、长按选词之类），
            // 不是写字，放弃本次，交给按键。只在这一刻判一次，否则正常的慢写也会被误杀。
            if (time - downTime > config.holdMs) {
                lastX = x
                lastY = y
                state = State.Idle
                return Decision.Pass
            }
        }
        pathPx += hypot(x - lastX, y - lastY)
        lastX = x
        lastY = y
        if (pathPx >= thresholdPx(strokeRegion)) {
            strokeClaimed = true
            justClaimed = true
            state = State.Writing
            return Decision.Claim
        }
        return Decision.Pass
    }

    private fun writingMove(x: Float, y: Float): Decision {
        lastX = x
        lastY = y
        // 整笔归按键（控制行、删除键起笔）就一路放行；其余都已有会话，直接 Claim。
        return if (strokeToKeys) Decision.Pass else Decision.Claim
    }

    /** 按 down 时记下的区域取阈值；删除键不会进判定，兜底用字母区阈值。 */
    private fun thresholdPx(region: HandwritingRegion): Float = when (region) {
        HandwritingRegion.LETTER -> letterThresholdPx
        HandwritingRegion.CONTROL_ROW -> controlRowThresholdPx
        HandwritingRegion.DELETE_KEY -> letterThresholdPx
        HandwritingRegion.FUNCTION_KEY -> letterThresholdPx
    }

    private fun resetStroke() {
        downX = 0f
        downY = 0f
        downTime = 0L
        lastX = 0f
        lastY = 0f
        pathPx = 0f
        crossedSlop = false
        strokeClaimed = false
        strokeRegion = HandwritingRegion.LETTER
        strokeToKeys = false
    }
}
