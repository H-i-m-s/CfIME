package com.kingzcheung.xime.association

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * 内置联想表的两条加载路径必须给出同一个模型：预排二进制（运行时走的）与文本（退路、也是这单的参照）。
 *
 * 数据是仓库里的两份资源加打包时生成的 compact（跑过 `prepareBaseAssociation` 才有），没有就跳过。
 */
class BaseAssociationModelCompactTest {

    private val assets = File("src/main/assets/association")
    private val table = File(assets, "lccc-base-v1.bin")
    private val marks = File(assets, "lccc-base-v1.completions.gz")
    private val compact = File("build/generated/base-association-assets/association/lccc-base-v1.compact")

    private fun tableReader() = GZIPInputStream(table.inputStream()).reader(Charsets.UTF_8)

    private fun marksReader() = GZIPInputStream(marks.inputStream()).reader(Charsets.UTF_8)

    private fun completions(): Map<String, Int> = marksReader().use(BaseAssociationModel::readWordCompletions)

    private fun textModel(): BaseAssociationModel = tableReader().use { reader ->
        BaseAssociationModel.readWithWordCompletions(reader, completions())
    }

    private fun compactBytes(): ByteArray = GZIPInputStream(compact.inputStream()).use { it.readBytes() }

    /** 预排二进制与文本：上下文数、候选数、每行的候选顺序与文本与分数、掩码、下词份额全对上。 */
    @Test
    fun compactMatchesTheTextModel() {
        assumeTrue("没有生成 compact，先跑 prepareBaseAssociation", compact.isFile)
        val expected = textModel()
        val actual = BaseAssociationModel.readCompact(compactBytes())

        val contexts = contextsOf()
        var candidates = 0
        for (context in contexts) {
            val row = expected.rowOf(context)
            assertTrue("$context 在文本模型里找不到", row >= 0)
            assertEquals("$context 在二进制模型里的行号", row, actual.rowOf(context))
            assertEquals("$context 的补词掩码", expected.rowMaskOf(row), actual.rowMaskOf(row))
            assertEquals("$context 的下词份额", expected.nextWordShareOf(row), actual.nextWordShareOf(row), 1e-6f)

            val flat = expected.predict(context, BaseAssociationModel.MAX_PER_CONTEXT)
            candidates += flat.size
            assertSameCandidates(context, flat, actual.predict(context, BaseAssociationModel.MAX_PER_CONTEXT))
            for (afterWholeWord in listOf(false, true)) {
                assertSameCandidates(
                    "$context（afterWholeWord=$afterWholeWord）",
                    expected.predict(context, BaseAssociationModel.MAX_PER_CONTEXT, afterWholeWord),
                    actual.predict(context, BaseAssociationModel.MAX_PER_CONTEXT, afterWholeWord),
                )
            }
            assertEquals("$context 的上文长度", expected.contextLength(context), actual.contextLength(context))
        }
        println("[内置联想表] 二进制与文本逐条一致：${contexts.size} 条上文、$candidates 个候选")
        assertTrue("上下文太少", contexts.size > 10_000)
    }

    /** compact 读不出来（缺文件、魔数坏、版本不认识、截断）就退回文本，退回后的模型与文本路径一致。 */
    @Test
    fun brokenCompactFallsBackToText() {
        assumeTrue("没有生成 compact，先跑 prepareBaseAssociation", compact.isFile)
        val expected = textModel()
        val good = compactBytes()
        val broken = mapOf(
            "魔数坏" to good.copyOf().also { it[0] = 'X'.code.toByte() },
            "版本不认识" to good.copyOf().also { it[4] = 9 },
            "截断一半" to good.copyOf(good.size / 2),
            "空文件" to ByteArray(0),
        )

        for ((label, bytes) in broken) {
            val loaded = BaseAssociationModel.load({ bytes }, ::tableReader, ::completions)
            assertFalse("$label 时应当退回文本", loaded.fromCompact)
            assertSameCandidates("$label 退回后「厄尔尼诺」", expected.predict("厄尔尼诺", 10), loaded.model.predict("厄尔尼诺", 10))
            assertSameCandidates("$label 退回后「莫」", expected.predict("莫", 10, true), loaded.model.predict("莫", 10, true))
        }

        // 好文件走的是二进制，不会去碰文本。
        val direct = BaseAssociationModel.load({ good }, { throw AssertionError("二进制可用时不该读文本") }, { emptyMap() })
        assertTrue("好文件应当走二进制", direct.fromCompact)
        assertSameCandidates("二进制「晚饭」", expected.predict("晚饭", 10), direct.model.predict("晚饭", 10))
    }

    /** 电脑上的加载耗时对照（不是真机指标）：解压加逐行解析加排序 vs 解压加切数组。 */
    @Test
    fun loadTimeComparison() {
        assumeTrue("没有生成 compact，先跑 prepareBaseAssociation", compact.isFile)
        val bytes = compactBytes()

        repeat(2) {
            textModel()
            BaseAssociationModel.readCompact(bytes)
        }
        val textRuns = (1..5).map { timed { textModel().contextLength("厄尔尼诺") } }
        val compactRuns = (1..5).map { timed { BaseAssociationModel.readCompact(bytes).contextLength("厄尔尼诺") } }
        val textMedian = textRuns.sorted()[2]
        val compactMedian = compactRuns.sorted()[2]

        println("==== 内置联想表加载耗时（电脑 JVM，不是真机指标）====")
        println("[内置联想表] 文本路径（解压 + 39 万行解析 + 分组排序）：中位 ${millis(textMedian)} ms")
        println("[内置联想表]   五次：${textRuns.joinToString(" ") { millis(it) }}")
        println("[内置联想表] 二进制路径（解压 + 切数组）：中位 ${millis(compactMedian)} ms")
        println("[内置联想表]   五次：${compactRuns.joinToString(" ") { millis(it) }}")
        println("[内置联想表] 比值 二进制/文本 = ${String.format(Locale.ROOT, "%.2f", compactMedian.toDouble() / textMedian)}")
        println("[内置联想表] 文件大小：${table.length()} 字节（文本 gz），${compact.length()} 字节（compact）")
    }

    private fun assertSameCandidates(context: String, expected: List<AssociationCandidate>, actual: List<AssociationCandidate>) {
        assertEquals("$context 的候选数", expected.size, actual.size)
        for (index in expected.indices) {
            assertEquals("$context 第 ${index + 1} 个候选", expected[index].text, actual[index].text)
            assertEquals("$context 的「${expected[index].text}」分数", score(expected[index].score), score(actual[index].score))
        }
    }

    /** 不重复的上文，按文本文件里出现的顺序收集后排序（与模型里的升序一致）。 */
    private fun contextsOf(): List<String> {
        val seen = HashSet<String>()
        tableReader().useLines { lines ->
            lines.filterNot { it.startsWith("#") || it.isBlank() }.forEach { seen += it.substringBefore('\t') }
        }
        return seen.sorted()
    }

    private fun score(value: Float): String = String.format(Locale.ROOT, "%.9f", value)

    private fun timed(block: () -> Int): Long {
        val started = System.nanoTime()
        sunk += block()
        return System.nanoTime() - started
    }

    private fun millis(nanos: Long): String = String.format(Locale.ROOT, "%.1f", nanos / 1_000_000.0)

    /** 只在内存里累加，不让加载结果被当成死代码。 */
    private var sunk = 0
}
