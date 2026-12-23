package com.kingzcheung.xime.settings

import android.content.Context

/**
 * 九键数字键长按气泡里的内容：上面若干行自定义字符 + 最下面一行（底部一行）。
 *
 * 两个输入框都接受任意文本：单个拉丁字母存成大写（气泡里进拼音），汉字、符号、多字符原样保留（直接上屏）。
 * 存两样，都按数字键（"2".."9"）分开，底层走 [LongPressBubbleSymbols] 的 T9 作用域：
 * - 底部一行覆盖。没有这一项 = 用布局内置的字母；存成空列表 = 用户把底部一行删空了
 *   （这个键长按不再提供底部内容；拂动输入不受影响，它走布局里那组字母）。
 * - 自定义字符。
 * 九键中文和英文的键位、字母完全一样，所以只存一套，不分中英文（和 26 键那边按布局+中英文分开是两回事）。
 */
internal object T9LongPressBubble {
    /** 自定义项上限（配合 4 个字母正好 12 格）。 */
    const val MAX_EXTRAS = 8

    /** 这个键气泡里最终放什么：[extras] 是自定义区域，[bottomItems] 是最下面一行，语义都按每项内容决定。 */
    data class Cells(val extras: List<String>, val bottomItems: List<String>)

    /** 单个 a–z / A–Z 才进拼音；其他内容（汉字、符号、多字符）直接上屏。 */
    fun isSingleLetter(value: String): Boolean =
        value.length == 1 && (value[0] in 'a'..'z' || value[0] in 'A'..'Z')

    /** 单项归一：去首尾空白；单个拉丁字母统一大写；其他内容原样保留（区分大小写）。 */
    fun normalizeItem(value: String): String {
        val trimmed = value.trim()
        return if (isSingleLetter(trimmed)) trimmed.uppercase() else trimmed
    }

    private fun normalize(values: List<String>): List<String> =
        values.map(::normalizeItem).filter { it.isNotEmpty() }.distinct()

    /** 合并：没覆盖过底部一行时用布局内置的 [builtinItems]。 */
    fun cells(context: Context, digit: String, builtinItems: List<String>): Cells =
        Cells(
            extras(context, digit)?.let(::normalize) ?: emptyList(),
            resolvedBottomItems(bottomItems(context, digit), builtinItems),
        )

    /** 底部一行覆盖；null = 没覆盖过（用布局内置的），空列表 = 用户删空了。 */
    fun bottomItems(context: Context, digit: String): List<String>? = LongPressBubbleSymbols.t9Letters(context, digit)

    /** 自定义字符；null = 没存过。 */
    fun extras(context: Context, digit: String): List<String>? = LongPressBubbleSymbols.t9Extras(context, digit)

    /** 两样一起写；[bottomItems] 传 null 表示回到布局内置的底部一行。 */
    fun save(context: Context, digit: String, bottomItems: List<String>?, extras: List<String>) =
        LongPressBubbleSymbols.saveT9(context, digit, bottomItems, extras)

    /** 删掉这一键的覆盖（底部一行回到布局内置、自定义清空）。 */
    fun remove(context: Context, digit: String) = LongPressBubbleSymbols.removeT9(context, digit)

    /** 底部一行：去首尾空白、去空行、去重（保持先后）、单个字母存大写；不截断。 */
    fun cleanBottomItems(values: List<String>): List<String> = normalize(values)

    /** 自定义区域：和底部一行同样归一，最多 [MAX_EXTRAS] 项。 */
    fun cleanExtras(values: List<String>): List<String> = normalize(values).take(MAX_EXTRAS)

    /** 没覆盖过底部一行时按内置项归一；空列表仍表示用户显式删空。 */
    fun resolvedBottomItems(override: List<String>?, builtinItems: List<String>): List<String> =
        override?.let(::normalize) ?: normalize(builtinItems)

    /** 拂动开着、底部区域隐藏时保存：保留原来的底部覆盖（没覆盖过仍是 null，显式空列表也保持空）。 */
    fun bottomItemsForSave(hideBottom: Boolean, existingOverride: List<String>?, edited: List<String>): List<String>? =
        if (hideBottom) existingOverride else cleanBottomItems(edited)
}
