package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect

/** 量出来的矩形能不能用来算：缺项、量出无穷大或 NaN、零宽零高的都不算。 */
internal val LetterKeyRect.measurable: Boolean
    get() = x.isFinite() && y.isFinite() && width.isFinite() && height.isFinite() && width > 0f && height > 0f

/** 键中心的横坐标（键盘根坐标）。 */
internal val LetterKeyRect.centerX: Float get() = x + width / 2f

/** 键中心的纵坐标（键盘根坐标）。 */
internal val LetterKeyRect.centerY: Float get() = y + height / 2f
