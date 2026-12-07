package com.kingzcheung.xime.service

import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.PhraseMatchPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class EnglishPhrasesTest {
    private val phrases = listOf(
        DictEntry("me@example.com", "yx"),
        DictEntry("我的邮箱", "yx", 5),
        DictEntry("https://example.com", "yxw"),
        DictEntry("hello", "hello"),
    )

    @Test
    fun onlyTheWholeCodeMatchesIgnoringCase() {
        // 默认打全：和中文拼音里的短语一样要打完整编码：yx 不给 yxw 那条；权重高的先。
        val full = PhraseMatchPreferences.FULL
        assertEquals(listOf("我的邮箱", "me@example.com"), EnglishPhrases.matching("yx", phrases, full))
        assertEquals(listOf("我的邮箱", "me@example.com"), EnglishPhrases.matching("YX", phrases, full))
        assertEquals(emptyList<String>(), EnglishPhrases.matching("y", phrases, full))
        // 短语和打的字母一样：不重复给。
        assertEquals(emptyList<String>(), EnglishPhrases.matching("hello", phrases, full))
        assertEquals(emptyList<String>(), EnglishPhrases.matching("", phrases, full))
        assertEquals(emptyList<String>(), EnglishPhrases.matching("y x", phrases, full))
    }

    @Test
    fun thresholdOneOffersFromTheFirstLetter() {
        // 门槛 1 位：打一个字母就按编码开头给；排序是权重降序，再按表里的先后。
        assertEquals(listOf("我的邮箱", "me@example.com", "https://example.com"),
            EnglishPhrases.matching("y", phrases, 1))
        // 打两位时编码以这两位开头的都在（不分大小写）；按开头对，不是只认完整编码。
        assertEquals(listOf("我的邮箱", "me@example.com", "https://example.com"),
            EnglishPhrases.matching("YX", phrases, 1))
    }

    @Test
    fun thresholdNeverLosesShortCodes() {
        // 门槛 4 位时编码只有两位的短语打满两位就给（min(4, 2)）；编码中段对得上不算。
        assertEquals(listOf("我的邮箱", "me@example.com"), EnglishPhrases.matching("yx", phrases, 4))
        assertEquals(emptyList<String>(), EnglishPhrases.matching("x", phrases, 1))
    }

    @Test
    fun phrasesGoBeforeCompletionsWithoutDuplicates() {
        assertEquals(listOf("me@example.com", "yxa", "yxb"),
            EnglishPhrases.merge(listOf("me@example.com"), listOf("yxa", "yxb"), 5))
        assertEquals(listOf("yxa", "yxb"), EnglishPhrases.merge(emptyList(), listOf("yxa", "yxb"), 5))
        assertEquals(listOf("a", "b"), EnglishPhrases.merge(listOf("a"), listOf("a", "b", "c"), 2))
    }

    @Test
    fun upperCaseCodeMatchesLowerCaseInput() {
        // 编码存成大写也算：打小写、打大写都命中，存下来的是小写，显示的内容照原样。
        val coded = listOf(DictEntry("洪金宝", "HJB"), DictEntry("Hello World", "HW", 5))
        val full = PhraseMatchPreferences.FULL
        assertEquals(listOf("洪金宝"), EnglishPhrases.matching("hjb", coded, 3))
        assertEquals(listOf("Hello World"), EnglishPhrases.matching("HW", coded, 2))
        assertEquals(listOf("Hello World"), EnglishPhrases.matching("hw", coded, full))
        // 内容和打的字母大小写不同也算同一串：不重复给。
        assertEquals(emptyList<String>(), EnglishPhrases.matching("helloworld", listOf(DictEntry("HelloWorld", "HelloWorld")), full))
    }

    @Test
    fun keepsLetterInitialCodesFromThePhraseFile() {
        val file = File.createTempFile("custom_phrase", ".txt")
        try {
            file.writeText("我的邮箱\tyx\t5\n13800138000\t138\n混合\ta1\n第一行\u2028第二行\tdz\n大写编码\tHW\t5\n")
            // 大写编码也收，收进来统一是小写；字母开头、后面带数字的（a1）也收，打数字接着算这个词靠它；
            // 纯数字、数字开头的编码（138）不归英文这条管。
            assertEquals(listOf("yx", "a1", "hw"), EnglishPhrases.phrases(file).map { it.code })
        } finally {
            file.delete()
        }
    }

    // 上游 1.16.8 的新用例。口径按上游放宽（字母数字混排的编码也收进英文表，hasPrefix 才可能有结果），
    // 只是编码仍按我们这边的习惯统一小写（匹配本来就不分大小写，只有这条断言看得到）。
    @Test
    fun mixedCodeRemainsSelectableAfterTypingTheDigit() {
        val file = File.createTempFile("custom_phrase", ".txt")
        try {
            file.writeText("我的邮箱\tyx\t5\n13800138000\t138\n项目A2\tOK2\n第一行\u2028第二行\tdz\n")
            val entries = EnglishPhrases.phrases(file)
            assertEquals(listOf("yx", "ok2"), entries.map { it.code })
            assertEquals(true, EnglishPhrases.hasPrefix("ok2", entries))
            assertEquals(false, EnglishPhrases.hasPrefix("ok3", entries))
            assertEquals(false, EnglishPhrases.hasPrefix("2", entries))
            val typed = commitEnglishLetter(CandidateState(pendingEnglishText = "Ok"), "2", false, { true }) { true }!!
            assertEquals(listOf("项目A2"), EnglishPhrases.matching(typed.pendingEnglishText, entries))
        } finally {
            file.delete()
        }
    }
}
