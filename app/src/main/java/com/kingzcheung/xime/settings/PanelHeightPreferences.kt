package com.kingzcheung.xime.settings

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import com.kingzcheung.xime.keyboard.KeyboardPanel

/**
 * 每个面板想有多高（相对主体键盘高度的百分比）的存取，见 [KeyboardPanel]。
 *
 * 键名是前缀加面板名（panel_height_percent_handwriting），和别的设置存在同一份 kime_settings 里。
 * 没存过时返回面板自己的默认百分比；存坏了（越界、以后从旧值迁移过来的数字）读出来先按面板的滑条范围夹一次，
 * 写进去之前也夹，免得设置页之外的地方写进一个滑条回不去的位置。
 *
 * 另有「所有面板统一高度」：开着时 [percent] 一律返回总控那个值，[storedPercent] 仍读单项自己的。
 * 这样键盘那边照旧只问 [percent]，不用知道总控存在；设置页要把两者分开摆时问 [storedPercent]。
 */
object PanelHeightPreferences {
    const val KEY_PREFIX = "panel_height_percent_"

    /** 「所有面板统一高度」的开关与它的百分比。名字跟单项的键一样带前缀，方便一起认。 */
    const val KEY_UNIFIED = "panel_height_unified"
    const val DEFAULT_UNIFIED = false
    const val KEY_UNIFIED_PERCENT = "panel_height_unified_percent"

    /** 总控滑条打开时停的值：没调过就是和键盘一样高。 */
    const val DEFAULT_UNIFIED_PERCENT = 100

    /** 总控滑条的范围与步长：取所有单项的并集（100..200、步长 5），各面板能到哪儿它就到哪儿。 */
    val unifiedRange: IntRange =
        KeyboardPanel.entries.minOf { it.minPercent }..KeyboardPanel.entries.maxOf { it.maxPercent }
    val unifiedStep: Int = KeyboardPanel.entries.maxOf { it.stepPercent }

    /**
     * 改动的版本号。设置页改完要立刻影响键盘，但键盘那边是另一套 Composition，写进 SharedPreferences 不会被它察觉；
     * 让它们读这个 Compose 状态，改值时自增一次，键盘里把它当 remember 的 key 就会重算高度。
     * 只是个计数器，值本身没有意义。
     */
    private val revisionState = mutableIntStateOf(0)
    val revision: Int get() = revisionState.intValue

    private fun bumpRevision() { revisionState.intValue++ }

    fun keyOf(panel: KeyboardPanel): String = KEY_PREFIX + panel.name

    /** 读面板的百分比：总控开着就是总控值（按这个面板的上限夹一次），关着是它自己存的；没存过是默认值。 */
    fun percent(context: Context, panel: KeyboardPanel): Int =
        if (unifiedAll(context)) panel.clampPercent(unifiedPercent(context)) else storedPercent(context, panel)

    /** 只读这一项自己存的百分比，不看总控：设置页要把单项值和总控值分开摆时用。 */
    fun storedPercent(context: Context, panel: KeyboardPanel): Int =
        panel.clampPercent(SettingsPreferences.getPrefsPublic(context).getInt(keyOf(panel), panel.defaultPercent))

    /** 写面板的百分比，越界先夹到面板自己的范围里。总控开着时也照写：关掉总控后这仍是那一项自己的值。 */
    fun setPercent(context: Context, panel: KeyboardPanel, percent: Int) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putInt(keyOf(panel), panel.clampPercent(percent))
            .apply()
        bumpRevision()
    }

    /** 恢复某一项的默认：把存的值删掉，读的时候自然回到 [KeyboardPanel.defaultPercent]。总控不动。 */
    fun reset(context: Context, panel: KeyboardPanel) {
        SettingsPreferences.getPrefsPublic(context).edit().remove(keyOf(panel)).apply()
        bumpRevision()
    }

    /** 恢复全部面板的默认。总控不动。 */
    fun resetAll(context: Context) {
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        KeyboardPanel.entries.forEach { edit.remove(keyOf(it)) }
        edit.apply()
        bumpRevision()
    }

    /** 「所有面板统一高度」开着没有。 */
    fun unifiedAll(context: Context): Boolean =
        SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_UNIFIED, DEFAULT_UNIFIED)

    fun setUnifiedAll(context: Context, unified: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit().putBoolean(KEY_UNIFIED, unified).apply()
        bumpRevision()
    }

    /** 总控的百分比，夹到 [unifiedRange] 里。 */
    fun unifiedPercent(context: Context): Int =
        SettingsPreferences.getPrefsPublic(context).getInt(KEY_UNIFIED_PERCENT, DEFAULT_UNIFIED_PERCENT)
            .coerceIn(unifiedRange)

    fun setUnifiedPercent(context: Context, percent: Int) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putInt(KEY_UNIFIED_PERCENT, percent.coerceIn(unifiedRange))
            .apply()
        bumpRevision()
    }
}
