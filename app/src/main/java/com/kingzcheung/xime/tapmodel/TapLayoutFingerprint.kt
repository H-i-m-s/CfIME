package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import kotlin.math.round

/** 自定义布局统一记成这一段：用户自己起的名字不进指纹。 */
private const val CUSTOM_LAYOUT = "custom"

/** 指纹格式的版本。拼法变了就换掉，旧数据自然认不出来，不会被当成同一套键盘接着累加。 */
private const val SCHEME = "tap1"

/** 布局标识最多写这么多个字符：指纹要写进一行文本，布局标识却可能带进来很长的东西。 */
private const val MAX_ID_CHARS = 64

/**
 * 一套物理布局的指纹，形如 `tap1|kb/zh/pinyin/qwerty|2.31|42`。
 *
 * 三样东西回答「这 81 个统计属于哪块键盘」：
 * - [layoutId]：哪种 26 键布局——中文全拼、英文直接输入、自定义布局各算一套，见 [tapLayoutId]；
 * - 键盘区宽高比：竖屏、横屏、悬浮、分体这些形态的落点分布不一样，宽高比能把它们分开，取两位小数；
 * - 键宽（dp 取整）：用户把按键改宽、改了键盘高度，这里就变了。
 *
 * 只由几何和布局身份算出来，不读任何设置项，也不看主题、动画、帧率：同一套键盘每次算一模一样。
 * 量不出来时给 null——宁可这次不学，也不要拿一个假的指纹把别的键盘的数据误认成自己的。
 *
 * @param keys 各字母键的矩形（键盘根坐标，像素），只用来取键宽的中位数
 * @param keyboardWidth 键盘区宽（像素）
 * @param keyboardHeight 键盘区高（像素）
 * @param density 每 dp 多少像素，用来把键宽换成 dp
 */
fun tapLayoutFingerprint(
    layoutId: String,
    keys: Map<Char, LetterKeyRect>,
    keyboardWidth: Float,
    keyboardHeight: Float,
    density: Float,
): String? {
    if (!keyboardWidth.isFinite() || !keyboardHeight.isFinite() || keyboardWidth <= 0f || keyboardHeight <= 0f) return null
    if (!density.isFinite() || density <= 0f) return null
    val widths = keys.filterKeys { it in 'a'..'z' }.values.filter { it.measurable }.map { it.width }.sorted()
    if (widths.isEmpty()) return null
    // 取中位数而不是某颗固定的键：布局里字母键宽度并不总是一样（有的排少一颗），中位数才是「这一套键有多宽」。
    val middle = widths.size / 2
    val median = if (widths.size % 2 == 1) widths[middle] else (widths[middle - 1] + widths[middle]) / 2f
    val keyDp = round(median / density).toInt()
    if (keyDp <= 0) return null
    // 两位小数自己算，不走浮点格式化：那玩意儿跟设备语言走，换成逗号小数点时指纹会跟着变。
    val hundredths = round(keyboardWidth.toDouble() / keyboardHeight * 100.0).toInt()
    val aspect = "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
    return "$SCHEME|${sanitize(layoutId)}|$aspect|$keyDp"
}

/**
 * 布局标识：语言、方案、布局各一段，如 `kb/zh/pinyin/qwerty`。自建布局的名字换成 [CUSTOM_LAYOUT]，
 * 只按「这是自建的」分家——用户改个名字，不该把已经学到的落点丢掉。
 */
fun tapLayoutId(languageId: String, schemeId: String, layoutId: String, customLayout: Boolean): String =
    "${sanitize(languageId)}/${sanitize(schemeId)}/${if (customLayout) CUSTOM_LAYOUT else sanitize(layoutId)}"

/** 只留能安全放进一行的字符：指纹原样写进文本文件，分隔符、制表符、空白都得先换掉。 */
private fun sanitize(id: String): String = buildString {
    for (ch in id.take(MAX_ID_CHARS)) {
        append(if (ch.isLetterOrDigit() && ch.code < 128 || ch == '_' || ch == '.' || ch == '-' || ch == '/') ch else '_')
    }
}.ifEmpty { "_" }
