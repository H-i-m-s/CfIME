package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 键盘手写候选在候选栏里的身份：候选态（不是纯联想态），那格键清手写而不是关联想。
 */
class HandwritingCandidateBarTest {

    private fun bar() = CandidateBarState.fromHandwriting(
        candidates = listOf("你好", "你"),
        comments = listOf("nǐ hǎo", "nǐ"),
        writtenText = "你好",
    )

    @Test
    fun handwritingCandidatesAreCandidatesNotAssociations() {
        val state: CandidateBarState = bar()
        assertTrue("手写候选与拼音候选同一个态", state is CandidateBarState.ChineseCandidates)
        assertFalse("不再走纯联想态", state is CandidateBarState.AssociationOnly)
        // 标出候选来自身手写队列：展开页、释义、学习标记这些引擎那边的东西不接。
        assertTrue((state as CandidateBarState.ChineseCandidates).handwriting)
    }

    @Test
    fun writtenCharactersOnlyFillTheCodeArea() {
        val state = bar()
        assertEquals("你好", state.inputText)
        assertEquals("你好", state.preeditText)
        assertEquals(0, state.highlightIndex)
        // 注释（读音／五笔编码）照旧带上；手写这一栏不属于任何引擎候选，没有联想也没有下一页。
        assertEquals(listOf("nǐ hǎo", "nǐ"), state.comments)
        assertTrue(state.associationCandidates.isEmpty())
        assertFalse(state.hasMore)
    }

    @Test
    fun cancelCellClearsHandwritingNotAssociation() {
        assertEquals(CandidateCancelAction.CLEAR_HANDWRITING,
            candidateCancelAction(handwritingShown = true, bar = bar(), pendingEnglish = false, canClearAssociation = true))
        // 就算设置里「关联想用 ⊗」开着、栏里还是旧的那种纯联想态，有手写候选时这一格也归手写。
        val association = CandidateBarState.AssociationOnly(candidates = listOf("好的"), highlightIndex = -1)
        assertEquals(CandidateCancelAction.CLEAR_HANDWRITING,
            candidateCancelAction(handwritingShown = true, bar = association, pendingEnglish = false, canClearAssociation = true))
        // 没有手写时回到原来的分工：纯联想只关联想，其余清编码。
        assertEquals(CandidateCancelAction.CLEAR_ASSOCIATION,
            candidateCancelAction(handwritingShown = false, bar = association, pendingEnglish = false, canClearAssociation = true))
        assertEquals(CandidateCancelAction.CLEAR_COMPOSITION,
            candidateCancelAction(handwritingShown = false, bar = association, pendingEnglish = true, canClearAssociation = true))
        assertEquals(CandidateCancelAction.CLEAR_COMPOSITION,
            candidateCancelAction(handwritingShown = false, bar = bar(), pendingEnglish = false, canClearAssociation = true))
    }
}
