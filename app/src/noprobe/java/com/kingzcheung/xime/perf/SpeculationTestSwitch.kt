package com.kingzcheung.xime.perf

/**
 * 不带测试探针的包里编进来的 [SpeculationTestSwitch]。
 *
 * 与 `src/probe` 里那一份对外成员一一对应（名字、参数、返回类型都相同），[available] 是编译期常量 false，
 * [speculationDisabled] 是空函数、恒返回 false，因此调用点不用改：`if (SpeculationTestSwitch.speculationDisabled())`
 * 是常量假分支，R8 会把这段判断连同这个对象一起去掉。正式包里不留 adb 通路（`log.tag.CyIMENoSpec` 不起作用），
 * 用户关预输入只走设置里的开关。
 */
internal object SpeculationTestSwitch {
    /** 这个包里有没有这条 adb 通路。这一份实现恒为 false。 */
    const val available = false

    /** 测试开关：这一份实现恒为 false，永远照常提前算。 */
    fun speculationDisabled(): Boolean = false
}
