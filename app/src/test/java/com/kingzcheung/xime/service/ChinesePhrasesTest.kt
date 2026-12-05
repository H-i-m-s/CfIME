package com.kingzcheung.xime.service

import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.PhraseMatchPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** 打中文出短语的纯函数：拼音归一、按编码开头对、门槛、去重、上限（见 [ChinesePhrases]）。 */
class ChinesePhrasesTest {
    private val phrases = listOf(
        DictEntry("你好", "nihao"),
        DictEntry("你号", "nihao", 5),
        DictEntry("你好世界", "nihaoshijie"),
        DictEntry("尼", "ni"),
        DictEntry("拟好", "nihao"),
    )

    @Test
    fun typedCodeDropsSeparatorsSpacesAndCaret() {
        // 音节分隔符、空格、内联编辑插的光标竖线都归一掉。
        assertEquals("nihao", ChinesePhrases.typedCode("ni'hao"))
        assertEquals("nihao", ChinesePhrases.typedCode("ni hao"))
        assertEquals("nihao", ChinesePhrases.typedCode("ni|hao"))
        assertEquals("nihao", ChinesePhrases.typedCode("NI'HAO"))
        // 含非法字符（汉字、数字等）返回空：不拿半截编码去比。
        assertNull(ChinesePhrases.typedCode("ni好"))
        assertNull(ChinesePhrases.typedCode("ni3"))
        assertNull(ChinesePhrases.typedCode(""))
        assertNull(ChinesePhrases.typedCode(null))
    }

    @Test
    fun codeOfPrefersInputTextThenPreedit() {
        // 原始键入串与副本表里的码同形，先读它；显示串会被双拼展开、14 键合并，只在原始键入拿不到时兑底。
        assertEquals("nihao", ChinesePhrases.codeOf("nihao", "ni'hao"))
        // 原始键入空着（内联刷新那条路）：退回显示串。
        assertEquals("nihao", ChinesePhrases.codeOf("", "ni'hao"))
        // 原始键入带双拼辅助码里的数字时不能用，退回显示串。
        assertEquals("nihao", ChinesePhrases.codeOf("ni3", "ni'hao"))
        // 两边都拿不到纯字母编码（含已确认汉字）：整轮不给，不拿半截去比。
        assertNull(ChinesePhrases.codeOf("你好ni", "你好ni"))
    }

    @Test
    fun prefixMatchesFromTheThresholdOn() {
        // 门槛 2 位：打 ni 时编码以 ni 开头的都出，越接近打全的越前。
        assertEquals(listOf("尼", "你号", "你好", "拟好", "你好世界"), ChinesePhrases.matching("ni", phrases, 2))
        // 大写按同一口径归一。
        assertEquals(listOf("尼", "你号", "你好", "拟好", "你好世界"), ChinesePhrases.matching("NI", phrases, 2))
        // 门槛打全：编码没打满的不给；编码只有两位的尼打满自己就给。
        assertEquals(listOf("尼"), ChinesePhrases.matching("ni", phrases, PhraseMatchPreferences.FULL))
        assertEquals(emptyList<String>(),
            ChinesePhrases.matching("nih", listOf(phrases[0], phrases[2]), PhraseMatchPreferences.FULL))
    }

    @Test
    fun shortCodesAreNotKilledByALongerThreshold() {
        // 编码 2 位、门槛 4 位：打满这 2 位照样命中（min(4, 2)）。
        assertEquals(listOf("尼"), ChinesePhrases.matching("ni", listOf(phrases[3]), 4))
        // 编码没打满不给。
        assertEquals(emptyList<String>(), ChinesePhrases.matching("n", listOf(phrases[3]), 4))
    }

    @Test
    fun sameContentComesOnceAndEngineCandidatesAreSkipped() {
        // 内容相同的两条只给一次；引擎里已经有的（taken）不再插。
        assertEquals(listOf("尼"), ChinesePhrases.matching("ni", listOf(phrases[3], phrases[3]), 2))
        assertEquals(listOf("尼"), ChinesePhrases.matching("ni", phrases, 2, taken = setOf("你号", "你好", "拟好", "你好世界")))
        assertEquals(emptyList<String>(), ChinesePhrases.matching("ni", listOf(phrases[3]), 2, taken = setOf("尼")))
    }

    @Test
    fun atMostThreePerInput() {
        val many = (1..5).map { DictEntry("词$it", "cihao") }
        assertEquals(listOf("词1", "词2", "词3"), ChinesePhrases.matching("ci", many, 2))
        assertEquals(ChinesePhrases.LIMIT, ChinesePhrases.matching("ci", many, 2).size)
    }

    @Test
    fun keepsOnlyLetterCodesFromThePhraseFile() {
        val file = File.createTempFile("custom_phrase", ".txt")
        try {
            // 分隔符在短语表里原样存在、字母开头的带数字编码、纯数字编码：后两类不归这条管。
            file.writeText("你好\tni hao\t5\n快捷\tdz1\n号码\t138\n世界\tni'hao\n")
            assertEquals(listOf(DictEntry("你好", "nihao", 5), DictEntry("世界", "nihao")),
                ChinesePhrases.phrases(file))
        } finally {
            file.delete()
        }
    }
}
