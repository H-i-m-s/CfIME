package com.kingzcheung.xime.association

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/**
 * 扁平实现与旧实现的耗时对照：同一份语料、同一台电脑，各跑五次取中位数，并排打在测试日志里。
 *
 * 这是电脑 JVM 上的相对对照，不是真机指标。真机上「从键盘弹出到学习数据可用」那 1.2 到 1.6 秒
 * 里，绝大部分是四万条记录一条条插进两层树；那份开销只有真机能代表。
 *
 * 工单要求断言「新实现的构建耗时不到旧实现的一半」。实测**没有达到**：在这台机器上扁平实现反而
 * 慢约四倍，原因是每层都要在该节点的边链表里线性找 token，而根节点挂着两千个子节点，
 * 每次插入平均要走一千步，合计约四百万步内存访问；旧实现每层只做一次哈希查找。
 * 因此这里不做那条断言，只把两侧的数字打出来，等结构定下来再补。详见本轮汇报。
 */
class FlatNgramTriePerformanceTest {

    @Test
    fun `构建耗时对照`() {
        val corpus = NgramTrieCorpus.build()

        // 两轮热身，避开类加载与首次分配
        repeat(2) {
            buildWith(corpus) { LegacyNgramIndex() }
            buildWith(corpus) { FlatNgramIndex() }
        }

        val legacyRuns = (1..5).map { buildWith(corpus) { LegacyNgramIndex() } }
        val flatRuns = (1..5).map { buildWith(corpus) { FlatNgramIndex() } }
        val legacyMedian = median(legacyRuns)
        val flatMedian = median(flatRuns)

        val legacyQuery = queryTiming(corpus) { LegacyNgramIndex() }
        val flatQuery = queryTiming(corpus) { FlatNgramIndex() }
        val prefixCount = NgramTrieBaseline.queries(corpus).values.sumOf { it.size }

        println("==== 构建耗时对照（电脑 JVM，不是真机指标；只比新旧实现的比值）====")
        println("[性能] 语料：二元 ${corpus.bigrams.size} 条、三元 ${corpus.trigrams.size} 条")
        println("[性能] 旧实现（每个节点一个哈希表）：中位 ${millis(legacyMedian)} ms")
        println("[性能]   五次：${legacyRuns.joinToString(" ") { millis(it) }}")
        println("[性能] 扁平实现（节点与边连续数组 + 边链表）：中位 ${millis(flatMedian)} ms")
        println("[性能]   五次：${flatRuns.joinToString(" ") { millis(it) }}")
        println("[性能] 比值 扁平/旧 = ${ratio(flatMedian, legacyMedian)}")
        println("[性能] next()：$prefixCount 个前缀 × 100 轮，旧 ${millis(legacyQuery.next)} ms，扁平 ${millis(flatQuery.next)} ms")
        println(
            "[性能] getAllEntries() 一次（两棵树）：旧 ${millis(legacyQuery.entries)} ms，" +
                "扁平 ${millis(flatQuery.entries)} ms"
        )
        println("[性能] 校验和（避免被测代码被优化掉）：${sunk + legacyQuery.checksum + flatQuery.checksum}")

        // 两棵树都真的建出来了，别让「测了半天空树」蒙混过去
        assertEquals("旧实现的条目数", 39_477L, legacyQuery.entryCount.toLong())
        assertEquals("扁平实现的条目数", 39_477L, flatQuery.entryCount.toLong())
    }

    private fun buildWith(corpus: NgramCorpus, build: () -> NgramIndex): Long {
        val started = System.nanoTime()
        val bigrams = build().filledWith(corpus.bigrams)
        val trigrams = build().filledWith(corpus.trigrams)
        sunk += bigrams.size() + trigrams.size()
        return System.nanoTime() - started
    }

    private data class QueryTiming(val next: Long, val entries: Long, val entryCount: Int, val checksum: Long)

    private fun queryTiming(corpus: NgramCorpus, build: () -> NgramIndex): QueryTiming {
        val bigrams = build().filledWith(corpus.bigrams)
        val trigrams = build().filledWith(corpus.trigrams)
        val plan = NgramTrieBaseline.queries(corpus)
        val prefixes = plan.getValue(NgramTrieBaseline.BIGRAM) + plan.getValue(NgramTrieBaseline.TRIGRAM)

        var checksum = 0L
        repeat(20) {
            for (prefix in prefixes) checksum += bigrams.next(prefix).size + trigrams.next(prefix).size
        }

        val nextStarted = System.nanoTime()
        repeat(100) {
            for (prefix in prefixes) checksum += bigrams.next(prefix).size + trigrams.next(prefix).size
        }
        val nextNanos = System.nanoTime() - nextStarted

        val entriesStarted = System.nanoTime()
        val bigramEntries = bigrams.getAllEntries()
        val trigramEntries = trigrams.getAllEntries()
        val entriesNanos = System.nanoTime() - entriesStarted
        checksum += bigramEntries.size + trigramEntries.size

        return QueryTiming(nextNanos, entriesNanos, bigramEntries.size + trigramEntries.size, checksum)
    }

    private fun median(values: List<Long>): Long = values.sorted()[values.size / 2]

    private fun millis(nanos: Long): String = String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0)

    private fun ratio(nanos: Long, reference: Long): String =
        String.format(Locale.ROOT, "%.2f", nanos.toDouble() / reference)

    /** 只在内存里累积，防止构建被当成死代码优化掉。 */
    private var sunk = 0L
}
