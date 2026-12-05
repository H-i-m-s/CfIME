package com.kingzcheung.xime.association

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * 扁平实现必须跑出与旧实现一字不差的记录。
 *
 * 基准文件是旧实现（[NgramTrie]、每个节点一个哈希表）生成的，新实现（[FlatNgramTrie]、节点与边
 * 连续数组）拿同一份语料、同一个基准文件逐条比对。不一致时报第一条：哪一项、期望什么、实际什么。
 *
 * 这里只读不写：基准是标准答案，不能由新实现覆盖。要重写基准走 [NgramTrieBaselineTest] 的写模式。
 */
class FlatNgramTrieBaselineTest {

    private val corpus: NgramCorpus by lazy { NgramTrieCorpus.build() }

    @Test
    fun `扁平实现与基准逐条一致`() {
        val actual = NgramTrieBaseline.record(corpus) { FlatNgramIndex() }
        val file = NgramTrieBaseline.baselineFile()

        if (!file.isFile) {
            fail("基准文件不存在：${file.absolutePath}\n基准是旧实现录下的，由 NgramTrieBaselineTest 生成，先跑那边。")
        }

        val expected = NgramTrieBaseline.readBaseline(file)
        NgramTrieBaseline.assertSameAsBaseline(expected, actual)
        println("[flat-baseline] 与基准逐条一致：${actual.size} 条")
    }

    /** 清空后能重新插入，且新老两边给出的结果一致。 */
    @Test
    fun `清空之后与旧实现同样可重建`() {
        val legacy = LegacyNgramIndex().filledWith(corpus.bigrams)
        val flat = FlatNgramIndex().filledWith(corpus.bigrams)

        legacy.clear()
        flat.clear()
        assertEquals("清空后的体积", 0, legacy.size())
        assertEquals("清空后的体积", 0, flat.size())
        assertEquals("清空后的记录", 0, legacy.getAllEntries().size)
        assertEquals("清空后的记录", 0, flat.getAllEntries().size)

        for (index in listOf(legacy, flat)) {
            index.insert(listOf("学", "习"), 2)
            index.insert(listOf("学", "生"), 3)
        }
        assertEquals("清空后重建的结果", snapshot(legacy), snapshot(flat))
    }

    private fun snapshot(index: NgramIndex): String = buildString {
        append(index.getAllEntries().sortedWith(compareBy(NgramTrieBaseline.PATH_ORDER) { it.first }))
        append('\n').append(index.next(listOf("学")))
        append('\n').append(index.next(listOf("不存在的字")))
        append('\n').append(index.observations(listOf("学")))
        append('\n').append(index.getFrequency(listOf("学", "习")))
        append('\n').append(index.size())
    }
}
