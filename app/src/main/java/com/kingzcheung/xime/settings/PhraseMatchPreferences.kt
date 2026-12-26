package com.kingzcheung.xime.settings

import android.content.Context

/** 「我的短语」的编码分三块：中文按拼音编码、英文按字母编码、数字按数字编码，各自可以打几位就出候选。 */
enum class PhraseKind { CHINESE, ENGLISH, DIGITS }

/**
 * 「我的短语」出候选要打几位编码（用户 12-05）：以前数字写死打两位起才给，现在每一类可以各调，也可以三类共用一个值。
 *
 * 门槛是 1 到 6 位，或者「打全」。打全单独算一档，不当成数字 7 去和编码长度取小：编码 11 位的手机号短语，
 * 打全就是打满 11 位才给，按「前 7 位」算会让打 7 位就跳出来。判断见 [reached]。
 * 门槛比编码长也没关系：编码只有 2 位的短语，门槛调到 4 位，仍是打满这 2 位就给，短编码不会被打死。
 *
 * 键名带前缀，和别的设置存在同一份 kime_settings 里。另有「三类共用一个长度」：开着时 [length] 一律返回总控那个值，
 * [storedLength] 仍读这一类自己存的，设置页要把两者分开摆时问它。第一次切到分别设定时，没有存过的那一类继承当时的统一值。
 */
object PhraseMatchPreferences {
    const val KEY_PREFIX = "phrase_match_length_"

    /** 「三类共用一个长度」的开关与它的长度。名字带同一个前缀，方便一起认。 */
    const val KEY_UNIFIED = "phrase_match_length_unified"
    const val DEFAULT_UNIFIED = true
    const val KEY_ALL = "phrase_match_length_all"

    const val MIN_LENGTH = 1
    const val MAX_LENGTH = 7

    /** 7 这一档是「打全」：编码多长就打多长，不是前 7 位。 */
    const val FULL = 7

    /** 没调过时打全：和中文拼音里短语一直以来的完整编码一致。 */
    const val DEFAULT_LENGTH = FULL

    fun keyOf(kind: PhraseKind): String = KEY_PREFIX + when (kind) {
        PhraseKind.CHINESE -> "chinese"
        PhraseKind.ENGLISH -> "english"
        PhraseKind.DIGITS -> "digits"
    }

    /** 读这一类的门槛：统一开着就是统一值，关着是它自己存的；没存过是打全。 */
    fun length(context: Context, kind: PhraseKind): Int =
        if (isUnified(context)) unifiedLength(context) else storedLength(context, kind)

    /** 只读这一类自己存的门槛，不看统一：设置页要把单项值和统一值分开摆时用。 */
    fun storedLength(context: Context, kind: PhraseKind): Int =
        SettingsPreferences.getPrefsPublic(context).getInt(keyOf(kind), DEFAULT_LENGTH)
            .coerceIn(MIN_LENGTH, MAX_LENGTH)

    /** 统一值的门槛，夹到 1..7 里。 */
    fun unifiedLength(context: Context): Int =
        SettingsPreferences.getPrefsPublic(context).getInt(KEY_ALL, DEFAULT_LENGTH)
            .coerceIn(MIN_LENGTH, MAX_LENGTH)

    /** 「三类共用一个长度」开着没有。 */
    fun isUnified(context: Context): Boolean =
        SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_UNIFIED, DEFAULT_UNIFIED)

    /**
     * 切到分别设定时，没有存过的那一类先写入当时的统一值：第一次切开看到的就是原来那个长度，之后再切换各自保留自己的值。
     * 切回统一时什么也不写，关着时调过的值留着，下次再切开还是那些。
     */
    fun setUnified(context: Context, on: Boolean) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val edit = prefs.edit().putBoolean(KEY_UNIFIED, on)
        if (!on) {
            val inherited = unifiedLength(context)
            PhraseKind.entries.forEach { kind ->
                val key = keyOf(kind)
                if (!prefs.contains(key)) edit.putInt(key, inherited)
            }
        }
        edit.apply()
    }

    /** 写这一类的门槛，越界先夹到 1..7。统一开着时也照写：关掉统一后这仍是这一类自己的值。 */
    fun setLength(context: Context, kind: PhraseKind, value: Int) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putInt(keyOf(kind), value.coerceIn(MIN_LENGTH, MAX_LENGTH))
            .apply()
    }

    /** 写统一值，越界先夹到 1..7。 */
    fun setUnifiedLength(context: Context, value: Int) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putInt(KEY_ALL, value.coerceIn(MIN_LENGTH, MAX_LENGTH))
            .apply()
    }

    /**
     * 打够门槛没有：[typed] 是已打几位，[codeLength] 是这条短语的编码多长，[threshold] 是这一类的门槛。
     * 门槛是 [FULL] 时要求打全；否则打满 min(门槛, 编码长度) 位即可，编码短于门槛时不会被打死。
     */
    fun reached(typed: Int, codeLength: Int, threshold: Int): Boolean =
        if (threshold >= FULL) typed >= codeLength else typed >= minOf(threshold, codeLength)
}
