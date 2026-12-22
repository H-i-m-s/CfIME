package com.kingzcheung.xime.perf

/**
 * 测试包专用的预输入反向开关。
 *
 * 量延迟对比时要同一份注入脚本跑两遍、只切「预输入」一项（见 docs/perf/measurement.md）：
 * `adb shell setprop log.tag.CyIMENoSpec DEBUG` 跳过按下时的提前计算，把该属性设回 INFO 就恢复。
 *
 * 这条通路只在显式传 `-Pcyime.perfProbe=true`（或打包器「装到我的设备」）时编进带 `src/probe/java` 的包；默认构建、老人包、朋友包与正式发布
 * 编的是 src/noprobe 里的同名对象，那份 [available] 是编译期常量 false、[speculationDisabled] 恒返回 false，
 * 调用点因此成常量分支，R8 会把这段判断连同这个对象一起去掉：用户手里的正式包没有这条 adb 通路，
 * 关预输入只能走设置里那个开关。
 */
internal object SpeculationTestSwitch {
    /** 这个包里有没有这条 adb 通路。这一份实现里恒为 true；不带探针的包编的是 src/noprobe 里的同名对象，那份恒为 false。 */
    const val available = true

    /** 设了 `log.tag.CyIMENoSpec` 为 DEBUG 就跳过预输入；没设、或设成别的级别，照常提前算。 */
    fun speculationDisabled(): Boolean = android.util.Log.isLoggable("CyIMENoSpec", android.util.Log.DEBUG)
}
