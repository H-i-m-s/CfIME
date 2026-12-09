package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/**
 * 界面正在被拖动、缩放或调节的计数。
 *
 * 这里不再向系统声明刷新率（用户 12-09）：窗口的首选刷新率、首选显示模式、画面报帧率三种说法全部撤掉，
 * 刷新率只由系统「高刷新率应用」里的那个开关决定。只要应用自己开口要帧率，澎湃OS 就会把这一行的开关
 * 收走、改写成「跟随应用内设置」，而它又不采纳窗口属性里的偏好，结果两头落空（实测：设置页滑动全程 60）。
 *
 * 留下来的用途只有一个：拖动、缩放这几段时间里界面层不必每帧重算触摸区、重排窗口，
 * 由 [com.kingzcheung.xime.service.XimeInputMethodService] 把「在动」这个状态记下来，停稳后补一次布局
 * （用户 11-20：开着玻璃拖动一帧就超时，看着一顿一顿）。
 *
 * 多处可以同时要（键盘显示时拖着悬浮条、调节界面也开着），按次数记，最后一个撤了才算停。只在主线程用。
 */
internal object WindowMotion {
    private var holders = 0

    /** 输入法服务挂上：true = 开始动，false = 停稳。 */
    var onActiveChanged: ((Boolean) -> Unit)? = null
        set(value) {
            field = value
            if (holders > 0) value?.invoke(true)
        }

    fun acquire() {
        if (holders++ == 0) onActiveChanged?.invoke(true)
    }

    fun release() {
        if (holders > 0 && --holders == 0) onActiveChanged?.invoke(false)
    }

    internal val active: Boolean get() = holders > 0

    internal fun reset() {
        holders = 0
        onActiveChanged = null
    }
}

/** [active] 为真的这段时间界面在动，见 [WindowMotion]。 */
@Composable
internal fun WindowMotionWhile(active: Boolean) {
    if (!active) return
    DisposableEffect(Unit) {
        WindowMotion.acquire()
        onDispose { WindowMotion.release() }
    }
}
