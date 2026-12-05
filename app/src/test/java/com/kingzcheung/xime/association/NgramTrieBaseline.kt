package com.kingzcheung.xime.association

import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 把两层索引的行为录成一张可比对的清单。
 *
 * 一行一条记录，制表符分隔，字段形状统一：`种类 树 路径长度 路径… 值…`。
 * 种类有 entry（整棵树的路径与次数）、freq（每条路径的 getFrequency）、
 * next（前缀的完整后继与概率）、obs（前缀的观察数）、size（整棵树的体积）。
 *
 * 概率一律用 `%.9f` 写：求和走 Long、除法是 Float，同一段代码每位数都稳定。
 */
internal object NgramTrieBaseline {

    const val BIGRAM = "bigram"
    const val TRIGRAM = "trigram"

    /** 必不在 token 池里的字母串，用作「语料里不存在的前缀」。 */
    const val ABSENT_LETTER = "zzzz"

    /**
     * 扇出分层：1 单独一层（只剩一个后继的那条长尾），2-10 拆两段，往后按 51、124 切。
     * 124 是首字扇出的 P99、405 是最大值，正好分别落在第 5、6 层。
     * 这份语料实测各层多少条、抽了几条，见测试日志；层配额按条数比例分，再夹上下限。
     */
    val FANOUT_LAYERS: List<Pair<String, IntRange>> = listOf(
        "1" to 1..1,
        "2-3" to 2..3,
        "4-10" to 4..10,
        "11-50" to 11..50,
        "51-124" to 51..124,
        ">124" to 125..Int.MAX_VALUE,
    )

    /** 每棵树的目标抽样条数；层配额按层内条数比例分。 */
    private const val QUERY_BUDGET = 100
    private const val MIN_PER_LAYER = 12
    private const val MAX_PER_LAYER = 45

    /** 固定的一组查询前缀与分层统计。 */
    internal data class QueryPlan(
        val prefixes: Map<String, List<List<String>>>,
        /** 树名 ->（层标签, 抽了几条）；层里为空的记 0。 */
        val strata: Map<String, List<Pair<String, Int>>>,
    )

    private data class StratifiedPicks(
        val prefixes: List<List<String>>,
        val strata: List<Pair<String, Int>>,
    )

    /** 路径字典序：逐段比较 token，短路径在前。 */
    val PATH_ORDER: Comparator<List<String>> = Comparator { left, right ->
        val shared = minOf(left.size, right.size)
        var result = 0
        for (index in 0 until shared) {
            val comparison = left[index].compareTo(right[index])
            if (comparison != 0) {
                result = comparison
                break
            }
        }
        if (result != 0) result else left.size.compareTo(right.size)
    }

    /**
     * 基准文件位置：跑 Gradle 测试时工作目录是 app/，从仓库根直接跑则是 app/src/test/resources。
     */
    fun baselineFile(): File =
        listOf(File("src/test/resources"), File("app/src/test/resources"))
            .let { candidates -> candidates.firstOrNull { it.isDirectory } ?: candidates.first() }
            .let { File(it, "ngram-baseline.txt") }

    /** 读基准文件的数据行；注释与空行不算。 */
    fun readBaseline(file: File): List<String> =
        file.readLines(Charsets.UTF_8).filter { it.isNotBlank() && !it.startsWith("#") }

    /**
     * 逐条录下整棵树的行为；顺序固定，便于人和基准文件对照。
     * [build] 造一个空索引，录制逻辑只认 [NgramIndex]，换实现不用改这里。
     */
    fun record(corpus: NgramCorpus, build: () -> NgramIndex): List<String> {
        val trees = listOf(
            BIGRAM to build().filledWith(corpus.bigrams),
            TRIGRAM to build().filledWith(corpus.trigrams),
        )
        val queries = queries(corpus)
        val lines = ArrayList<String>()

        for ((name, trie) in trees) {
            val entries = trie.getAllEntries().sortedWith(Comparator { left, right ->
                PATH_ORDER.compare(left.first, right.first)
            })
            for ((path, count) in entries) lines += line("entry", name, path, listOf(count.toString()))
            for ((path, _) in entries) lines += line("freq", name, path, listOf(ratio(trie.getFrequency(path))))
        }
        for ((name, trie) in trees) {
            for (prefix in queries.getValue(name)) {
                val successors = trie.next(prefix).map { (token, probability) -> "$token:${ratio(probability)}" }
                lines += line("next", name, prefix, successors)
                lines += line("obs", name, prefix, listOf(trie.observations(prefix).toString()))
            }
            lines += line("size", name, emptyList(), listOf(trie.size().toString()))
        }
        return lines
    }

    /**
     * 固定的一组查询前缀：按扇出分层抽样（每层等距取若干条），再补上分位数代表与边界情况。
     * 全部从语料推出来，不读树，避免被测实现影响选题；步长固定，不依赖随机源。
     */
    fun queries(corpus: NgramCorpus): Map<String, List<List<String>>> = plan(corpus).prefixes

    /** 查询前缀，并附上每棵树上每个扇出层「层里有多少条 / 抽了几条」，供测试日志核对。 */
    fun plan(corpus: NgramCorpus): QueryPlan {
        val absent = absentToken(corpus)
        val bigramRows = fanoutByPrefix(corpus.bigrams, 1)
        val trigramRows = fanoutByPrefix(corpus.trigrams, 2)
        val trigramPrefixes = trigramRows.map { it.first }.toHashSet()

        val bigramPick = stratifiedPicks(bigramRows)
        val trigramPick = stratifiedPicks(trigramRows)

        val bigramQueries = LinkedHashSet<List<String>>()
        bigramQueries += bigramPick.prefixes
        bigramQueries += representativePicks(bigramRows)
        bigramQueries += listOf(listOf(absent), listOf(ABSENT_LETTER), listOf(absent, ABSENT_LETTER))
        bigramQueries += emptyList<String>()

        val trigramQueries = LinkedHashSet<List<String>>()
        trigramQueries += trigramPick.prefixes
        trigramQueries += representativePicks(trigramRows)
        // 三元组树上只给一个字：第一层下面还有节点，但中间节点没有次数，于是拿不到后继
        corpus.trigrams.firstOrNull()?.tokens?.take(1)?.let { trigramQueries += it }
        // 真实存在的二元组，却没被当成三元组前缀：走到底但下面没有后继
        corpus.bigrams.map { it.tokens }.firstOrNull { it.size == 2 && it !in trigramPrefixes }
            ?.let { trigramQueries += it }
        trigramQueries += listOf(listOf(absent, ABSENT_LETTER))
        trigramQueries += emptyList<String>()

        return QueryPlan(
            prefixes = mapOf(BIGRAM to bigramQueries.toList(), TRIGRAM to trigramQueries.toList()),
            strata = mapOf(BIGRAM to bigramPick.strata, TRIGRAM to trigramPick.strata),
        )
    }

    /**
     * 把录出来的结果与基准逐条对：第一条不一致就带着行号、种类、期望与实际报出来。
     * [hint] 是给人看的补充说明（比如怎么重写基准），可以为空。
     */
    fun assertSameAsBaseline(expected: List<String>, actual: List<String>, hint: String? = null) {
        val tail = if (hint.isNullOrBlank()) "" else "\n$hint"
        val shared = minOf(expected.size, actual.size)
        for (index in 0 until shared) {
            if (expected[index] != actual[index]) {
                val where = expected[index].split('\t').take(2).joinToString(" ")
                throw AssertionError(
                    "第 ${index + 1} 条不一致（$where）\n" +
                        "期望：${expected[index]}\n" +
                        "实际：${actual[index]}" + tail
                )
            }
        }
        if (expected.size != actual.size) {
            throw AssertionError(
                "基准 ${expected.size} 条，实际 ${actual.size} 条，" +
                    "从第 ${shared + 1} 条开始对不上" + tail
            )
        }
    }

    /** 每条前缀下面挂了几个不同后继，按扇出从大到小、同扇出按路径字典序。 */
    fun fanoutByPrefix(records: List<LearnedSequence>, prefixLength: Int): List<Pair<List<String>, Int>> {
        val successors = LinkedHashMap<List<String>, LinkedHashSet<String>>()
        for (record in records) {
            if (record.tokens.size <= prefixLength) continue
            val prefix = record.tokens.take(prefixLength)
            successors.getOrPut(prefix) { LinkedHashSet() } += record.tokens[prefixLength]
        }
        return successors.map { (prefix, tokens) -> prefix to tokens.size }
            .sortedWith(compareBy<Pair<List<String>, Int>> { -it.second }.thenBy(PATH_ORDER) { it.first })
    }

    private fun quantilePicks(rows: List<Pair<List<String>, Int>>): List<List<String>> {
        if (rows.isEmpty()) return emptyList()
        val ranks = LinkedHashSet<Int>()
        ranks += 0
        ranks += 1
        for (percentile in listOf(0.50, 0.90, 0.99)) {
            val center = (percentile * (rows.size - 1)).roundToInt()
            for (rank in listOf(center - 1, center, center + 1)) {
                if (rank in rows.indices) ranks += rank
            }
        }
        return ranks.map { rows[it].first }
    }

    /** 分位数代表：扇出最大的两条、P99、P90、中位数附近。抽样方式变了也不能把它们挤掉。 */
    private fun representativePicks(rows: List<Pair<List<String>, Int>>): List<List<String>> {
        if (rows.isEmpty()) return emptyList()
        val ranks = LinkedHashSet<Int>()
        ranks += 0
        ranks += 1
        for (percentile in listOf(0.99, 0.90, 0.50)) {
            ranks += (percentile * (rows.size - 1)).roundToInt()
        }
        return ranks.filter { it in rows.indices }.map { rows[it].first }
    }

    /**
     * 按扇出分层，每层等距取若干条：层里成员按「扇出从大到小、同扇出按路径」排好后，
     * 用固定步长 `size / 抽几条` 走一遍。层的配额按层内条数比例分，夹在 [MIN_PER_LAYER, MAX_PER_LAYER] 之间。
     * 空层跳过，因此小语料里只会有部分层。
     */
    private fun stratifiedPicks(rows: List<Pair<List<String>, Int>>): StratifiedPicks {
        val byLayer = FANOUT_LAYERS.map { (label, range) -> label to rows.filter { it.second in range } }
        val populated = byLayer.filter { it.second.isNotEmpty() }
        val populatedTotal = populated.sumOf { it.second.size }

        val picks = LinkedHashSet<List<String>>()
        val strata = ArrayList<Pair<String, Int>>()
        for ((label, members) in byLayer) {
            if (members.isEmpty()) {
                strata += label to 0
                continue
            }
            val quota = (QUERY_BUDGET * members.size.toDouble() / populatedTotal).roundToInt()
                .coerceIn(MIN_PER_LAYER, MAX_PER_LAYER)
            val take = minOf(quota, members.size)
            for (index in 0 until take) {
                picks += members[(index.toLong() * members.size / take).toInt()].first
            }
            strata += label to take
        }
        return StratifiedPicks(picks.toList(), strata)
    }

    /** 取一个必不在池里的汉字；池是随机抽的，所以按顺序试，取第一个没被抽中的。 */
    private fun absentToken(corpus: NgramCorpus): String {
        val pool = corpus.tokens.toHashSet()
        var codePoint = 0x9F98
        while (String(Character.toChars(codePoint)) in pool) codePoint++
        return String(Character.toChars(codePoint))
    }

    private fun line(kind: String, tree: String, path: List<String>, values: List<String>): String =
        (listOf(kind, tree, path.size.toString()) + path + values).joinToString("\t")

    private fun ratio(value: Float): String = String.format(Locale.ROOT, "%.9f", value)
}
