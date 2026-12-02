package com.kingzcheung.xime.keyboard

/**
 * 这一屏输入法最多能放多高（dp）：屏幕高依次减去状态栏、导航栏（或手势条）、键盘底部留白，
 * 悬浮时再减去底部拖条（不悬浮传 0）。全项目要判断「能放多高」都从这里取，别各处自己减一遍。
 * 数据异常减到 0 或负数时返回 1，让调用方还能铺出一条，不至于算出 0 高的空白。
 */
fun availableImeHeightDp(
    screenHeightDp: Int,
    statusBarHeightDp: Int,
    navigationBarHeightDp: Int,
    bottomGapDp: Int,
    floatingDragBarHeightDp: Int,
): Int = (screenHeightDp - statusBarHeightDp - navigationBarHeightDp - bottomGapDp - floatingDragBarHeightDp)
    .coerceAtLeast(1)
