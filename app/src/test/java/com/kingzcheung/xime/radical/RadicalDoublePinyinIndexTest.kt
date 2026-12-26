package com.kingzcheung.xime.radical

import com.kingzcheung.xime.settings.DoublePinyinScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 双拼拆字的两块纯规则：
 * 1. 双拼索引的构建与查询（全拼部件码按双拼键位换码、前缀查、一个双拼码对多个音节、撇号排序）；
 * 2. 双拼显示编码的格式化（保留双拼原码 / 展开成全拼、微软方案的分号键）。
 */
class RadicalDoublePinyinIndexTest {
    private val flypy = DoublePinyinScheme.FLYPY
    private val shoudao = DoublePinyinScheme.SHOUDAO
    private val microsoft = DoublePinyinScheme.MICROSOFT

    @Test fun builtinCodesMatchTheExpectedKeys() {
        // 下面的用例都按这两套键位拼码，先把键位固定住：键位表变了这里会先失败，不至于是索引哪里坏了。
        assertEquals("bd", flypy.code("bai"))
        assertEquals("uc", flypy.code("shao"))
        assertEquals("ho", flypy.code("huo"))
        assertEquals("dk", shoudao.code("den"))
        assertEquals("dk", shoudao.code("dia"))
        assertEquals("j;", microsoft.code("jing"))
    }

    @Test fun exactDoublePinyinCodeFindsTheEntryBuiltFromFullPinyin() {
        val entries = listOf(
            RadicalCodedText("的", "bai'shao"),
            RadicalCodedText("白", "bai"),
            // 有个音节换不出双拼码的条目整个不进双拼索引，不拿半截码硬拼。
            RadicalCodedText("坏", "bai'zzz"),
        )
        val index = buildDoublePinyinIndex(entries, flypy)

        val hits = queryDoublePinyinIndex(index, "bduc", 30)
        assertEquals(listOf("的"), hits.map { it.text })
        assertEquals("bai'shao", hits[0].fullDottedCode)
        assertEquals("bd'uc", hits[0].dpDotted)

        // 换不出码的那条不挂在任何双拼键下：bai 自己的键只有「白」。
        assertEquals(listOf("白"), queryDoublePinyinIndex(index, "bd", 30).map { it.text })
        assertTrue(queryDoublePinyinIndex(index, "bdzz", 30).isEmpty())
    }

    @Test fun prefixQueryFindsLongerPartCodes() {
        val index = buildDoublePinyinIndex(listOf(RadicalCodedText("的", "bai'shao")), flypy)
        // 打到一半的三键（bdu）不是任何精确键，按前缀找回整条 bd'uc。
        assertEquals(listOf("的"), queryDoublePinyinIndex(index, "bdu", 30).map { it.text })
        // 上限为 0 时什么都不返回。
        assertTrue(queryDoublePinyinIndex(index, "bduc", 0).isEmpty())
    }

    @Test fun oneDoublePinyinCodeKeepsEntriesOfEveryCollidingSyllable() {
        val entries = listOf(
            RadicalCodedText("A", "den"),
            RadicalCodedText("B", "dia"),
            RadicalCodedText("C", "den'dia"),
        )
        val index = buildDoublePinyinIndex(entries, shoudao)
        // dk 既是 den 也是 dia：两边的条目都要在同一个键下，不能只留一个。
        assertEquals(listOf("A", "B"), queryDoublePinyinIndex(index, "dk", 30).map { it.text })
        // 多部件码逐节换码（den'dia → dk'dk）。
        val multi = queryDoublePinyinIndex(index, "dkdk", 30)
        assertEquals(listOf("C"), multi.map { it.text })
        assertEquals("dk'dk", multi[0].dpDotted)
    }

    @Test fun explicitApostrophePutsDoublePinyinBoundaryMatchesFirst() {
        val matched = RadicalDoublePinyinEntry("白", "bai'shao", "bd'uc")
        val other = RadicalDoublePinyinEntry("百", "bai'she", "bd'ue")
        val index = RadicalDoublePinyinIndex(mapOf("bduc" to listOf(other, matched)), arrayOf("bduc"))

        assertEquals(listOf(matched, other), queryDoublePinyinIndex(index, "bd'uc", 10))
        // 没打撇号时顺序原样，不重排、不丢条目。
        assertEquals(listOf(other, matched), queryDoublePinyinIndex(index, "bduc", 10))
    }

    @Test fun formatterRawDoublePinyinGroupsEveryTwoKeys() {
        assertEquals("ho'ho", formatDoublePinyinPreedit("hoho", flypy, true, null))
        // 奇数个键：最后一键单独一段。
        assertEquals("ho'h", formatDoublePinyinPreedit("hoh", flypy, true, null))
        // 用户自己打的撇号只用来分段，显示仍按两键一组排。
        assertEquals("bd'uc", formatDoublePinyinPreedit("bd'uc", flypy, true, null))
        assertEquals("b'du", formatDoublePinyinPreedit("b'du", flypy, true, null))
    }

    @Test fun formatterKeepsSemicolonAsOneKeyForMicrosoft() {
        // ing 在分号键上：j; 是一个音节的两键，不是三个字符。
        assertEquals("j;", formatDoublePinyinPreedit("j;", microsoft, true, null))
        assertEquals("j;'j;", formatDoublePinyinPreedit("j;j;", microsoft, true, null))
        assertEquals("j;'j", formatDoublePinyinPreedit("j;j", microsoft, true, null))
    }

    @Test fun formatterExpandsToFullPinyinUsingTopEntrySyllableFirst() {
        // 首选条目的全拼部件码同位置音节优先（huo'huo 对应 ho'ho）。
        assertEquals("huo'huo", formatDoublePinyinPreedit("hoho", flypy, false, "huo'huo"))
        // 首选对不上那一段（第二个音节的双拼码不是 ho）时退回音节表里较常用的那个。
        assertEquals("huo'huo", formatDoublePinyinPreedit("hoho", flypy, false, "huo'guo"))
        // 没有首选条目时也能展开。
        assertEquals("huo'huo", formatDoublePinyinPreedit("hoho", flypy, false, null))
        // 微软方案的分号键展开成 ing。
        assertEquals("jing", formatDoublePinyinPreedit("j;", microsoft, false, "jing"))
        assertEquals("jing", formatDoublePinyinPreedit("j;", microsoft, false, null))
    }

    @Test fun formatterExpandsSingleKeyToSpecialInitial() {
        // 小鹤 v 是 zh，i 是 ch，u 是 sh；别的单键原样留着。
        assertEquals("zh", formatDoublePinyinPreedit("v", flypy, false, null))
        assertEquals("zh'huo", formatDoublePinyinPreedit("v'ho", flypy, false, null))
        assertEquals("h", formatDoublePinyinPreedit("h", flypy, false, null))
    }

    @Test fun formatterFallsBackSafelyOnUnknownKeysAndEmptyInput() {
        assertEquals("", formatDoublePinyinPreedit("", flypy, false, null))
        // 只有撇号：切不出音节，原样返回输入。
        assertEquals("'", formatDoublePinyinPreedit("'", flypy, false, null))
        // 换不出音节的键原样留着，不吞键也不崩（小鹤键位里没有任何音节的双拼码是 bv）。
        assertEquals("bv", formatDoublePinyinPreedit("bv", flypy, false, null))
        assertEquals("q", formatDoublePinyinPreedit("q", flypy, false, null))
    }
}
