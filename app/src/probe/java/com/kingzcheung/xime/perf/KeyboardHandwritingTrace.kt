package com.kingzcheung.xime.perf

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.kingzcheung.xime.util.FileLogger
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter

/**
 * 键盘手写诊断探针：把「手写一笔、紧接着打字，候选栏里冒出写不出删不掉的手写候选」那一刻的状态记下来。
 *
 * 只编进带 `src/probe/java` 的那个包；打包器出正式包时用 -Pcyime.perfProbe=false 换成 src/noprobe 的空实现，
 * 调用点在两种实现下都能编译，正式包里是空函数与常量分支，R8 会把整段去掉（类本身不进字节码）。
 *
 * 三条纪律：
 * 1. 只读。不改任何判定、时序、状态对象与内存结构，只在事件发生的位置取当时的数。
 * 2. 只记状态、长度、条数。不记按键上的字、编码内容、候选文字。
 * 3. 调用点传入的都是已经算好的局部值（回调、副作用、事件处理里读到的），本类自己不去读 Compose 状态，
 *    因此不会给组合函数多加订阅、不改重组行为。
 *
 * 记录策略：内存里常驻一个 [RING] 条的环形缓冲，平时只进缓冲。一次键盘手写会话开始时把缓冲里已有的内容
 * 先写盘（这样能看到手写开始之前的组合状态），之后继续追加，会话结束后再跟 [TAIL_MS] 毫秒停止。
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

    /** 会话结束后再记这么久就停止写盘（缓冲照常留）。 */
    private const val TAIL_MS = 3000L

    /** 本文件超过这么大就在下次开写时清掉重来：诊断文件不需要保留历史。 */
    private const val MAX_FILE_BYTES = 2L * 1024 * 1024

    private val lock = Any()
    private val ring = ArrayDeque<String>(RING)
    private val startAt = SystemClock.elapsedRealtime()

    /** 正在写盘的那条流；null 表示当前不在记录窗口内（只在内存缓冲里）。 */
    private var writer: OutputStreamWriter? = null

    /** 最近一次报告的手写相位，给按键事件带上「当时手写在做什么」。 */
    @Volatile
    private var lastPhase = "idle"

    private val handler: Handler? by lazy {
        // 单元测试（JVM）里没有主线程 Looper：拿不到就不排定时，只影响「会话结束后跟 3 秒停止」这一步。
        runCatching { Handler(Looper.getMainLooper()) }.getOrNull()
    }
    private val stopTask = Runnable { stopWriting() }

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
        scheduleStop()
    }

    // ---- 4. 手写判定结果 ----
    fun judgeDown(decision: String, inSession: Boolean) {
        record("judge", "event=down decision=$decision session=${flag(inSession)}")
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
    fun queue(preview: Int, confirmed: Int, pending: Int) {
        record("queue", "preview=$preview confirmed=$confirmed pending=$pending")
    }

    // ---- 8/12. 候选栏分派 ----
    fun barDispatch(branch: String, showHandwriting: Boolean, handwritingSource: Boolean, candidates: Int) {
        record(
            "bar",
            "branch=$branch cands=$candidates show=${flag(showHandwriting)} " +
                "hwSource=${flag(handwritingSource)}"
        )
    }

    // ---- 9. 按键 ----
    fun key(category: String, handwriting: Boolean, pending: Int, drawn: Int, swallowed: Boolean) {
        record(
            "key",
            "cat=$category hw=${flag(handwriting)} phase=$lastPhase pending=$pending " +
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

    /** 追加一行：进环形缓冲；处于记录窗口内时同时写盘。 */
    private fun record(event: String, fields: String) {
        if (!ENABLED) return
        val line = "+" + (SystemClock.elapsedRealtime() - startAt) + " " + event + " " + fields
        Log.i(TAG, line)
        synchronized(lock) {
            ring.addLast(line)
            while (ring.size > RING) ring.removeFirst()
            val out = writer ?: return
            try {
                out.write(line)
                out.write("\n")
                out.flush()
            } catch (_: Throwable) {
                // 写盘失败就退回只留内存缓冲，不再反复抛。
                runCatching { out.close() }
                writer = null
            }
        }
    }

    /** 会话开始：把缓冲里已有的内容先落盘，再保持追加。 */
    private fun openWindow() {
        handler?.removeCallbacks(stopTask)
        synchronized(lock) {
            if (writer != null) return
            val out = openWriter() ?: return
            writer = out
            try {
                for (line in ring) {
                    out.write(line)
                    out.write("\n")
                }
                out.flush()
            } catch (_: Throwable) {
                runCatching { out.close() }
                writer = null
            }
        }
    }

    /** 会话结束后跟 [TAIL_MS] 再停：这段时间里接着来的事件仍然值得记。 */
    private fun scheduleStop() {
        val target = handler ?: return
        target.removeCallbacks(stopTask)
        target.postDelayed(stopTask, TAIL_MS)
    }

    private fun stopWriting() {
        synchronized(lock) {
            val out = writer ?: return
            writer = null
            runCatching { out.flush() }
            runCatching { out.close() }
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
