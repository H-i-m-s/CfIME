package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect

/**
 * 一套字母键几何的签名：只由各键的位置号与 dp 矩形（x、y、宽、高）决定，用来判断按键重新排版之后
 * 键位到底变没变。键盘布局拿它当 remember 键：签名变了才取新的布局版本号、重造一版几何（见 TapFieldGeometry）；
 * 签名没变的重组（主题、颜色、音效这类不碰几何的改动）不重算。
 *
 * 约定：
 * - 输入已经换算成 dp（与 [TapFieldGeometry] 同一种单位），量不全、没进几何的键调用方先剔掉（见 tapFieldRectsOf）；
 * - 每个值按 0.01 dp 取整（hundredths of dp）：抹掉除以密度换算带来的浮点尾差，同时一像素的位移在现实密度下
 *   远大于一格，键位真动了签名一定不同；
 * - 按位置号升序拼接，每项写成 `位置=x,y,宽,高`，项间用 `;` 隔开，所以矩形相同则输入顺序无关、字符串相同；
 * - 没有任何键时是空串。
 *
 * 纯 Kotlin，不依赖 Android，可以直接在电脑上单测。
 */
fun tapFieldGeometrySignature(rects: Map<Int, LetterKeyRect>): String {
    if (rects.isEmpty()) return ""
    val positions = rects.keys.sorted()
    return buildString(positions.size * 32) {
        for ((index, position) in positions.withIndex()) {
            if (index > 0) append(';')
            val rect = rects.getValue(position)
            append(position).append('=')
            append(quantizeDp(rect.x)).append(',')
            append(quantizeDp(rect.y)).append(',')
            append(quantizeDp(rect.width)).append(',')
            append(quantizeDp(rect.height))
        }
    }
}

/** dp 按 0.01 dp 取整后的整数；用 Math.round 以免坏值（NaN/无穷）抛异常。 */
private fun quantizeDp(value: Float): Long = Math.round(value * 100.0)
