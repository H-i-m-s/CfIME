package com.kingzcheung.xime.perf

/**
 * 不带性能探针的包里编进来的 [PerfProbe]。
 *
 * 与 `src/probe` 里那一份对外成员一一对应（名字、参数、返回类型、常量值都相同），函数体全部为空，
 * [ENABLED] 是编译期常量 false。调用点因此一个都不用改：`if (PerfProbe.ENABLED)` 之类的分支是常量
 * 假，R8 会把整段连同这些空函数一起去掉。
 */
@Suppress("UNUSED_PARAMETER")
internal object PerfProbe {
    /** 探针开关：这一份实现恒为 false。 */
    const val ENABLED = false

    // 一次按键的六个时间点。
    const val TAP = 0
    const val ACTION = 1
    const val ACTION_END = 2
    const val CANDIDATE = 3
    const val HAPTIC = 4
    const val DRAW = 5

    // 重组计数的四个类别。
    const val RECOMPOSE_KEYBOARD = 0
    const val RECOMPOSE_KEY = 1
    const val RECOMPOSE_CANDIDATE = 2
    const val RECOMPOSE_LIFT = 3

    fun beginKey() = Unit

    fun beginKeyIfIdle() = Unit

    fun mark(phase: Int) = Unit

    fun recompose(kind: Int) = Unit

    fun recomposeKey(label: String) = Unit

    fun copyRecomposeCounts(dst: LongArray) = Unit

    fun markDraw(label: String) = Unit

    fun markLayer(name: String) = Unit

    fun pulse() = Unit

    fun tickFrame() = Unit

    fun onKeyboardShowStart() = Unit

    fun onKeyboardHide() = Unit

    /** 没有记下弹出时刻，与探针关闭时的取值一致，调用方据此只打不带距离的那一行。 */
    fun sinceKeyboardShowMs(): Long = -1L

    fun onKeyboardShowEnd() = Unit

    fun endKey() = Unit
}
