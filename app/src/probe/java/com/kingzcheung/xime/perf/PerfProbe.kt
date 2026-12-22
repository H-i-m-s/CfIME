package com.kingzcheung.xime.perf

import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer

/**
 * 测试包专用的性能探针。
 *
 * 只在显式传 `-Pcyime.perfProbe=true`（或打包器「装到我的设备」）时编进带 `src/probe/java` 的那个包（默认构建是 src/noprobe 的空实现），
 * 调用点在两种实现下都能编译，正式包里是空函数与常量分支，R8 会把整段去掉。
 *
 * 三件事：
 * 1. 一次按键拆成六段记时间，每 48 次输出一次中位/P90/最大；
 * 2. 几个关键组合函数每重组一次记一笔，用来算「一次按键连带重组了多少个组件」；
 * 3. 看门狗线程盯着主线程，一次按键期间超过 [STALL_MS] 毫秒没推进就抓一次主线程堆栈。
 *
 * 记录全在主线程写，用预分配数组，热路径上不分配对象、不拼字符串。
 */
internal object PerfProbe {
    /** 探针开关。这一份实现里恒为 true；不带探针的包编译的是 src/noprobe 里的同名对象，那份恒为 false。 */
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
        keyFaultStart = readPageFaults()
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

    /**
     * 把累计重组次数拷进 dst（从 [RECOMPOSE_KEYBOARD] 起按类排）。
     * 给端到端探针用：一次按键前后各读一遍、取差值，就能看出这一下是哪几类组件在重跑。
     */
    fun copyRecomposeCounts(dst: LongArray) {
        if (!ENABLED) return
        for (i in 0 until RECOMPOSE_KINDS) dst[i] = recomposeCounts[i]
    }

    /*
     * 按键重画统计（2026-12-05）。
     *
     * 重组计数只能说明「这个键的代码重新跑了一遍」，不说明「它的画面重新画了一遍」。真机上每帧固定
     * 一百六十次左右的矩形绘制，这个基数相当于「每个键每帧都画自己」。如果一次按键只有按下的那个键
     * 该变，那一帧里出现过的键名应该只有一个；出现几十个名字，就说明整块键盘被拖着一起重画。
     *
     * 计数按帧归组：每次 vsync 把上一帧累计的键名清掉，留下「这一帧画了哪些键、各几次」。
     */
    private val drawCounts = HashMap<String, Int>()
    private var drawTotalInFrame = 0
    private val drawTotalSamples = IntArray(CAPACITY)
    private var drawTotalCount = 0
    private val drawDistinctSamples = IntArray(CAPACITY)
    private var drawDistinctCount = 0
    private var drawFramesSeen = 0
    private var drawFramesSeenAll = 0
    private var lastFrameKeys = ""

    /** 按键在绘制时调一次。label 用键上的字，便于对号入座。 */
    fun markDraw(label: String) {
        if (!ENABLED) return
        drawTotalInFrame++
        drawCounts[label] = (drawCounts[label] ?: 0) + 1
    }

    /**
     * 整层绘制（键缝光效这类盖住整块键盘的层）。用来回答「这些层是不是每帧都在画」：
     * 光效层只要有动画就每帧重画，它盖住的面很广，是渲染开销里需要单独看的一块。
     */
    private val layerCounts = HashMap<String, Int>()
    private val layerFrameCounts = HashMap<String, Int>()

    fun markLayer(name: String) {
        if (!ENABLED) return
        layerCounts[name] = (layerCounts[name] ?: 0) + 1
    }

    /*
     * 缺页统计（2026-12-05）。最慢的那类按键里，引擎花十一毫秒，实际算只用四毫秒出头，剩下的在等
     * 内存换页。这是分配了新对象、堆要扩张时内核把新页映射进来的时间，线程在睡。次数从内核的进程
     * 统计里读，按键开始与收尾各读一次，取差值。
     */
    private var keyFaultStart = -1L
    private val faultSamples = LongArray(CAPACITY)
    private var faultCount = 0

    /** 本进程累计缺页次数（次缺页加主缺页）。读不到返回 -1。 */
    private fun readPageFaults(): Long = try {
        val text = java.io.File("/proc/self/stat").readText()
        val fields = text.substring(text.lastIndexOf(')') + 1).trim().split(' ')
        // ')' 之后的字段序：state ppid pgrp session tty_nr tpgid flags minflt cminflt majflt
        fields[7].toLong() + fields[9].toLong()
    } catch (_: Throwable) {
        -1L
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
        startFrameLoop()
    }

    /** 键盘收起时调用，停掉帧循环，免得不在打字时还占用监控。 */
    fun onKeyboardHide() {
        if (!ENABLED) return
        stopFrameLoop()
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
        com.kingzcheung.xime.perf.StartupProbe.dump("首帧")
    }

    /** 一次按键收尾（绘制提交时）。 */
    fun endKey() {
        if (!ENABLED || !pending) return
        pending = false
        keyCount++
        if (keyFaultStart >= 0) {
            val end = readPageFaults()
            if (end >= keyFaultStart && faultCount < CAPACITY) {
                faultSamples[faultCount++] = end - keyFaultStart
            }
            keyFaultStart = -1L
        }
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

        // 绘制：一帧画多少次、一帧里出现几个不同的键名。前者大说明工作量重，后者大说明整屏重画。
        if (drawTotalCount > 0) {
            val totals = drawTotalSamples.copyOf(drawTotalCount).also { it.sort() }
            val distinct = drawDistinctSamples.copyOf(drawDistinctCount).also { it.sort() }
            Log.i(
                TAG,
                "CYPERF 绘制 帧=" + drawFramesSeen +
                    " 每帧次数 p50=" + totals[drawTotalCount / 2] +
                    " p90=" + totals[(drawTotalCount * 9 / 10).coerceAtMost(drawTotalCount - 1)] +
                    " max=" + totals[drawTotalCount - 1] +
                    " | 每帧不同键数 p50=" + distinct[drawDistinctCount / 2] +
                    " p90=" + distinct[(drawDistinctCount * 9 / 10).coerceAtMost(drawDistinctCount - 1)] +
                    " max=" + distinct[drawDistinctCount - 1] +
                    " | 最大一帧：" + lastFrameKeys
            )
            drawTotalCount = 0
            drawDistinctCount = 0
            drawFramesSeen = 0
        }
        if (layerFrameCounts.isNotEmpty()) {
            val sb2 = StringBuilder(64)
            layerFrameCounts.entries.sortedByDescending { it.value }
                .forEach { sb2.append(it.key).append('=').append(it.value).append(' ') }
            Log.i(TAG, "CYPERF 图层 有绘制的帧=$drawFramesSeenAll ${sb2}")
            layerFrameCounts.clear()
            drawFramesSeenAll = 0
        }
        if (faultCount > 0) {
            val f = faultSamples.copyOf(faultCount).also { it.sort() }
            Log.i(
                TAG,
                "CYPERF 缺页 键=" + faultCount +
                    " p50=" + f[faultCount / 2] +
                    " p90=" + f[(faultCount * 9 / 10).coerceAtMost(faultCount - 1)] +
                    " max=" + f[faultCount - 1]
            )
            faultCount = 0
        }
        if (frameGapCount > 0) {
            val g = frameGapSamples.copyOf(frameGapCount).also { it.sort() }
            var over = 0
            for (i in 0 until frameGapCount) if (frameGapSamples[i] > 34) over++
            Log.i(
                TAG,
                "CYPERF 帧间隔 帧=" + frameGapCount +
                    " p50=" + g[frameGapCount / 2] +
                    " p90=" + g[(frameGapCount * 9 / 10).coerceAtMost(frameGapCount - 1)] +
                    " max=" + g[frameGapCount - 1] +
                    " 超两帧=" + over
            )
            frameGapCount = 0
        }
    }

    /*
     * 主线程帧循环（2026-12-05）。
     *
     * 键盘可见期间持续向系统要帧回调，每帧做三件事：把上一帧的绘制计数归组、记下帧间隔、敲一下心跳。
     * 心跳是给看门狗看的：主线程能走到下一帧就说明没被卡住。键盘全静止时本来没有帧回调，自己
     * 维持这一串回调才能区分「空闲」与「被卡住」——这也正是之前那个看门狗抓不到空闲时卡顿的原因，
     * 它只在按键处理窗口内工作，而那个六十七毫秒的尖峰发生在窗口外。
     */
    @Volatile
    private var frameBeat = 0L
    private var frameLoopStarted = false
    private var lastFrameNanos = 0L
    private val frameGapSamples = IntArray(CAPACITY)
    private var frameGapCount = 0

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            frameBeat = SystemClock.elapsedRealtime()
            drawFramesSeenAll++
            collectDrawFrame()
            val last = lastFrameNanos
            lastFrameNanos = frameTimeNanos
            if (last != 0L) {
                val gapMs = ((frameTimeNanos - last) / 1_000_000).toInt()
                // 超过半秒说明中间长时间没画面，不是连续绘制的节奏。
                if (gapMs in 1..500) {
                    if (frameGapCount < CAPACITY) frameGapSamples[frameGapCount++] = gapMs
                    if (gapMs > 34) Log.i(TAG, "帧间隔 ${gapMs}ms（超过两帧）")
                }
            }
            if (frameLoopStarted) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun startFrameLoop() {
        if (!ENABLED || frameLoopStarted) return
        frameLoopStarted = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
        startWatchdog()
    }

    private fun stopFrameLoop() {
        if (!ENABLED) return
        frameLoopStarted = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        lastFrameNanos = 0L
        frameBeat = 0L
    }

    /** 把上一帧累计的绘制计数归组，留一份「最大的一帧里都有谁」。 */
    private fun collectDrawFrame() {
        val total = drawTotalInFrame
        // 层的计数先处理：可能只有层在画（例如只动光效，键一个没重画），那种帧 total 仍是 0。
        if (layerCounts.isNotEmpty()) {
            for (name in layerCounts.keys) layerFrameCounts[name] = (layerFrameCounts[name] ?: 0) + 1
            layerCounts.clear()
        }
        if (total == 0) return
        drawFramesSeen++
        if (drawTotalCount < CAPACITY) drawTotalSamples[drawTotalCount++] = total
        if (drawDistinctCount < CAPACITY) drawDistinctSamples[drawDistinctCount++] = drawCounts.size
        if (drawCounts.size > 1) {
            val sb = StringBuilder(80)
            drawCounts.entries.sortedByDescending { it.value }.take(6)
                .forEach { sb.append(it.key).append('=').append(it.value).append(' ') }
            lastFrameKeys = sb.toString()
        } else {
            lastFrameKeys = drawCounts.keys.firstOrNull() ?: ""
        }
        drawTotalInFrame = 0
        drawCounts.clear()
    }

    private fun startWatchdog() {
        if (!ENABLED || watchdogStarted) return
        watchdogStarted = true
        Thread({
            while (true) {
                try {
                    Thread.sleep(8)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                val beat = frameBeat
                // 键盘已收起（帧循环停了）就不管。
                if (beat == 0L) continue
                val gap = SystemClock.elapsedRealtime() - beat
                if (gap <= STALL_MS) continue
                val now = SystemClock.elapsedRealtime()
                if (now - lastDump <= STALL_COOLDOWN_MS) continue
                lastDump = now
                val where = if (pending) "按键处理中" else "键盘可见时"
                val trace = Looper.getMainLooper().thread.stackTrace
                val sb = StringBuilder(1024)
                sb.append(where).append("主线程卡住 ").append(gap).append("ms，堆栈：")
                for (i in 0 until minOf(trace.size, 18)) {
                    sb.append("\n    at ").append(trace[i])
                }
                Log.i(TAG, sb.toString())
            }
        }, "perf-watchdog").apply { isDaemon = true }.start()
    }
}
