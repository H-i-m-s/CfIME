package com.kingzcheung.xime.settings

import android.content.Context

/**
 * 长按气泡覆盖存到哪个作用域。
 *
 * - [Layout]：普通键盘（26 个字母键、合并键键盘、自建布局、字母排列），按布局 id 和中文/英文槽位分开。
 *   同一套布局里改中文的键不会动到英文，也不会动到别的布局的同名键。
 * - [T9]：九键的数字键，中英文共用一套（气泡里说的字母和自定义字符只有一份）。
 *
 * [id] 写进 SharedPreferences 的键名里；布局 id 里的冒号、百分号等会被转义，保证不同组合不会撞到同一个前缀。
 */
internal sealed interface LongPressBubbleScope {
    val id: String

    data class Layout(val layoutId: String, val english: Boolean) : LongPressBubbleScope {
        init {
            require(layoutId.isNotBlank()) { "长按气泡布局 id 不能为空" }
        }

        override val id: String
            get() = "layout:" + encodeScopeToken(layoutId) + ":" + if (english) "en" else "zh"

        /** 同一个布局的另一种语言槽位（中文 ↔ 英文）。 */
        fun opposite(): Layout = Layout(layoutId, !english)
    }

    data object T9 : LongPressBubbleScope {
        override val id: String = "t9"
    }
}

private const val SCOPE_HEX = "0123456789ABCDEF"

private fun encodeScopeToken(raw: String): String = buildString {
    for (byte in raw.toByteArray(Charsets.UTF_8)) {
        val value = byte.toInt() and 0xFF
        val ch = value.toChar()
        if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '-' || ch == '.') {
            append(ch)
        } else {
            append('%').append(SCOPE_HEX[value ushr 4]).append(SCOPE_HEX[value and 0xF])
        }
    }
}

private fun decodeScopeToken(token: String): String {
    val out = java.io.ByteArrayOutputStream()
    var i = 0
    while (i < token.length) {
        val ch = token[i]
        if (ch == '%') {
            require(i + 2 < token.length) { "作用域编码不完整" }
            val high = Character.digit(token[i + 1], 16)
            val low = Character.digit(token[i + 2], 16)
            require(high >= 0 && low >= 0) { "作用域编码不合法" }
            out.write((high shl 4) or low)
            i += 3
        } else {
            require(ch.code < 0x80) { "作用域编码不合法" }
            out.write(ch.code)
            i++
        }
    }
    return String(out.toByteArray(), Charsets.UTF_8)
}

/**
 * 长按气泡里每键的候选覆盖，按 [LongPressBubbleScope] 分开存。
 *
 * 普通键盘（[LongPressBubbleScope.Layout]）每套作用域存两样：
 * - 覆盖：键 = 键盘上的键名（u、we），值 = 一行一个上屏文本。没存过这一键时照 xime.yaml；
 *   存了空列表就是这一键不再出气泡（空列表不能当成「没有覆盖」，也不能删掉这一项）。
 * - 删掉的动作项：这一键长按里原本有复制、光标这类动作项（action 不是 commit），编辑面板里只能删不能改，
 *   删了要记住，否则下次读配置又照 xime.yaml 长回来。
 *
 * 九键（[LongPressBubbleScope.T9]）在同一套前缀下存每个数字键的字母覆盖和自定义字符（[T9LongPressBubble]）。
 *
 * 旧的全局前缀只由 [LongPressBubbleMigration] 读取并迁移，日常读取只走 v2 前缀。
 */
internal object LongPressBubbleSymbols {
    private const val ROOT = "long_press_bubble_v2:"
    private const val KIND_CANDIDATE = "cand"
    private const val KIND_DROPPED = "drop"
    private const val KIND_LETTERS = "letters"
    private const val KIND_EXTRAS = "extras"

    /** 迁移完成标记（单独一个 v2 版本键，不跟作用域记录混在一起）。 */
    internal const val MIGRATION_VERSION_KEY = "long_press_bubble_v2_version"
    internal const val MIGRATION_VERSION = "2"

    /** 一项之间的分隔（候选里不会有这个控制字符），同 [QwertySwipeSymbols] 存布局版本时的做法。 */
    private const val SEP = '\u001E'

    /** 这个键上的键名不允许带分隔符、换行（存进去就取不回来）。 */
    fun keyId(key: String) = key.filter { it != SEP && it != '\n' && it != '\r' }

    /** 改过的键 → 列表；存成空列表的也在里面（值是空列表）。只读这一套作用域。 */
    fun load(context: Context, scope: LongPressBubbleScope): Map<String, List<String>> =
        read(context, scopeRoot(scope) + KIND_CANDIDATE + ":")

    /** 写入这一键的列表；空列表照存，表示这一键不再出气泡。 */
    fun save(context: Context, scope: LongPressBubbleScope, key: String, values: List<String>) {
        val id = candidateRecordId(scope, key)
        check(SettingsPreferences.getPrefsPublic(context).edit().putString(id, encode(values)).commit()) {
            "无法保存长按气泡符号"
        }
    }

    /** 这一键里用户删掉的动作项（按标签）。 */
    fun loadDroppedActions(context: Context, scope: LongPressBubbleScope): Map<String, List<String>> =
        read(context, scopeRoot(scope) + KIND_DROPPED + ":")

    /** 记下这一键里删掉的动作项；全都在（空列表）就把这一项去掉。 */
    fun saveDroppedActions(context: Context, scope: LongPressBubbleScope, key: String, labels: List<String>) {
        val id = droppedRecordId(scope, key)
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        if (labels.isEmpty()) edit.remove(id) else edit.putString(id, encode(labels))
        check(edit.commit()) { "无法保存长按气泡符号" }
    }

    /** 删掉这一键的覆盖（候选和删掉的动作项都回到 xime.yaml 里的值）。 */
    fun remove(context: Context, scope: LongPressBubbleScope, key: String) {
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        edit.remove(candidateRecordId(scope, key))
        edit.remove(droppedRecordId(scope, key))
        check(edit.commit()) { "无法恢复长按气泡符号" }
    }

    /** 删掉这一套作用域的全部覆盖，不碰别的布局或别的语言槽位。 */
    fun clear(context: Context, scope: LongPressBubbleScope) {
        val prefix = scopeRoot(scope)
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val edit = prefs.edit()
        for (id in prefs.all.keys) if (id.startsWith(prefix)) edit.remove(id)
        check(edit.commit()) { "无法恢复长按气泡符号" }
    }

    /** 把一套作用域的覆盖整套抄到另一套（必须同一个布局、相反的语言槽位）；目标槽位先清空。 */
    fun copyTo(context: Context, from: LongPressBubbleScope.Layout, to: LongPressBubbleScope.Layout) {
        require(from.layoutId == to.layoutId) { "只能同步到同一个布局" }
        require(from.english != to.english) { "只能同步到另一种语言" }
        val values = load(context, from)
        val dropped = loadDroppedActions(context, from)
        val targetPrefix = scopeRoot(to)
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val edit = prefs.edit()
        // 先清掉目标那一套，免得留下源那一套里没有的键。
        for (id in prefs.all.keys) if (id.startsWith(targetPrefix)) edit.remove(id)
        for ((key, list) in values) edit.putString(candidateRecordId(to, key), encode(list))
        for ((key, labels) in dropped) edit.putString(droppedRecordId(to, key), encode(labels))
        check(edit.commit()) { "无法同步长按气泡符号" }
    }

    /** 把这一套作用域抄到同一布局的另一种语言槽位（中文 ↔ 英文）。 */
    fun copyToOpposite(context: Context, scope: LongPressBubbleScope.Layout) =
        copyTo(context, scope, scope.opposite())

    /** 九键每键的字母覆盖；null = 没覆盖过，空列表 = 用户删空了。固定 [LongPressBubbleScope.T9]。 */
    fun t9Letters(context: Context, digit: String): List<String>? =
        SettingsPreferences.getPrefsPublic(context)
            .getString(t9RecordId(KIND_LETTERS, digit), null)?.let(::decode)

    /** 九键每键的自定义字符；null = 没存过。 */
    fun t9Extras(context: Context, digit: String): List<String>? =
        SettingsPreferences.getPrefsPublic(context)
            .getString(t9RecordId(KIND_EXTRAS, digit), null)?.let(::decode)

    /** 九键保存：字母传 null 表示回到布局内置的字母；自定义字符照旧一起写。 */
    fun saveT9(context: Context, digit: String, letters: List<String>?, extras: List<String>) {
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        if (letters == null) edit.remove(t9RecordId(KIND_LETTERS, digit))
        else edit.putString(t9RecordId(KIND_LETTERS, digit), encode(letters))
        edit.putString(t9RecordId(KIND_EXTRAS, digit), encode(extras))
        check(edit.commit()) { "无法保存九键长按气泡" }
    }

    /** 删掉九键这一键的覆盖（字母回到布局内置、自定义清空）。 */
    fun removeT9(context: Context, digit: String) {
        val edit = SettingsPreferences.getPrefsPublic(context).edit()
        edit.remove(t9RecordId(KIND_LETTERS, digit))
        edit.remove(t9RecordId(KIND_EXTRAS, digit))
        check(edit.commit()) { "无法恢复九键长按气泡" }
    }

    /** 一套普通布局作用域的全部记录（迁移回读、配置加载用）。 */
    data class ScopeData(
        val candidates: Map<String, List<String>>,
        val droppedActions: Map<String, List<String>>,
    )

    /** 读全部普通布局作用域（不含 T9，九键自己按数字键读）。 */
    fun loadAllLayoutScopes(context: Context): Map<LongPressBubbleScope.Layout, ScopeData> {
        val candidates = mutableMapOf<LongPressBubbleScope.Layout, MutableMap<String, List<String>>>()
        val dropped = mutableMapOf<LongPressBubbleScope.Layout, MutableMap<String, List<String>>>()
        for ((id, raw) in SettingsPreferences.getPrefsPublic(context).all) {
            if (!id.startsWith(ROOT)) continue
            val rest = id.removePrefix(ROOT)
            if (!rest.startsWith("layout:")) continue
            val parts = rest.split(":", limit = 5)
            if (parts.size != 5) continue
            val english = when (parts[2]) {
                "en" -> true
                "zh" -> false
                else -> continue
            }
            val kind = parts[3]
            if (kind != KIND_CANDIDATE && kind != KIND_DROPPED) continue
            val value = raw as? String ?: continue
            val layoutId = runCatching { decodeScopeToken(parts[1]) }.getOrNull()?.takeIf { it.isNotBlank() } ?: continue
            val scope = LongPressBubbleScope.Layout(layoutId, english)
            val key = parts[4]
            if (kind == KIND_CANDIDATE) {
                candidates.getOrPut(scope) { linkedMapOf() }[key] = decode(value)
            } else {
                dropped.getOrPut(scope) { linkedMapOf() }[key] = decode(value)
            }
        }
        val scopes = candidates.keys + dropped.keys
        return scopes.associateWith { scope ->
            ScopeData(candidates[scope].orEmpty(), dropped[scope].orEmpty())
        }
    }

    /** 去空行（只含空白的行也算空）、去重（保持先后），去首尾空白。 */
    fun clean(values: List<String>): List<String> =
        values.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun encode(values: List<String>): String =
        values.filter { it.isNotEmpty() && it.none { c -> c == SEP || c == '\n' || c == '\r' } }.joinToString(SEP.toString())

    fun decode(raw: String): List<String> =
        if (raw.isEmpty()) emptyList() else raw.split(SEP).filter { it.isNotEmpty() }

    internal fun candidateRecordId(scope: LongPressBubbleScope, key: String): String =
        recordId(scope, KIND_CANDIDATE, key)

    internal fun droppedRecordId(scope: LongPressBubbleScope, key: String): String =
        recordId(scope, KIND_DROPPED, key)

    internal fun t9LettersRecordId(digit: String): String = t9RecordId(KIND_LETTERS, digit)

    internal fun t9ExtrasRecordId(digit: String): String = t9RecordId(KIND_EXTRAS, digit)

    private fun t9RecordId(kind: String, digit: String): String =
        recordId(LongPressBubbleScope.T9, kind, digit)

    private fun recordId(scope: LongPressBubbleScope, kind: String, key: String): String =
        scopeRoot(scope) + kind + ":" + keyId(key)

    private fun scopeRoot(scope: LongPressBubbleScope): String = ROOT + scope.id + ":"

    private fun read(context: Context, prefix: String): Map<String, List<String>> =
        buildMap {
            for ((id, raw) in SettingsPreferences.getPrefsPublic(context).all) {
                if (!id.startsWith(prefix)) continue
                val value = raw as? String ?: continue
                put(id.removePrefix(prefix), decode(value))
            }
        }
}
