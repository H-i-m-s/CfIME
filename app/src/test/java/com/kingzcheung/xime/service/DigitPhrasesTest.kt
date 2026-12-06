package com.kingzcheung.xime.service

import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.PhraseMatchPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class DigitPhrasesTest {
    private val phrases = listOf(
        DictEntry("me@example.com", "1"),
        DictEntry("https://example.com", "12"),
        DictEntry("13800138000", "138"),
        DictEntry("我的地址", "1", 5),
        DictEntry("hello", "hi"),
    )

    @Test
    fun trailingDigitsOnly() {
        assertEquals("123", DigitPhrases.typedDigits("abc123"))
        assertEquals("１２", DigitPhrases.typedDigits("电话１２"))
        assertNull(DigitPhrases.typedDigits("123a"))
        assertNull(DigitPhrases.typedDigits(""))
        assertNull(DigitPhrases.typedDigits(null))
        assertEquals("12", DigitPhrases.code("１２"))
    }

    @Test
    fun codePrefixFromTwoDigits() {
        // 门槛 2 位时：编码两位以上的短语打满两位开始按编码开头给（用户 12-05），12 带出以 12 开头的，13 带出 138，9 什么都不给。
        assertEquals(listOf("https://example.com"), DigitPhrases.matching("12", phrases, 2))
        assertEquals(listOf("13800138000"), DigitPhrases.matching("13", phrases, 2))
        assertEquals(listOf("13800138000"), DigitPhrases.matching("138", phrases, 2))
        assertEquals(emptyList<String>(), DigitPhrases.matching("9", phrases, 2))
        assertEquals(emptyList<String>(), DigitPhrases.matching("", phrases, 2))
        // 编码只有 1 位的短语不在门槛之下：门槛 2 位也是打满它自己的 1 位就给（min(2, 1)），短编码不会被打死；权重高的在前。
        assertEquals(listOf("我的地址", "me@example.com"), DigitPhrases.matching("1", phrases, 2))
        assertEquals(listOf("https://example.com"), DigitPhrases.suggestions("号码12", phrases, 2))
        assertEquals(listOf("我的地址", "me@example.com"), DigitPhrases.suggestions("号码1", phrases, 2))
        assertEquals(emptyList<String>(), DigitPhrases.suggestions("abc", phrases, 2))
    }

    @Test
    fun closerCodesComeFirst() {
        val list = listOf(
            DictEntry("远的那条", "12345"),
            DictEntry("近的那条", "123"),
        )
        assertEquals(listOf("近的那条", "远的那条"), DigitPhrases.matching("123", list, 2))
        assertEquals(listOf("远的那条"), DigitPhrases.matching("1234", list, 2))
        assertEquals(listOf("远的那条"), DigitPhrases.matching("12345", list, 2))
    }

    @Test
    fun sameDistanceFallsBackToWeight() {
        val list = listOf(
            DictEntry("低权", "12345", 1),
            DictEntry("高权", "12346", 9),
        )
        assertEquals(listOf("高权", "低权"), DigitPhrases.matching("1234", list, 2))
    }

    @Test
    fun phraseSameAsDigitsIsSkipped() {
        assertEquals(emptyList<String>(), DigitPhrases.matching("110", listOf(DictEntry("110", "110")), 2))
    }

    @Test
    fun fullLengthThresholdWaitsForTheWholeCode() {
        // 打全这一档是「编码多长就打多长」，不是 min(7, L)：11 位的手机号短语打 7 位、10 位都不给。
        val list = listOf(DictEntry("手机号那条", "13800138000"))
        assertEquals(emptyList<String>(), DigitPhrases.matching("1380013", list, PhraseMatchPreferences.FULL))
        assertEquals(emptyList<String>(), DigitPhrases.matching("1380013800", list, PhraseMatchPreferences.FULL))
        assertEquals(listOf("手机号那条"),
            DigitPhrases.matching("13800138000", list, PhraseMatchPreferences.FULL))
    }

    @Test
    fun thresholdBeyondShortCodeStillAppearsAtItsOwnLength() {
        // 门槛 4 位时，编码只有 2 位的短语打满 2 位照样给（min(4, 2)），不会被打死。
        val list = listOf(DictEntry("两位编码", "12"))
        assertEquals(emptyList<String>(), DigitPhrases.matching("1", list, 4))
        assertEquals(listOf("两位编码"), DigitPhrases.matching("12", list, 4))
    }

    @Test
    fun readsOnlyDigitCodesAndRereadsWhenFileChanges() {
        val file = File.createTempFile("custom_phrase", ".txt")
        try {
            file.writeText("# Rime table\n#@/db_name\tcustom_phrase\nme@example.com\t1\n你好\tnihao\n")
            assertEquals(listOf(DictEntry("me@example.com", "1")), DigitPhrases.phrases(file))
            file.writeText("# Rime table\nme@example.com\t1\nhttps://example.com\t12\n")
            file.setLastModified(file.lastModified() + 2000)
            assertEquals(2, DigitPhrases.phrases(file).size)
            assertEquals(2, DigitPhrases.cachedPhrases().size)
        } finally {
            file.delete()
        }
    }
}
