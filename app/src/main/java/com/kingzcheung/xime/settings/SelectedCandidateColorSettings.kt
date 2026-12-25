package com.kingzcheung.xime.settings

/**
 * 「首选词字色」的来源（设置 › 候选词 › 首选词字色），见 [SettingsPreferences.selectedCandidateColorSettings]。
 * 只管「突出显示选中词」开启时选中的首选词用什么字色；关闭时选中项只用底色，不读这一项。
 */
enum class SelectedCandidateColorMode {
    /** 自动：皮肤显式设了首选词色就用皮肤色，否则按普通候选字色、候选栏底色与强调色自动配一个清楚又和普通字分得开的颜色。 */
    AUTO,
    /** 自定义：浅色、深色共用同一个颜色。 */
    CUSTOM_UNIVERSAL,
    /** 自定义：浅色、深色各用各的颜色。 */
    CUSTOM_SEPARATE,
}

/**
 * 「首选词字色」设置快照。色值都是 ARGB，null 表示这一档还没设过自定义色
 * （自定义模式下没设色的那一档按自动配色兜底，不回退皮肤色）。
 */
data class SelectedCandidateColorSettings(
    val mode: SelectedCandidateColorMode = SelectedCandidateColorMode.AUTO,
    val universalArgb: Int? = null,
    val lightArgb: Int? = null,
    val darkArgb: Int? = null,
) {
    /** 当前模式在 [isDark] 这一档生效的自定义色；自动模式或那一档还没设过自定义色时为 null。 */
    fun customArgbFor(isDark: Boolean): Int? = when (mode) {
        SelectedCandidateColorMode.AUTO -> null
        SelectedCandidateColorMode.CUSTOM_UNIVERSAL -> universalArgb
        SelectedCandidateColorMode.CUSTOM_SEPARATE -> if (isDark) darkArgb else lightArgb
    }
}
