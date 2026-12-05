package com.kingzcheung.xime.association

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

/**
 * 锁住两层索引的对外行为：整棵树的路径与次数、前缀的后继与概率、频率、观察数、体积。
 *
 * 基准文件 `app/src/test/resources/ngram-baseline.txt` 由本测试生成并提交进 git。
 * 生成与比对分开：
 *  - 加系统属性 `ngram.baseline.write=true` 重跑，写回基准文件；
 *  - 否则读基准文件与当前实现逐条比对，第一条不一致就报出来。
 *
 * 底层换成扁平数组以后，这个文件不改也应当全部通过。
 */
class NgramTrieBaselineTest {

    private val corpus: NgramCorpus by lazy { NgramTrieCorpus.build() }

    @Test
    fun `基准与当前实现逐条一致`() {
        val actual = NgramTrieBaseline.record(corpus)
        val file = baselineFile()

        if (writeRequested()) {
            file.parentFile?.mkdirs()
            file.writeText(HEADER + actual.joinToString("\n") + "\n", Charsets.UTF_8)
            println("[ngram-baseline] 已重写 ${file.absolutePath}：${actual.size} 条")
            return
        }

        if (!file.isFile) {
            fail("基准文件不存在：${file.absolutePath}\n$HOW_TO_WRITE")
        }

        val expected = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() && !it.startsWith("#") }
        val shared = minOf(expected.size, actual.size)
        for (index in 0 until shared) {
            if (expected[index] != actual[index]) {
                val where = expected[index].split('\t').take(2).joinToString(" ")
                fail(
                    "第 ${index + 1} 条不一致（$where）\n" +
                        "期望：${expected[index]}\n" +
                        "实际：${actual[index]}\n" +
                        "若这是有意改动，重写基准：$HOW_TO_WRITE"
                )
            }
        }
        if (expected.size != actual.size) {
            fail(
                "基准 ${expected.size} 条，实际 ${actual.size} 条，" +
                    "从第 ${shared + 1} 条开始对不上\n若这是有意改动，重写基准：$HOW_TO_WRITE"
            )
        }
        println("[ngram-baseline] 与基准逐条一致：${actual.size} 条")
    }

    /**
     * 前缀抽样不能因为换抽样方式而变薄：每层都要有人，最大扇出的那个必须在里面，
     * 边界情况（不存在的前缀、空前缀、只给一个字、存在但没后继的二元组）也都在。
     */
    @Test
    fun `查询前缀按扇出分层覆盖`() {
        val plan = NgramTrieBaseline.plan(corpus)
        val rowsByTree = mapOf(
            NgramTrieBaseline.BIGRAM to NgramTrieBaseline.fanoutByPrefix(corpus.bigrams, 1),
            NgramTrieBaseline.TRIGRAM to NgramTrieBaseline.fanoutByPrefix(corpus.trigrams, 2),
        )

        for ((tree, rows) in rowsByTree) {
            val prefixes = plan.prefixes.getValue(tree)
            val strata = plan.strata.getValue(tree)
            val layerSizes = NgramTrieBaseline.FANOUT_LAYERS.map { (label, range) ->
                label to rows.count { it.second in range }
            }
            println(
                "[查询] $tree 前缀 ${prefixes.size} 个；分层 " +
                    strata.joinToString("  ") { (label, take) ->
                        "$label: ${layerSizes.first { it.first == label }.second} 条里抽 $take"
                    }
            )

            assertTrue("$tree 前缀太少：${prefixes.size} 个", prefixes.size in 90..130)
            assertTrue("$tree 缺最大扇出的前缀", prefixes.contains(rows.first().first))
            for ((label, size) in layerSizes) {
                val take = strata.first { it.first == label }.second
                if (size == 0) {
                    assertEquals("$tree 的 $label 层是空的，不该抽", 0, take)
                } else {
                    assertTrue("$tree 的 $label 层 ${size} 条里一条都没抽", take >= 1)
                }
            }
        }

        val bigramPrefixes = plan.prefixes.getValue(NgramTrieBaseline.BIGRAM)
        assertTrue("bigram 缺空前缀", bigramPrefixes.contains(emptyList<String>()))
        assertTrue("bigram 缺语料里不存在的字", bigramPrefixes.contains(listOf(NgramTrieBaseline.ABSENT_LETTER)))
        val trigramPrefixes = plan.prefixes.getValue(NgramTrieBaseline.TRIGRAM)
        assertTrue("trigram 缺空前缀", trigramPrefixes.contains(emptyList<String>()))
        assertTrue("trigram 缺只给一个字的前缀", trigramPrefixes.any { it.size == 1 })
        assertTrue("trigram 缺存在但没后继的二元组", trigramPrefixes.any { it.size == 2 })
        println("[查询] 合计 ${plan.prefixes.values.sumOf { it.size }} 个前缀")
    }

    @Test
    fun `固定种子每次生成完全相同的语料`() {
        val once = NgramTrieCorpus.build()
        val twice = NgramTrieCorpus.build()
        assertEquals(once.tokens, twice.tokens)
        assertEquals(once.bigrams, twice.bigrams)
        assertEquals(once.trigrams, twice.trigrams)
    }

    /**
     * 语料的形状对不对由这里兜着：分位数对不上，基准锁住的就不是真实数据的行为。
     * 真机那份文件的分布见 [NgramTrieCorpus] 的说明。
     */
    @Test
    fun `语料形状贴近真机学习文件`() {
        val bigramCounts = corpus.bigramTrie().getAllEntries().map { it.second }.sorted()
        val trigramCounts = corpus.trigramTrie().getAllEntries().map { it.second }.sorted()
        val bigramFanout = NgramTrieBaseline.fanoutByPrefix(corpus.bigrams, 1).map { it.second }.sorted()
        val trigramFanout = NgramTrieBaseline.fanoutByPrefix(corpus.trigrams, 2).map { it.second }.sorted()
        val distinctTokens = (corpus.bigrams + corpus.trigrams).flatMap { it.tokens }.toSet()
        val letters = distinctTokens.count { token -> token.all { it in 'a'..'z' } }

        println(
            "[语料] 记录 二元 ${corpus.bigrams.size} / 三元 ${corpus.trigrams.size}" +
                "（真机 21,888 / 18,937）；去重后 二元 ${corpus.distinctBigrams} / 三元 ${corpus.distinctTrigrams}"
        )
        println("[语料] 去重 token ${distinctTokens.size} 个（其中拼音字母串 $letters 个），真机约 2,000 个")
        println(
            "[语料] 次数 中位 ${quantile(bigramCounts, 0.50)} / P90 ${quantile(bigramCounts, 0.90)} / " +
                "P99 ${quantile(bigramCounts, 0.99)} / 最大 ${bigramCounts.last()}" +
                "（真机 1 / 6 / 41 / 672）"
        )
        println(
            "[语料] 首字扇出 中位 ${quantile(bigramFanout, 0.50)} / P90 ${quantile(bigramFanout, 0.90)} / " +
                "P99 ${quantile(bigramFanout, 0.99)} / 最大 ${bigramFanout.last()}" +
                "（真机 3 / 28 / 124 / 405）"
        )
        println(
            "[语料] 三元组前缀扇出 中位 ${quantile(trigramFanout, 0.50)} / P90 ${quantile(trigramFanout, 0.90)} / " +
                "P99 ${quantile(trigramFanout, 0.99)} / 最大 ${trigramFanout.last()}" +
                "（真机 1 / 2 / 6 / 29）"
        )

        assertEquals("二元组记录条数", NgramTrieCorpus.BIGRAM_RECORDS, corpus.bigrams.size)
        assertEquals("三元组记录条数", NgramTrieCorpus.TRIGRAM_RECORDS, corpus.trigrams.size)
        assertTrue("去重 token ${distinctTokens.size} 个", distinctTokens.size >= 1_950)
        assertTrue("字母串 $letters 个", letters >= 100)
        assertTrue(
            "记录里没有重复插入：${corpus.bigrams.size} vs ${corpus.distinctBigrams}",
            corpus.bigrams.size > corpus.distinctBigrams
        )

        assertEquals("次数中位", 1, quantile(bigramCounts, 0.50))
        assertTrue("次数 P90", quantile(bigramCounts, 0.90) in 5..7)
        assertTrue("次数 P99", quantile(bigramCounts, 0.99) in 35..48)
        assertEquals("次数最大", NgramTrieCorpus.MAX_COUNT, bigramCounts.last())
        assertEquals("三元组次数最大", NgramTrieCorpus.MAX_COUNT, trigramCounts.last())

        assertEquals("首字扇出最大", NgramTrieCorpus.MAX_BIGRAM_FANOUT, bigramFanout.last())
        assertEquals("首字扇出中位", 3, quantile(bigramFanout, 0.50))
        assertTrue("首字扇出 P90", quantile(bigramFanout, 0.90) in 25..31)
        assertTrue("首字扇出 P99", quantile(bigramFanout, 0.99) in 110..140)

        assertEquals("三元组前缀扇出最大", NgramTrieCorpus.MAX_TRIGRAM_FANOUT, trigramFanout.last())
        assertEquals("三元组前缀扇出中位", 1, quantile(trigramFanout, 0.50))
        assertTrue("三元组前缀扇出 P90", quantile(trigramFanout, 0.90) in 2..3)
        assertTrue("三元组前缀扇出 P99", quantile(trigramFanout, 0.99) in 5..7)
    }

    private fun quantile(sorted: List<Int>, percentile: Double): Int {
        if (sorted.isEmpty()) return 0
        return sorted[(percentile * (sorted.size - 1)).roundToInt()]
    }

    private fun baselineFile(): File {
        val directory = listOf(File("src/test/resources"), File("app/src/test/resources"))
            .let { candidates -> candidates.firstOrNull { it.isDirectory } ?: candidates.first() }
        return File(directory, "ngram-baseline.txt")
    }

    private fun writeRequested(): Boolean {
        val property = System.getProperty("ngram.baseline.write")
        val environment = System.getenv("NGRAM_BASELINE_WRITE")
        println("[ngram-baseline] 写入开关 system=${property ?: "未设"} env=${environment ?: "未设"}")
        return property.equals("true", ignoreCase = true) || environment.equals("true", ignoreCase = true)
    }

    private companion object {
        val HEADER = """
            # NgramTrie 行为基准，由 NgramTrieBaselineTest 生成，不要手改。
            # 一行一条：种类 树 路径长度 路径… 值…
            # 概率用 %.9f；路径按字典序排过，顺序不属于行为，内容属于。
        """.trimIndent() + "\n"

        val HOW_TO_WRITE = """
            系统属性 ngram.baseline.write=true 时重写基准。Gradle 命令行上的 -D 只到守护进程，
            不会转给测试 JVM，所以用 JAVA_TOOL_OPTIONS 把它送进去：

              JAVA_TOOL_OPTIONS="-Dngram.baseline.write=true" ./gradlew :app:testDebugUnitTest \
                --tests "com.kingzcheung.xime.association.NgramTrieBaselineTest"

            等价的环境变量写法：NGRAM_BASELINE_WRITE=true
        """.trimIndent()
    }
}
