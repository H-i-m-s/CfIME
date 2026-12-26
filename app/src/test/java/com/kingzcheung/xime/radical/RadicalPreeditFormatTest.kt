package com.kingzcheung.xime.radical

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 拆字编码栏显示与显式分词排序的两条纯规则：
 * 用户没打撇号时按首选条目的带点部件码补显示用的撇号；用户打了撇号时把分段吻合的条目排前面。
 */
class RadicalPreeditFormatTest {
    @Test fun emptyInputStaysEmpty() {
        assertEquals("", formatRadicalPreedit("", "bai'shao"))
        assertEquals("", formatRadicalPreedit("", null))
    }

    @Test fun userTypedApostropheIsKeptAsIs() {
        assertEquals("bai's", formatRadicalPreedit("bai's", "bai'shao"))
        assertEquals("bai'shao", formatRadicalPreedit("bai'shao", "bai'shao"))
        // 用户自己划的边界和词典不一样也原样显示，不按词典改写。
        assertEquals("ba'ish", formatRadicalPreedit("ba'ish", "bai'shao"))
    }

    @Test fun fullCodeGetsDictionaryBoundary() {
        assertEquals("bai'shao", formatRadicalPreedit("baishao", "bai'shao"))
        assertEquals("bai'shao", formatRadicalPreedit("baishao", "bai'shao'xxx"))
    }

    @Test fun partialCodeGetsOnlyInternalBoundary() {
        assertEquals("bai'sh", formatRadicalPreedit("baish", "bai'shao"))
        assertEquals("bai's", formatRadicalPreedit("bais", "bai'shao"))
    }

    @Test fun singleLetterAndTrailingBoundaryDoNotProduceDanglingApostrophe() {
        assertEquals("b", formatRadicalPreedit("b", "bai'shao"))
        assertEquals("bai", formatRadicalPreedit("bai", "bai'shao"))
    }

    @Test fun mismatchedOrMissingDottedCodeLeavesInputUnchanged() {
        assertEquals("baish", formatRadicalPreedit("baish", null))
        assertEquals("baish", formatRadicalPreedit("baish", ""))
        assertEquals("baish", formatRadicalPreedit("baish", "bai"))
        // 首选条目的连写串不以当前输入开头（比如前缀查询走了更长的模糊匹配）：不硬插撇号。
        assertEquals("baish", formatRadicalPreedit("baish", "shao'bai"))
    }

    @Test fun explicitApostrophePutsBoundaryMatchedEntriesFirstAndKeepsTheRest() {
        val bai = RadicalCodedText("白", "bai'shao")
        val other = RadicalCodedText("百", "bai'se")
        val unrelated = RadicalCodedText("败", "bai'xia")
        val ranked = rankRadicalEntries(listOf(other, bai, unrelated), "bai'sh")
        assertEquals(listOf(bai, other, unrelated), ranked)
    }

    @Test fun entriesWithoutBoundaryMatchKeepRelativeOrderAndAreNotDropped() {
        val first = RadicalCodedText("白", "bai'se")
        val second = RadicalCodedText("百", "baishao")
        val hits = listOf(first, second)
        assertEquals(hits, rankRadicalEntries(hits, "bai'x"))
        // 一个都配不上时原样返回同一份列表，不丢任何同键候选。
        assertSame(hits, rankRadicalEntries(hits, "bai'x"))
    }

    @Test fun noExplicitApostropheKeepsOrderUntouched() {
        val first = RadicalCodedText("白", "bai'se")
        val second = RadicalCodedText("百", "bai'shao")
        val hits = listOf(first, second)
        assertSame(hits, rankRadicalEntries(hits, "baishao"))
    }
}
