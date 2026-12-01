package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/**
 * 输入法窗口要屏幕最高刷新率的票。
 *
 * 原来只有拖悬浮键盘、语音悬浮条、实体键盘浮条和调节界面时才要（用户 11-19：悬浮窗拖动帧数太低），
 * 理由是平时打字不该多耗电。11-30 用户提出键盘本身和设置页在 HyperOS 上滑动只有 60 帧，要求打字全程
 * 高刷：现在键盘一弹出就持有、收起才放，打字期间整块屏按最高档走。
 *
 * 投票不只有窗口属性一种说法，见 [com.kingzcheung.xime.platform.WindowFrameRate]：
 * 有的系统收下 preferredDisplayModeId 却不采纳，要多报一条画面帧率才算数。
 *
 * 多处可以同时要（键盘显示时拖着悬浮条、调节界面也开着），按次数记，最后一个撤了才撤票。只在主线程用。
 */
internal object ImeHighRefresh {
    private var holders = 0

    /** 输入法服务挂上：true = 投最高刷新率的票，false = 撤票。 */
    var apply: ((Boolean) -> Unit)? = null
        set(value) {
            field = value
            if (holders > 0) value?.invoke(true)
        }

    fun acquire() {
        if (holders++ == 0) apply?.invoke(true)
    }

    fun release() {
        if (holders > 0 && --holders == 0) apply?.invoke(false)
    }

    internal val active: Boolean get() = holders > 0

    internal fun resetForTest() { holders = 0; apply = null }

    data class Mode(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

    /**
     * 同分辨率里刷新率最高的显示模式。和设置页不同，当前已经是最高档也照样返回它：
     * 拖动开始那一下系统常因触摸临时升到高档，过一会又降回去，要一直投票才稳。
     */
    fun highestModeId(current: Mode, modes: List<Mode>): Int? =
        modes.filter { it.width == current.width && it.height == current.height }
            .maxByOrNull { it.refreshRate }?.id

    /** [highestModeId] 的同一个模式，要拿刷新率数值时用（报画面帧率要的是数值，不是模式号）。 */
    fun highestOf(current: Mode, modes: List<Mode>): Mode? =
        modes.filter { it.width == current.width && it.height == current.height }
            .maxByOrNull { it.refreshRate }
}

/** [active] 为真的这段时间输入法窗口按最高刷新率跟手，见 [ImeHighRefresh]。 */
@Composable
internal fun HighRefreshWhile(active: Boolean) {
    if (!active) return
    DisposableEffect(Unit) {
        ImeHighRefresh.acquire()
        onDispose { ImeHighRefresh.release() }
    }
}
