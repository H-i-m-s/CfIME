package com.kingzcheung.xime.ui.keyboard

/** 搜索条的高度：一行，和一行键差不多。界面按它画，面板高度也已经把它算进去了。 */
internal const val EXPRESSION_SEARCH_BAR_HEIGHT = 48

/**
 * 搜索态面板的保底高度：再矮结果区就放不下一句提示了。
 * 它只是不让面板缩得太矮；上限（可用高度减主体键盘）比它还紧时按上限来。
 */
internal const val EXPRESSION_SEARCH_MIN_PANEL_HEIGHT = 200

/**
 * 搜索时窗口要向上多长出来的那一截。
 *
 * 面板占多高跟着用户的面板高度设置走：目标就是平时表情面板的高度（主体键盘高度加 [panelExtra]，
 * 默认设置下与键盘等高，调到 130% 就跟着到 130%）。上限是「可用高度减主体键盘高度」，
 * 也就是主键盘整块留着以后上面还剩多少，屏矮时压到它，绝不把面板顶出屏幕。
 * 下限是 [EXPRESSION_SEARCH_MIN_PANEL_HEIGHT]，上限更紧时听上限的。
 *
 * 界面那边用 [panelExtra] 加上返回值还原面板占的高度，两边同一个来源。
 * 面板自己那一截要是已经占满了上面这块地方，返回 0：不再往上长。
 */
internal fun expressionSearchExtraHeight(
    visible: Boolean,
    keyboardHeight: Int,
    available: Int,
    panelExtra: Int,
): Int {
    if (!visible) return 0
    val room = (available - keyboardHeight).coerceAtLeast(0)
    val target = keyboardHeight + panelExtra
    val floor = EXPRESSION_SEARCH_MIN_PANEL_HEIGHT.coerceAtMost(room)
    val panel = target.coerceAtLeast(floor).coerceAtMost(room)
    return (panel - panelExtra).coerceAtLeast(0)
}
