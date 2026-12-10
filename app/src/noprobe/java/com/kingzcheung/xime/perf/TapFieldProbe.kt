package com.kingzcheung.xime.perf

/**
 * 不带性能探针的包里编进来的 [TapFieldProbe]。
 *
 * 与 `src/probe` 里那一份对外成员一一对应（名字、参数、返回类型、常量值都相同），函数体全部为空，
 * [ENABLED] 是编译期常量 false。调用点因此一个都不用改：取时间戳拿到 0、记录函数什么都不做，
 * R8 会把整段连同这些空函数一起去掉。
 *
 * 这一份不测量也报不出任何数；为什么那个数只能看量级、不能当单次耗时用，写在 src/probe 那份的类注释里。
 */
@Suppress("UNUSED_PARAMETER")
internal object TapFieldProbe {
    /** 探针开关：这一份实现恒为 false。 */
    const val ENABLED = false

    fun judgeStart(): Long = 0L

    fun judgeEnd(started: Long) = Unit

    fun settleStart(): Long = 0L

    fun settleEnd(started: Long) = Unit
}
