package com.kingzcheung.xime.association

import java.util.Random
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

/** 一次生成的语料：token 池与两份记录列表（列表里可能有同一组 tokens 出现多次）。 */
internal data class NgramCorpus(
    val tokens: List<String>,
    val bigrams: List<LearnedSequence>,
    val trigrams: List<LearnedSequence>,
) {
    /** 照 [UserNgramCache] 重建索引的做法，从空树插入全部二元组。 */
    fun bigramTrie(): NgramTrie = NgramTrie().also { trie -> bigrams.forEach { trie.insert(it.tokens, it.count) } }

    fun trigramTrie(): NgramTrie = NgramTrie().also { trie -> trigrams.forEach { trie.insert(it.tokens, it.count) } }

    /** 记录里去掉重复之后还剩多少条，即树的条目数。 */
    val distinctBigrams get() = bigrams.map { it.tokens }.toSet().size
    val distinctTrigrams get() = trigrams.map { it.tokens }.toSet().size
}

/**
 * 按真机学习文件的分布造一份语料，基准测试与性能测试共用。
 *
 * 真机那份文件只知道形状：二元组 21,888 条、三元组 18,937 条，去重 token 约 2,000 个；
 * 次数中位 1、P90 6、P99 41、最大 672；首字扇出中位 3、P90 28、P99 124、最大 405；
 * 三元组前缀扇出中位 1、P90 2、P99 6、最大 29。
 *
 * 造法是把上面几个分位数反过来用：
 * 1. 先把 2,000 个 token 按「首字扇出」从大到小排好（[bigramFanoutPlan]），每个 token 挂这么多不同后继，
 *    于是扇出分位数天然落在给定值上；
 * 2. 每条记录按「次数」的分位数函数分配次数（[countPlan]）；
 * 3. 把一部分次数拆成两条记录放回列表，制造同一组 tokens 插入两次的累加场景。
 * 随机源只有一处固定种子的 [Random]，调用顺序固定，因此每次生成的语料逐条相同。
 */
internal object NgramTrieCorpus {

    const val SEED = 20_261_205L

    /** 真机学习文件：二元组 21,888 条、三元组 18,937 条。这里指记录条数，含重复插入。 */
    const val BIGRAM_RECORDS = 21_888
    const val TRIGRAM_RECORDS = 18_937

    const val TOKEN_TOTAL = 2_000
    const val CJK_TOKENS = 1_880

    /** 抽出来当三元组前缀的二元组个数，用来把三元组前缀扇出铺到 11,000 个前缀上。 */
    const val TRIGRAM_PREFIXES = 11_000

    const val MAX_BIGRAM_FANOUT = 405
    const val MAX_TRIGRAM_FANOUT = 29
    const val MAX_COUNT = 672

    /** 三元组第三位抽到拼音字母串的概率。真机那份数据的三元组里有这种串。 */
    private const val LETTER_CHANCE = 0.15

    private const val LETTER_RANGE_START = CJK_TOKENS

    /**
     * 常用拼音音节。取前 [TOKEN_TOTAL] - [CJK_TOKENS] 个当字母 token，
     * 与真实数据里「三元组混着拼音串」对得上。
     */
    private const val LETTER_SYLLABLES =
        "a ai an ang ao e ei en eng er o ou " +
            "ba bai ban bang bao bei ben beng bi bian biao bie bin bing bo bu " +
            "pa pai pan pang pao pei pen peng pi pian piao pie pin ping po pou pu " +
            "ma mai man mang mao me mei men meng mi mian miao mie min ming mo mou mu " +
            "fa fan fang fei fen feng fo fu " +
            "da dai dan dang dao de dei deng di dian diao die ding dong dou du duan dui dun duo " +
            "ta tai tan tang tao te teng ti tian tiao tie ting tong tou tu tuan tui tun tuo " +
            "na nai nan nang nao ne nei nen neng ni nian niang niao nie nin ning niu nong nu nuan nuo"

    fun build(seed: Long = SEED): NgramCorpus {
        val random = Random(seed)
        val tokens = tokenPool(random)

        val bigrams = records(
            random = random,
            tokens = tokens,
            prefixes = tokens.map { listOf(it) },
            fanouts = bigramFanoutPlan(),
            recordTarget = BIGRAM_RECORDS,
            letterFirst = false,
        )

        // 三元组挂在真实存在的二元组下面，前缀扇出自己的分布单独控制。
        val bigramPairs = bigrams.map { it.tokens }.distinct()
        val trigramPrefixes = bigramPairs.take(TRIGRAM_PREFIXES)
        val trigrams = records(
            random = random,
            tokens = tokens,
            prefixes = trigramPrefixes,
            fanouts = trigramFanoutPlan(),
            recordTarget = TRIGRAM_RECORDS,
            letterFirst = true,
        )

        return NgramCorpus(tokens = tokens, bigrams = bigrams, trigrams = trigrams)
    }

    // ---- 语料生成 ----

    private fun tokenPool(random: Random): List<String> {
        val codePoints = LinkedHashSet<Int>()
        while (codePoints.size < CJK_TOKENS) {
            codePoints += 0x4E00 + random.nextInt(0x9FA5 - 0x4E00 + 1)
        }
        val letters = LETTER_SYLLABLES.split(' ').filter { it.isNotEmpty() }.distinct()
            .take(TOKEN_TOTAL - CJK_TOKENS)
        require(letters.size == TOKEN_TOTAL - CJK_TOKENS) { "字母 token 不够：${letters.size}" }
        return codePoints.map { String(Character.toChars(it)) } + letters
    }

    /**
     * 生成一份记录列表：[prefixes] 每条挂 [fanouts] 个不同后继，最后把条数补到 [recordTarget]。
     * 补齐的办法是把次数大的一条拆成两条记录，插两次后次数照样累加成原来的值。
     */
    private fun records(
        random: Random,
        tokens: List<String>,
        prefixes: List<List<String>>,
        fanouts: List<Int>,
        recordTarget: Int,
        letterFirst: Boolean,
    ): List<LearnedSequence> {
        require(prefixes.size == fanouts.size) { "前缀 ${prefixes.size} 个，扇出 ${fanouts.size} 个" }

        val paths = ArrayList<List<String>>(fanouts.sum())
        for (index in prefixes.indices) {
            val successors = pickSuccessors(random, tokens, fanouts[index], letterFirst)
            for (successor in successors) paths += prefixes[index] + tokens[successor]
        }
        require(paths.size <= recordTarget) { "去重后 ${paths.size} 条，已经超过目标 ${recordTarget} 条" }

        val counts = countPlan(paths.size)
        // 打乱后再配次数，避免次数和扇出排名耦合
        val rows = paths.shuffled(random).mapIndexed { index, path -> LearnedSequence(path, counts[index]) }

        val duplicates = recordTarget - rows.size
        val records = ArrayList<LearnedSequence>(recordTarget)
        var split = 0
        for (row in rows) {
            if (split < duplicates && row.count > 1) {
                records += LearnedSequence(row.tokens, 1)
                records += LearnedSequence(row.tokens, row.count - 1)
                split++
            } else {
                records += row
            }
        }
        require(split == duplicates) { "只拆出 $split 条重复，需要 $duplicates 条" }
        require(records.size == recordTarget) { "记录 ${records.size} 条，目标 $recordTarget 条" }
        return records
    }

    /** 抽 [count] 个互不相同的后继下标；[letterFirst] 为真时有一部分从拼音字母串里抽。 */
    private fun pickSuccessors(random: Random, tokens: List<String>, count: Int, letterFirst: Boolean): List<Int> {
        val picked = LinkedHashSet<Int>()
        while (picked.size < count) {
            val index = if (letterFirst && random.nextDouble() < LETTER_CHANCE) {
                LETTER_RANGE_START + random.nextInt(TOKEN_TOTAL - LETTER_RANGE_START)
            } else {
                weightedIndex(random)
            }
            picked += index
        }
        return picked.toList()
    }

    /** 后继按 Zipf 形状分布：少数 token 被很多首字挂在后面，长尾只出现几次。 */
    private val successorCumulative: DoubleArray by lazy {
        val cumulative = DoubleArray(TOKEN_TOTAL)
        var sum = 0.0
        for (index in 0 until TOKEN_TOTAL) {
            sum += 1.0 / (index + 1.0).pow(0.9)
            cumulative[index] = sum
        }
        cumulative
    }

    private fun weightedIndex(random: Random): Int {
        val target = random.nextDouble() * successorCumulative.last()
        var low = 0
        var high = successorCumulative.size - 1
        while (low < high) {
            val mid = (low + high) / 2
            if (successorCumulative[mid] < target) low = mid + 1 else high = mid
        }
        return low
    }

    // ---- 分位数形状 ----

    /**
     * 每种次数的分位点：中位 1、P90 6、P99 41、最大 672。
     * 下标就是升序名次，所以在 0.5 处正好是 1、0.9 处是 6、0.99 处是 41。
     */
    private fun countPlan(size: Int): IntArray {
        val counts = IntArray(size)
        for (rank in 0 until size) {
            val percentile = if (size == 1) 1.0 else rank.toDouble() / (size - 1)
            val value = when {
                percentile <= 0.50 -> 1.0
                percentile <= 0.90 -> geometric(1.0, 6.0, (percentile - 0.50) / 0.40)
                percentile <= 0.99 -> geometric(6.0, 41.0, (percentile - 0.90) / 0.09)
                else -> geometric(41.0, MAX_COUNT.toDouble(), (percentile - 0.99) / 0.01)
            }
            counts[rank] = value.roundToInt().coerceAtLeast(1)
        }
        return counts
    }

    /**
     * 2,000 个 token 的首字扇出，按名次从大到小排。
     * 第 1 名 405（最大）、第 20 名 124（P99）、第 200 名 28（P90）、第 1000 名 3（中位）。
     */
    private fun bigramFanoutPlan(): List<Int> {
        val plan = ArrayList<Int>(TOKEN_TOTAL)
        plan += MAX_BIGRAM_FANOUT
        plan += listOf(340, 290, 250, 220)
        plan += geometricSeries(210, 124, 15)         // 第 6..20 名
        plan += geometricSeries(124, 28, 180)         // 第 21..200 名
        plan += List(800) { 3 + (24 * exp(-it / 53.0)).roundToInt() } // 第 201..1000 名
        plan += linearSeries(3, 2, 400)
        plan += linearSeries(2, 1, 600)
        require(plan.size == TOKEN_TOTAL) { "扇出计划 ${plan.size} 项，应为 $TOKEN_TOTAL 项" }
        require(plan.zipWithNext().all { (a, b) -> a >= b }) { "扇出计划不是从大到小" }
        return plan
    }

    /**
     * 三元组前缀扇出，按名次从大到小排。
     * 第 1 名 29（最大）、第 111 名 6（P99）、第 1101 名 2（P90）、第 5500 名 1（中位）。
     */
    private fun trigramFanoutPlan(): List<Int> {
        val plan = ArrayList<Int>(TRIGRAM_PREFIXES)
        plan += MAX_TRIGRAM_FANOUT
        plan += listOf(20, 18, 16, 15, 14, 13, 12, 11)
        plan += geometricSeries(10, 6, 101)           // 第 10..110 名
        plan += geometricSeries(6, 2, 990)            // 第 111..1100 名
        plan += List(3_900) { 2 }                     // 第 1101..5000 名
        plan += List(6_000) { 1 }                     // 第 5001..11000 名
        require(plan.size == TRIGRAM_PREFIXES) { "三元组扇出计划 ${plan.size} 项" }
        require(plan.zipWithNext().all { (a, b) -> a >= b }) { "三元组扇出计划不是从大到小" }
        return plan
    }

    private fun geometric(from: Int, to: Int, position: Double): Double =
        geometric(from.toDouble(), to.toDouble(), position)

    private fun geometric(from: Double, to: Double, position: Double): Double = from * (to / from).pow(position)

    private fun geometricSeries(from: Int, to: Int, size: Int): List<Int> {
        require(size >= 2)
        return List(size) { index -> geometric(from, to, index.toDouble() / (size - 1)).roundToInt() }
    }

    private fun linearSeries(from: Int, to: Int, size: Int): List<Int> {
        require(size >= 2)
        return List(size) { index -> (from + (to - from) * (index.toDouble() / (size - 1))).roundToInt() }
    }
}
