package com.kingzcheung.xime.settings

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 「候选里显示表情」（默认关）：26 键雾凇方案自带表情过滤，九键、14 键方案补上同一个过滤和开关（GitHub #2）。 */
class CandidateEmojiSchemaTest {
    private val chinese = File("src/main/assets/rime_chinese")

    @Test fun nineAndFourteenKeySchemasCarryTheEmojiFilterOffByDefault() {
        for (name in listOf("t9_pinyin", "pinyin_14jian", "double_pinyin_flypy_14jian")) {
            val text = File(chinese, "$name.schema.yaml").readText()
            assertTrue(name, text.contains("  - name: emoji\n    reset: 0\n"))
            // 表情排在繁体转换前面，开着繁体输出时词仍会转成正体，表情原样保留（与雾凇 26 键同序）。
            val emoji = text.indexOf("    - simplifier@emoji\n")
            assertTrue(name, emoji >= 0 && emoji < text.indexOf("    - simplifier@traditionalize\n"))
            assertTrue(name, text.contains("\nemoji:\n  option_name: emoji\n  opencc_config: emoji.json\n"))
        }
    }

    @Test fun rimeIceKeepsItsEmojiFilterAndTable() {
        val root = File("build/generated/chinese-assets/rime_ice")
        assertTrue(File(root, "rime_ice.schema.yaml").readText().contains("    - simplifier@emoji"))
        assertTrue(File(root, "opencc/emoji.json").isFile)
        assertTrue(File(root, "opencc/emoji.txt").isFile)
        assertTrue(File(root, "opencc/others.txt").isFile)
    }

    private val forbiddenSymbols = setOf("¥", "$", "€", "£", "©", "®", "™", "←", "→")

    /** OpenCC 文本表「词<TAB>词 表情 ...」严格格式：词不含空白、值列按空格与词+表情逐字一致。 */
    private fun parseEmojiTable(file: File, maxPerWord: Int? = null): Map<String, List<String>> {
        val rows = LinkedHashMap<String, List<String>>()
        for (row in file.readLines().filter { '\t' in it }) {
            val fields = row.split('\t')
            assertTrue("OpenCC 表情表列数不对：$row", fields.size == 2)
            val word = fields[0]
            assertTrue("词为空或含空白：$row", word.isNotEmpty() && word.none { it.isWhitespace() })
            val values = fields[1].split(' ')
            assertTrue("值列不是以词开头的空格分隔：$row", values.size >= 2 && values[0] == word)
            val emojis = values.drop(1)
            assertTrue("表情为空、含空白或列间多空格：$row",
                emojis.all { it.isNotEmpty() && it.none { ch -> ch.isWhitespace() } } &&
                    fields[1] == word + " " + emojis.joinToString(" "))
            if (maxPerWord != null) assertTrue("每词表情数超过 $maxPerWord：$row", emojis.size <= maxPerWord)
            rows[word] = emojis
        }
        assertTrue("表情表为空：${file.path}", rows.isNotEmpty())
        return rows
    }

    /** #496：表情开关只出表情。others.txt（月份英文、偏旁、数学符号）不再挂在表情上，表情表里也没有货币和 © ® ™。 */
    @Test fun emojiFilterGivesOnlyEmoji() {
        val root = File("build/generated/chinese-assets/rime_ice/opencc")
        val config = File(root, "emoji.json").readText()
        assertTrue(config.contains("\"file\": \"cyime_emoji.txt\"") &&
            !config.contains("\"file\": \"emoji.txt\"") && !config.contains("others.txt"))
        val rows = parseEmojiTable(File(root, "emoji.txt"))
        assertTrue(rows.getValue("开心").isNotEmpty())
        assertTrue("人民币" !in rows && "版权符号" !in rows)
        assertTrue(rows.values.flatten().none { it in forbiddenSymbols })
    }

    /**
     * 候选里的表情表由 tools/emoji/build_candidate_emoji_table.py 生成 data/emoji_candidate_words.tsv，
     * 构建时转成 cyime_emoji.txt：每词 1–4 个表情，国旗优先，2017 年后的新表情和无频率数据的国旗保留，
     * 人工口语（黑脸 🌚）排在最前；emoji.txt 留全给表情面板搜索。
     */
    @Test fun candidateEmojiAreCuratedPerWord() {
        val root = File("build/generated/chinese-assets/rime_ice/opencc")
        val config = File(root, "emoji.json").readText()
        assertTrue(config.contains("\"file\": \"cyime_emoji.txt\"") && !config.contains("others.txt"))
        val raw = File(root, "cyime_emoji.txt").readLines()
        assertTrue(raw.any { '\t' in it })
        val rows = parseEmojiTable(File(root, "cyime_emoji.txt"), maxPerWord = 4)
        val all = rows.values.flatten()
        assertTrue(all.all { it.isNotEmpty() })
        assertTrue(rows.values.all { it.size in 1..4 })
        // 国旗优先；奶茶 🧋、比心手势 🫰/🫶 等较新的表情不再因缺频率数据被删。
        assertTrue(rows.getValue("新西兰").first() == "🇳🇿")
        assertTrue(rows.getValue("奶茶").contains("🧋"))
        assertTrue(rows.getValue("可爱").contains("🥰"))
        assertTrue(rows.getValue("比心").any { it == "🫰" || it == "🫶" })
        // 常用叫法（app/data/emoji_colloquial_zh.tsv）：打「黑脸」第一个跟 🌚。
        assertTrue(rows.getValue("黑脸").first() == "\uD83C\uDF1A")
        assertTrue(rows.getValue("开心").contains("😄"))
        assertTrue(rows.getValue("破防").isNotEmpty())
        // 货币符号、版权符号与纯文字符号不会混进候选表。
        assertTrue(all.none { it in forbiddenSymbols })
        // 表情面板搜索用的全表不受影响。
        assertTrue(File(root, "emoji.txt").readLines().any { it.startsWith("悬浮\t") })
    }

    /** 英文、西德法意俄越马来韩、日语候选里的表情（tools/emoji/build_emoji_candidates.py）同一条门槛。 */
    @Test fun otherLanguagesCandidateEmojiAreCommonOnes() {
        val group = File("data/emoji_frequency_unicode.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            .associate { it.substringAfter('\t').replace("\uFE0F", "") to it.substringBefore('\t').toInt() }
        val tables = File("src/main/assets/emoji").listFiles { f -> f.name.startsWith("emoji_candidates_") }!!.toList()
        assertTrue(tables.size >= 9)
        val emoji = tables.flatMap { table -> table.readLines().filter { '\t' in it }.map { it.substringAfter('\t') } } +
            listOf("cyime_emoji_en.txt", "cyime_emoji_ja.txt").flatMap { name ->
                File("src/main/assets/rime_chinese/opencc/$name").readLines().filter { '\t' in it }
                    .flatMap { it.substringAfter('\t').split(' ').drop(1) }
            }
        val plainOnes = emoji.map { it.replace("\uFE0F", "") }
            .filter { "\u200D" !in it && it.codePoints().noneMatch { c -> c in 0x1F3FB..0x1F3FF } }
        assertTrue(plainOnes.isNotEmpty() && plainOnes.all { (group[it] ?: 99) <= 10 })
    }
}
