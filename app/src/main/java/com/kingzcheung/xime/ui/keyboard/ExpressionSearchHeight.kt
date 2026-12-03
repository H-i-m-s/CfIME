package com.kingzcheung.xime.ui.keyboard

/** 搜索条的高度：一行，和一行键差不多。界面按它画，面板高度也已经把它算进去了。 */
internal const val EXPRESSION_SEARCH_BAR_HEIGHT = 48

/**
 * 搜索态表情面板的高度：一级行、二级行、搜索条之外，结果区还剩一百来 dp 放那句提示。
 * 屏幕上放不下时按「可用高度 − 主体键盘」压下来，不把键盘顶出屏幕。
 */
internal const val EXPRESSION_SEARCH_PANEL_HEIGHT = 240

/**
 * 搜索时窗口要向上多长出来的那一截。表情面板不再铺满键盘，只占键盘上方那一截，底边贴着主键盘上沿，
 * 主键盘整块露在下面打字。这一截就是「可用高度 − 主键盘高度」。
 *
 * 表情面板本来就有 [panelExtra] 那么高（面板高度按百分比放大，默认和主体键盘一样高），这里只补到
 * [EXPRESSION_SEARCH_PANEL_HEIGHT]；可用高度一共这么多，屏矮时按它能给的最大值收住，
 * 再矮就只给面板自己那一截，不会返回负数。
 */
internal fun expressionSearchExtraHeight(
    visible: Boolean,
    keyboardHeight: Int,
    available: Int,
    panelExtra: Int,
): Int {
    if (!visible) return 0
    val room = (available - keyboardHeight).coerceAtLeast(0)
    return (EXPRESSION_SEARCH_PANEL_HEIGHT.coerceAtMost(room) - panelExtra).coerceAtLeast(0)
}
