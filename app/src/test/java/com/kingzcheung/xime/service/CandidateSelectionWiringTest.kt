package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 纯 JVM 源码结构测试：守住 ImeKeyRouter.selectCandidateAsync 接上 CandidateSelectionPlan 后的关键语句顺序。
 *
 * 路由依赖 Android 服务，无法在纯 JVM 单测里直接实例化；这里只读源码文本，断言副作用语句仍按原先后
 * 落地、各分支只走该走的路径，防止后续重构悄悄打乱现网语义。不涉及 Android / Robolectric，也不执行被读代码。
 */
class CandidateSelectionWiringTest {

    private val routerSource =
        File("src/main/java/com/kingzcheung/xime/service/ImeKeyRouter.kt").readText()

    private fun sliceOf(text: String, startMarker: String, endMarker: String): String {
        val start = text.indexOf(startMarker)
        val end = text.indexOf(endMarker)
        assertTrue("missing start marker: $startMarker", start >= 0)
        assertTrue("missing end marker: $endMarker", end > start)
        return text.substring(start, end)
    }

    private fun occurrences(text: String, marker: String): Int {
        var count = 0
        var from = 0
        while (true) {
            val at = text.indexOf(marker, from)
            if (at < 0) return count
            count++
            from = at + marker.length
        }
    }

    private fun assertPresent(text: String, marker: String) {
        assertTrue("missing marker: $marker", text.contains(marker))
    }

    private fun assertInOrder(slice: String, markers: List<String>) {
        var previous = -1
        for (marker in markers) {
            val at = slice.indexOf(marker, previous + 1)
            assertTrue("missing marker: $marker", at >= 0)
            assertTrue("out of order: $marker (at $at, previous $previous)", at > previous)
            previous = at
        }
    }

    private val candidateBody: String by lazy {
        sliceOf(routerSource, "suspend fun selectCandidateAsync(", "插件候选直接上屏（所见即所得）")
    }

    @Test
    fun `selectCandidateAsync delegates to CandidateSelectionPlan and selects natively only once`() {
        val body = candidateBody
        assertPresent(body, "CandidateSelectionPlan.extractSelectionTexts")
        assertPresent(body, "CandidateSelectionPlan.nonT9SelectionCall")
        assertPresent(body, "CandidateSelectionPlan.planOutcome")
        assertEquals(1, occurrences(body, "selectCandidateAtRevision("))
    }

    @Test
    fun `guard, plugin branch, extraction, T9 callback, localEdit, engine select, stats and outcome keep order`() {
        val body = candidateBody
        val ordered = listOf(
            "japaneseInputController.commit",
            "wordsAutoSpaceAfter",
            "CandidateSelectionPlan.extractSelectionTexts",
            "onT9RightCandidateWillBeSelected",
            "localEdit = null",
            "selectCandidateAtRevision(",
            "com.kingzcheung.xime.stats.TypingStats.onCandidatePicked",
            "CandidateSelectionPlan.planOutcome",
            "when (outcome)",
        )
        val positions = ordered.map { marker -> marker to body.indexOf(marker) }
        for ((marker, at) in positions) assertTrue("missing: $marker", at >= 0)
        for (i in 1 until positions.size) {
            val (previousMarker, previousAt) = positions[i - 1]
            val (marker, at) = positions[i]
            assertTrue("expected $previousMarker before $marker", previousAt < at)
        }
    }

    @Test
    fun `full commit branch keeps original side effect order`() {
        val body = candidateBody
        val fullStart = body.indexOf("is CandidateSelectionPlan.Full")
        assertTrue("missing Full branch", fullStart >= 0)
        val partialStart = body.indexOf(
            "is CandidateSelectionPlan.Partial",
            fullStart + "is CandidateSelectionPlan.Full".length,
        )
        assertTrue("missing Partial branch after Full", partialStart > fullStart)
        val fullSlice = body.substring(fullStart, partialStart)
        assertInOrder(fullSlice, listOf(
            "val fullCommitText = outcome.fullCommitText",
            "wordsAutoSpaceAfter(fullCommitText)",
            "recordPersonalChineseGlideCommit",
            "recordCandidateSelectionEvidence",
            "deliverCandidateCommit",
            "learnEditedPairs",
            "englishAutoSpace.arm",
            "requestEnglishNextWordsAfterWordsCommit",
        ))
    }

    @Test
    fun `partial branch adds segment, bumps count, forces send and never refreshes UI`() {
        val body = candidateBody
        val partialStart = body.indexOf("is CandidateSelectionPlan.Partial")
        assertTrue("missing Partial branch", partialStart >= 0)
        val emptyStart = body.indexOf(
            "CandidateSelectionPlan.EngineEmptyCommit",
            partialStart + "is CandidateSelectionPlan.Partial".length,
        )
        assertTrue("missing EngineEmptyCommit branch after Partial", emptyStart > partialStart)
        val partialSlice = body.substring(partialStart, emptyStart)
        assertInOrder(partialSlice, listOf(
            "service.t9PartialSegments.add",
            "t9RightCandidateSelectedCount + 1",
            "onT9ForceSendToRime",
        ))
        assertFalse("T9 partial must not refresh UI", partialSlice.contains("service.updateUI()"))
    }

    @Test
    fun `engine empty commit branch only refreshes UI`() {
        val body = candidateBody
        val emptyStart = body.indexOf("CandidateSelectionPlan.EngineEmptyCommit")
        assertTrue("missing EngineEmptyCommit branch", emptyStart >= 0)
        val emptySlice = body.substring(emptyStart)
        assertPresent(emptySlice, "service.updateUI()")
        assertFalse(emptySlice.contains("t9PartialSegments.add"))
        assertFalse(emptySlice.contains("onT9ForceSendToRime"))
        assertFalse(emptySlice.contains("deliverCandidateCommit"))
    }

    @Test
    fun `force send and UI refresh each appear exactly once in the whole method`() {
        val body = candidateBody
        assertEquals(1, occurrences(body, "onT9ForceSendToRime"))
        assertEquals(1, occurrences(body, "service.updateUI()"))
    }

    @Test
    fun `expanded page global selection path stays separate from CandidateSelectionPlan`() {
        assertTrue("selectCandidateGlobalAsync must remain", "selectCandidateGlobalAsync" in routerSource)
        val globalBody = sliceOf(
            routerSource,
            "private suspend fun selectCandidateGlobalAsync(",
            "长按首选整句",
        )
        assertPresent(globalBody, "selectCandidateAtRevision")
    }
}
