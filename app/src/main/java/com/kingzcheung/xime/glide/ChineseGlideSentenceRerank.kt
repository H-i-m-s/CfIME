package com.kingzcheung.xime.glide

import com.kingzcheung.xime.speech.WordLanguageModel
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 中文 26 键全拼滑行的整句重排（「滑行整句重排」，默认开，可在设置里关掉回到只按几何排序）。
 *
 * 抬手时几何候选各算各的分：谁划得像谁在前。「今天开会」和「基金开会」划出来几乎一样，
 * 只看形状和词频分不开。这里把前几名一起送进隔离预演引擎换成真实汉字句子，用三样东西合成分：
 * 词模型（trigram/bigram）看哪句更像话、词组凝聚度看哪句更像成词、几何代价看哪条轨迹更像原本那一笔。
 * 只换排序，不动上屏路径：送进实打引擎的仍然是编码（全拼串），句子由 Rime 自己出。
 *
 * 公开（不是 internal）是因为键盘回调 [com.kingzcheung.xime.ui.keyboard.KeyboardCallbacks] 的签名里带着
 * [Result]：那个类是公开的，参数类型就不能是 internal。
 */
object ChineseGlideSentenceRerank {
    /** 一次抬手最多预览几个编码：每个都要在隔离会话里跑一轮，多了抬手会慢。 */
    const val MAX_PREVIEW_CANDIDATES = 8
    /** 几何代价比第一名差多少以内才进候选池（键宽）：差太多的轨迹连预览都不值当。 */
    const val MAX_GEOMETRY_SPREAD = 2.8f
    /** 每 1 nat 的句级语言模型加分抵多少编码代价。 */
    const val LM_WEIGHT = 0.045f
    /** 整句黏成词的上限加分：两个字组成的词串比逐字凑出来的句子更像一句话。 */
    const val COHESION_BONUS = 0.42f
    /** 预览不出句子（引擎没给候选）罚多少编码代价：宁可用一句话通顺的，也不用划得更像但凑不成句的。 */
    const val INCOMPLETE_PENALTY = 3.0f

    /**
     * 重排结果：[code] 是要送进实打引擎的编码，[alternatives] 是它的备选编码（不重复句子的），
     * [text] 是这条编码预览出来的整句（备选去重和排查用）。
     */
    data class Result(val code: String, val alternatives: List<String>, val text: String?)

    /** 抬手后真正送进实打引擎的那一对：编码和备选编码。 */
    data class Dispatch(val code: String, val alternatives: List<String>)

    /**
     * 抬手后送进实打引擎的编码和备选。开关关着、或者没拿到重排结果（没装词组模型、只有一条候选、预览不可用、
     * 预览期间换了输入框），照旧用几何第一名和它后面的编码，与加整句重排之前完全一样。
     */
    fun dispatch(rerank: Boolean, candidates: List<GlideCandidate>, reranked: Result?): Dispatch {
        if (candidates.isEmpty()) return Dispatch("", emptyList())
        val result = reranked?.takeIf { rerank && it.code.isNotEmpty() && candidates.any { c -> c.word == it.code } }
        return if (result != null) Dispatch(result.code, result.alternatives)
        else Dispatch(candidates.first().word, chineseGlideAlternatives(candidates))
    }

    /**
     * [leftContext] 是光标前的已上屏文字（同一个句子的前文），[preview] 把编码送进隔离预演引擎换回它排第一的整句。
     * 没有词组模型时整句无从比较，也没有前几名可选，原样返回几何第一名：也就是不开这一层时的那条路，一次预览都不跑。
     */
    internal fun rerank(
        candidates: List<GlideCandidate>,
        leftContext: String?,
        lm: WordLanguageModel?,
        preview: (String) -> String?,
    ): Result {
        if (candidates.isEmpty()) return Result("", emptyList(), null)
        if (lm == null || candidates.size < 2) {
            return Result(candidates.first().word, chineseGlideAlternatives(candidates), null)
        }
        // 几何代价已经含词频先验和个人校准，这里只当起始分；差太多名的连预览都不送。
        val bestRawCost = candidates.minOf { it.cost }
        val pool = candidates.filter { it.cost <= bestRawCost + MAX_GEOMETRY_SPREAD }.take(MAX_PREVIEW_CANDIDATES)

        // 前文最后两个词当 trigram 的 h2/h1；分词照着词表走，词表不认识的字单独成一个词。
        val leftWords = if (leftContext.isNullOrEmpty()) emptyList()
        else segmentWords(leftContext.trimEnd(), lm).takeLast(2)
        val h2 = leftWords.getOrNull(leftWords.size - 2)?.let { lm.id(it) } ?: -1
        val h1 = leftWords.lastOrNull()?.let { lm.id(it) } ?: -1

        val scored = pool.map { candidate ->
            val text = runCatching { preview(candidate.word) }.getOrNull()?.takeIf { it.isNotEmpty() }
            var total = candidate.cost
            if (text == null) {
                total += INCOMPLETE_PENALTY
            } else {
                // 编码打完了引擎还吐字母回来（这个码在方案里不完整）：也算没凑成句子，罚轻一点。
                if (text.any { it in 'a'..'z' || it in 'A'..'Z' } && candidate.word.all { it in 'a'..'z' }) {
                    total += INCOMPLETE_PENALTY * 0.7f
                }
                val words = segmentWords(text, lm)
                total -= LM_WEIGHT * sentenceLift(words, h2, h1, lm)
                val cohesion = if (text.length >= 2) {
                    ((text.length - words.size).toFloat() / (text.length - 1)).coerceIn(0f, 1f)
                } else 0f
                total -= COHESION_BONUS * cohesion
            }
            Scored(candidate, text, total)
        }.sortedWith(compareBy<Scored> { it.totalCost }.thenBy { it.candidate.cost }.thenBy { it.candidate.word })

        val winner = scored.first()
        val winnerText = winner.text
        // 备选：排名在后面的编码，同句子的只留一个（换编码等于换句子，重复的句子给了也白给）。
        // 词表外的编码（按音节拼出来的）照旧不当备选（11-16）。
        val seenTexts = HashSet<String>()
        winnerText?.let(seenTexts::add)
        val seenCodes = HashSet<String>().apply { add(winner.candidate.word) }
        val alternatives = ArrayList<String>()
        for (item in scored.drop(1)) {
            if (!item.candidate.listed) continue
            val text = item.text
            if (text != null && !seenTexts.add(text)) continue
            if (seenCodes.add(item.candidate.word)) alternatives += item.candidate.word
        }
        // 落在候选池外面的（几何差太多、没预览过）照旧当备选，别让重排把备选变少。
        for (candidate in candidates) {
            if (!candidate.listed) continue
            if (scored.any { it.candidate.word == candidate.word }) continue
            if (seenCodes.add(candidate.word)) alternatives += candidate.word
        }
        return Result(winner.candidate.word, alternatives, winnerText)
    }

    /** 按词表做正向最长优选分词（最多四字），供句级打分用；词表不认的字单独成一个词。 */
    internal fun segmentWords(text: String, lm: WordLanguageModel): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        val out = ArrayList<String>(clean.length)
        var i = 0
        while (i < clean.length) {
            var matched: String? = null
            for (len in min(4, clean.length - i) downTo 2) {
                val sub = clean.substring(i, i + len)
                if (lm.id(sub) >= 0) { matched = sub; break }
            }
            val word = matched ?: clean.substring(i, i + 1)
            out += word
            i += word.length
        }
        return out
    }

    /**
     * 这句话比逐字乱凑通顺多少：每个词的「跟着前文出现的对数概率 − 它单独出现的对数概率」，
     * 再多给高频词一点温和先验；词表不认识的词倒扣。按词数的平方根归一，长短句子才比得了。
     */
    private fun sentenceLift(words: List<String>, h2Init: Int, h1Init: Int, lm: WordLanguageModel): Float {
        if (words.isEmpty()) return 0f
        var h2 = h2Init
        var h1 = h1Init
        var sum = 0.0
        for (word in words) {
            val id = lm.id(word)
            if (id >= 0) {
                val gain = (lm.trigram(h2, h1, id) - lm.unigram(id)).coerceIn(-1.5, 6.5)
                sum += gain + ((lm.unigram(id) + 12.0) * 0.12).coerceIn(0.0, 1.5)
            } else {
                sum -= 1.0
            }
            h2 = h1
            h1 = id
        }
        return (sum / sqrt(words.size.toDouble())).toFloat()
    }

    private data class Scored(val candidate: GlideCandidate, val text: String?, val totalCost: Float)
}
