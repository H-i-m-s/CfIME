package com.kingzcheung.xime.service

import android.view.MotionEvent
import android.view.Window

/**
 * 不带性能探针的包里编进来的 [KeyLatencyProbe]。
 *
 * 与 `src/probe` 里那一份对外成员一一对应（名字、参数、返回类型都相同），函数体为空，
 * [enabled] 与 [TAG] 都是编译期常量、取值与真实实现一致。调用点因此一个都不用改：
 * 各函数开头的 `if (!enabled) return` 是常量分支，`if (KeyLatencyProbe.enabled)` 包裹的日志也是
 * 常量假，R8 会把它们连同这些空函数一起去掉。
 */
@Suppress("UNUSED_PARAMETER")
internal object KeyLatencyProbe {
    const val TAG = "CyIMELatency"

    /** 探针开关：这一份实现恒为 false。 */
    const val enabled = false

    fun refresh(target: Window?) = Unit

    fun touch(event: MotionEvent) = Unit

    fun endTouch() = Unit

    fun fired(layoutId: String) = Unit

    fun started() = Unit

    fun posted(compositionLength: Int) = Unit

    fun handed() = Unit

    fun applied() = Unit

    fun composed() = Unit

    class Press(val uptimeMillis: Long)

    fun pressAt(uptimeMillis: Long): Press? = null

    fun tap(press: Press?, onTap: () -> Unit) {
        onTap()
    }
}
