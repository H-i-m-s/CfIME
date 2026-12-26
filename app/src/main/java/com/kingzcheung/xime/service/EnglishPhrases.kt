package com.kingzcheung.xime.service

import android.content.Context
import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.PersonalDictManager
import com.kingzcheung.xime.settings.PhraseMatchPreferences
import java.io.File

/**
 * 英文出短语（别人请求 #269，11-09；默认开，与上游 1.16.8 一致）：英文状态下打的这串字母对得上「我的短语」里某条的编码时，
 * 候选栏紧跟在原词后面给出这条短语，点一下把这串字母换成短语。按编码开头对（不分大小写），打几位才给由用户调
 * （[com.kingzcheung.xime.settings.PhraseMatchPreferences]，1 到 6 位或打全，默认打全，和以前一样只认完整编码）。
 * 只看本机的短语表，不联网，不学习。多行短语不给（英文补全按一行替换，换不了行）。
 */
internal object EnglishPhrases {
    /** 设置键，默认开（与上游 1.16.8 一致：只认完整编码、排在原词后面，不打编码时不多给）。 */
    const val PREF_KEY = "english_phrase_candidates"
    const val DEFAULT_ENABLED = true

    /** 候选栏最多给几条。 */
    const val LIMIT = 5

    fun isEnabled(context: Context): Boolean =
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).getBoolean(PREF_KEY, DEFAULT_ENABLED)

    fun setEnabled(context: Context, on: Boolean) {
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).edit().putBoolean(PREF_KEY, on).apply()
    }

    private fun isCodeLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'

    /**
     * 上游 1.16.8 的编码判定：字母开头、后面字母数字都算（`ok2`、`dz1` 这类带数字的编码；
     * 打数字能不能接着算这个词、整串编码能不能出短语，都按这条判）。纯数字、数字开头的不归英文这条管。
     */
    private fun isEnglishCode(code: String) = code.firstOrNull()?.let(::isCodeLetter) == true &&
        code.all { isCodeLetter(it) || it in '0'..'9' }

    /** 上游 1.16.8：打的这一串还能接成某条短语的编码开头时（打数字要不要接着算这个词）才算数。 */
    fun hasPrefix(code: String, phrases: List<DictEntry>): Boolean =
        isEnglishCode(code) && phrases.any { it.code.startsWith(code, ignoreCase = true) }

    /**
     * 编码以 [typed]（不分大小写）开头、且打够门槛的短语：按权重、再按表里的先后；和打的字母本身一样的不给。
     * 编码里的大写按小写比：存成 `HW` 的短语，打 `hw` 也命中。[typed] 可以带数字（`dz1`：打的数字接进这个词之后的样子）。
     * 门槛 [minTyped] 按这条短语自己的编码长度算，见 [PhraseMatchPreferences.reached]。
     *
     * 上游 1.16.8 把这里改成只认整串编码（编码正好等于打的字母，不认开头），我们这边留着按开头对 + 用户自己调门槛这套，
     * 门槛打全时就等于上游的行为，即下面那个两参的重载。
     */
    fun matching(typed: String, phrases: List<DictEntry>, minTyped: Int): List<String> {
        if (!isEnglishCode(typed)) return emptyList()
        val code = typed.lowercase()
        return phrases.withIndex()
            .filter { (_, e) ->
                val phraseCode = e.code.lowercase()
                phraseCode.length >= code.length && phraseCode.startsWith(code) && e.word.isNotBlank() &&
                    !e.word.equals(typed, ignoreCase = true) &&
                    PhraseMatchPreferences.reached(code.length, phraseCode.length, minTyped)
            }
            .sortedWith(compareBy<IndexedValue<DictEntry>>({ -(it.value.weight ?: 0) }, { it.index }))
            .map { it.value.word }.distinct().take(LIMIT)
    }

    /** 上游 1.16.8 的调用形式（只认整串编码）：等价于门槛打全 [PhraseMatchPreferences.FULL]。 */
    fun matching(typed: String, phrases: List<DictEntry>): List<String> =
        matching(typed, phrases, PhraseMatchPreferences.FULL)

    /** 短语放在补全词前面（候选栏里原词仍是第一个）；重复的只留短语那条。 */
    fun merge(phrases: List<String>, completions: List<String>, limit: Int): List<String> =
        if (phrases.isEmpty()) completions else (phrases + completions).distinct().take(maxOf(limit, phrases.size))

    // ---- 短语表 ----

    private data class Stamp(val path: String, val modified: Long, val length: Long)

    @Volatile private var cache: Pair<Stamp, List<DictEntry>>? = null

    /**
     * 字母开头、后面只带字母数字的单行短语（`dz1`、`ok2` 这种带数字的也收：打数字接着算这个词靠它），
     * 编码统一按小写存。文件没变（修改时间和大小）不重读。不要在主线程调用。
     */
    fun phrases(context: Context): List<DictEntry> = phrases(PersonalDictManager.getCustomPhraseFile(context, null))

    internal fun phrases(file: File): List<DictEntry> {
        val stamp = Stamp(file.path, file.lastModified(), file.length())
        cache?.takeIf { it.first == stamp }?.let { return it.second }
        val entries = if (!file.isFile) emptyList() else runCatching {
            PersonalDictManager.parseStableDbEntries(file.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
            .filter { e ->
                isEnglishCode(e.code) && com.kingzcheung.xime.settings.PhraseLineBreaks.STORED !in e.word
            }
            // 编码里的大小写不影响匹配：存成 HW 的短语就是 hw，打 hw、HW 都命中。显示的内容照原样留。
            .map { if (it.code.any { c -> c.isUpperCase() }) it.copy(code = it.code.lowercase()) else it }
        cache = stamp to entries
        return entries
    }
}
