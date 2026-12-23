package com.kingzcheung.xime.settings

import android.content.Context

/**
 * 把旧版按 `english: Boolean` 全局共享的长按气泡覆盖迁到 v2 作用域存储。
 *
 * 旧前缀只在迁移时读一次：先按当前加载到的键盘布局把每个键分发给拥有它的布局作用域
 * （旧 zh 只进非英文槽位，旧 en 只进英文槽位；九键单独进 T9 作用域），所有新记录一次性写入并回读校验，
 * 校验通过后才删除旧前缀并写迁移完成标记。任一步失败都保留旧数据和旧标记，下次加载会重试；
 * 重试时对新记录直接幂等覆盖，不会因为上一次已经写进一部分而出错。
 */
internal object LongPressBubbleMigration {
    private const val OLD_ZH = "long_press_bubble_zh:"
    private const val OLD_EN = "long_press_bubble_en:"
    private const val OLD_DROPPED_ZH = "long_press_bubble_actions_zh:"
    private const val OLD_DROPPED_EN = "long_press_bubble_actions_en:"
    private const val OLD_T9_LETTERS = "t9_long_press_letters:"
    private const val OLD_T9_EXTRAS = "t9_long_press_extras:"

    private val OLD_PREFIXES = listOf(
        OLD_ZH, OLD_EN, OLD_DROPPED_ZH, OLD_DROPPED_EN, OLD_T9_LETTERS, OLD_T9_EXTRAS,
    )

    /** 生产入口：写入后按 SharedPreferences 原样回读校验。 */
    fun migrate(context: Context, targets: Map<LongPressBubbleScope.Layout, Set<String>>): Boolean =
        migrate(context, targets) { expected -> verifyWritten(context, expected) }

    /** 可注入校验的入口（测试用来构造校验失败）。返回迁移是否成功结束（包含写完成标记）。 */
    internal fun migrate(
        context: Context,
        targets: Map<LongPressBubbleScope.Layout, Set<String>>,
        verify: (Map<String, String>) -> Boolean,
    ): Boolean {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        if (prefs.getString(LongPressBubbleSymbols.MIGRATION_VERSION_KEY, null) ==
            LongPressBubbleSymbols.MIGRATION_VERSION) return true

        val all = prefs.all
        val oldZh = readRaw(all, OLD_ZH)
        val oldEn = readRaw(all, OLD_EN)
        val oldDroppedZh = readRaw(all, OLD_DROPPED_ZH)
        val oldDroppedEn = readRaw(all, OLD_DROPPED_EN)
        val oldT9Letters = readRaw(all, OLD_T9_LETTERS)
        val oldT9Extras = readRaw(all, OLD_T9_EXTRAS)

        val writes = linkedMapOf<String, String>()

        fun distributeCandidates(entries: Map<String, String>, english: Boolean) {
            for ((key, raw) in entries) {
                for ((scope, keys) in targets) {
                    if (scope.english != english || key !in keys) continue
                    writes[LongPressBubbleSymbols.candidateRecordId(scope, key)] = raw
                }
            }
        }

        fun distributeDropped(entries: Map<String, String>, english: Boolean) {
            for ((key, raw) in entries) {
                for ((scope, keys) in targets) {
                    if (scope.english != english || key !in keys) continue
                    writes[LongPressBubbleSymbols.droppedRecordId(scope, key)] = raw
                }
            }
        }

        distributeCandidates(oldZh, english = false)
        distributeCandidates(oldEn, english = true)
        distributeDropped(oldDroppedZh, english = false)
        distributeDropped(oldDroppedEn, english = true)
        for ((digit, raw) in oldT9Letters) {
            writes[LongPressBubbleSymbols.t9LettersRecordId(digit)] = raw
        }
        for ((digit, raw) in oldT9Extras) {
            writes[LongPressBubbleSymbols.t9ExtrasRecordId(digit)] = raw
        }

        if (writes.isNotEmpty()) {
            val writeEdit = prefs.edit()
            for ((id, raw) in writes) writeEdit.putString(id, raw)
            if (!writeEdit.commit()) return false
        }
        if (!verify(writes)) return false

        val cleanup = prefs.edit()
        for (id in prefs.all.keys) {
            if (OLD_PREFIXES.any { id.startsWith(it) }) cleanup.remove(id)
        }
        cleanup.putString(LongPressBubbleSymbols.MIGRATION_VERSION_KEY, LongPressBubbleSymbols.MIGRATION_VERSION)
        return cleanup.commit()
    }

    private fun readRaw(all: Map<String, *>, prefix: String): Map<String, String> =
        buildMap {
            for ((id, raw) in all) {
                if (!id.startsWith(prefix)) continue
                val value = raw as? String ?: continue
                put(id.removePrefix(prefix), value)
            }
        }

    private fun verifyWritten(context: Context, expected: Map<String, String>): Boolean {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        return expected.all { (id, raw) -> prefs.getString(id, null) == raw }
    }
}
