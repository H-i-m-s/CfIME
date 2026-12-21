package com.kingzcheung.xime.settings

import android.content.Context

/**
 * 方案自带 / 外部导入合并键 section 布局（如乱序17键 qwerty_lxsq17、17键、18键）的角标符号自定义覆盖。
 * 每个 section 独立存储，与 26 键、14 键及自建布局完全隔离；修改后刷新 KeysConfigHelper 快照立即生效。
 */
internal object SectionLayoutSymbols {
    private fun prefix(section: String) = "section_symbols_${section.trim()}_"

    fun rows(rawRows: List<List<String>>): List<List<String>> = rawRows
        .map { row -> row.filter { cell -> cell.isNotEmpty() && cell.all { it in 'a'..'z' } } }
        .filter { it.isNotEmpty() }

    fun keys(rawRows: List<List<String>>): List<String> = rows(rawRows).flatten()

    private fun slotIds(keys: List<String>): List<String> =
        listOf("up", "down").flatMap { dir -> keys.map { "$dir.$it" } }

    fun load(context: Context, section: String, rawRows: List<List<String>>): Map<String, String> {
        val clean = section.trim()
        if (clean.isEmpty()) return emptyMap()
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val p = prefix(clean)
        val keys = keys(rawRows)
        return buildMap {
            for (id in slotIds(keys)) {
                if (prefs.contains(p + id)) put(id, prefs.getString(p + id, "").orEmpty())
            }
        }
    }

    /** null 表示清除自定义，恢复该 section 布局预设；保存后重新加载键位快照。 */
    fun save(context: Context, section: String, rawRows: List<List<String>>, values: Map<String, String>) {
        val clean = section.trim()
        if (clean.isEmpty()) return
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val p = prefix(clean)
        val edit = prefs.edit()
        prefs.all.orEmpty().keys.filter { it.startsWith(p) }.forEach { edit.remove(it) }
        for (id in slotIds(keys(rawRows))) {
            values[id]?.let { edit.putString(p + id, it) }
        }
        check(edit.commit()) { "无法保存扩展布局符号设置" }
        KeysConfigHelper.loadConfig(context)
    }
}
