package com.kingzcheung.xime.service

import android.content.Context
import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.PersonalDictManager
import com.kingzcheung.xime.settings.PhraseKind
import com.kingzcheung.xime.settings.PhraseMatchPreferences
import java.io.File

/**
 * 打中文出短语（用户 12-05）：「我的短语」里编码是拼音的短语，拼音打到一半时按编码开头放进候选栏，
 * 点它上屏短语并清掉已打的拼音（走插件候选那条路，见 ImeKeyRouter.selectCandidateAsync）。
 * 打几位才给用设置里「中文」那一档（[PhraseMatchPreferences]，1 到 6 位或打全，默认打全）；判定是
 * [PhraseMatchPreferences.reached]，门槛比编码长时短编码打满自己就给。
 * 越接近打全的排越前，同样接近的按权重、再按表里的先后；一次最多 [LIMIT] 条：中文候选本来就密，插多了会把引擎候选挤走。
 * 只看本机的短语表，不联网，不学习。九键不走这条（打的不是字母）。
 *
 * 短语表按方案取（[PersonalDictManager.getCustomPhraseFile]）：全拼、双拼、14 键拿到的已经是各自实际要打的码，
 * 这里不再换算编码。只收纯字母编码：字母开头带数字的（dz1）由短语翻译器的 recognizer 管，纯数字的归 DigitPhrases。
 */
internal object ChinesePhrases {
    /** 候选栏一次最多给几条。 */
    const val LIMIT = 3

    /** 「中文」这一档要打几位。 */
    fun threshold(context: Context): Int = PhraseMatchPreferences.length(context, PhraseKind.CHINESE)

    /**
     * 拼音编码归一：小写，去掉音节分隔符、空格和内联编辑插进拼音里的光标竖线（[PREEDIT_CARET]）。
     * 剩下的不全由字母组成（含汉字、数字等）返回 null：不拿半截编码去比。
     */
    fun typedCode(text: String?): String? {
        if (text.isNullOrEmpty()) return null
        val sb = StringBuilder(text.length)
        for (c in text) {
            when (c) {
                in 'a'..'z' -> sb.append(c)
                in 'A'..'Z' -> sb.append(c.lowercaseChar())
                '\'', ' ', PREEDIT_CARET -> Unit
                else -> return null
            }
        }
        return sb.toString().takeIf { it.isNotEmpty() }
    }

    /**
     * 已打的编码：读引擎原始键入串 [inputText]（短语副本表里的编码就是这个键盘实际要打的码，两者同形）。
     * [preedit] 只有在原始键入拿不到可用编码时兑底：它是给眼睛看的显示串，双拼会展开成全拼、
     * 14 键会换合并键、九键会念出读音，和副本表里的码不同形，拿来比会静默对不上。
     */
    fun codeOf(inputText: String?, preedit: String?): String? =
        typedCode(inputText?.takeIf { it.isNotEmpty() })
            ?: typedCode(preedit?.takeIf { it.isNotEmpty() })

    /**
     * 编码以 [code] 开头的短语：[code] 先归一（和打的拼音同一口径），不全由字母组成就一条都不给。
     * 编码比打的多得少的排前面（越接近打全越前），同样接近的按权重降序、再按表里的先后。
     * 内容和打的编码一样的、在 [taken]（引擎和已放上去的候选）里的不给。门槛 [minTyped] 按这条短语自己的编码长度算。
     */
    fun matching(
        code: String,
        phrases: List<DictEntry>,
        minTyped: Int,
        taken: Set<String> = emptySet(),
    ): List<String> {
        val typed = typedCode(code) ?: return emptyList()
        return phrases.withIndex()
            .filter { (_, e) ->
                e.code.length >= typed.length && e.code.startsWith(typed) && e.word.isNotBlank() &&
                    e.word != typed && e.word !in taken &&
                    PhraseMatchPreferences.reached(typed.length, e.code.length, minTyped)
            }
            .sortedWith(compareBy<IndexedValue<DictEntry>>(
                { it.value.code.length - typed.length }, { -(it.value.weight ?: 0) }, { it.index }))
            .map { it.value.word }.distinct().take(LIMIT)
    }

    // ---- 短语表 ----

    private data class Stamp(val path: String, val modified: Long, val length: Long)

    @Volatile private var cache: Pair<Stamp, List<DictEntry>>? = null

    /** 方案 → 短语表文件。解析方案文件才知道表叫什么名字，每键都解一次太重，只解一次。 */
    @Volatile private var fileBySchema: Pair<String, File>? = null

    private fun fileOf(context: Context, schemaId: String): File =
        fileBySchema?.takeIf { it.first == schemaId }?.second
            ?: PersonalDictManager.getCustomPhraseFile(context, schemaId).also { fileBySchema = schemaId to it }

    /**
     * 这个方案下编码全是字母的短语，编码已经归一（去分隔符、小写）。文件没变（修改时间和大小）不重读。
     * 不要在主线程调用。
     */
    fun phrases(context: Context, schemaId: String?): List<DictEntry> =
        phrases(schemaId?.takeIf { it.isNotEmpty() }?.let { fileOf(context, it) }
            ?: PersonalDictManager.getCustomPhraseFile(context, null))

    internal fun phrases(file: File): List<DictEntry> {
        val stamp = Stamp(file.path, file.lastModified(), file.length())
        cache?.takeIf { it.first == stamp }?.let { return it.second }
        val entries = if (!file.isFile) emptyList() else runCatching {
            PersonalDictManager.parseStableDbEntries(file.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList()).mapNotNull { e -> typedCode(e.code)?.let { code -> e.copy(code = code) } }
        cache = stamp to entries
        return entries
    }
}
