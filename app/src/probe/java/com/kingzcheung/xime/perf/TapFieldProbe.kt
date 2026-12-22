package com.kingzcheung.xime.perf

import android.os.SystemClock
import android.util.Log

/**
 * 按键落点校准两步的耗时：一次判定、一次结算（含把整张场摊出来那一步）。
 *
 * 只在显式传 `-Pcyime.perfProbe=true`（或打包器「装到我的设备」）时编进带 `src/probe/java` 的那个包（默认构建是 src/noprobe 的空实现），
 * 调用点在两种实现下都能编译，正式包里是空函数与常量分支，R8 会把整段去掉。
 *
 * **量的是量级，不是精确的单次耗时。** 判定一次只有几十纳秒，而取一次高精度时钟本身就要几十纳秒，
 * 单次读数被测量工具的开销污染得不成样子。所以这里只累加总耗时与次数，隔一段时间报一次平均，用累积把
 * 误差摊薄；读出来「平均零点几微秒」只说明它在纳秒到微秒这个量级上，不能当成某一次的耗时。
 *
 * 判断「有没有影响打字手感」不能靠这个数，要靠 [PerfProbe] 的按键分段计时与掉帧看门狗，在开关打开与关闭
 * 两种情况下对比。这一行数只回答「多做了多少活」。
 *
 * 判定在主线程、结算在 tap-offset 那条后台线上，两边各写各自的计数，读的时候可能差一拍：报的是量级，
 * 不值得为此加锁。
 *
 * 计数是本进程自启动以来的累计，不提供重置入口——眼下没有谁会用到它（面板看的是另一份快照），
 * 重启进程就是清零。
 */
internal object TapFieldProbe {
    /** 探针开关。这一份实现里恒为 true；不带探针的包编译的是 src/noprobe 里的同名对象，那份恒为 false。 */
    const val ENABLED = true

    private const val TAG = "CYTAP"

    /** 判定攒够多少次报一条：热路径上一天几百下，这个间隔不刷屏。 */
    private const val JUDGE_LOG_EVERY = 128L

    /** 结算攒够多少次报一条：结算本来就少（缓冲满一半才跑一次），几次就够看出平均。 */
    private const val SETTLE_LOG_EVERY = 4L

    @Volatile
    private var judgeCount = 0L

    @Volatile
    private var judgeNanos = 0L

    @Volatile
    private var settleCount = 0L

    @Volatile
    private var settleNanos = 0L

    /** 判定开始：时间戳原样交给 [judgeEnd]。 */
    fun judgeStart(): Long = SystemClock.elapsedRealtimeNanos()

    /** 判定结束：次数加一，把这一段的耗时累进总数，攒够了报一条。 */
    fun judgeEnd(started: Long) {
        val now = SystemClock.elapsedRealtimeNanos()
        judgeCount++
        judgeNanos += now - started
        if (judgeCount % JUDGE_LOG_EVERY == 0L) report()
    }

    /** 结算开始：时间戳原样交给 [settleEnd]。 */
    fun settleStart(): Long = SystemClock.elapsedRealtimeNanos()

    /** 结算结束：同上，攒够了报一条。 */
    fun settleEnd(started: Long) {
        val now = SystemClock.elapsedRealtimeNanos()
        settleCount++
        settleNanos += now - started
        if (settleCount % SETTLE_LOG_EVERY == 0L) report()
    }

    /** 一行把两件事的次数与平均报出来。 */
    private fun report() {
        val judges = judgeCount
        val settles = settleCount
        val judgeUs = if (judges == 0L) 0.0 else judgeNanos / 1_000.0 / judges
        val settleMs = if (settles == 0L) 0.0 else settleNanos / 1_000_000.0 / settles
        Log.i(TAG, "落点探针 判定 $judges 次 平均 %.1fus | 结算 $settles 次 平均 %.2fms"
            .format(judgeUs, settleMs))
    }
}
