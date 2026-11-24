package com.kingzcheung.xime.settings

import android.content.Context

/**
 * 九键数字键长按气泡里的内容：上面若干行自定义字符（选中直接上屏）+ 最下面一行本键字母（选中进拼音）。
 *
 * 存两样，都按数字键（"2".."9"）分开：
 * - `letters:<数字键>`：这一键的字母覆盖。没有这一项 = 用布局内置的字母；存成空列表 = 用户把字母删空了
 *   （这个键长按不再提供拼音字母，只剩自定义字符；拂动输入不受影响，它走布局里那组字母）。
 * - `extras:<数字键>`：自定义字符。
 * 九键中文和英文的键位、字母完全一样，所以只存一套，不分中英文（和 26 键那边 zh/en 分开是两回事）。
 */
internal object T9LongPressBubble {
    private const val PREFIX_LETTERS = "t9_long_press_letters:"
    private const val PREFIX_EXTRAS = "t9_long_press_extras:"

    /** 自定义项上限（配合 4 个字母正好 12 格）。 */
    const val MAX_EXTRAS = 8

    /** 这个键气泡里最终放什么：[extras] 是直接上屏的字符，[letters] 是进拼音的字母。 */
    data class Cells(val extras: List<String>, val letters: List<String>)

    /** 合并：没覆盖过字母时用布局内置的 [builtinLetters]。 */
    fun cells(context: Context, digit: String, builtinLetters: List<String>): Cells =
        Cells(extras(context, digit) ?: emptyList(), letters(context, digit) ?: builtinLetters.map { it.uppercase() })

    /** 字母覆盖；null = 没覆盖过（用布局内置的），空列表 = 用户删空了。 */
    fun letters(context: Context, digit: String): List<String>? = read(context, PREFIX_LETTERS + digit)

    /** 自定义字符；null = 没存过。 */
    fun extras(context: Context, digit: String): List<String>? = read(context, PREFIX_EXTRAS + digit)

    /** 两样一起写；[letters] 传 null 表示回到布局内置的字母。 */
    fun save(context: Context, digit: String, letters: List<String>?, extras: List<String>) {
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        if (letters == null) edit.remove(PREFIX_LETTERS + digit)
        else edit.putString(PREFIX_LETTERS + digit, LongPressBubbleSymbols.encode(letters))
        edit.putString(PREFIX_EXTRAS + digit, LongPressBubbleSymbols.encode(extras))
        check(edit.commit()) { "无法保存九键长按气泡" }
    }

    /** 删掉这一键的覆盖（字母回到布局内置、自定义清空）。 */
    fun remove(context: Context, digit: String) {
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        edit.remove(PREFIX_LETTERS + digit)
        edit.remove(PREFIX_EXTRAS + digit)
        check(edit.commit()) { "无法恢复九键长按气泡" }
    }

    /** 字母：只留单个 a–z / A–Z，去首尾空白、去重（保持先后），统一存大写（气泡里显示小写）。 */
    fun cleanLetters(values: List<String>): List<String> =
        values.map { it.trim() }
            .filter { value -> value.length == 1 && (value[0] in 'a'..'z' || value[0] in 'A'..'Z') }
            .map { it.uppercase() }
            .distinct()

    /** 自定义字符：去空行、去首尾空白、去重、去分隔符，最多 [MAX_EXTRAS] 项。 */
    fun cleanExtras(values: List<String>): List<String> =
        LongPressBubbleSymbols.clean(values).take(MAX_EXTRAS)

    private fun read(context: Context, id: String): List<String>? =
        SettingsPreferences.getPrefsPublic(context).getString(id, null)?.let { LongPressBubbleSymbols.decode(it) }
}
