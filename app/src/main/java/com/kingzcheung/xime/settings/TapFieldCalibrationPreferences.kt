package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.tapmodel.TapOffsetConfig

/**
 * 按键落点校准自己的两份偏好：开关（26 键全拼，默认关）与「柔和度」。
 * 读写都只有这一处：键盘侧与设置页都从这里拿，别处不要直接认这两个键名。
 *
 * 存下来的是柔和度，不是位移场算权重用的那个幂次。幂次越大，场越接近硬边界，单颗键的修正只能在键心附近起作用；
 * 可这个方向与人的直觉相反（滑条往上推，效果反而收窄），它又无量纲、听着像长度。所以对外只露柔和度：取 1 到 20，
 * 越大越柔和，也就是单颗键的修正摊得越远。两者一一对应、相加恒为 21——柔和度 1 是幂次 20（最硬、只在近处），
 * 柔和度 20 是幂次 1（最柔、波及最远）。换算只走 [softnessToPower] 与 [powerToSoftness]，别处不要自己加一遍减一遍。
 * 位移场本身仍按幂次算，只认幂次；要交给它的一律经 [power] 或 [softnessToPower] 取。
 *
 * 为什么不放进 [com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences]：那个数据类的 `copy` / `copy$default`
 * 已经是全项目寄存器占用最紧的方法（release 包实测贴着 AGENTS「寄存器上限」红线），每加一个构造参数就多占一格，
 * 再加几个这样的开关就会撞线，撞线是运行时字节码校验失败、进程直接退出。所以这几份偏好在外面单独读写，
 * 那个数据类的字段数保持原样。
 *
 * 立刻生效靠的是 [com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.watchedKeys]：开关的键在监听名单里，
 * 改了以后正在显示的键盘会重新读一遍设置，布局随之重组。因此键盘侧只在布局时读一次（见 KeyboardLayout），
 * 不放在按键路径上——[isOn] 走的是已经在内存里的 SharedPreferences，但那也不该每按一键读一次。
 * 柔和度不进监听名单：它只在键盘刚接上时告诉模型一次（模型活在进程内存里，值此后一直跟着它）。
 */
object TapFieldCalibrationPreferences {
    /** 新键，从没发布过，不需要迁移任何旧值；读不到就是关。 */
    const val KEY = "tap_field_calibration"

    /**
     * 柔和度的键（设置里那条「柔和度」滑条）。
     *
     * 早先这里存的是幂次，键名是 `tap_field_power`；那个键不再读也不再写，留在盘上不管。柔和度这套对外说法
     * 从没发布过，旧键里即使有值也读不到，读到空就回到默认，不需要迁移。
     */
    const val SOFTNESS_KEY = "tap_field_softness"

    /** 柔和度的取值范围，与面板上那条滑条的整数档一致：越大越柔和。 */
    const val SOFTNESS_MIN = 1f
    const val SOFTNESS_MAX = 20f

    /** 柔和度与内部幂次之和：两端方向相反、一一对应，所以任一项都是这个和减去另一项。 */
    private val SOFTNESS_POWER_SUM = SOFTNESS_MIN + SOFTNESS_MAX

    /** 没调过时用配置里的幂次折过来：配置里改默认幂次，这边跟着走。 */
    private val defaultSoftness = powerToSoftness(TapOffsetConfig().fieldPower)

    fun isOn(context: Context): Boolean = SettingsPreferences.getPrefsPublic(context).getBoolean(KEY, false)

    fun setOn(context: Context, enabled: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit().putBoolean(KEY, enabled).apply()
    }

    /** 柔和度：越大越柔和。没调过就是 [defaultSoftness]，超出范围的旧值拉回两端，给界面直接用。 */
    fun softness(context: Context): Float = clamp(
        SettingsPreferences.getPrefsPublic(context).getFloat(SOFTNESS_KEY, defaultSoftness),
    )

    fun setSoftness(context: Context, softness: Float) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putFloat(SOFTNESS_KEY, clamp(softness))
            .apply()
    }

    /** 给计算侧用的幂次视图：读柔和度再换算，夹在 1 到 20。交给位移场的一律是这个。 */
    fun power(context: Context): Float = softnessToPower(softness(context))

    /** 柔和度换算成位移场的幂次；超出范围先拉回两端。 */
    fun softnessToPower(softness: Float): Float = SOFTNESS_POWER_SUM - clamp(softness)

    /** [softnessToPower] 的反函数：由幂次倒回面板上显示的柔和度。 */
    fun powerToSoftness(power: Float): Float = SOFTNESS_POWER_SUM - clamp(power)

    /** 两个量都落在 1 到 20 这一段里，只是各自的两端方向相反，所以夹的是同一段。 */
    private fun clamp(value: Float): Float = value.coerceIn(SOFTNESS_MIN, SOFTNESS_MAX)
}
