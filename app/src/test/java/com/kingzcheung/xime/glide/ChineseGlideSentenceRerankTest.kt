package com.kingzcheung.xime.glide

import com.kingzcheung.xime.speech.WordLanguageModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 整句重排：用词模型和词组凝聚度把“划得像但不成句”的编码压下去，只换首选和备选的顺序。 */
class ChineseGlideSentenceRerankTest {
    /**
     * 词表 [words]；[seq] 只写见过的前文搭配，键是 h1、h2、词（h2 可为 null），没写的一律按单字频率退回（加成为 0）。
     */
    private class FakeLm(val words: List<String>, private val seq: Map<List<String?>, Double> = emptyMap()) : WordLanguageModel {
        private val ids = words.withIndex().associate { it.value to it.index }
        private val names: List<String?> = words
        override fun id(text: String) = ids[text] ?: -1
        override fun unigram(id: Int) = -10.0
        override fun bigram(history: Int, word: Int) = seq[listOf(names.getOrNull(history), names.getOrNull(word))] ?: -10.0
        override fun trigram(history2: Int, history: Int, word: Int) =
            seq[listOf(names.getOrNull(history2), names.getOrNull(history), names.getOrNull(word))] ?: -10.0
    }

    private val lm = FakeLm(listOf("我们", "今天", "开会", "基金", "再见", "真的", "我说"))
    private val sentences = mapOf(
        "jintiankaihui" to "今添开会",
        "jijinkaihui" to "今天开会",
    )
    private val candidates = listOf(
        GlideCandidate("jintiankaihui", 1.00f),
        GlideCandidate("jijinkaihui", 1.08f),
    )

    @Test fun theSentenceThatReadsBetterWinsOverTheOneThatLooksCloser() {
        // 几何上 jintiankaihui 更贴轨迹，可它凑出来的是「今添开会」；「今天开会」代价多吃 0.08，但句子里两个词都认识、黏成两个词。
        val result = ChineseGlideSentenceRerank.rerank(candidates, null, lm) { sentences[it] }
        assertEquals("jijinkaihui", result.code)
        assertEquals("今天开会", result.text)
    }

    @Test fun leftContextPushesTheWordThatFollowsIt() {
        val contextLm = FakeLm(
            listOf("我说", "再见", "真的"),
            mapOf(listOf(null, "我说", "再见") to -6.0, listOf(null, "我说", "真的") to -12.0),
        )
        val codes = listOf(GlideCandidate("zhende", 1.00f), GlideCandidate("zaijian", 1.06f))
        val texts = mapOf("zaijian" to "再见", "zhende" to "真的")
        // 「真的」单独出现更常见，几何上也是它在前；但前文是「我说」时「我说再见」才顺。
        assertEquals("zhende", codes.first().word)
        val result = ChineseGlideSentenceRerank.rerank(codes, "我说", contextLm) { texts[it] }
        assertEquals("zaijian", result.code)
    }

    @Test fun alternativesSkipTheSameSentenceAndTheWordsOutsideTheTable() {
        val codes = listOf(
            GlideCandidate("a", 1.00f),
            GlideCandidate("b", 1.03f),
            GlideCandidate("c", 1.06f),
            GlideCandidate("d", 1.09f, listed = false),
        )
        val texts = mapOf("a" to "今天开会", "b" to "今天开会", "c" to "基金开会", "d" to "鸡精")
        val result = ChineseGlideSentenceRerank.rerank(codes, null, lm) { texts[it] }
        assertEquals("a", result.code)
        // b 和首选是同一句，给了也白给；d 是词表外的编码，照旧不当备选（11-16）。
        assertEquals(listOf("c"), result.alternatives)
    }

    @Test fun candidatesOutsideTheGeometrySpreadStayAsAlternatives() {
        val previewed = ArrayList<String>()
        val codes = listOf(GlideCandidate("a", 1.00f), GlideCandidate("far", 9.00f))
        val result = ChineseGlideSentenceRerank.rerank(codes, null, lm) { previewed += it; "今天开会" }
        assertEquals(listOf("a"), previewed)
        assertEquals(listOf("far"), result.alternatives)
    }

    @Test fun aCodeWithoutASentenceLosesToOneWithASentence() {
        val codes = listOf(GlideCandidate("a", 1.00f), GlideCandidate("b", 1.10f))
        val texts = mapOf("a" to null, "b" to "今天开会")
        val result = ChineseGlideSentenceRerank.rerank(codes, null, lm) { texts[it] }
        assertEquals("b", result.code)
    }

    @Test fun withoutTheWordModelNothingIsPreviewedAndNothingChanges() {
        var previewed = 0
        val result = ChineseGlideSentenceRerank.rerank(candidates, "我们", null) { previewed++; "今天开会" }
        assertEquals(candidates.first().word, result.code)
        assertEquals(chineseGlideAlternatives(candidates), result.alternatives)
        assertNull(result.text)
        assertEquals(0, previewed)
    }

    @Test fun oneCandidateIsNotWorthAPreview() {
        var previewed = 0
        val single = listOf(GlideCandidate("jintian", 1.00f))
        val result = ChineseGlideSentenceRerank.rerank(single, null, lm) { previewed++; "今天" }
        assertEquals("jintian", result.code)
        assertEquals(0, previewed)
    }

    /** 开关与回退：关掉、或者重排没给出结果时，送进实打引擎的还是几何第一名和它后面的编码。 */
    @Test fun theSwitchOffSendsTheGeometryWinnerLikeBeforeTheChange() {
        val reranked = ChineseGlideSentenceRerank.Result("jijinkaihui", listOf("other"), "今天开会")
        val off = ChineseGlideSentenceRerank.dispatch(rerank = false, candidates = candidates, reranked = reranked)
        assertEquals(candidates.first().word, off.code)
        assertEquals(chineseGlideAlternatives(candidates), off.alternatives)
        val unavailable = ChineseGlideSentenceRerank.dispatch(rerank = true, candidates = candidates, reranked = null)
        assertEquals(off, unavailable)
        // 重排给的编码不在这批候选里（不该发生）也照旧退回几何第一名。
        val foreign = ChineseGlideSentenceRerank.Result("notacandidate", emptyList(), null)
        assertEquals(off, ChineseGlideSentenceRerank.dispatch(rerank = true, candidates = candidates, reranked = foreign))
        val on = ChineseGlideSentenceRerank.dispatch(rerank = true, candidates = candidates, reranked = reranked)
        assertEquals(ChineseGlideSentenceRerank.Dispatch("jijinkaihui", listOf("other")), on)
    }

    @Test fun segmentationPrefersTheLongestKnownWord() {
        assertEquals(listOf("今天", "开会"), ChineseGlideSentenceRerank.segmentWords("今天开会", lm))
        assertEquals(listOf("今", "添", "开会"), ChineseGlideSentenceRerank.segmentWords("今添开会", lm))
    }
}
