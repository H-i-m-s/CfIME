package com.kingzcheung.xime.platform

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View

/** 老锤子 ROM 上唯一能给键盘用的预置效果编号：系统 VibrationEffect 里的 2 号。 */
private const val SMARTISAN_EFFECT_ID = 2

/** 档位数：只有一个效果，没有可调空间（设置页据此不给调节器）。 */
internal const val SMARTISAN_LEVELS = 1

/**
 * 锤子的按键触感。老 ROM 的系统触感里只有 2 号预置效果能当按键反馈，走标准 Vibrator 就能拿到；
 * 但这条通道覆盖极窄——后来的锤子机型换成了别家的触感实现，类和方法都可能不在。
 *
 * 所以这里不做探测：没有可靠的类或字段可以提前问，探了也只是猜。发一次失败就返回 false，
 * 调用方当次降级，属预期行为。
 */
internal object SmartisanHaptics {

    fun create(context: Context): VendorHapticHandle? = SmartisanHapticHandle(context)
}

/** 一次性句柄：只缓存 Vibrator 引用，效果对象每次现取（反射拿常量比缓存一个 Any 更清楚）。 */
internal class SmartisanHapticHandle(context: Context) : VendorHapticHandle {

    private val vibrator: Vibrator? = runCatching {
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }.getOrNull()

    override fun play(view: View?, level: Int, intensity: Int): Boolean {
        val target = vibrator ?: return false
        return runCatching {
            // VibrationEffect.get(int) 在 SDK 里没公开，新系统还会按 hidden API 拦；拿不到就当没这条通道。
            val effect = Class.forName("android.os.VibrationEffect")
                .getMethod("get", Int::class.javaPrimitiveType!!)
                .invoke(null, SMARTISAN_EFFECT_ID) as? VibrationEffect ?: return@runCatching false
            target.vibrate(effect)
            true
        }.getOrDefault(false)
    }

    override fun release() {
        // Vibrator 是系统服务，没有 release。
    }
}
