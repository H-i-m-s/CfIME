package com.kingzcheung.xime.settings.core

import android.content.SharedPreferences

/** 设置值的读写编解码器。键不存在或无法解码时 [read] 必须返回 null，不能用非空默认值伪装成已存值。 */
interface SettingCodec<T> {
    fun read(prefs: SharedPreferences, preferenceKey: String): T?

    fun write(editor: SharedPreferences.Editor, preferenceKey: String, value: T)
}

private object BooleanSettingCodec : SettingCodec<Boolean> {
    override fun read(prefs: SharedPreferences, preferenceKey: String): Boolean? =
        if (prefs.contains(preferenceKey)) prefs.getBoolean(preferenceKey, false) else null

    override fun write(editor: SharedPreferences.Editor, preferenceKey: String, value: Boolean) {
        editor.putBoolean(preferenceKey, value)
    }
}

private object NonEmptyStringSettingCodec : SettingCodec<String> {
    override fun read(prefs: SharedPreferences, preferenceKey: String): String? =
        if (prefs.contains(preferenceKey)) {
            prefs.getString(preferenceKey, null)?.takeIf { it.isNotEmpty() }
        } else {
            null
        }

    override fun write(editor: SharedPreferences.Editor, preferenceKey: String, value: String) {
        require(value.isNotEmpty()) { "字符串设置不能写入空值：$preferenceKey" }
        editor.putString(preferenceKey, value)
    }
}

private object IntSettingCodec : SettingCodec<Int> {
    override fun read(prefs: SharedPreferences, preferenceKey: String): Int? =
        if (prefs.contains(preferenceKey)) prefs.getInt(preferenceKey, 0) else null

    override fun write(editor: SharedPreferences.Editor, preferenceKey: String, value: Int) {
        editor.putInt(preferenceKey, value)
    }
}

private object LongSettingCodec : SettingCodec<Long> {
    override fun read(prefs: SharedPreferences, preferenceKey: String): Long? =
        if (prefs.contains(preferenceKey)) prefs.getLong(preferenceKey, 0L) else null

    override fun write(editor: SharedPreferences.Editor, preferenceKey: String, value: Long) {
        editor.putLong(preferenceKey, value)
    }
}

private object FloatSettingCodec : SettingCodec<Float> {
    override fun read(prefs: SharedPreferences, preferenceKey: String): Float? =
        if (prefs.contains(preferenceKey)) prefs.getFloat(preferenceKey, 0f) else null

    override fun write(editor: SharedPreferences.Editor, preferenceKey: String, value: Float) {
        editor.putFloat(preferenceKey, value)
    }
}

private object StringSetSettingCodec : SettingCodec<Set<String>> {
    override fun read(prefs: SharedPreferences, preferenceKey: String): Set<String>? {
        if (!prefs.contains(preferenceKey)) return null
        val stored = prefs.getStringSet(preferenceKey, null) ?: return null
        return HashSet(stored)
    }

    override fun write(editor: SharedPreferences.Editor, preferenceKey: String, value: Set<String>) {
        editor.putStringSet(preferenceKey, HashSet(value))
    }
}

/** 枚举按 [Enum.name] 存字符串；读到未知名字时返回 null，由上层走后续回退。 */
class EnumSettingCodec<E : Enum<E>>(private val enumType: Class<E>) : SettingCodec<E> {
    override fun read(prefs: SharedPreferences, preferenceKey: String): E? {
        if (!prefs.contains(preferenceKey)) return null
        val raw = prefs.getString(preferenceKey, null) ?: return null
        return enumType.enumConstants?.firstOrNull { it.name == raw }
    }

    override fun write(editor: SharedPreferences.Editor, preferenceKey: String, value: E) {
        editor.putString(preferenceKey, value.name)
    }
}

/** 内置编解码器。 */
object SettingCodecs {
    val boolean: SettingCodec<Boolean> = BooleanSettingCodec
    val nonEmptyString: SettingCodec<String> = NonEmptyStringSettingCodec
    val int: SettingCodec<Int> = IntSettingCodec
    val long: SettingCodec<Long> = LongSettingCodec
    val float: SettingCodec<Float> = FloatSettingCodec
    val stringSet: SettingCodec<Set<String>> = StringSetSettingCodec

    inline fun <reified E : Enum<E>> enum(): SettingCodec<E> = EnumSettingCodec(E::class.java)
}
