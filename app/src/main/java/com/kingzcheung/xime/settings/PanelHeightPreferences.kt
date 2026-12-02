package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.keyboard.KeyboardPanel

/**
 * 每个面板想有多高（相对主体键盘高度的百分比）的存取，见 [KeyboardPanel]。
 *
 * 键名是前缀加面板名（panel_height_percent_handwriting），和别的设置存在同一份 kime_settings 里。
 * 没存过时返回面板自己的默认百分比；存坏了（越界、以后从旧值迁移过来的数字）读出来先按面板的滑条范围夹一次，
 * 写进去之前也夹，免得设置页之外的地方写进一个滑条回不去的位置。
 */
object PanelHeightPreferences {
    const val KEY_PREFIX = "panel_height_percent_"

    fun keyOf(panel: KeyboardPanel): String = KEY_PREFIX + panel.name

    /** 读面板的百分比；没存过就是 [KeyboardPanel.defaultPercent]。 */
    fun percent(context: Context, panel: KeyboardPanel): Int =
        panel.clampPercent(SettingsPreferences.getPrefsPublic(context).getInt(keyOf(panel), panel.defaultPercent))

    /** 写面板的百分比，越界先夹到面板自己的范围里。 */
    fun setPercent(context: Context, panel: KeyboardPanel, percent: Int) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putInt(keyOf(panel), panel.clampPercent(percent))
            .apply()
    }

    /** 恢复某一项的默认：把存的值删掉，读的时候自然回到 [KeyboardPanel.defaultPercent]。 */
    fun reset(context: Context, panel: KeyboardPanel) {
        SettingsPreferences.getPrefsPublic(context).edit().remove(keyOf(panel)).apply()
    }

    /** 恢复全部面板的默认。 */
    fun resetAll(context: Context) {
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        KeyboardPanel.entries.forEach { edit.remove(keyOf(it)) }
        edit.apply()
    }
}
