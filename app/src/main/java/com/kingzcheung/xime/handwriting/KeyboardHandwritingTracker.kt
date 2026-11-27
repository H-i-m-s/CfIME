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
 * 候选里抬手没有下一笔可看，只能看松手前有没有减速：写字收笔会慢下来，甩手滑动松手时还带着速度。
 * 结果放在 [candidateOnUp] 与 [slowedOnUp]，调用方据此决定这一笔归手写还是归按键。
 *
 * 区域（由 [regionAt] 在 down 点给出）决定优先级，状态转移（down / move / up）如下：
 *
 * | 状态 | 区域 | down | move | up |
 * | --- | --- | --- | --- | --- |
 * | Idle（无笔画、无会话） | LETTER | 进 Judging，Pass | Pass（此时还不判定） | Pass |
 * | Idle | CONTROL_ROW / DELETE_KEY / FUNCTION_KEY | 整笔归按键，Pass | Pass | Pass |
 * | Judging | LETTER | 按新起笔重新判定，Pass | 竖直向上 → 整笔归按键（回 Idle）；竖直向下且未超候选窗口 → 候选，Pass；否则累计路程，达阈值 → Claim 进 Writing | 从未 Claim → 回 Idle，Pass（按键按点按或下滑处理） |
 * | Judging | 其他区域 | 放弃本次判定，整笔归按键，回 Idle，Pass | Pass | Pass |
 * | Writing | LETTER / CONTROL_ROW / FUNCTION_KEY | Claim，记入笔画 | Claim | Claim（提交这一笔） |
 * | Writing | DELETE_KEY | Pass，整笔归按键，不记入笔画 | Pass | Pass（这一笔不提交） |
 *
 * 会话开始前，底排只有空格、逗号句号能起笔；Shift、!@#、123、地球、回车归按键。
 * 会话开始后，除了删除键，其余都能作为下一笔的起笔点。会话中竖直向下的笔画不进候选，直接算字。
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
    private val writingArea: (x: Float, y: Float) -> Boolean,
    private val regionAt: (x: Float, y: Float) -> HandwritingRegion = { _, _ -> HandwritingRegion.LETTER },
) {
    /**
     * 判定参数。
     *
     * @param letterThresholdDp 接管阈值：累计路程达到该值即接管。
     * @param judgeWindowMs 长按窗口：按下超过该时长仍未接管，整笔归按键（算长按或拖拽）。
     * @param candidateWindowMs 向下候选窗口：够竖直向下的笔画在这个时长内不进手写，留给按键的下滑。
     *   260 与滑行输入留给上下滑角标的时限同值（GlideTracker.FLICK_HOLD_MS），那个数是真机调过的。
     * @param slowdownDwellMs 抬手前静止多久算"收笔减速"：手指停住就没有移动事件，抬手与最后一个移动之间会拉开。
     * @param slowdownRatio 收笔减速的另一个判据：最后一段的瞬时速度低于全笔平均的这个比例也算慢下来。
     */
    data class Config(
        val letterThresholdDp: Float = 32f,
        val judgeWindowMs: Long = 300L,
        val candidateWindowMs: Long = 260L,
        val slowdownDwellMs: Long = 40L,
        val slowdownRatio: Float = 0.6f,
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
     * 为真说明这一笔够竖直向下、又在候选窗口内结束，形状上无法和写一竖区分，只能看 [slowedOnUp]。
     */
    var candidateOnUp: Boolean = false
        private set

    /** 候选里抬手时是不是明显减速了：写字收笔会慢下来，甩手滑动不会。 */
    var slowedOnUp: Boolean = false
        private set

    /** 阈值在构造时换算一次，判定途中不再做 dp 换算。 */
    private val letterThresholdPx: Float = with(density) { config.letterThresholdDp.dp.toPx() }

    // ---- 当前这一笔的观察量 ----
    /** 本笔按下点。 */
    private var downX = 0f
    private var downY = 0f
    /** 本笔按下时刻（与 [move]/[up] 的 time 同一时间基准，通常是 MotionEvent 的 eventTime）。 */
    private var downTime = 0L
    /** 本笔上一个采样点，用于累加路程与算末段速度。 */
    private var lastX = 0f
    private var lastY = 0f
    private var lastTime = 0L
    /** 再往前一个采样点，只用于算抬手前的瞬时速度。 */
    private var prevX = 0f
    private var prevY = 0f
    private var prevTime = 0L
    /** 本笔累计路程：相邻采样点的 hypot 之和，重复点 hypot 为 0 天然不计入。 */
    private var pathPx = 0f
    /** 这一笔此刻是不是"向下候选"：够竖直向下、还没超窗口、也还没被否决。 */
    private var candidate = false
    /** 候选一旦离开就不可逆：这一笔从此按普通笔画走加法。 */
    private var candidateAborted = false
    /** 本笔整段归按键。 */
    private var strokeToKeys = false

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
        slowedOnUp = false
        downX = x
        downY = y
        downTime = time
        lastX = x
        lastY = y
        lastTime = time
        prevX = x
        prevY = y
        prevTime = time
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
                    // 写法途中落到空格、标点、回车也算这一笔（用户 11-25）。
                    Decision.Claim
                }
            }
        }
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
     * Judging 里从未接管的一笔按点按处理，同时把 [candidateOnUp] / [slowedOnUp] 留给调用方：
     * 候选里抬手的这一笔要和写一竖区分，只能靠松手前有没有减速。
     */
    fun up(time: Long): Decision = when (state) {
        State.Idle -> {
            resetStroke()
            Decision.Pass
        }
        State.Judging -> {
            candidateOnUp = candidate
            slowedOnUp = candidate && isSlowedDown(time)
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
     * 首笔判定的顺序，任何一步命中就整个函数返回：
     *
     * 1. 整笔已经归按键：只更新采样点，Pass。
     * 2. 够竖直向上（斜率绝对值大于 2）：整笔归按键，上滑符号照常出，Pass。
     * 3. 够竖直向下、且按下没超过候选窗口、也还没被否决：进候选，Pass。这一笔此刻既不接管也不让路，
     *    事件继续流给按键，笔迹不画；窗口一到或者方向偏出竖直，就落到下面按普通笔画走。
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
        // 先累加路程：候选期间也照常累加，离开候选时路程已经是累计值。
        pathPx += hypot(x - lastX, y - lastY)
        prevX = lastX
        prevY = lastY
        prevTime = lastTime
        lastX = x
        lastY = y
        lastTime = time

        // 向下候选：够竖直、够快、没被否决过。候选里不接管、不否决，只让事件继续流给按键。
        if (!candidateAborted && dy > 0f && abs(dy) > 2f * abs(dx) &&
            time - downTime <= config.candidateWindowMs
        ) {
            candidate = true
            return Decision.Pass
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
        prevX = lastX
        prevY = lastY
        prevTime = lastTime
        lastX = x
        lastY = y
        lastTime = time
        // 整笔归按键（删除键起笔、滑出去的上下滑）就一路放行；其余都已有会话，直接 Claim。
        return if (strokeToKeys) Decision.Pass else Decision.Claim
    }

    /**
     * 松手前有没有慢下来。两个信号任一成立就算：
     *
     * - 抬手与最后一个移动点之间拉开了一段空白：手指停住了，停住就不产生移动事件。
     * - 最后一段的瞬时速度明显低于全笔平均：手指还在动，但已经在收力。
     */
    private fun isSlowedDown(upTime: Long): Boolean {
        if (upTime - lastTime >= config.slowdownDwellMs) return true
        val span = lastTime - prevTime
        if (span <= 0L) return false
        val instant = hypot(lastX - prevX, lastY - prevY) / span
        val total = (lastTime - downTime).coerceAtLeast(1L)
        val average = pathPx / total
        return average > 0f && instant < average * config.slowdownRatio
    }

    private fun resetStroke() {
        downX = 0f
        downY = 0f
        downTime = 0L
        lastX = 0f
        lastY = 0f
        lastTime = 0L
        prevX = 0f
        prevY = 0f
        prevTime = 0L
        pathPx = 0f
        candidate = false
        candidateAborted = false
        strokeToKeys = false
    }
}
