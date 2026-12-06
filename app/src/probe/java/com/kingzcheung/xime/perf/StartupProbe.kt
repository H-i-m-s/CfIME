package com.kingzcheung.xime.perf

import android.os.Process
import android.os.SystemClock
import android.util.Log

/**
 * 进程启动到键盘第一帧的分段耗时。
 *
 * 输入法进程被系统杀掉后不会自己回来：下一次弹出键盘时系统才把进程拉起来，先跑完
 * Application.onCreate 里那一串同步初始化，再创建键盘视图，然后才画第一帧。这些都只在
 * 进程活着时做一次，之后复用，所以给人的观感是「第一次弹出慢，后来正常」。
 *
 * 这里按顺序打点，每两次打点之间就是一段，最后一次性写进日志。
 *
 * [enabled] 是编译期常量：这一份（src/probe）编进包里时恒为 true；不带探针的包编的是 src/noprobe
 * 里的同名对象，那份恒为 false，于是这里的调用点在正式包里是常量分支，R8 会把整段去掉。
 */
object StartupProbe {

    private const val TAG = "StartupProbe"

    /** 探针开关。这一份实现恒为 true；关掉探针靠换上 src/noprobe 的同名对象，不再在运行时赋值。 */
    const val enabled = true

    private var lastUptime = 0L
    private var started = false
    private val record = StringBuilder(320)

    /**
     * 打一个点。[label] 描述到上一个点之间做完的事，第一次调用时它就是第一段的起点。
     */
    fun mark(label: String) {
        if (!enabled) return
        val now = SystemClock.uptimeMillis()
        if (!started) {
            started = true
            lastUptime = now
            record.setLength(0)
            // 系统记的进程起点早于任何应用代码，所以这一段就是「被拉起后到我们能开始干活」。
            record.append("进程启动到 ").append(label).append(' ')
                .append(now - Process.getStartUptimeMillis()).append("ms")
            return
        }
        record.append(" | ").append(label).append(' ').append(now - lastUptime).append("ms")
        lastUptime = now
    }

    /** 打最后一个点并写出整行；之后重新开始，下一次进程拉起再记。 */
    fun dump(finalLabel: String = "首帧") {
        if (!enabled || !started) return
        mark(finalLabel)
        record.append(" | 总计 ").append(SystemClock.uptimeMillis() - Process.getStartUptimeMillis()).append("ms")
        Log.i(TAG, record.toString())
        com.kingzcheung.xime.util.FileLogger.i(TAG, record.toString())
        started = false
        lastUptime = 0L
        record.setLength(0)
    }
}
