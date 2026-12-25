package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 纯 JVM 单测：验证 CandidateSelectionPlan 对现网 selectCandidateAsync 判定规则的逐分支复刻。
 * 不依赖 Android、Robolectric 或任何服务状态。
 */
class CandidateSelectionPlanTest {

    // ── extractSelectionTexts：九键取候选文本与注释（拼音），非九键不取注释 ──

    @Test
    fun `T9 takes candidate text and comment from snapshot at index`() {
        val result = CandidateSelectionPlan.extractSelectionTexts(
            isT9 = true,
            index = 1,
            expandedText = null,
            expandedComment = null,
            snapshotCandidates = listOf("你", "好"),
            snapshotComments = listOf("ni", "hao"),
        )
        assertEquals(CandidateSelectionPlan.CandidateSelectionTexts("好", "hao"), result)
    }

    @Test
    fun `T9 expanded text and comment win over snapshot entries`() {
        val result = CandidateSelectionPlan.extractSelectionTexts(
            isT9 = true,
            index = 0,
            expandedText = "展开词",
            expandedComment = "zhan kai ci",
            snapshotCandidates = listOf("页内词"),
            snapshotComments = listOf("ye nei ci"),
        )
        assertEquals(CandidateSelectionPlan.CandidateSelectionTexts("展开词", "zhan kai ci"), result)
    }

    @Test
    fun `expanded comment still wins when expanded text is absent and index is out of range`() {
        // 展开候选只有注释可取（文本为空/索引落在快照外）：候选文本回退为 null，注释仍取展开页那份。
        val result = CandidateSelectionPlan.extractSelectionTexts(
            isT9 = true,
            index = 5,
            expandedText = null,
            expandedComment = "zhan kai",
            snapshotCandidates = listOf("你", "好"),
            snapshotComments = listOf("ni", "hao"),
        )
        assertNull(result.selectedCandidate)
        assertEquals("zhan kai", result.candidatePinyin)
    }

    @Test
    fun `out of range and negative index return null texts and comment`() {
        val outOfRange = CandidateSelectionPlan.extractSelectionTexts(
            isT9 = true,
            index = 2,
            expandedText = null,
            expandedComment = null,
            snapshotCandidates = listOf("你", "好"),
            snapshotComments = listOf("ni", "hao"),
        )
        assertEquals(CandidateSelectionPlan.CandidateSelectionTexts(null, null), outOfRange)

        val negative = CandidateSelectionPlan.extractSelectionTexts(
            isT9 = true,
            index = -1,
            expandedText = null,
            expandedComment = null,
            snapshotCandidates = listOf("你", "好"),
            snapshotComments = listOf("ni", "hao"),
        )
        assertEquals(CandidateSelectionPlan.CandidateSelectionTexts(null, null), negative)
    }

    @Test
    fun `snapshot candidate in range but comments shorter yields candidate with null comment`() {
        val result = CandidateSelectionPlan.extractSelectionTexts(
            isT9 = true,
            index = 1,
            expandedText = null,
            expandedComment = null,
            snapshotCandidates = listOf("你", "好"),
            snapshotComments = listOf("ni"),
        )
        assertEquals(CandidateSelectionPlan.CandidateSelectionTexts("好", null), result)
    }

    @Test
    fun `non T9 never returns candidate comment even when comments are present`() {
        val fromSnapshot = CandidateSelectionPlan.extractSelectionTexts(
            isT9 = false,
            index = 0,
            expandedText = null,
            expandedComment = null,
            snapshotCandidates = listOf("词"),
            snapshotComments = listOf("ci"),
        )
        assertEquals("词", fromSnapshot.selectedCandidate)
        assertNull(fromSnapshot.candidatePinyin)

        val fromExpanded = CandidateSelectionPlan.extractSelectionTexts(
            isT9 = false,
            index = 0,
            expandedText = "word",
            expandedComment = "should not leak",
            snapshotCandidates = listOf("词"),
            snapshotComments = listOf("ci"),
        )
        assertEquals("word", fromExpanded.selectedCandidate)
        assertNull(fromExpanded.candidatePinyin)
    }

    // ── nonT9SelectionCall：非九键原生选词的索引、revision 与 global ──

    @Test
    fun `relocated call takes priority and uses tap revision with global true`() {
        // revision（120）刻意与快照 revision（100）不同，以区分两个参数。
        val call = CandidateSelectionPlan.nonT9SelectionCall(
            index = 0,
            selectedCandidate = "好",
            relocated = 3,
            actionEngineIndex = 7,
            snapshotEngineRevision = 100L,
            revision = 120L,
            rawEngineCandidates = listOf("你", "好"),
        )
        assertEquals(CandidateSelectionPlan.RimeSelectionCall(3, 120L, true), call)
        assertEquals(3, call.index)
        assertEquals(120L, call.revision)
        assertTrue(call.global)
    }

    @Test
    fun `action engine index wins over text lookup when not relocated and uses snapshot revision`() {
        // 未重定位时 revision（120）不该被用到，用的是 snapshotEngineRevision（100），global 为 false。
        val call = CandidateSelectionPlan.nonT9SelectionCall(
            index = 0,
            selectedCandidate = "好",
            relocated = null,
            actionEngineIndex = 4,
            snapshotEngineRevision = 100L,
            revision = 120L,
            rawEngineCandidates = listOf("你", "好"),
        )
        assertEquals(CandidateSelectionPlan.RimeSelectionCall(4, 100L, false), call)
        assertEquals(100L, call.revision)
        assertFalse(call.global)
    }

    @Test
    fun `without action engine index the selection index is resolved from raw engine candidates`() {
        // 界面索引 0 的候选文本「好」在引擎原始列表里位于下标 2。
        val remapped = CandidateSelectionPlan.nonT9SelectionCall(
            index = 0,
            selectedCandidate = "好",
            relocated = null,
            actionEngineIndex = -1,
            snapshotEngineRevision = 100L,
            revision = 120L,
            rawEngineCandidates = listOf("你", "的", "好"),
        )
        assertEquals(CandidateSelectionPlan.RimeSelectionCall(2, 100L, false), remapped)
    }

    @Test
    fun `text not found in raw candidates falls back to ui index`() {
        val missing = CandidateSelectionPlan.nonT9SelectionCall(
            index = 5,
            selectedCandidate = "无",
            relocated = null,
            actionEngineIndex = -1,
            snapshotEngineRevision = 100L,
            revision = 120L,
            rawEngineCandidates = listOf("你", "好"),
        )
        assertEquals(CandidateSelectionPlan.RimeSelectionCall(5, 100L, false), missing)
    }

    @Test
    fun `null selected candidate falls back to ui index`() {
        val none = CandidateSelectionPlan.nonT9SelectionCall(
            index = 2,
            selectedCandidate = null,
            relocated = null,
            actionEngineIndex = -1,
            snapshotEngineRevision = 100L,
            revision = 120L,
            rawEngineCandidates = listOf("你", "好"),
        )
        assertEquals(CandidateSelectionPlan.RimeSelectionCall(2, 100L, false), none)
    }

    // ── planOutcome：完整上屏 / 部分上屏 / 非九键空提交 ──

    @Test
    fun `non T9 with engine committed text is full commit even without selected candidate`() {
        val outcome = CandidateSelectionPlan.planOutcome(
            isT9 = false,
            selectedCandidate = null,
            candidatePinyin = null,
            engineCommittedText = "你好",
            fullyConsumed = false,
            partialTexts = emptyList(),
        )
        assertEquals(CandidateSelectionPlan.Full("你好"), outcome)
    }

    @Test
    fun `non T9 full commit uses engine text and ignores selected candidate and partial texts`() {
        val outcome = CandidateSelectionPlan.planOutcome(
            isT9 = false,
            selectedCandidate = "您",
            candidatePinyin = "nin",
            engineCommittedText = "你好",
            fullyConsumed = false,
            partialTexts = listOf("我"),
        )
        assertEquals(CandidateSelectionPlan.Full("你好"), outcome)
    }

    @Test
    fun `non T9 with empty engine text is engine empty commit even when fully consumed is true`() {
        // 非九键不看 fullyConsumed，也不看选中候选与分段：只看引擎提交文本是否为空。
        val outcome = CandidateSelectionPlan.planOutcome(
            isT9 = false,
            selectedCandidate = "好",
            candidatePinyin = "hao",
            engineCommittedText = "",
            fullyConsumed = true,
            partialTexts = listOf("我"),
        )
        assertEquals(CandidateSelectionPlan.EngineEmptyCommit, outcome)
    }

    @Test
    fun `T9 full commit uses selected candidate and ignores engine committed text`() {
        val outcome = CandidateSelectionPlan.planOutcome(
            isT9 = true,
            selectedCandidate = "好",
            candidatePinyin = "hao",
            engineCommittedText = "引擎自己提交的",
            fullyConsumed = true,
            partialTexts = emptyList(),
        )
        assertEquals(CandidateSelectionPlan.Full("好"), outcome)
    }

    @Test
    fun `T9 fully consumed without selected candidate is partial with null segment`() {
        val withPinyin = CandidateSelectionPlan.planOutcome(
            isT9 = true,
            selectedCandidate = null,
            candidatePinyin = "hao",
            engineCommittedText = "引擎提交",
            fullyConsumed = true,
            partialTexts = emptyList(),
        )
        assertEquals(CandidateSelectionPlan.Partial(null, "hao"), withPinyin)

        val withoutPinyin = CandidateSelectionPlan.planOutcome(
            isT9 = true,
            selectedCandidate = null,
            candidatePinyin = null,
            engineCommittedText = "",
            fullyConsumed = true,
            partialTexts = emptyList(),
        )
        assertEquals(CandidateSelectionPlan.Partial(null, ""), withoutPinyin)
    }

    @Test
    fun `T9 not fully consumed is partial even when engine committed text is present`() {
        // 九键的完整/部分判断不看引擎提交文本，只看控制器消费结果与选中候选。
        val outcome = CandidateSelectionPlan.planOutcome(
            isT9 = true,
            selectedCandidate = "好",
            candidatePinyin = "hao",
            engineCommittedText = "引擎提交",
            fullyConsumed = false,
            partialTexts = listOf("我"),
        )
        assertEquals(CandidateSelectionPlan.Partial("好", "hao"), outcome)

        // 无注释候选（candidatePinyin 为 null）时拼音回退为空串。
        val noPinyin = CandidateSelectionPlan.planOutcome(
            isT9 = true,
            selectedCandidate = "😀",
            candidatePinyin = null,
            engineCommittedText = "",
            fullyConsumed = false,
            partialTexts = emptyList(),
        )
        assertEquals(CandidateSelectionPlan.Partial("😀", ""), noPinyin)
    }

    @Test
    fun `T9 full commit with partial segments appends candidate text even when identical`() {
        // 现网拼接不去重：分段里已有「好」，当前候选又是「好」，结果就是「你好好」。
        val outcome = CandidateSelectionPlan.planOutcome(
            isT9 = true,
            selectedCandidate = "好",
            candidatePinyin = "hao",
            engineCommittedText = "",
            fullyConsumed = true,
            partialTexts = listOf("你", "好"),
        )
        assertEquals(CandidateSelectionPlan.Full("你好好"), outcome)
    }

    @Test
    fun `T9 full commit without pinyin comment with partials only commits partial text`() {
        // 锁定现网特殊规则：无注释候选（如 emoji）在有累积分段时只交分段拼接，不拼当前候选文本。
        val outcome = CandidateSelectionPlan.planOutcome(
            isT9 = true,
            selectedCandidate = "😀",
            candidatePinyin = null,
            engineCommittedText = "",
            fullyConsumed = true,
            partialTexts = listOf("我", "们"),
        )
        assertEquals(CandidateSelectionPlan.Full("我们"), outcome)
    }

    @Test
    fun `T9 full commit without comment and without partials still commits candidate text`() {
        val outcome = CandidateSelectionPlan.planOutcome(
            isT9 = true,
            selectedCandidate = "😀",
            candidatePinyin = null,
            engineCommittedText = "",
            fullyConsumed = true,
            partialTexts = emptyList(),
        )
        assertEquals(CandidateSelectionPlan.Full("😀"), outcome)
    }
}
