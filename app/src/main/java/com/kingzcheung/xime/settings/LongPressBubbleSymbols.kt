package com.kingzcheung.xime.settings

import android.content.Context

/**
 * 26 键字母键（含合并键 we、rt 这种）长按气泡里每键的候选，用户在气泡最右那格「编辑」里改过的那一份。
 *
 * 存两样：
 * - 覆盖：键 = 键盘上的键名（u、we），值 = 一行一个上屏文本。没存过这一键时照 xime.yaml；
 *   存了空列表就是这一键不再出气泡（空列表不能当成「没有覆盖」，也不能删掉这一项）。
 * - 删掉的动作项：这一键长按里原本有复制、光标这类动作项（action 不是 commit），编辑面板里只能删不能改，
 *   删了要记住，否则下次读配置又照 xime.yaml 长回来。
 * 中英文（xime.yaml 的 qwerty / qwerty_en）各一套，互不影响。
 */
internal object LongPressBubbleSymbols {
    private const val PREFIX_ZH = "long_press_bubble_zh:"
    private const val PREFIX_EN = "long_press_bubble_en:"
    private const val DROPPED_ZH = "long_press_bubble_actions_zh:"
    private const val DROPPED_EN = "long_press_bubble_actions_en:"

    /** 一项之间的分隔（候选里不会有这个控制字符），同 [QwertySwipeSymbols] 存布局版本时的做法。 */
    private const val SEP = '\u001E'

    /** 一个键最多几项；保存时多的只提示、不拦。 */
    const val MAX_ITEMS = 12

    fun prefix(english: Boolean) = if (english) PREFIX_EN else PREFIX_ZH

    /** 这个键上的键名不允许带分隔符、换行（存进去就取不回来）。 */
    fun keyId(key: String) = key.filter { it != SEP && it != '\n' && it != '\r' }

    /** 改过的键 → 列表；存成空列表的也在里面（值是空列表）。 */
    fun load(context: Context, english: Boolean): Map<String, List<String>> =
        read(context, prefix(english))

    /** 写入这一键的列表；空列表照存，表示这一键不再出气泡。 */
    fun save(context: Context, english: Boolean, key: String, values: List<String>) {
        val id = prefix(english) + keyId(key)
        check(SettingsPreferences.getPrefsPublic(context).edit().putString(id, encode(values)).commit()) {
            "无法保存长按气泡符号"
        }
    }

    /** 这一键里用户删掉的动作项（按标签）。 */
    fun loadDroppedActions(context: Context, english: Boolean): Map<String, List<String>> =
        read(context, droppedPrefix(english))

    /** 记下这一键里删掉的动作项；全都在（空列表）就把这一项去掉。 */
    fun saveDroppedActions(context: Context, english: Boolean, key: String, labels: List<String>) {
        val id = droppedPrefix(english) + keyId(key)
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        if (labels.isEmpty()) edit.remove(id) else edit.putString(id, encode(labels))
        check(edit.commit()) { "无法保存长按气泡符号" }
    }

    /** 删掉这一键的覆盖（候选和删掉的动作项都回到 xime.yaml 里的值）。 */
    fun remove(context: Context, english: Boolean, key: String) {
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        edit.remove(prefix(english) + keyId(key))
        edit.remove(droppedPrefix(english) + keyId(key))
        check(edit.commit()) { "无法恢复长按气泡符号" }
    }

    /** 删掉这一套（中文或英文）的全部覆盖。 */
    fun clear(context: Context, english: Boolean) {
        val prefixes = listOf(prefix(english), droppedPrefix(english))
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val edit = prefs.edit()
        for (id in prefs.all.keys) if (prefixes.any { id.startsWith(it) }) edit.remove(id)
        check(edit.commit()) { "无法恢复长按气泡符号" }
    }

    /** 把这一套的全部覆盖抄到另一套（「同步」长按：所有键同步过去）。 */
    fun copyTo(context: Context, fromEnglish: Boolean, toEnglish: Boolean) {
        val values = load(context, fromEnglish)
        val dropped = loadDroppedActions(context, fromEnglish)
        val prefixes = listOf(prefix(toEnglish), droppedPrefix(toEnglish))
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val edit = prefs.edit()
        // 先清掉目标那一套，免得留下源那一套里没有的键。
        for (id in prefs.all.keys) if (prefixes.any { id.startsWith(it) }) edit.remove(id)
        for ((key, list) in values) edit.putString(prefix(toEnglish) + key, encode(list))
        for ((key, labels) in dropped) edit.putString(droppedPrefix(toEnglish) + key, encode(labels))
        check(edit.commit()) { "无法同步长按气泡符号" }
    }

    /** 去空行（只含空白的行也算空）、去重（保持先后），去首尾空白。 */
    fun clean(values: List<String>): List<String> =
        values.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun encode(values: List<String>): String =
        values.filter { it.isNotEmpty() && it.none { c -> c == SEP || c == '\n' || c == '\r' } }.joinToString(SEP.toString())

    fun decode(raw: String): List<String> =
        if (raw.isEmpty()) emptyList() else raw.split(SEP).filter { it.isNotEmpty() }

    private fun droppedPrefix(english: Boolean) = if (english) DROPPED_EN else DROPPED_ZH

    private fun read(context: Context, prefix: String): Map<String, List<String>> =
        buildMap {
            for ((id, raw) in SettingsPreferences.getPrefsPublic(context).all) {
                if (!id.startsWith(prefix)) continue
                val value = raw as? String ?: continue
                put(id.removePrefix(prefix), decode(value))
            }
        }
}
