package com.kingzcheung.xime.handwriting

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
 * 一旦条件成立就返回 [Decision.Claim]，由调用方 consume 这一批事件并把轨迹点交给手写会话，
 * 此后（Writing）会话内的笔画全部归手写，不受按键的上下滑等手势干扰。
 * 因此本类**不接收、也不关心**事件是否已被消费——Judging 期间绝不因"外部已经吃掉事件"而放弃判定。
 *
 * 首笔只看三件事（与讯飞一致）：手指累计走了多远、是不是纯竖直向上、按下后过了多久。
 * 不做形状/锥体判断：锥体放宽会把写字误判成符号，收窄又会让符号手势落进写字。
 *
 * 区域（由 [regionAt] 在 down 点给出）决定优先级，状态转移（down / move / up）如下：
 *
 * | 状态 | 区域 | down | move | up |
 * | --- | --- | --- | --- | --- |
 * | Idle（无笔画、无会话） | LETTER | 进 Judging，Pass | Pass（此时还不判定） | Pass |
 * | Idle | CONTROL_ROW / DELETE_KEY / FUNCTION_KEY | 整笔归按键，Pass | Pass | Pass |
 * | Judging（首笔判定中） | LETTER | 按新起笔重新判定，Pass | 纯竖直向上 → 整笔归按键（回 Idle）；按下已超过 [Config.judgeWindowMs] → 整笔归按键（回 Idle）；累计路程达阈值 → Claim 进 Writing；否则 Pass | 从未 Claim → 回 Idle，Pass（按键按点按处理） |
 * | Judging | CONTROL_ROW / DELETE_KEY / FUNCTION_KEY | 放弃本次判定，整笔归按键，回 Idle，Pass | Pass | Pass |
 * | Writing（会话中） | LETTER / CONTROL_ROW / FUNCTION_KEY | Claim，记入笔画 | Claim | Claim（提交这一笔） |
 * | Writing | DELETE_KEY | Pass，整笔归按键，不记入笔画 | Pass | Pass（这一笔不提交） |
 *
 * 会话开始前，底排只有空格、逗号句号能起笔；Shift、!@#、123、地球、回车归按键（用户 11-25）。
 * 会话开始后，除了删除键，其余都能作为下一笔的起笔点（用户 11-25：“盘”最下面那一横要从空格起笔）。
 *
 * 会话的开始是"首笔接管"（Judging 里累计路程达到阈值的那一刻），会话的结束只能由外部调用 [endSession]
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
     * 判定参数。
     *
     * @param letterThresholdDp 字母区接管阈值：累计路程达到该值即接管。
     * @param judgeWindowMs 判定窗口：从按下起超过该时长仍未接管，这一笔整笔归按键。
     */
    data class Config(
        /** 字母区接管阈值：累计路程达到该值即接管。 */
        val letterThresholdDp: Float = 32f,
        /** 判定窗口：从按下起超过该时长仍未接管，这一笔整笔归按键。 */
        val judgeWindowMs: Long = 300L,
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
     * 这一笔到阈值接管时是够竖直向下的一笔：调用方可以在抬手后挂起，看有没有下一笔。
     *
     * 竖直向下和「写一竖」形状完全重合，光看轨迹分不出来，只能交给调用方按时间分：抬手后很快落下下一笔
     * 就是字，没有下一笔就是按键的下滑符号。其余方向不会置位——它们抬手就确认。
     */
    var verticalDownCandidate: Boolean = false
        private set

    /** 阈值在构造时换算一次，判定途中不再做 dp 换算。 */
    private val letterThresholdPx: Float = with(density) { config.letterThresholdDp.dp.toPx() }

    // ---- 当前这一笔的观察量 ----
    /** 本笔按下点。 */
    private var downX = 0f
    private var downY = 0f
    /** 本笔按下时刻（与 [move]/[up] 的 time 同一时间基准，通常是 MotionEvent 的 eventTime）。 */
    private var downTime = 0L
    /** 本笔上一个采样点，用于累加路径长度。 */
    private var lastX = 0f
    private var lastY = 0f
    /** 本笔累计路程：相邻采样点的 hypot 之和，重复点 hypot 为 0 天然不计入。 */
    private var pathPx = 0f
    /** 本笔整段归按键：down 落在删除键（任何状态），或 Writing 中落在删除键，或判定途中被判成上下滑/超时。 */
    private var strokeToKeys = false

    /**
     * 按下。任何状态下都会重置单笔观察量，并按 [regionAt] 取区域。
     *
     * - Idle：区域是字母区且在书写区内 → 进入 Judging；否则整笔归按键，留在 Idle。
     * - Judging：上一笔没等到 up 就来了新的 down（up 丢了），按新起笔重新判定。
     * - Writing：落在字母区 → Claim，这一笔记入笔画；落在删除键 → 整笔归按键，返回 Pass。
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
        val region = regionAt(x, y)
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
                    // 会话中的笔画不按首笔判方向：连续的竖笔不挂起，抬手就确认。
                    verticalDownCandidate = false
                    // 写法途中落到空格、标点、回车也算这一笔（用户 11-25）。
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
    }

    /**
     * 首笔判定的顺序判断，任何一步命中就整个函数返回：
     *
     * 1. 整笔已经归按键：只更新上一个采样点，Pass。
     * 2. 纯竖直向上（斜率绝对值大于 2，同讯飞 v() 的判据）：整笔归按键，Pass。
     *    上滑符号是既有手势，写字里没有"只往上"的一笔。
     * 3. 按下已超过判定窗口：按住太久才开始移动，算长按或拖拽，整笔归按键，Pass。
     * 4. 累加路程。
     * 5. 路程达到阈值：接管，并按移交时相对按下点的位移记下「够不够竖直向下」（见 [verticalDownCandidate]）。
     */
    private fun judgeMove(x: Float, y: Float, time: Long): Decision {
        if (strokeToKeys) {
            lastX = x
            lastY = y
            return Decision.Pass
        }
        val dx = x - downX
        val dy = y - downY
        if (dy < 0f && abs(dy) > 2f * abs(dx)) {
            strokeToKeys = true
            state = State.Idle
            return Decision.Pass
        }
        if (time - downTime > config.judgeWindowMs) {
            strokeToKeys = true
            state = State.Idle
            return Decision.Pass
        }
        pathPx += hypot(x - lastX, y - lastY)
        lastX = x
        lastY = y
        if (pathPx >= letterThresholdPx) {
            state = State.Writing
            verticalDownCandidate = dy > 0f && abs(dy) > 2f * abs(dx)
            return Decision.Claim
        }
        return Decision.Pass
    }

    private fun writingMove(x: Float, y: Float): Decision {
        lastX = x
        lastY = y
        // 整笔归按键（删除键起笔、滑出去的上下滑）就一路放行；其余都已有会话，直接 Claim。
        return if (strokeToKeys) Decision.Pass else Decision.Claim
    }

    private fun resetStroke() {
        verticalDownCandidate = false
        downX = 0f
        downY = 0f
        downTime = 0L
        lastX = 0f
        lastY = 0f
        pathPx = 0f
        strokeToKeys = false
    }
}
