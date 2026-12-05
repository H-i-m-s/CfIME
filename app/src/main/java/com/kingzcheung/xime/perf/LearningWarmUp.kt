package com.kingzcheung.xime.perf

import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger

/**
 * 键盘弹出后预热学习数据：等弹出动画结束、用最低优先级慢慢加载，用户一动手就把优先级提上来。
 * 目的是把「第一个键替整个输入法做初始化」挪到「用户还在看键盘」的那段时间里。
 *
 * 分两条线并行：主线只跑最重的一项（联想数据要解析一份 1.5MB 文本、重建两层索引，实测一千毫秒上下），
 * 副线跑剩下的全部。串行时副线必须排在主线后面等它跑完；并行后副线那几十到几百毫秒直接盖在主线的时间下面。
 */
internal object LearningWarmUp {
    private const val TAG = "CYPERF"
    /** 等键盘弹出动画结束再开始，避免跟渲染抢时间片。 */
    private const val START_DELAY_MS = 400L
    /** 同一条线上两步之间让一下 CPU。 */
    private const val STEP_GAP_MS = 12L

    private val lock = Any()
    @Volatile private var running = false
    /** 还活着的预热线，收起来给 [hurryUp] 提优先级、给 [release] 打断。 */
    @Volatile private var lines: List<Thread> = emptyList()
    /** 这一轮还没跑完的线数，归零即整轮结束。 */
    private val linesLeft = AtomicInteger(0)
    /** 已经决定要放掉数据了：还在跑的那一轮不要在下一步里把它重新载回来。 */
    @Volatile private var stopRequested = false
    /** 用户是否已经按过键。按键路上只调 [hurryUp]，所以它比「引擎里有没有输入」更早知道手指落下。 */
    @Volatile private var userStarted = false

    /**
     * 键盘弹出时调用。重复调用无副作用。
     *
     * [primary] 单独一条线，放最重的一项；[secondary] 一条线按给定顺序跑完。
     * 两条线都等 [START_DELAY_MS] 再开始，都是后台优先级。
     */
    fun start(context: Context, primary: Pair<String, () -> Unit>, secondary: List<Pair<String, () -> Unit>>) {
        synchronized(lock) {
            if (running) { hurryUp(); return }
            running = true
            stopRequested = false
            userStarted = false
            linesLeft.set(2)
            val heavy = spawn("learning-warmup-primary") { runLine("主线（${primary.first}）", listOf(primary)) }
            val light = spawn("learning-warmup-secondary") {
                runLine("副线（${secondary.joinToString("、") { it.first }}）", secondary)
            }
            lines = listOf(heavy, light)
            heavy.start()
            light.start()
        }
    }

    private fun spawn(name: String, body: () -> Unit) =
        Thread(Runnable { body() }, name).apply { isDaemon = true }

    /** 一条线：等开头那段延迟，逐项跑，跑完记用时。被 [release] 打断时不算跑完。 */
    private fun runLine(label: String, steps: List<Pair<String, () -> Unit>>) {
        val started = SystemClock.elapsedRealtime()
        var finished = false
        try {
            // 后台优先级：CPU 紧张时调度器先停这两个线程。
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            Thread.sleep(START_DELAY_MS)
            for ((index, item) in steps.withIndex()) {
                if (stopRequested) break
                val (name, step) = item
                val t0 = SystemClock.elapsedRealtime()
                runCatching { step() }.onFailure { Log.w(TAG, "预热 $name 失败", it) }
                Log.i(TAG, "预热 $name 用 ${SystemClock.elapsedRealtime() - t0}ms")
                // 最后一步后面不用再让 CPU，免得把整轮的收尾时间拖长。
                if (index < steps.lastIndex) Thread.sleep(STEP_GAP_MS)
            }
            finished = true
        } catch (_: InterruptedException) {
        } finally {
            if (finished) Log.i(TAG, "预热$label 用 ${SystemClock.elapsedRealtime() - started}ms")
            onLineFinished()
        }
    }

    /** 一条线跑完：两条都跑完才打整轮的收尾那一行。 */
    private fun onLineFinished() {
        if (linesLeft.decrementAndGet() != 0) return
        running = false
        if (stopRequested) return
        val sinceShow = PerfProbe.sinceKeyboardShowMs()
        Log.i(TAG, if (sinceShow >= 0) "预热完毕，距键盘弹出 ${sinceShow}ms" else "预热完毕")
    }

    /** 用户开始打字：把两条线都提到前台，让它们尽快跑完，别让按键等它们。 */
    fun hurryUp() {
        userStarted = true
        if (!running) return
        for (line in lines) {
            // 线程可能刚好在这一刻跑完，提优先级会抛异常；按键路径上不能因此崩。
            runCatching { Process.setThreadPriority(line.id.toInt(), Process.THREAD_PRIORITY_FOREGROUND) }
        }
    }

    /** 键盘弹出后用户是否已经按过键：碰引擎组合区前先看这个，别把用户正在组的字清掉。 */
    fun userHasTyped(): Boolean = userStarted

    /**
     * 键盘收起一段时间仍没弹出：把预热进来的东西全部放掉。
     * 只放内存，不删不改任何磁盘文件；下次弹出会重新预热，各对象自己会重新读盘。
     */
    fun release() {
        stopRequested = true
        running = false
        synchronized(lock) {
            val current = lines
            lines = emptyList()
            current.forEach { line -> runCatching { line.interrupt() } }
        }
        // 学习数据：联想引擎与个人 ngram 缓存、滑行校准、联想偏好。
        com.kingzcheung.xime.association.AssociationManager.releaseMemory()
        com.kingzcheung.xime.glide.PersonalGlideCalibration.releaseMemory()
        com.kingzcheung.xime.association.PersonalAssociationBooster.releaseMemory()
        // 释义词典：设置还开着也先卸掉内存，下次弹出 prepare 会按设置重新装。
        com.kingzcheung.xime.gloss.CandidateGlossary.release()
        // 符号页数据（SymbolData）不跟着放：它是一整张编译期常量表，靠类初始化建，建成后随类常驻进程，
        // Java 没有撤销类初始化的接口。体量约一百多 KB，不够格为它另装一套释放机制。
    }
}
