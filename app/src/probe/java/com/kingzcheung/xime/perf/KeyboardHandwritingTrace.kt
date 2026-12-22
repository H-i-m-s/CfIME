package com.kingzcheung.xime.perf

import android.os.SystemClock
import android.util.Log
import com.kingzcheung.xime.util.FileLogger
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * 键盘手写诊断探针：把「手写一笔、紧接着打字，候选栏里冒出写不出删不掉的手写候选」那一刻的状态记下来。
 *
 * 只在显式传 `-Pcyime.perfProbe=true`（或打包器「装到我的设备」）时编进带 `src/probe/java` 的那个包；默认构建是 src/noprobe 的空实现，
 * 调用点在两种实现下都能编译，正式包里是空函数与常量分支，R8 会把整段去掉（类本身不进字节码）。
 *
 * 四条纪律：
 * 1. 只读。不改任何判定、时序、状态对象与内存结构，只在事件发生的位置取当时的数。
 * 2. 调用线程只碰内存。被诊断的就是时序问题，探针自己插进去的十几毫秒会把判定时间线整体挪走，
 *    所以这里一律不打开文件、不 write、不 flush；全部文件操作在 [writerLoop] 那条专用线程上做。
 * 3. 只记状态、长度、条数。不记按键上的字、编码内容、候选文字。
 * 4. 本类不读 Compose 状态：入参都是调用点已经算好的局部值，不给组合函数加订阅、不改重组行为。
 *
 * 记录策略：内存里常驻一个 [RING] 条的环形缓冲，平时只进缓冲。一次键盘手写会话开始时把缓冲里
 * 还没交出去的那一段交给写线程（这样能看到手写开始之前的组合状态），之后继续追加。
 *
 * 记录窗口的范围是「会话进行中，或者会话结束后 [TAIL_MS] 毫秒以内」：会话结束只设截止时刻，
 * 窗口照旧开着，尾巴上那几秒里按的删除键、看的候选栏都要记下来；到点才由写线程 flush、关文件、
 * 把窗口复位。这期间再开一次会话会取消截止时刻，沿用同一条流。
 *
 * 文件写在 [FileLogger] 管理的那本日志目录下，单独一个 [FILE_NAME]，不混进现有日志。
 */
internal object KeyboardHandwritingTrace {
    /** 探针开关。这一份实现里恒为 true；不带探针的包编译的是 src/noprobe 里的同名对象，那份恒为 false。 */
    const val ENABLED = true

    const val TAG = "CyIMEHandwrite"

    private const val FILE_NAME = "handwrite_trace.log"

    /** 环形缓冲条数。 */
    private const val RING = 300

    /** 会话结束后再记这么久就停止写盘（留出看候选栏、按删除键的时间）。 */
    private const val TAIL_MS = 8000L

    /** 本文件超过这么大就在下次开写时清掉重来：诊断文件不需要保留历史。 */
    private const val MAX_FILE_BYTES = 2L * 1024 * 1024

    /** 一次唤醒最多写这么多行：一次 write、一次 flush。 */
    private const val BATCH = 64

    /**
     * 只保护下面这几个内存结构，绝不跨 IO 持有。
     * 写线程等活干用同一把锁上的 [signal]，等的时候锁是放开的。
     */
    private val lock = ReentrantLock()
    private val signal = lock.newCondition()

    private val ring = ArrayDeque<String>(RING)

    /** 等着写盘的行。窗口打开时 record 会往里放，写线程整批取走。 */
    private val pending = ArrayDeque<String>()

    /** 已记录的行数与已交给写线程的行数：用来算「缓冲里还有多少行没交出去」。 */
    private var seq = 0L
    private var queuedSeq = 0L

    /**
     * 会话是否进行中（起笔到识别落地）。窗口是「会话进行中，或者还没到 [deadlineMs]」，
     * 两个条件任一成立就记：尾巴那几秒里的事件正是要看的，不能一抬手就断。
     * 窗口外只进环形缓冲，不写盘、不刷 logcat（那条路是打字热路径）。
     */
    private var sessionActive = false

    /** 会话结束后记到这个时刻（[SystemClock.elapsedRealtime]）；0 表示没有截止时刻。 */
    private var deadlineMs = 0L

    /** 写线程，懒启动一次，之后一直活着等活干（daemon）。 */
    private var writer: Thread? = null

    private val startAt = SystemClock.elapsedRealtime()

    /** 最近一次报告的手写相位，给按键事件带上「当时手写在做什么」。 */
    @Volatile
    private var lastPhase = "idle"

    // ---- 1. 组合状态翻转 ----
    fun composition(composing: Boolean, codeLength: Int, preeditLength: Int) {
        record("comp", "composing=${flag(composing)} code=$codeLength preedit=$preeditLength")
    }

    // ---- 2. 手写会话相位变化 ----
    fun phase(phase: String, source: String, strokes: Int, pending: Int) {
        lastPhase = phase
        record("phase", "phase=$phase src=$source strokes=$strokes pending=$pending")
    }

    // ---- 3. 会话开始与结束 ----
    fun sessionBegin(strokes: Int) {
        openWindow()
        record("session", "event=begin strokes=$strokes")
    }

    fun sessionEnd(reason: String, strokes: Int) {
        record("session", "event=end reason=$reason strokes=$strokes")
        // 只设截止时刻，不关窗口：尾巴上那几秒里按的删除键、看的候选栏都要记下来。
        lock.withLock {
            sessionActive = false
            deadlineMs = SystemClock.elapsedRealtime() + TAIL_MS
            signal.signalAll()
        }
    }

    // ---- 4. 手写判定结果 ----
    /** [region] 是起笔落到的区域；抑制期内没有区域，传 `suppressed`。 */
    fun judgeDown(decision: String, region: String, inSession: Boolean) {
        record("judge", "event=down decision=$decision region=$region session=${flag(inSession)}")
    }

    fun judgeClaim(where: String) {
        record("judge", "event=claim where=$where")
    }

    fun judgeUp(claim: Boolean, candidateOnUp: Boolean, toKeys: Boolean) {
        record(
            "judge",
            "event=up claim=${flag(claim)} candOnUp=${flag(candidateOnUp)} toKeys=${flag(toKeys)}"
        )
    }

    // ---- 5. 抑制期 ----
    fun suppressOpen(windowMs: Long, state: String) {
        record("suppress", "event=open window=$windowMs state=$state")
    }

    fun suppressHit(remainingMs: Long) {
        record("suppress", "event=hit remain=$remainingMs")
    }

    // ---- 6. 识别结果落地 ----
    fun recognition(preview: Boolean, segments: Int, composing: Boolean, codeLength: Int) {
        record(
            "recognize",
            "kind=${if (preview) "preview" else "final"} segments=$segments " +
                "composing=${flag(composing)} code=$codeLength"
        )
    }

    // ---- 7. 候选队列 ----
    /**
     * [source] 是这次刷新的来源：`preview`（边写边识别的预览）、`append`（定稿追加）、
     * `delete`（摘掉一个）、`clear`（清空）。
     * 同时带上编码与预编辑长度：一次复现里直接看出「输入框里还留着编码」。
     */
    fun queue(source: String, preview: Int, confirmed: Int, pending: Int, codeLength: Int, preeditLength: Int) {
        record(
            "queue",
            "src=$source preview=$preview confirmed=$confirmed pending=$pending " +
                "code=$codeLength preedit=$preeditLength"
        )
    }

    // ---- 8/12. 候选栏分派 ----
    /**
     * [engineCandidates] 是候选状态里那份引擎候选的条数，[associations] 是联想候选的条数：
     * 手写候选有没有压住打字的候选或联想，看这两个数与 [candidates] 的关系。
     */
    fun barDispatch(
        branch: String,
        candidates: Int,
        engineCandidates: Int,
        associations: Int,
        showHandwriting: Boolean,
        handwritingSource: Boolean,
    ) {
        record(
            "bar",
            "branch=$branch cands=$candidates engine=$engineCandidates assoc=$associations " +
                "show=${flag(showHandwriting)} hwSource=${flag(handwritingSource)}"
        )
    }

    // ---- 9. 按键 ----
    /**
     * [isDelete] / [isBackspace] 只回答「这个键名是不是这两个」，不把键名本身写进来：
     * 字母键的名字就是用户按的字。
     *
     * [pending] 是还没确认的笔数，[confirmed] 是已定稿的候选数：[drawn] 有东西而这两个都为 0 时，
     * 候选栏上是边写边识别的预览（写字快、停顿识别没跑出来）。
     */
    fun key(
        category: String,
        isDelete: Boolean,
        isBackspace: Boolean,
        handwriting: Boolean,
        pending: Int,
        confirmed: Int,
        drawn: Int,
        swallowed: Boolean,
    ) {
        record(
            "key",
            "cat=$category isDelete=${flag(isDelete)} isBackspace=${flag(isBackspace)} " +
                "hw=${flag(handwriting)} phase=$lastPhase pending=$pending confirmed=$confirmed " +
                "drawn=$drawn swallowed=${flag(swallowed)}"
        )
    }

    // ---- 10. 清手写 ----
    fun clear(reason: String, candidates: Int) {
        record("clear", "reason=$reason cands=$candidates")
    }

    // ---- 11. 引擎派发与回到界面层 ----
    fun engineDispatch() {
        record("engine", "stage=dispatch")
    }

    fun candidateToUi() {
        record("engine", "stage=ui")
    }

    private fun flag(value: Boolean) = if (value) 1 else 0

    /**
     * 追加一行。调用线程上只做三件事：进环形缓冲、进待写队列、唤醒写线程——没有文件操作。
     *
     * 窗口“开着”指「会话进行中，或者还没到截止时刻」；窗口外只进环形缓冲，不写盘也不刷 logcat。
     */
    private fun record(event: String, fields: String) {
        if (!ENABLED) return
        val now = SystemClock.elapsedRealtime()
        val line = "+" + (now - startAt) + " " + event + " " + fields
        var open = false
        lock.withLock {
            seq++
            ring.addLast(line)
            while (ring.size > RING) ring.removeFirst()
            // 判定与入队在同一把锁里，免得截止时刻刚好跨过去时进出不一致。
            open = sessionActive || (deadlineMs != 0L && now < deadlineMs)
            if (open) {
                pending.addLast(line)
                queuedSeq = seq
                signal.signalAll()
            }
        }
        if (open) Log.i(TAG, line)
    }

    /**
     * 会话开始：把环形缓冲里还没交出去的那一段放进待写队列。
     *
     * 只在内存里搬字符串，调用线程立即返回；文件由写线程打开。
     */
    private fun openWindow() {
        lock.withLock {
            if (sessionActive) return
            sessionActive = true
            deadlineMs = 0L
            // 环形缓冲末尾 unqueued 条是还没交出去的；更早的已经在上一轮写过了。
            val unqueued = (seq - queuedSeq).coerceAtMost(ring.size.toLong()).toInt()
            for (index in ring.size - unqueued until ring.size) pending.addLast(ring[index])
            queuedSeq = seq
            if (writer == null) {
                writer = Thread({ writerLoop() }, "handwriting-trace").apply {
                    isDaemon = true
                    start()
                }
            }
            signal.signalAll()
        }
    }

    /**
     * 写线程：整批取走待写队列，一次 write、一次 flush。
     *
     * 文件在这里打开、在这里关闭；尾巴的截止时刻到了也由它收尾（flush、关文件、复位窗口）。
     * 锁只在取行与判断截止时刻时短暂持有，写盘全程在锁外。
     */
    private fun writerLoop() {
        var out: OutputStreamWriter? = null
        val batch = ArrayList<String>(BATCH)
        while (true) {
            var close = false
            var waitMs = -1L
            batch.clear()
            lock.withLock {
                if (pending.isEmpty()) {
                    val deadline = deadlineMs
                    if (deadline == 0L) {
                        waitMs = -1L
                    } else {
                        val left = deadline - SystemClock.elapsedRealtime()
                        if (left <= 0L) {
                            // 尾巴也走完了：窗口与截止时刻一起复位，下一轮重新从会话开始算。
                            deadlineMs = 0L
                            sessionActive = false
                            close = out != null
                        } else {
                            waitMs = left
                        }
                    }
                } else {
                    while (pending.isNotEmpty() && batch.size < BATCH) batch.add(pending.removeFirst())
                }
            }
            if (close) {
                runCatching { out?.flush() }
                runCatching { out?.close() }
                out = null
                continue
            }
            if (batch.isEmpty()) {
                try {
                    lock.withLock {
                        // 持锁再看一次待写队列：上面那次解锁到这次加锁之间可能刚有行进来，
                        // 那一下的通知会落空，这里必须先判空再等，否则最后一批会一直等着下一次事件。
                        if (pending.isEmpty()) {
                            if (waitMs < 0L) signal.await() else signal.await(waitMs, TimeUnit.MILLISECONDS)
                        }
                    }
                } catch (_: InterruptedException) {
                    return
                }
                continue
            }
            if (out == null) out = openWriter()
            val stream = out ?: continue
            try {
                val text = StringBuilder(batch.size * 56)
                for (line in batch) text.append(line).append('\n')
                stream.write(text.toString())
                stream.flush()
            } catch (_: Throwable) {
                // 写失败就放弃这条流，下一批重新打开；不再反复抛。
                runCatching { stream.close() }
                out = null
            }
        }
    }

    /** 日志目录复用 [FileLogger] 那一份（它负责建目录、轮转与清理），本类只往里面加一个文件。 */
    private fun openWriter(): OutputStreamWriter? {
        return try {
            val dir = FileLogger.getCurrentLogFile()?.parentFile ?: return null
            val file = File(dir, FILE_NAME)
            if (file.exists() && file.length() > MAX_FILE_BYTES) file.delete()
            OutputStreamWriter(FileOutputStream(file, true), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }
}
