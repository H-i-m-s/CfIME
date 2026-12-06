package com.kingzcheung.xime.service

import com.kingzcheung.xime.handwriting.HanziPinyin
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.settings.PhraseMatchPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 没填编码的短语按读音进候选的纯逻辑（见 [PhraseReadings]）：读音归一、全拼与缩写命中、多音字、门槛、吞吐。
 * 不碰 Android：读音表用 [HanziPinyin.parse] 现拼一份，双拼用内置的小鹤键位。
 */
class PhraseReadingsTest {
    private val table = HanziPinyin.parse(sequenceOf(
        "洪\thóng", "金\tjīn", "宝\tbǎo", "重\tzhòng/chóng", "庆\tqìng",
        "女\tnǚ", "吕\tlǚ", "绿\tlǜ", "尼\tní", "好\thǎo",
    ))

    private fun compile(vararg words: String, scheme: DoublePinyinScheme? = null) =
        PhraseReadings.compile(words.toList(), table, scheme)

    private fun match(
        typed: String,
        phrases: List<PhraseReadings.Phrase>,
        threshold: Int = PhraseMatchPreferences.FULL,
    ): List<String> = PhraseReadings.matching(typed, threshold, phrases, emptySet())

    @Test
    fun readingsSplitBySlashAndDropTones() {
        // 多音字按 / 拆开，声调去掉，ü 写成 v（女 nǚ → nv）。
        assertEquals(listOf("zhong", "chong"), PhraseReadings.readings("zhòng/chóng"))
        assertEquals(listOf("nv"), PhraseReadings.readings("nǚ"))
        assertEquals(listOf("lv"), PhraseReadings.readings("lǜ"))
        assertEquals("nv", PhraseReadings.normalize("nǚ"))
        assertEquals("lv", PhraseReadings.normalize("lǚ"))
        assertNull(PhraseReadings.normalize(""))
        assertNull(PhraseReadings.normalize("3"))
    }

    @Test
    fun fullPinyinMatchesFromTheFirstCharacterOn() {
        val phrases = compile("洪金宝")
        assertEquals(listOf("洪金宝"), match("hongjinbao", phrases))
        // 短语比输入长：前缀也要过门槛，打全（默认）时不够。
        assertEquals(emptyList<String>(), match("hongjin", phrases))
        assertEquals(listOf("洪金宝"), match("hongjin", phrases, threshold = 4))
        // 最后一个字只打了半截（b），门槛是打全：不给。
        assertEquals(emptyList<String>(), match("hongjinb", phrases))
        // 门槛调到 5 位：半截的也给了。
        assertEquals(listOf("洪金宝"), match("hongji", phrases, threshold = 5))
    }

    @Test
    fun prefixHitsNeedTheThresholdAgainstTheWholeTrack() {
        val phrases = compile("洪金宝")
        // 打全（默认）：只有把这条短语的字全打到（全拼或缩写）才给。
        assertEquals(listOf("洪金宝"), match("hongjinbao", phrases))
        assertEquals(listOf("洪金宝"), match("hjb", phrases))
        assertEquals(emptyList<String>(), match("h", phrases))
        assertEquals(emptyList<String>(), match("hongjin", phrases))
        assertEquals(emptyList<String>(), match("hongji", phrases))
        // 门槛 4 位：够长的前缀给；缩写总共才 3 位，2 位不够。
        assertEquals(listOf("洪金宝"), match("hongjin", phrases, threshold = 4))
        assertEquals(emptyList<String>(), match("hj", phrases, threshold = 4))
    }

    @Test
    fun abbreviationsMatch() {
        val phrases = compile("洪金宝")
        assertEquals(listOf("洪金宝"), match("hjb", phrases))
        // 缩写的前缀也要过门槛：总共 3 位，打 2 位不够打全，门槛 4 时也不够。
        assertEquals(emptyList<String>(), match("hj", phrases))
        assertEquals(emptyList<String>(), match("hj", phrases, threshold = 4))
        assertEquals(emptyList<String>(), match("hx", phrases))
    }

    @Test
    fun everyReadingOfAPolyphonicCharacterMatches() {
        val phrases = compile("重庆")
        assertEquals(listOf("重庆"), match("chongqing", phrases))
        assertEquals(listOf("重庆"), match("zhongqing", phrases))
        assertEquals(listOf("重庆"), match("cq", phrases))
        assertEquals(listOf("重庆"), match("zq", phrases))
    }

    @Test
    fun unrelatedInputMisses() {
        val phrases = compile("洪金宝")
        assertEquals(emptyList<String>(), match("hongjinbaoq", phrases))
        assertEquals(emptyList<String>(), match("nihao", phrases))
        assertEquals(emptyList<String>(), match("x", phrases))
    }

    @Test
    fun doublePinyinUsesTheSchemeCodeAndTheLetterForAbbreviations() {
        val flypy = DoublePinyinScheme.FLYPY
        val phrases = compile("洪金宝", scheme = flypy)
        // 小鹤：hong → hs、jin → jb、bao → bc。
        assertEquals(listOf("洪金宝"), match("hsjbbc", phrases))
        // 双拼的前缀同样要过门槛：打全时 4 位不够，门槛 4 时才给。
        assertEquals(emptyList<String>(), match("hsjb", phrases))
        assertEquals(listOf("洪金宝"), match("hsjb", phrases, threshold = 4))
        assertEquals(listOf("洪金宝"), match("hjb", phrases))
        // 全拼的串在双拼下不算命中（用户打的不是这套码）。
        assertEquals(emptyList<String>(), match("hongjinbao", phrases))
        // ü 归一成 v 之后，nv、lv 在双拼里也对得上。
        assertEquals(listOf("女"), match("nv", compile("女", scheme = flypy)))
        assertEquals(listOf("绿"), match("lv", compile("绿", scheme = flypy)))
    }

    @Test
    fun completeMatchesComeBeforePrefixesAndKeepFileOrder() {
        val phrases = compile("洪金宝", "洪金", "洪")
        // 门槛 4：前缀能出，但完整命中（「洪」）在前，前缀之间按文件里的先后。
        assertEquals(listOf("洪", "洪金宝", "洪金"), match("hong", phrases, threshold = 4))
        assertEquals(listOf("洪金", "洪金宝"), match("hongjin", phrases, threshold = 4))
        // 打全时「洪」仍是完整命中，「洪金宝」「洪金」只是前缀，都不够门槛。
        assertEquals(listOf("洪"), match("hong", phrases))
    }

    @Test
    fun literalDigitsMatchUpToTheThresholdOnly() {
        // 数字键盘那条：没填编码、内容纯数字的短语按字面一位一位消耗这串数字。
        val phrases = compile("123456")
        // 门槛 4 位：打前四位就给（前缀命中）。
        assertEquals(listOf("123456"), match("1234", phrases, threshold = 4))
        // 门槛打全：前四位只是前缀，不够。
        assertEquals(emptyList<String>(), match("1234", phrases))
        // 打满整串是完整命中，不看门槛。
        assertEquals(listOf("123456"), match("123456", phrases))
    }

    @Test
    fun literalLettersMatchUpToTheEnglishThresholdOnly() {
        // 英文键盘那条：内容纯字母的短语同样按字面比，门槛是「英文」那一档。
        val phrases = compile("abcdef")
        assertEquals(listOf("abcdef"), match("abc", phrases, threshold = 3))
        // 打一位不够门槛 3。
        assertEquals(emptyList<String>(), match("a", phrases, threshold = 3))
        assertEquals(listOf("abcdef"), match("abcdef", phrases))
    }

    @Test
    fun digitsNeverReachChineseContent() {
        // 数字形态下短语内容里的汉字打不出来：洪金宝和 123 对不上，这是对的，不特判。
        val phrases = compile("洪金宝")
        assertEquals(emptyList<String>(), match("123", phrases))
        assertEquals(emptyList<String>(), match("123", phrases, threshold = 3))
    }

    @Test
    fun throughputStaysUnderHalfAMillisecond() {
        val pool = listOf(
            "洪" to "hóng", "金" to "jīn", "宝" to "bǎo", "重" to "zhòng/chóng", "庆" to "qìng",
            "女" to "nǚ", "尼" to "ní", "好" to "hǎo", "世" to "shì", "界" to "jiè",
            "你" to "nǐ", "我" to "wǒ", "他" to "tā", "的" to "de", "是" to "shì",
            "在" to "zài", "有" to "yǒu", "人" to "rén", "和" to "hé", "大" to "dà",
        )
        val bigTable = HanziPinyin.parse(pool.map { (c, reading) -> "$c\t$reading" }.asSequence())
        // 500 条、每条 5 个字，内容两两不同。
        val words = (0 until 500).map { n ->
            (0 until 5).joinToString("") { digit ->
                pool[(n / pow(pool.size, digit)) % pool.size].first.toString()
            }
        }
        val phrases = PhraseReadings.compile(words, bigTable, null)
        assertEquals(500, phrases.size)

        // 先热身，再计时：一万次匹配。
        repeat(500) { PhraseReadings.matching("hongjinbao", PhraseMatchPreferences.FULL, phrases, emptySet()) }
        val started = System.nanoTime()
        repeat(10_000) { PhraseReadings.matching("hongjinbao", PhraseMatchPreferences.FULL, phrases, emptySet()) }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000.0
        val average = elapsedMs / 10_000
        println("无编码短语匹配：500 条 × 一万次共 ${"%.1f".format(elapsedMs)} ms，平均 ${"%.4f".format(average)} ms/次")
        assertTrue("平均每次 ${average}ms，超过 0.5ms", average < 0.5)
    }

    private fun pow(base: Int, exponent: Int): Int {
        var value = 1
        repeat(exponent) { value *= base }
        return value
    }
}
