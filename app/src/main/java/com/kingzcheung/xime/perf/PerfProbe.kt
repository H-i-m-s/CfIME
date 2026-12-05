package com.kingzcheung.xime.perf

import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * 测试包专用的性能探针。
 *
 * 打正式包时把 [ENABLED] 改回 false，调用点留着也没关系：全是常量分支，R8 会把整段去掉。
 *
 * 三件事：
 * 1. 一次按键拆成六段记时间，每 48 次输出一次中位/P90/最大；
 * 2. 几个关键组合函数每重组一次记一笔，用来算「一次按键连带重组了多少个组件」；
 * 3. 看门狗线程盯着主线程，一次按键期间超过 [STALL_MS] 毫秒没推进就抓一次主线程堆栈。
 *
 * 记录全在主线程写，用预分配数组，热路径上不分配对象、不拼字符串。
 */
internal object PerfProbe {
    /** 测试包开关。正式包改回 false。 */
    const val ENABLED = true

    private const val TAG = "CYPERF"

    // 一次按键的六个时间点。
    const val TAP = 0
    const val ACTION = 1
    const val ACTION_END = 2
    const val CANDIDATE = 3
    const val HAPTIC = 4
    const val DRAW = 5
    private const val PHASES = 6

    private val PHASE_NAMES =
        arrayOf("按下", "动作", "动作完", "候选", "振动", "帧提交")

    private const val CAPACITY = 512

    /** 每几个键打一条累计汇总。 */
    private const val KEY_BATCH = 16

    /** 每个键是否单独打一行（带键序号）。测前几个键时靠它分辨先后。 */
    private const val PER_KEY_LOG = true
    private val marks = LongArray(PHASES)
    private val samples = Array(PHASES) { LongArray(CAPACITY) }
    private val sampleCount = IntArray(PHASES)
    private var keyCount = 0

    @Volatile
    private var pending = false

    /** 这次按键何时开始，看门狗用它判断是不是真的卡在处理里。 */
    @Volatile
    private var beginAt = 0L

    // 重组计数
    const val RECOMPOSE_KEYBOARD = 0
    const val RECOMPOSE_KEY = 1
    const val RECOMPOSE_CANDIDATE = 2
    const val RECOMPOSE_LIFT = 3
    private const val RECOMPOSE_KINDS = 4
    private val RECOMPOSE_NAMES = arrayOf("键盘", "按键", "候选栏", "留白")
    private val recomposeCounts = LongArray(RECOMPOSE_KINDS)

    // 键盘弹出
    private var showStartNanos = 0L
    /** 键盘弹出那一刻的毫秒基准：预热线程用它算「距键盘弹出多久」。 */
    @Volatile
    private var showStartAtMs = 0L

    // 看门狗
    private const val STALL_MS = 32L
    private const val STALL_COOLDOWN_MS = 1500L

    @Volatile
    private var pulse = SystemClock.elapsedRealtime()
    private var watchdogStarted = false
    private var lastDump = 0L

    // 帧间隔
    private var lastFrameAt = 0L
    private var slowFrames = 0

    /** 一次按键开始，清掉上一次的时间点。 */
    fun beginKey() {
        if (!ENABLED) return
        for (i in 0 until PHASES) marks[i] = 0
        pending = true
        beginAt = SystemClock.elapsedRealtime()
        pulse = SystemClock.elapsedRealtime()
    }

    /**
     * 触摸按下时已经开了一条记录（记下了 [TAP]），这里沿用那条；没有才新开一条。
     * 硬件键盘、程序触发的按键没有触摸那一步，从动作开始记。
     */
    fun beginKeyIfIdle() {
        if (!ENABLED || pending) return
        beginKey()
    }

    fun mark(phase: Int) {
        if (!ENABLED || !pending) return
        marks[phase] = SystemClock.elapsedRealtimeNanos()
        pulse = SystemClock.elapsedRealtime()
    }

    fun recompose(kind: Int) {
        if (!ENABLED) return
        recomposeCounts[kind]++
    }

    /**
     * 按键名统计重组次数（2026-12-05）。一次按键如果只让按下的那个键重画，这里应该几乎只出现一个名字；
     * 满屏幕的名字都出现，就说明传给按键的参数里有东西每次都是新的，跳过重组全部失效。
     */
    private val keyRecomposeCounts = HashMap<String, Int>()

    fun recomposeKey(label: String) {
        if (!ENABLED) return
        recomposeCounts[RECOMPOSE_KEY]++
        keyRecomposeCounts.merge(label.ifEmpty { "空" }, 1, Int::plus)
    }

    /** 主线程在绘制提交时调用，喂一次看门狗。 */
    fun pulse() {
        if (!ENABLED) return
        pulse = SystemClock.elapsedRealtime()
    }

    /** 每次绘制提交时调用，统计帧间隔，用于验证预热期间有没有掉帧。 */
    fun tickFrame() {
        if (!ENABLED) return
        val now = SystemClock.elapsedRealtime()
        val last = lastFrameAt
        lastFrameAt = now
        if (last == 0L) return
        val gap = now - last
        // 中间空闲过（键盘没画面），不算连续绘制的掉帧。
        if (gap > 200L) return
        if (gap > 34L) {
            slowFrames++
            Log.i(TAG, "帧间隔 ${gap}ms（超过两帧）")
        }
    }

    /** 键盘开始弹出（onStartInputView 进入时）调用。 */
    fun onKeyboardShowStart() {
        if (!ENABLED) return
        showStartNanos = SystemClock.elapsedRealtimeNanos()
        showStartAtMs = SystemClock.elapsedRealtime()
        startWatchdog()
    }

    /** 距键盘弹出过去了多久；没记到弹出时刻（探针关闭）返回 -1。 */
    fun sinceKeyboardShowMs(): Long {
        val start = showStartAtMs
        return if (start == 0L) -1L else SystemClock.elapsedRealtime() - start
    }

    /** 键盘第一帧画出来时调用，输出一次弹出耗时。 */
    fun onKeyboardShowEnd() {
        if (!ENABLED) return
        val start = showStartNanos
        if (start == 0L) return
        showStartNanos = 0L
        val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
        Log.i(TAG, "键盘弹出 %.1f ms".format(ms))
    }

    /** 一次按键收尾（绘制提交时）。 */
    fun endKey() {
        if (!ENABLED || !pending) return
        pending = false
        keyCount++
        for (i in 1 until PHASES) {
            if (marks[i] > 0 && marks[i - 1] > 0 && sampleCount[i] < CAPACITY) {
                samples[i][sampleCount[i]++] = marks[i] - marks[i - 1]
            }
        }
        if (PER_KEY_LOG) logKey()
        if (keyCount % KEY_BATCH == 0) flush()
    }

    /** 单个键一行明细：看出第几个键慢。 */
    private fun logKey() {
        val sb = StringBuilder(96)
        sb.append("键#").append(keyCount)
        for (i in 1 until PHASES) {
            if (marks[i] > 0 && marks[i - 1] > 0) {
                sb.append(' ').append(PHASE_NAMES[i - 1]).append('→').append(PHASE_NAMES[i])
                    .append('=').append("%.2f".format((marks[i] - marks[i - 1]) / 1000.0))
            }
        }
        Log.i(TAG, sb.toString())
    }

    private fun flush() {
        val sb = StringBuilder(320)
        sb.append("CYPERF 按键=").append(keyCount)
        for (i in 1 until PHASES) {
            val n = sampleCount[i]
            if (n == 0) continue
            val copy = samples[i].copyOf(n)
            copy.sort()
            val p50 = copy[n / 2] / 1000.0
            val p90 = copy[(n * 9 / 10).coerceAtMost(n - 1)] / 1000.0
            val max = copy[n - 1] / 1000.0
            sb.append(" | ").append(PHASE_NAMES[i - 1]).append("→").append(PHASE_NAMES[i])
                .append(" p50=").append("%.2f".format(p50))
                .append(" p90=").append("%.2f".format(p90))
                .append(" max=").append("%.2f".format(max))
            sampleCount[i] = 0
        }
        sb.append(" | 重组")
        for (k in 0 until RECOMPOSE_KINDS) {
            sb.append(' ').append(RECOMPOSE_NAMES[k]).append('=').append(recomposeCounts[k])
            recomposeCounts[k] = 0
        }
        if (keyRecomposeCounts.isNotEmpty()) {
            sb.append(" | 重组键 ")
            keyRecomposeCounts.entries.sortedByDescending { it.value }.take(10)
                .forEach { sb.append(it.key).append('=').append(it.value).append(' ') }
            keyRecomposeCounts.clear()
        }
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        sb.append(" | 堆=").append(usedMb).append("MB")
        Log.i(TAG, sb.toString())
    }

    private fun startWatchdog() {
        if (!ENABLED || watchdogStarted) return
        watchdogStarted = true
        Thread({
            while (true) {
                try {
                    Thread.sleep(4)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                if (!pending) continue
                val now = SystemClock.elapsedRealtime()
                // 只盯「一次按键正在处理」这个窗口；窗口外的残留标记直接忽略，
                // 否则主线程空闲等消息也会被当成卡住。
                val since = now - beginAt
                if (since > 600L || since <= STALL_MS) continue
                if (now - lastDump <= STALL_COOLDOWN_MS) continue
                lastDump = now
                val trace = Looper.getMainLooper().thread.stackTrace
                val sb = StringBuilder(1024)
                sb.append("按键处理中卡住 ").append(since).append("ms，堆栈：")
                for (i in 0 until minOf(trace.size, 18)) {
                    sb.append("\n    at ").append(trace[i])
                }
                Log.i(TAG, sb.toString())
            }
        }, "perf-watchdog").apply { isDaemon = true }.start()
    }
}
