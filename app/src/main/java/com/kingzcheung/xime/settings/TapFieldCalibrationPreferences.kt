package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.tapmodel.TapOffsetConfig

/**
 * 按键落点校准自己的两份偏好：开关（26 键全拼，默认关）与「影响范围」的幂次（默认取配置里的值）。
 * 读写都只有这一处：键盘侧与设置页都从这里拿，别处不要直接认这两个键名。
 *
 * 为什么不放进 [com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences]：那个数据类的 `copy` / `copy$default`
 * 已经是全项目寄存器占用最紧的方法（release 包实测贴着 AGENTS「寄存器上限」红线），每加一个构造参数就多占一格，
 * 再加几个这样的开关就会撞线，撞线是运行时字节码校验失败、进程直接退出。所以这几份偏好在外面单独读写，
 * 那个数据类的字段数保持原样。
 *
 * 立刻生效靠的是 [com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.watchedKeys]：开关的键在监听名单里，
 * 改了以后正在显示的键盘会重新读一遍设置，布局随之重组。因此键盘侧只在布局时读一次（见 KeyboardLayout），
 * 不放在按键路径上——[isOn] 走的是已经在内存里的 SharedPreferences，但那也不该每按一键读一次。
 * 幂次不进监听名单：它只在键盘刚接上时告诉模型一次（模型活在进程内存里，值此后一直跟着它）。
 */
object TapFieldCalibrationPreferences {
    /** 新键，从没发布过，不需要迁移任何旧值；读不到就是关。 */
    const val KEY = "tap_field_calibration"

    /** 幂次的键（设置里那条「影响范围」滑条）。 */
    const val POWER_KEY = "tap_field_power"

    /** 幂次的取值范围，与面板上那条滑条的整数档一致；模型本身只要求正数。 */
    const val POWER_MIN = 1f
    const val POWER_MAX = 20f

    private val defaultPower = TapOffsetConfig().fieldPower

    fun isOn(context: Context): Boolean = SettingsPreferences.getPrefsPublic(context).getBoolean(KEY, false)

    fun setOn(context: Context, enabled: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit().putBoolean(KEY, enabled).apply()
    }

    /** 上次调好的幂次；没调过就是 [TapOffsetConfig.fieldPower]，超出范围的旧值拉回两端。 */
    fun power(context: Context): Float = SettingsPreferences.getPrefsPublic(context)
        .getFloat(POWER_KEY, defaultPower)
        .coerceIn(POWER_MIN, POWER_MAX)

    fun setPower(context: Context, power: Float) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putFloat(POWER_KEY, power.coerceIn(POWER_MIN, POWER_MAX))
            .apply()
    }
}
