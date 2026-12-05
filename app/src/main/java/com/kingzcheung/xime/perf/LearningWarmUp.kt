package com.kingzcheung.xime.perf

import android.content.Context
import android.os.Process
import android.util.Log

/**
 * 键盘弹出后预热学习数据：等弹出动画结束、用最低优先级慢慢加载，用户一动手就把优先级提上来。
 * 目的是把「第一个键替整个输入法做初始化」挪到「用户还在看键盘」的那段时间里。
 */
internal object LearningWarmUp {
    private const val TAG = "CYPERF"
    /** 等键盘弹出动画结束再开始，避免跟渲染抢时间片。 */
    private const val START_DELAY_MS = 400L
    /** 两步之间让一下 CPU。 */
    private const val STEP_GAP_MS = 12L

    @Volatile private var running = false
    @Volatile private var thread: Thread? = null
    /** 已经决定要放掉数据了：还在跑的那一轮不要在下一步里把它重新载回来。 */
    @Volatile private var stopRequested = false
    /** 用户是否已经按过键。按键路上只调 [hurryUp]，所以它比「引擎里有没有输入」更早知道手指落下。 */
    @Volatile private var userStarted = false

    /** 键盘弹出时调用。重复调用无副作用。 */
    fun start(context: Context, steps: List<Pair<String, () -> Unit>>) {
        if (running) { hurryUp(); return }
        running = true
        stopRequested = false
        userStarted = false
        val t = Thread({
            // 后台优先级：CPU 紧张时调度器先停这个线程。
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            try {
                Thread.sleep(START_DELAY_MS)
                for ((name, step) in steps) {
                    if (stopRequested) break
                    val t0 = android.os.SystemClock.elapsedRealtime()
                    runCatching { step() }.onFailure { Log.w(TAG, "预热 $name 失败", it) }
                    Log.i(TAG, "预热 $name 用 ${android.os.SystemClock.elapsedRealtime() - t0}ms")
                    Thread.sleep(STEP_GAP_MS)
                }
                val sinceShow = PerfProbe.sinceKeyboardShowMs()
                Log.i(TAG, if (sinceShow >= 0) "预热完毕，距键盘弹出 ${sinceShow}ms" else "预热完毕")
            } catch (_: InterruptedException) {
            } finally {
                running = false
            }
        }, "learning-warmup")
        t.isDaemon = true
        thread = t
        t.start()
    }

    /** 用户开始打字：把预热线程提到前台，让它尽快跑完，别让按键等它。 */
    fun hurryUp() {
        userStarted = true
        val t = thread ?: return
        if (!running) return
        // 线程可能刚好在这一刻跑完，提优先级会抛异常；按键路径上不能因此崩。
        runCatching { Process.setThreadPriority(t.id.toInt(), Process.THREAD_PRIORITY_FOREGROUND) }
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
        thread?.let { t -> runCatching { t.interrupt() } }
        thread = null
        // 学习数据：联想引擎与个人 ngram 缓存、滑行校准、联想偏好。
        com.kingzcheung.xime.association.AssociationManager.releaseMemory()
        com.kingzcheung.xime.glide.PersonalGlideCalibration.releaseMemory()
        com.kingzcheung.xime.association.PersonalAssociationBooster.releaseMemory()
        // 释义词典：设置还开着也先卸掉内存，下次弹出 prepare 会按设置重新装。
        com.kingzcheung.xime.gloss.CandidateGlossary.release()
    }
}
