package com.kingzcheung.xime.association

import org.junit.Test
import java.util.Locale

/**
 * 换数据结构的相对对照：同一份语料、同一台电脑，量改前改后各跑一次，看比值。
 *
 * 这些数字是电脑 JVM 上的，不是真机指标。真机上从键盘弹出到学习数据可用要 1.2 到 1.6 秒，
 * 那部分开销主要来自把四万条记录一条条插进两层树，只有真机能代表它。
 * 这里不断言任何绝对阈值，只把数打进测试日志（报告里的 system-out）。
 */
class NgramTriePerformanceTest {

    @Test
    fun `性能对照`() {
        val corpus = NgramTrieCorpus.build()
        val queries = NgramTrieBaseline.queries(corpus)
        val prefixes = queries.getValue(NgramTrieBaseline.BIGRAM) + queries.getValue(NgramTrieBaseline.TRIGRAM)

        // 先跑两轮热身，避免把类加载和首次分配算进中位数
        repeat(2) { buildBoth(corpus) }

        val builds = (1..5).map { buildBoth(corpus) }
        val sorted = builds.sorted()
        val median = sorted[sorted.size / 2]

        val bigrams = corpus.bigramTrie()
        val trigrams = corpus.trigramTrie()

        var checksum = 0L
        val nextStarted = System.nanoTime()
        repeat(100) {
            for (prefix in prefixes) checksum += bigrams.next(prefix).size + trigrams.next(prefix).size
        }
        val nextRuns = System.nanoTime() - nextStarted

        val entriesStarted = System.nanoTime()
        val bigramEntries = bigrams.getAllEntries()
        val bigramEntriesNanos = System.nanoTime() - entriesStarted
        val trigramStarted = System.nanoTime()
        val trigramEntries = trigrams.getAllEntries()
        val trigramEntriesNanos = System.nanoTime() - trigramStarted
        checksum += bigramEntries.size + trigramEntries.size

        println("==== 性能对照（电脑 JVM，不是真机指标；只比改前改后的比值）====")
        println("[性能] 语料：二元 ${corpus.bigrams.size} 条、三元 ${corpus.trigrams.size} 条")
        println("[性能] 建两棵树（空树逐条插入）：中位 ${millis(median)} ms")
        println("[性能]   五次：${builds.joinToString(" ") { millis(it) }}")
        println("[性能] next()：${prefixes.size} 个前缀 × 100 轮，合计 ${millis(nextRuns)} ms")
        println("[性能] getAllEntries() 一次：二元 ${millis(bigramEntriesNanos)} ms，三元 ${millis(trigramEntriesNanos)} ms")
        println("[性能] 校验和（避免被测代码被优化掉）：$checksum")
    }

    private fun buildBoth(corpus: NgramCorpus): Long {
        val started = System.nanoTime()
        val bigrams = NgramTrie()
        corpus.bigrams.forEach { bigrams.insert(it.tokens, it.count) }
        val trigrams = NgramTrie()
        corpus.trigrams.forEach { trigrams.insert(it.tokens, it.count) }
        // 摸一下两棵树，确保这次插入真的发生过，不会被当成死代码
        sunk += bigrams.size() + trigrams.size()
        return System.nanoTime() - started
    }

    /** 只在内存里累积，防止上面的插入被优化掉。 */
    private var sunk = 0L

    private fun millis(nanos: Long): String = String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0)
}
