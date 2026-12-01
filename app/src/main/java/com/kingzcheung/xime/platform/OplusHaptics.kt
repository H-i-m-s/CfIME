package com.kingzcheung.xime.platform

import android.content.Context
import android.os.Parcelable
import android.view.View
import java.lang.reflect.Constructor
import java.lang.reflect.Method

/** OPPO 系（ColorOS / OxygenOS / realme UI）的线性马达服务名，按名字取，编译器不认识这个类。 */
private const val LINEARMOTOR_SERVICE = "linearmotor"

/** 线性马达服务类和它收的波形效果；都只在 OPPO 系 ROM 里有，所以只能反射，不能 import。 */
private const val LINEARMOTOR_CLASS = "com.oplus.os.LinearmotorVibrator"
private const val WAVEFORM_CLASS = "com.oplus.os.WaveformEffect"

/** 波形效果用内部 Builder 拼，Class.forName 里内部类写作 `外部类$内部类`。 */
private const val WAVEFORM_BUILDER_CLASS = "$WAVEFORM_CLASS\$Builder"

/** 档位数：ColorOS 的线性马达只能挑这几个整档效果，没有连续强度。 */
internal const val OPLUS_LEVELS = 4

/**
 * 档位到波形效果编号。这组数来自讯飞在 ColorOS 上的取值：1 和 4 是键盘用的两个强效果，
 * 中间两档是系统的 0/1 号默认效果。数字不按大小排序，别顺手改成「越大越强」。
 */
internal fun oplusEffectType(level: Int): Int = when (level.coerceIn(1, OPLUS_LEVELS)) {
    1 -> 68
    2 -> 0
    3 -> 1
    else -> 69
}

/**
 * OPPO / 一加 / realme 的按键触感直连。AOSP 公共通道在这些 ROM 上只会给一个通用的点击，
 * 厂商给键盘调过的波形走 LinearMotorVibrator#vibrate(WaveformEffect)；讯飞在这几家上就是反射这条路。
 *
 * 探测结果只缓存在本对象里，按键路径上不再做类查找。
 */
internal object OplusHaptics {

    /** 只验了「类在不在」的结论；null 表示还没探过。 */
    @Volatile
    private var classOnly: Boolean? = null

    /** 连 "linearmotor" 服务一起验过的结论。和类那份分开存：两边都可能被问到，一份顶不了另一份。 */
    @Volatile
    private var withService: Boolean? = null

    /**
     * 有个 activity / 服务 context 时传进来，探到的东西才够用。
     *
     * 不传 context 就看类在不在（纯 JVM 单测、还没拿到 context 的地方都能问）；传了就再摸一次真实服务：
     * 类在、服务却取不到的 ROM 上，设置页给出四档、按下去毫无反应，那是假承诺，比不给档位更糟。
     */
    fun probe(context: Context? = null): Boolean {
        if (context == null) {
            classOnly?.let { return it }
            return synchronized(this) { classOnly ?: detectClass().also { classOnly = it } }
        }
        withService?.let { return it }
        return synchronized(this) {
            withService ?: (detectClass() && detectService(context)).also { withService = it }
        }
    }

    /**
     * 系统版本够 + 线性马达类在。系统版本从 [AndroidPlatform.sdk] 读：项目里只有 [AndroidPlatform]
     * 直接读版本号，别处一律走它，探测也不能例外。
     */
    private fun detectClass(): Boolean {
        // 这个服务是 Android 11 才加的；版本不够时连类都不用找，省得在老机器上留 hidden API 日志。
        if (AndroidPlatform.sdk <= 29) return false
        return runCatching { Class.forName(LINEARMOTOR_CLASS) }.isSuccess
    }

    /** 取得到服务、而且它真是那套线性马达，才算这条通道能用。取不到或验不过都不抛异常。 */
    private fun detectService(context: Context): Boolean = runCatching {
        val service = context.getSystemService(LINEARMOTOR_SERVICE) ?: return@runCatching false
        Class.forName(LINEARMOTOR_CLASS).isInstance(service)
    }.getOrDefault(false)

    /** 可用才建句柄；服务取不到时句柄自己退化，不再往下抛。 */
    fun create(context: Context): VendorHapticHandle? =
        if (probe(context)) OplusHapticHandle(context) else null
}

/**
 * OPPO 系的一次性句柄。反射出来的构造、方法和服务对象都缓在这里，按键路径上只剩 invoke。
 *
 * ColorOS 12 起是 vibrate(WaveformEffect)，更老的 ROM 只有一个收 Parcelable 的重载：先认新的，
 * 拿不到再用旧的试一次。两条都不通就返回 false，由调用方当次降级——这条通道不是必需品。
 */
internal class OplusHapticHandle(context: Context) : VendorHapticHandle {

    private class Parts(
        val service: Any,
        val builderConstructor: Constructor<*>,
        val setEffectType: Method,
        val build: Method,
        val vibrateWithEffect: Method?,
        val vibrateLegacy: Method?
    )

    private var parts: Parts? = runCatching {
        val service = context.getSystemService(LINEARMOTOR_SERVICE) ?: return@runCatching null
        val motorClass = Class.forName(LINEARMOTOR_CLASS)
        // 厂商服务按名字取出来是个 Object，先验一下它真是那套线性马达，不是别的东西占了这个名字。
        if (!motorClass.isInstance(service)) return@runCatching null
        val waveformClass = Class.forName(WAVEFORM_CLASS)
        val builderClass = Class.forName(WAVEFORM_BUILDER_CLASS)
        Parts(
            service = service,
            builderConstructor = builderClass.getConstructor(),
            setEffectType = builderClass.getMethod("setEffectType", Int::class.javaPrimitiveType!!),
            build = builderClass.getMethod("build"),
            vibrateWithEffect = runCatching { motorClass.getMethod("vibrate", waveformClass) }.getOrNull(),
            vibrateLegacy = runCatching { motorClass.getMethod("vibrate", Parcelable::class.java) }.getOrNull()
                ?: runCatching { motorClass.getMethod("vibrate", Any::class.java) }.getOrNull()
        )
    }.getOrNull()

    override fun play(view: View?, level: Int, intensity: Int): Boolean {
        val current = parts ?: return false
        return runCatching {
            val effect = current.build.invoke(
                current.setEffectType.invoke(current.builderConstructor.newInstance(), oplusEffectType(level))
            )
            val vibrate = current.vibrateWithEffect ?: current.vibrateLegacy ?: return@runCatching false
            vibrate.invoke(current.service, effect)
            true
        }.getOrDefault(false)
    }

    override fun release() {
        // 线性马达服务是系统常驻的，没有 release；把缓存的反射对象放掉，句柄作废。
        parts = null
    }
}
