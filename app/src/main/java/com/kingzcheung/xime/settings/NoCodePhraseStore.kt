package com.kingzcheung.xime.settings

import android.content.Context
import java.io.File

/**
 * 没填编码的「我的短语」：只有内容，靠读音进候选（见 [com.kingzcheung.xime.service.PhraseReadings]）。
 *
 * 旁挂在用户数据目录，不写进 Rime 的短语表：表要求每行有编码，空编码的条目会被当成无效行，有让部署出问题的风险。
 * 这份文件不参与部署，也不生成任何键盘副本。文件名以 custom_phrase 开头、.txt 结尾，备份按这个名字规则自动带上。
 * 一行一条短语内容（换行存成 U+2028，见 [PhraseLineBreaks]），不带表头。
 */
object NoCodePhraseStore {
    const val FILE_NAME = "custom_phrase_nocode.txt"

    fun file(context: Context): File = File(SchemaManager.getRimeDir(context), FILE_NAME)

    /** 读这份文件；不存在、读失败都当空表。 */
    fun read(file: File): List<String> {
        if (!file.isFile) return emptyList()
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        return text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith('#') }
            .toList()
    }

    /** 写临时文件再改名；内容没变时不重写。空表写成一个空文件。 */
    fun write(file: File, phrases: List<String>) {
        val lines = phrases.mapNotNull { phrase ->
            val trimmed = phrase.trim()
            if (trimmed.isEmpty()) null else PhraseLineBreaks.stored(trimmed)
        }
        CellDictionaryStore.writeAtomic(file, lines.joinToString("\n", postfix = if (lines.isEmpty()) "" else "\n"))
    }

    fun load(context: Context): List<String> = read(file(context))

    fun save(context: Context, phrases: List<String>) = write(file(context), phrases)
}
