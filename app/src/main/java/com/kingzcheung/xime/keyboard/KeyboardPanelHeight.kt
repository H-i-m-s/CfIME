package com.kingzcheung.xime.keyboard

/**
 * 面板实际高度（dp）：主体高度按百分比放大，四舍五入到整 dp。纯计算，不碰 Android，方便单测。
 *
 * 三条边界：
 * 1. 百分比被传成 100 以下（设置存坏了、旧值迁移过来）时仍按主体高度算，面板不会比键盘矮；
 * 2. 可用高度不够就压到可用高度；可用高度本身比主体还矮时以主体为准，宁可顶出屏幕也不给出更矮的面板；
 * 3. 主体高度或可用高度小于等于 0 时返回 0，表示这一屏算不出高度，调用方按原样画。
 */
fun panelHeightDp(mainHeightDp: Int, percent: Int, availableHeightDp: Int): Int {
    if (mainHeightDp <= 0 || availableHeightDp <= 0) return 0
    val ceiling = maxOf(availableHeightDp, mainHeightDp)
    // 整数算再补 50，等价于四舍五入；用 Long 过一遍，极端的百分比也不会溢出。
    val scaled = (mainHeightDp.toLong() * percent + 50L) / 100L
    return scaled.coerceIn(mainHeightDp.toLong(), ceiling.toLong()).toInt()
}
