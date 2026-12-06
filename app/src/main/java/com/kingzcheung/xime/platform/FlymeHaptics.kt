package com.kingzcheung.xime.platform

import android.view.View

/** Flyme 的私有特性表，只有魅族 ROM 里有这个类；马达有没有也做成里面的一条特性。 */
private const val FLYME_FEATURE_CLASS = "flyme.config.FlymeFeature"

/** 表示这台机器带触感马达的静态布尔字段。读不到或为 false 就当没有这条通道。 */
private const val FLYME_MOTOR_FIELD = "SHELL_HAPTICFEEDBACK_MOTOR"

/** 档位数：Flyme 给键盘留了五个私有触感编号，没有连续强度。 */
internal const val FLYME_LEVELS = 5

/**
 * 档位到魅族触感编号。这几个数是 Flyme 的私有 HapticFeedbackConstants，AOSP 里没有对应常量，
 * 只能按讯飞在魅族机型上的取值照搬；1 最轻、5 最重。
 */
internal fun flymeHapticId(level: Int): Int = when (level.coerceIn(1, FLYME_LEVELS)) {
    1 -> 22502
    2 -> 31022
    3 -> 31008
    4 -> 30900
    else -> 31003
}

/**
 * 魅族的按键触感。Flyme 没有给第三方输入法开放触感服务，但 View.performHapticFeedback 收的是私有编号，
 * 传对了系统就按自家调好的波形震——所以这条通道不需要任何服务对象，只要 View。
 */
internal object FlymeHaptics {

    @Volatile
    private var cached: Boolean? = null

    /** 只读一次静态字段；读不到（非魅族、字段改名）都算不可用，不抛异常。 */
    fun probe(): Boolean {
        cached?.let { return it }
        return synchronized(this) { cached ?: detect().also { cached = it } }
    }

    private fun detect(): Boolean = runCatching {
        Class.forName(FLYME_FEATURE_CLASS).getField(FLYME_MOTOR_FIELD).getBoolean(null)
    }.getOrDefault(false)

    fun create(): VendorHapticHandle? = if (probe()) FlymeHapticHandle() else null
}

/** 没有可缓存的系统服务，句柄只是把档位翻译成编号；没有 View 就发不出去。 */
internal class FlymeHapticHandle : VendorHapticHandle {

    // Flyme 的触感经由 View 下发，只能在主线程调，不能放到后台线程。
    override val requiresMainThread: Boolean get() = true

    override fun play(view: View?, level: Int, intensity: Int): Boolean {
        // 这条通道走的就是 View 的私有触感，没有 View 只能返回 false 让调用方降级。
        val target = view ?: return false
        return target.performHapticFeedback(flymeHapticId(level))
    }

    override fun release() {
        // 没有服务句柄要释放。
    }
}
