package com.kingzcheung.xime.perf

/**
 * 不带性能探针的包里编进来的 [StartupProbe]。
 *
 * 与 `src/probe` 里那一份对外成员一一对应（名字、参数、返回类型、默认参数值都相同），函数体为空，
 * [enabled] 是编译期常量 false。调用点因此一个都不用改：函数开头的 `if (!enabled) return` 是常量
 * 分支，R8 会把整个函数体连调用一起去掉。
 */
@Suppress("UNUSED_PARAMETER")
object StartupProbe {

    /** 探针开关：这一份实现恒为 false。 */
    const val enabled = false

    fun mark(label: String) = Unit

    fun dump(finalLabel: String = "首帧") = Unit
}
