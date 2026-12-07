package com.kingzcheung.xime.association

import android.content.res.AssetManager
import android.util.Log
import java.io.FileNotFoundException
import java.io.Reader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream

/**
 * 整词后面常接什么（2026-11-16）。联想表（[BaseAssociationModel]，聊天语料）只认一到两个字的上文，
 * 四个字的词打完只会按最后一个字联想（「厄尔尼诺」后面出诺曼、诺斯的 曼、斯，不出「现象」）。
 *
 * 这张表在打包时从内置词库生成（build-logic/tasks-word-association.gradle.kts）：词库里的长词以另一个词开头时
 * （厄尔尼诺现象 = 厄尔尼诺 + 现象），记一行「厄尔尼诺 → 现象」，分数 = 长词的词频 ÷（开头那个词自己的词频 +
 * 所有以它开头的长词的词频），和联想表一样是「上文后面接它」的概率。怎么并进联想见 [mergeWordContinuations]。
 *
 * 文件是 gzip 文本：文件头一行，然后每行 `上文\t接续\t词频\t总数`；上文 2–4 个汉字，按 String 顺序升序，
 * 同一个上文的行连在一起、按词频从大到小，最多 [MAX_PER_CONTEXT] 行。
 *
 * 运行时读的是同一批数据的二进制版（[BINARY_ASSET]）：构建时从上面的文本再写一遍，省掉解压加逐行切分。
 * 二进制读不出来就退回文本，两条路径读出来的表逐字段相同。
 */
class WordContinuationTable private constructor(
    /** All contexts back to back in sorted order; context r is contextText[contextStart[r], contextStart[r + 1]). */
    private val contextText: CharArray,
    private val contextStart: IntArray,
    /** Candidates of context r are [rowStart[r], rowStart[r + 1]), in score order. */
    private val rowStart: IntArray,
    private val text: CharArray,
    private val textStart: IntArray,
    private val scores: FloatArray,
) {
    // Packed like BaseAssociationModel, contexts too: about 116k contexts and 212k candidates, a few MB as arrays.

    /** [contextLength]: how many trailing characters of the context the matched word covers. */
    class Match(val contextLength: Int, val candidates: List<AssociationCandidate>)

    val contextCount: Int get() = contextStart.size - 1

    /** 上屏和导入只查整词上文；右侧的补全片段可能不是独立的词。 */
    internal fun hasContext(word: String): Boolean =
        word.length in MIN_CONTEXT_LENGTH..MAX_CONTEXT_LENGTH && find(word, 0) >= 0

    /** The longest word (4 down to 2 characters) the context ends with that has a row, and what follows it. */
    fun lookup(context: String, topK: Int = MAX_PER_CONTEXT): Match? {
        if (topK <= 0) return null
        val tail = context.takeLastWhile { it in '一'..'鿿' }.takeLast(MAX_CONTEXT_LENGTH)
        for (size in tail.length downTo MIN_CONTEXT_LENGTH) {
            val row = find(tail, tail.length - size)
            if (row < 0) continue
            val first = rowStart[row]
            return Match(size, List(minOf(topK, rowStart[row + 1] - first)) { index ->
                val candidate = first + index
                AssociationCandidate(
                    String(text, textStart[candidate], textStart[candidate + 1] - textStart[candidate]), scores[candidate])
            })
        }
        return null
    }

    /**
     * 导入文字时切词用的词表：表里的上文（2–4 个字）和接续里两个字以上的，都是内置词库里的词。
     * 只在导入时建一份接续的排序下标（二十来万个 Int），不常驻；见 [PersonalLearningData.fromText]。
     * 上游 1.16.8 加了个可选的 [knownPair]：接续片段不保证是独立词，学到的两字词另由它（[LearningLexicon]） 认。
     */
    fun lexicon(knownPair: ((String) -> Boolean)? = null): (String) -> Boolean {
        val words = (0 until textStart.size - 1).filter { textStart[it + 1] - textStart[it] >= 2 }
            .sortedWith { a, b -> compareCandidates(a, b) }.toIntArray()
        return { word ->
            (word.length == 2 && knownPair?.invoke(word) == true) ||
                (word.length in MIN_CONTEXT_LENGTH..MAX_CONTEXT_LENGTH && find(word, 0) >= 0) || containsCandidate(words, word)
        }
    }

    private fun candidateLength(index: Int) = textStart[index + 1] - textStart[index]

    private fun compareCandidates(a: Int, b: Int): Int {
        val startA = textStart[a]
        val startB = textStart[b]
        val lengthA = candidateLength(a)
        val lengthB = candidateLength(b)
        for (index in 0 until minOf(lengthA, lengthB)) {
            val difference = text[startA + index].code - text[startB + index].code
            if (difference != 0) return difference
        }
        return lengthA - lengthB
    }

    private fun containsCandidate(sorted: IntArray, word: String): Boolean {
        var low = 0
        var high = sorted.size - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val candidate = sorted[middle]
            val start = textStart[candidate]
            val length = candidateLength(candidate)
            var order = 0
            for (index in 0 until minOf(length, word.length)) {
                order = text[start + index].code - word[index].code
                if (order != 0) break
            }
            if (order == 0) order = length - word.length
            if (order < 0) low = middle + 1 else if (order > 0) high = middle - 1 else return true
        }
        return false
    }

    /** Row of the context equal to tail.substring(from), or -1. */
    private fun find(tail: String, from: Int): Int {
        var low = 0
        var high = contextCount - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val order = compare(middle, tail, from)
            if (order < 0) low = middle + 1 else if (order > 0) high = middle - 1 else return middle
        }
        return -1
    }

    /** Context [row] against tail.substring(from), in String order (UTF-16 units, then length). */
    private fun compare(row: Int, tail: String, from: Int): Int {
        val start = contextStart[row]
        val length = contextStart[row + 1] - start
        val other = tail.length - from
        for (index in 0 until minOf(length, other)) {
            val difference = contextText[start + index].code - tail[from + index].code
            if (difference != 0) return difference
        }
        return length - other
    }

    companion object {
        private const val TAG = "WordContinuationTable"
        const val ASSET = "association/dict-words-v1.gz"
        /** 打包时由同一份数据再写一遍的二进制（build-logic/tasks-word-association.gradle.kts），运行时直接读。 */
        const val BINARY_ASSET = "association/dict-words-v1.bin"
        /** 上游 1.16.8 换掉的接续词表（LCCC）。 */
        const val NEXT_WORD_ASSET = "association/lccc-words-v1.gz"
        const val HEADER = "# cyime-dict-word-continuations-v1"
        const val MIN_CONTEXT_LENGTH = 2
        const val MAX_CONTEXT_LENGTH = 4
        const val MAX_PER_CONTEXT = 4
        private const val BINARY_VERSION = 1
        private const val BINARY_HEADER_BYTES = 4 * 7

        /**
         * 内置整词接续表的入口：先试二进制，任何一步不对（文件缺失、魔数、版本、长度、数组边界）
         * 就退回解析文本，并把原因记进日志。两条路径读出来的表逐字段相同。
         */
        fun readAssets(assets: AssetManager): WordContinuationTable = load(
            binary = { assets.open(BINARY_ASSET).use { it.readBytes() } },
            text = { openTextAsset(assets, ASSET) },
        ).table

        /** 一次加载的结果，[fromBinary] 说明走的是二进制还是退回了文本。 */
        internal class Loaded(val table: WordContinuationTable, val fromBinary: Boolean)

        /** 先二进制、失败退回文本；[binary] 里抛什么都算不可用。 */
        internal fun load(binary: () -> ByteArray, text: () -> Reader): Loaded {
            try {
                return Loaded(readBinary(binary()), true)
            } catch (error: Exception) {
                Log.w(TAG, "整词接续表：二进制读不出来（${error.javaClass.simpleName}: ${error.message}），退回文本", error)
            }
            return Loaded(read(text()), false)
        }

        /**
         * 读构建时写好的二进制（小端）：魔数、版本、六项数量，然后四组数组与两段 UTF-8。
         * 数组里存的是字符下标，与 [read] 解出来的 CharArray 一一对应；长度或边界对不上就整个拒绝，
         * 让调用方退回文本，而不是拿一份半对的表去联想。
         */
        internal fun readBinary(bytes: ByteArray): WordContinuationTable {
            require(bytes.size >= BINARY_HEADER_BYTES) { "整词接续表二进制太短：${bytes.size} 字节" }
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { buffer.get(it) }
            require(String(magic, Charsets.US_ASCII) == "CYWC") { "整词接续表二进制魔数不对" }
            val version = buffer.int
            require(version == BINARY_VERSION) { "整词接续表二进制版本不认识：$version" }
            val contextCount = buffer.int
            val candidateCount = buffer.int
            val contextBytes = buffer.int
            val textBytes = buffer.int
            require(contextCount >= 0 && candidateCount >= 0 && contextBytes >= 0 && textBytes >= 0) {
                "整词接续表二进制头部数量为负：$contextCount / $candidateCount / $contextBytes / $textBytes"
            }
            val expected = BINARY_HEADER_BYTES.toLong() + 4L * (contextCount + 1) * 2 + 4L * (candidateCount + 1) +
                4L * candidateCount + contextBytes + textBytes
            require(expected == bytes.size.toLong()) { "整词接续表二进制长度不对：应有 $expected 字节，实际 ${bytes.size}" }

            val contextStart = IntArray(contextCount + 1) { buffer.int }
            val rowStart = IntArray(contextCount + 1) { buffer.int }
            val textStart = IntArray(candidateCount + 1) { buffer.int }
            val scores = FloatArray(candidateCount) { buffer.float }
            val contextUtf8 = ByteArray(contextBytes).also { buffer.get(it) }
            val textUtf8 = ByteArray(textBytes).also { buffer.get(it) }

            require(contextStart[0] == 0 && textStart[0] == 0 && rowStart[0] == 0) { "整词接续表二进制数组没有从 0 开始" }
            require(increasing(contextStart) && increasing(rowStart) && increasing(textStart)) { "整词接续表二进制数组不是递增的" }
            require(rowStart[contextCount] == candidateCount) { "整词接续表二进制行数对不上" }
            require(scores.all { it.isFinite() && it in 0f..1f }) { "整词接续表二进制分数越界" }

            val contextText = String(contextUtf8, Charsets.UTF_8).toCharArray()
            val text = String(textUtf8, Charsets.UTF_8).toCharArray()
            require(contextText.size == contextStart[contextCount]) { "整词接续表二进制上文长度对不上" }
            require(text.size == textStart[candidateCount]) { "整词接续表二进制接续长度对不上" }

            return WordContinuationTable(contextText, contextStart, rowStart, text, textStart, scores)
        }

        private fun increasing(offsets: IntArray): Boolean = (1 until offsets.size).all { offsets[it] >= offsets[it - 1] }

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

        fun read(reader: Reader): WordContinuationTable {
            val contextText = StringBuilder()
            val text = StringBuilder()
            var contextStart = IntArray(1024)
            var rowStart = IntArray(1024)
            var textStart = IntArray(4096)
            var scores = FloatArray(4096)
            var contexts = 0
            var candidates = 0
            var last = ""
            var inRow = 0
            var lastCount = 0L
            reader.buffered().useLines { lines ->
                val iterator = lines.iterator()
                require(iterator.hasNext() && iterator.next().startsWith(HEADER)) { "整词联想表文件头不对" }
                iterator.forEach { line ->
                    if (line.isBlank()) return@forEach
                    val fields = line.split('\t')
                    require(fields.size == 4) { "整词联想表这一行不是四列：$line" }
                    val context = fields[0]
                    val count = fields[2].toLong()
                    val total = fields[3].toLong()
                    require(context.length in MIN_CONTEXT_LENGTH..MAX_CONTEXT_LENGTH && context.all { it in '一'..'鿿' } &&
                        fields[1].length in 1..6 && count > 0 && total >= count) { "整词联想表这一行不对：$line" }
                    if (context != last) {
                        require(context > last) { "整词联想表没按上文排序：$context" }
                        if (contexts + 1 >= contextStart.size) {
                            contextStart = contextStart.copyOf(contextStart.size * 2)
                            rowStart = rowStart.copyOf(rowStart.size * 2)
                        }
                        contextStart[contexts] = contextText.length
                        rowStart[contexts] = candidates
                        contextText.append(context)
                        contexts++
                        last = context
                        inRow = 0
                    } else {
                        require(count <= lastCount) { "整词联想表同一个上文没按词频排序：$line" }
                    }
                    require(inRow < MAX_PER_CONTEXT) { "整词联想表一个上文超过 $MAX_PER_CONTEXT 行：$context" }
                    if (candidates + 1 >= textStart.size) {
                        textStart = textStart.copyOf(textStart.size * 2)
                        scores = scores.copyOf(scores.size * 2)
                    }
                    textStart[candidates] = text.length
                    text.append(fields[1])
                    scores[candidates] = count.toFloat() / total
                    candidates++
                    inRow++
                    lastCount = count
                }
            }
            contextStart[contexts] = contextText.length
            rowStart[contexts] = candidates
            textStart[candidates] = text.length
            fun chars(builder: StringBuilder) = CharArray(builder.length).also { builder.getChars(0, builder.length, it, 0) }
            return WordContinuationTable(chars(contextText), contextStart.copyOf(contexts + 1), rowStart.copyOf(contexts + 1),
                chars(text), textStart.copyOf(candidates + 1), scores.copyOf(candidates))
        }
    }
}

/**
 * 把整词的接续并进联想的分数表 [scores]（候选 → 分数，已经放好联想表按 [baseContextLength] 个字上文给的候选）。
 * 只有整词比联想表认得的上文长时才并：表里有「晚上」这一行时照旧只用它；表只认得最后一个字「诺」时，
 * 「厄尔尼诺」整词的接续并进来。两边都是「上文后面接它」的概率，乘同一个权重 [weight]，同一个候选取大的，
 * 之后照常按分数排：把握大的整词接续在前（厄尔尼诺 → 现象 0.89），按最后一两个字出的联想还在后面。
 */
internal fun mergeWordContinuations(
    scores: MutableMap<String, Float>, baseContextLength: Int, words: WordContinuationTable.Match?, weight: Float,
) {
    if (words == null || words.contextLength <= baseContextLength) return
    for (candidate in words.candidates) {
        val score = weight * candidate.score
        if (score > (scores[candidate.text] ?: 0f)) scores[candidate.text] = score
    }
}
