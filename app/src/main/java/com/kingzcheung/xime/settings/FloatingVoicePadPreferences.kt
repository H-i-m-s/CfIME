package com.kingzcheung.xime.settings

import android.content.Context

/**
 * 悬浮语音小键盘（语音条 / 单钮球）的偏好。
 *
 * 目前只有「当前是否处于悬浮语音小键盘」这一项活跃标记，横竖屏各存一份，防止两个方向互相串台。
 * 键名与 CJIME 一致（floating_voice_pad_active_portrait / floating_voice_pad_active_landscape），
 * 存在 CfIME 自己的设置文件里（[SettingsPreferences.getPrefsPublic]）。
 * 形态、位置、皮肤等其余偏好在组件本体接入时再补到这里。
 */
object FloatingVoicePadPreferences {
    private const val KEY_ACTIVE_PORTRAIT = "floating_voice_pad_active_portrait"
    private const val KEY_ACTIVE_LANDSCAPE = "floating_voice_pad_active_landscape"

    /** 横竖屏独立记忆是否处于悬浮语音小键盘。 */
    fun isActive(context: Context, isLandscape: Boolean): Boolean {
        val key = if (isLandscape) KEY_ACTIVE_LANDSCAPE else KEY_ACTIVE_PORTRAIT
        return SettingsPreferences.getPrefsPublic(context).getBoolean(key, false)
    }

    fun setActive(context: Context, isLandscape: Boolean, active: Boolean) {
        val key = if (isLandscape) KEY_ACTIVE_LANDSCAPE else KEY_ACTIVE_PORTRAIT
        SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(key, active)
            .apply()
    }
}
