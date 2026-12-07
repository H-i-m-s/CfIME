package com.kingzcheung.xime.association

import android.content.res.AssetManager
import android.util.Log
import java.io.FileNotFoundException
import java.io.Reader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream

/**
 * Immutable public prior, separate from writable personal learning. Longest suffix wins.
 * Rows come from the same segmented corpus as the T9 word model (tools/ime_lab/ngram/
 * continuation_build.cc): score = P(continuation | trailing text), one probability scale.
 *
 * A row either starts the next word (吃饭 → 了) or finishes a word the context only began
 * (莫 → 名其妙, 我 → 们). The second kind is marked by [WORD_COMPLETIONS_ASSET]
 * (tools/ime_lab/ngram/tag_word_completions.py). It fits a bare character the user committed
 * on its own, not the end of a whole phrase: after 「你在吃饭莫」 the 莫 already ends a word.
 */
class BaseAssociationModel private constructor(
    /** Contexts in sorted order; row r belongs to contexts[r]. */
    private val contexts: Array<String>,
    /** Candidates of row r are [rowStart[r], rowStart[r + 1]), in score order. */
    private val rowStart: IntArray,
    /** Bit i of rowMask[r] marks the row's i-th candidate (score order) as finishing the last word. */
    private val rowMask: IntArray,
    private val rowNextWordShare: FloatArray,
    /** All candidate texts back to back; candidate c is text[textStart[c], textStart[c + 1]). */
    private val text: CharArray,
    private val textStart: IntArray,
    private val scores: FloatArray,
) {
    // Packed arrays instead of one String + object per candidate: the bundled table has about
    // 390k candidates under 40k contexts, which took roughly 30 MB of Java heap as objects.

    private fun completesWord(row: Int, index: Int): Boolean = rowMask[row] and (1 shl index) != 0

    internal fun hasTwoCharacterContext(word: String): Boolean =
        word.length == 2 && contexts.binarySearch(word) >= 0

    private fun candidate(index: Int): AssociationCandidate =
        AssociationCandidate(String(text, textStart[index], textStart[index + 1] - textStart[index]), scores[index])

    /**
     * [afterWholeWord]: the text was committed as a phrase of two or more characters (a sentence,
     * a word, voice), so its last character ends a word. Rows that would continue that word are
     * skipped; when the table knows only the last character of a longer context and that row is
     * almost all word completions (莫 → 名/名其妙/非/斯科…), nothing from it fits and none is given.
     */
    fun predict(context: String, topK: Int = 10, afterWholeWord: Boolean = false): List<AssociationCandidate> {
        if (topK <= 0) return emptyList()
        val tail = context.takeLastWhile { it in '一'..'鿿' }.takeLast(4)
        for (size in tail.length downTo 1) {
            val row = contexts.binarySearch(tail.takeLast(size))
            if (row < 0) continue
            val first = rowStart[row]
            val count = rowStart[row + 1] - first
            if (!afterWholeWord) return List(minOf(topK, count)) { candidate(first + it) }
            if (size == 1 && tail.length >= 2 && rowNextWordShare[row] < MIN_NEXT_WORD_SHARE) return emptyList()
            val result = ArrayList<AssociationCandidate>(minOf(topK, count))
            for (index in 0 until count) {
                if (result.size == topK) break
                if (!completesWord(row, index)) result.add(candidate(first + index))
            }
            return result
        }
        return emptyList()
    }

    /**
     * How many trailing characters of [context] the row used for it covers (0: no row). The table holds contexts
     * of one or two characters; a longer word the context ends with is looked up in [WordContinuationTable].
     */
    fun contextLength(context: String): Int {
        val tail = context.takeLastWhile { it in '一'..'鿿' }.takeLast(4)
        for (size in tail.length downTo 1) if (contexts.binarySearch(tail.takeLast(size)) >= 0) return size
        return 0
    }

    /** 只给基准测试用：二进制路径与文本路径要比对每一行的掩码与下词份额。 */
    internal fun rowMaskOf(row: Int): Int = rowMask[row]

    internal fun nextWordShareOf(row: Int): Float = rowNextWordShare[row]

    /** 上文在表中的行号，没有就是 -1。 */
    internal fun rowOf(context: String): Int = contexts.binarySearch(context)

    companion object {
        private const val TAG = "BaseAssociationModel"
        const val ASSET = "association/lccc-base-v1.bin"
        /** 打包时按同一套规则预排好的二进制（build-logic/tasks-base-association.gradle.kts），外层是 gzip。 */
        const val COMPACT_ASSET = "association/lccc-base-v1.compact"
        const val WORD_COMPLETIONS_ASSET = "association/lccc-base-v1.completions.gz"
        const val WORD_COMPLETIONS_HEADER = "# cyime-base-word-completions-v1"
        const val MAX_PER_CONTEXT = 16
        const val MAX_CONTEXTS = 60000
        /** Backed-off single-character rows whose next-word part is below this share are not used after a whole word. */
        const val MIN_NEXT_WORD_SHARE = 0.15f
        private const val COMPACT_VERSION = 1
        private const val COMPACT_HEADER_BYTES = 4 + 5 * 4

        /**
         * 内置联想表的入口：先试预排好的 compact，任何一步不对（缺文件、魔数、版本、长度、数组边界、
         * 上文没升序）就退回解析文本，并记日志说明原因。两条路径读出来的模型逐字段相同。
         */
        fun readAssets(assets: AssetManager): BaseAssociationModel = load(
            compact = { GZIPInputStream(assets.open(COMPACT_ASSET)).use { it.readBytes() } },
            table = { openTextAsset(assets, ASSET) },
            completions = {
                runCatching { openTextAsset(assets, WORD_COMPLETIONS_ASSET).use(::readWordCompletions) }
                    .onFailure { Log.e(TAG, "Association word completion marks failed to load", it) }
                    .getOrDefault(emptyMap())
            },
        ).model

        /** 一次加载的结果，[fromCompact] 说明走的是预排二进制还是退回了文本。 */
        internal class Loaded(val model: BaseAssociationModel, val fromCompact: Boolean)

        /** 先 compact，失败退回文本；[compact] 里抛什么都算不可用。 */
        internal fun load(compact: () -> ByteArray, table: () -> Reader, completions: () -> Map<String, Int>): Loaded {
            try {
                return Loaded(readCompact(compact()), true)
            } catch (error: Exception) {
                Log.w(TAG, "内置联想表：预排二进制读不出来（${error.javaClass.simpleName}: ${error.message}），退回文本", error)
            }
            return Loaded(readWithWordCompletions(table(), completions()), false)
        }

        /**
         * 读构建时写好的预排二进制：外层 gzip 解开是一次小端顺序排好的数据，切出六组数组，
         * 上文再按字符池逐个拼回字符串。任何一处对不上就整个拒绝，让调用方退回文本。
         */
        internal fun readCompact(bytes: ByteArray): BaseAssociationModel {
            require(bytes.size >= COMPACT_HEADER_BYTES) { "联想表 compact 太短：${bytes.size} 字节" }
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { buffer.get(it) }
            require(String(magic, Charsets.US_ASCII) == "CYBA") { "联想表 compact 魔数不对" }
            val version = buffer.int
            require(version == COMPACT_VERSION) { "联想表 compact 版本不认识：$version" }
            val contextCount = buffer.int
            val candidateCount = buffer.int
            val contextChars = buffer.int
            val textChars = buffer.int
            require(contextCount >= 0 && candidateCount >= 0 && contextChars >= 0 && textChars >= 0) {
                "联想表 compact 头部数量为负：$contextCount / $candidateCount / $contextChars / $textChars"
            }
            val expected = COMPACT_HEADER_BYTES.toLong() + 4L * (contextCount + 1) * 2 + 4L * contextCount * 2 +
                4L * (candidateCount + 1) + 4L * candidateCount + 2L * contextChars + 2L * textChars
            require(expected == bytes.size.toLong()) { "联想表 compact 长度不对：应有 $expected 字节，实际 ${bytes.size}" }

            val contextStart = IntArray(contextCount + 1) { buffer.int }
            val rowStart = IntArray(contextCount + 1) { buffer.int }
            val rowMask = IntArray(contextCount) { buffer.int }
            val rowNextWordShare = FloatArray(contextCount) { buffer.float }
            val textStart = IntArray(candidateCount + 1) { buffer.int }
            val scores = FloatArray(candidateCount) { buffer.float }
            val contextPool = CharArray(contextChars) { buffer.char }
            val text = CharArray(textChars) { buffer.char }

            require(contextStart[0] == 0 && rowStart[0] == 0 && textStart[0] == 0) { "联想表 compact 数组没有从 0 开始" }
            require(increasing(contextStart) && increasing(rowStart) && increasing(textStart)) { "联想表 compact 数组不是递增的" }
            require(contextStart[contextCount] == contextChars) { "联想表 compact 上文池长度对不上" }
            require(rowStart[contextCount] == candidateCount) { "联想表 compact 行数对不上" }
            require(textStart[candidateCount] == textChars) { "联想表 compact 文本池长度对不上" }
            require(scores.all { it.isFinite() } && rowNextWordShare.all { it.isFinite() }) { "联想表 compact 分数不是有限数" }
            for (row in 0 until contextCount) {
                val width = rowStart[row + 1] - rowStart[row]
                require(width in 0..31 && rowMask[row] ushr width == 0) { "联想表 compact 掩码超出第 $row 行的候选数" }
            }
            val contexts = Array(contextCount) { String(contextPool, contextStart[it], contextStart[it + 1] - contextStart[it]) }
            require((1 until contextCount).all { contexts[it - 1] < contexts[it] }) { "联想表 compact 上文没有升序" }
            return BaseAssociationModel(contexts, rowStart, rowMask, rowNextWordShare, text, textStart, scores)
        }

        private fun increasing(values: IntArray): Boolean = (1 until values.size).all { values[it] >= values[it - 1] }

        /** 与 NgramFusionEngine 读文本资源一致的顺序：先按去掉 .gz 的名字读纯文本，找不到再读 gzip。 */
        private fun openTextAsset(assets: AssetManager, name: String): Reader {
            val plain = name.removeSuffix(".gz")
            if (plain != name) {
                try {
                    return assets.open(plain).reader(Charsets.UTF_8)
                } catch (_: FileNotFoundException) {
                }
            }
            return GZIPInputStream(assets.open(name)).reader(Charsets.UTF_8)
        }

        fun read(reader: Reader): BaseAssociationModel = build(reader, emptyMap())

        /** 联想关着时，导入文字只需要二字上文，无需反序列化几十万条候选和权重。 */
        internal fun readTwoCharacterContexts(reader: Reader): (String) -> Boolean {
            val words = HashSet<String>()
            reader.buffered().forEachLine { line ->
                if (line.indexOf('\t') == 2 && !line.startsWith('#')) words.add(line.substring(0, 2))
            }
            return words::contains
        }

        /** [wordCompletions] from [readWordCompletions] for the same table file. */
        fun readWithWordCompletions(table: Reader, wordCompletions: Map<String, Int>): BaseAssociationModel =
            build(table, wordCompletions)

        private fun build(reader: Reader, masks: Map<String, Int>): BaseAssociationModel {
            val groups = HashMap<String, MutableList<AssociationCandidate>>()
            reader.buffered().useLines { lines -> lines.filterNot { it.startsWith("#") || it.isBlank() }.forEach { line ->
                val fields = line.split('\t')
                require(fields.size == 4)
                val count = fields[2].toInt()
                val total = fields[3].toInt()
                require(fields[0].length in 1..4 && fields[1].length in 1..6 && count > 0 && total >= count)
                val list = groups.getOrPut(fields[0]) { mutableListOf() }
                require(list.size < MAX_PER_CONTEXT && groups.size <= MAX_CONTEXTS)
                list.add(AssociationCandidate(fields[1], count.toFloat() / total))
            } }
            val contexts = groups.keys.toTypedArray().also { it.sort() }
            val candidates = contexts.sumOf { groups.getValue(it).size }
            val rowStart = IntArray(contexts.size + 1)
            val rowMask = IntArray(contexts.size)
            val rowNextWordShare = FloatArray(contexts.size)
            val textStart = IntArray(candidates + 1)
            val scores = FloatArray(candidates)
            val text = StringBuilder()
            var next = 0
            contexts.forEachIndexed { row, context ->
                val list = groups.getValue(context)
                val fileMask = masks[context] ?: 0
                require(fileMask ushr list.size == 0) { "联想补词标记超出 $context 的行数" }
                // Stable sort, same order as before; marks follow their rows from file order to score order.
                val order = list.indices.sortedByDescending { list[it].score }
                var mask = 0
                order.forEachIndexed { rank, fileIndex -> if (fileMask and (1 shl fileIndex) != 0) mask = mask or (1 shl rank) }
                rowStart[row] = next
                rowMask[row] = mask
                var total = 0.0
                var nextWord = 0.0
                order.forEachIndexed { rank, fileIndex ->
                    val candidate = list[fileIndex]
                    textStart[next] = text.length
                    text.append(candidate.text)
                    scores[next] = candidate.score
                    next++
                    total += candidate.score.toDouble()
                    if (mask and (1 shl rank) == 0) nextWord += candidate.score.toDouble()
                }
                rowNextWordShare[row] = if (total <= 0.0) 1f else (nextWord / total).toFloat()
            }
            rowStart[contexts.size] = next
            textStart[candidates] = text.length
            val chars = CharArray(text.length).also { text.getChars(0, text.length, it, 0) }
            return BaseAssociationModel(contexts, rowStart, rowMask, rowNextWordShare, chars, textStart, scores)
        }

        /** Lines `context\tMASK` after the header; bit i = the i-th row of that context in table file order. */
        fun readWordCompletions(reader: Reader): Map<String, Int> {
            val masks = HashMap<String, Int>()
            reader.buffered().useLines { lines ->
                val iterator = lines.iterator()
                require(iterator.hasNext() && iterator.next().startsWith(WORD_COMPLETIONS_HEADER)) { "联想补词标记文件头不对" }
                iterator.forEach { line ->
                    if (line.isBlank()) return@forEach
                    val fields = line.split('\t')
                    require(fields.size == 2)
                    masks[fields[0]] = fields[1].toInt(16)
                }
            }
            return masks
        }
    }
}
