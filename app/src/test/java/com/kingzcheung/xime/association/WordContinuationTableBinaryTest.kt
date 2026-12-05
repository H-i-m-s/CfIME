package com.kingzcheung.xime.association

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * 整词接续表的两条加载路径必须给出同一张表：二进制版（运行时走的）与文本版（退路）。
 *
 * 数据是打包时生成的那一份（`prepareWordAssociations`），跑过构建才有；没有就跳过。
 */
class WordContinuationTableBinaryTest {

    private val assets = File("build/generated/word-association-assets/association")
    private val gz = File(assets, "dict-words-v1.gz")
    private val bin = File(assets, "dict-words-v1.bin")

    private fun textReader() = GZIPInputStream(gz.inputStream()).reader(Charsets.UTF_8)

    private fun textTable(): WordContinuationTable = textReader().use(WordContinuationTable::read)

    /** 二进制读出来的表与文本读出来的表：上文数、每条上文的上文长度与每个候选的文本、分数都一样。 */
    @Test
    fun binaryMatchesTheTextTable() {
        assumeTrue("没有生成整词接续表，先跑 prepareWordAssociations", gz.isFile && bin.isFile)
        val expected = textTable()
        val actual = WordContinuationTable.readBinary(bin.readBytes())
        assertEquals("上文数", expected.contextCount, actual.contextCount)

        val contexts = contextsOf()
        var rows = 0
        for (context in contexts) {
            val left = expected.lookup(context)
            val right = actual.lookup(context)
            if (left == null || right == null) {
                assertEquals("上下文 $context 只有一边认出了整词", left == null, right == null)
                continue
            }
            assertEquals("上下文 $context 的上文长度", left.contextLength, right.contextLength)
            assertEquals("上下文 $context 的候选数", left.candidates.size, right.candidates.size)
            for (index in left.candidates.indices) {
                val text = left.candidates[index]
                val binary = right.candidates[index]
                assertEquals("上下文 $context 第 ${index + 1} 个候选", text.text, binary.text)
                assertEquals("上下文 $context 的「${text.text}」分数", formatted(text.score), formatted(binary.score))
            }
            rows += left.candidates.size
        }
        println("[整词接续] 二进制与文本逐条一致：${contexts.size} 条上文、$rows 个候选")
        assertEquals("候选总数", gzRows(), rows)
        assertTrue("一条都没对上", rows > 100_000)
    }

    /** 二进制读不出来（缺文件、魔数坏、版本不认识、截断）就退回文本，退回后的表与文本路径一致。 */
    @Test
    fun brokenBinaryFallsBackToText() {
        assumeTrue("没有生成整词接续表，先跑 prepareWordAssociations", gz.isFile && bin.isFile)
        val expected = textTable()
        val good = bin.readBytes()
        val case = mapOf(
            "魔数坏" to good.copyOf().also { it[0] = 'X'.code.toByte() },
            "版本不认识" to good.copyOf().also { it[4] = 9 },
            "截断一半" to good.copyOf(good.size / 2),
            "空文件" to ByteArray(0),
        )

        for ((label, bytes) in case) {
            val loaded = WordContinuationTable.load({ bytes }, ::textReader)
            assertFalse("$label 时应当退回文本", loaded.fromBinary)
            assertEquals("$label 退回后的上文数", expected.contextCount, loaded.table.contextCount)
            for (context in listOf("厄尔尼诺", "诺贝尔", "喜马拉雅")) {
                assertEquals(
                    "$label 退回后「$context」的候选",
                    expected.lookup(context)?.candidates?.map { it.text },
                    loaded.table.lookup(context)?.candidates?.map { it.text },
                )
            }
        }

        // 好文件走的是二进制，不会去碰文本。
        val direct = WordContinuationTable.load({ good }, { throw AssertionError("二进制可用时不该读文本") })
        assertTrue("好文件应当走二进制", direct.fromBinary)
        assertEquals("上文数", expected.contextCount, direct.table.contextCount)
    }

    /** 电脑上的加载耗时对照（不是真机指标）：解压加逐行切分 vs 整段读进来切数组。 */
    @Test
    fun loadTimeComparison() {
        assumeTrue("没有生成整词接续表，先跑 prepareWordAssociations", gz.isFile && bin.isFile)
        val bytes = bin.readBytes()

        repeat(2) {
            textTable()
            WordContinuationTable.readBinary(bytes)
        }
        val textRuns = (1..5).map { timed { textTable().contextCount } }
        val binaryRuns = (1..5).map { timed { WordContinuationTable.readBinary(bytes).contextCount } }
        val textMedian = textRuns.sorted()[2]
        val binaryMedian = binaryRuns.sorted()[2]

        println("==== 整词接续表加载耗时（电脑 JVM，不是真机指标）====")
        println("[整词接续] 文本路径（gzip 解压 + 39 万行切分）：中位 ${millis(textMedian)} ms")
        println("[整词接续]   五次：${textRuns.joinToString(" ") { millis(it) }}")
        println("[整词接续] 二进制路径（整段读入 + 切数组）：中位 ${millis(binaryMedian)} ms")
        println("[整词接续]   五次：${binaryRuns.joinToString(" ") { millis(it) }}")
        println("[整词接续] 比值 二进制/文本 = ${String.format(Locale.ROOT, "%.2f", binaryMedian.toDouble() / textMedian)}")
        println("[整词接续] 文件大小：${gz.length()} 字节（gz），${bytes.size} 字节（bin）")
    }

    /** 不重复的上文，每行一个上下文只取一条。 */
    private fun contextsOf(): List<String> {
        val result = LinkedHashSet<String>()
        textReader().useLines { lines ->
            lines.drop(1).forEach { line ->
                if (line.isNotBlank()) result += line.substringBefore('\t')
            }
        }
        return result.toList()
    }

    /** 文本文件里的数据行数，也就是候选总数。 */
    private fun gzRows(): Int {
        var count = 0
        textReader().useLines { lines -> lines.drop(1).forEach { if (it.isNotBlank()) count++ } }
        return count
    }

    private fun formatted(score: Float): String = String.format(Locale.ROOT, "%.9f", score)

    private fun timed(block: () -> Int): Long {
        val started = System.nanoTime()
        sunk += block()
        return System.nanoTime() - started
    }

    private fun millis(nanos: Long): String = String.format(Locale.ROOT, "%.1f", nanos / 1_000_000.0)

    /** 只在内存里累加，不让加载结果被当成死代码。 */
    private var sunk = 0
}
