package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.resolveRimeCandidateIndex

/**
 * 「选词 → 上屏」的纯判定逻辑，从 [ImeKeyRouter.selectCandidateAsync] 里抽出。
 *
 * 这里只判定「用哪个文本、调哪个索引、是完整上屏还是部分上屏」，不接触引擎、服务状态、
 * 待上屏提交队列、编辑会话与任何 Android 类，也不做 I/O：
 * - 真正执行上屏（引擎 select/commit、重放分段、通知九键控制器、英文自动空格与学习记录）
 *   仍由路由按原顺序完成。
 * - 点选统计（TypingStats.onCandidatePicked）故意不放进本文件：现网里它在九键跳过原生选词之后
 *   也会无条件执行，部分上屏同样要记，留给路由在原位置调用。
 *
 * 注意：这里的所有分支都是现网 selectCandidateAsync 行为的逐条复刻，包括看起来奇怪但线上正在运行的
 * 分支（例如：无拼音注释的候选在九键完整上屏时只交已有分段、不拼当前候选文本）。
 * 这些是刻意的现网语义，不是待修的缺陷；要改必须单独决策，不能在这里顺手「修正」。
 */
internal object CandidateSelectionPlan {

    /** 选词文本提取结果。[selectedCandidate] 是候选文本，[candidatePinyin] 仅九键有值，是候选注释（拼音）。 */
    data class CandidateSelectionTexts(
        val selectedCandidate: String?,
        val candidatePinyin: String?,
    )

    /**
     * 对应 selectCandidateAsync 原代码 4379–4393 行：
     * - 展开页点选的候选，文本与注释都以展开页那一份为准（所见即所得）；
     * - 否则按当前页候选索引从快照候选列表、注释列表里取；
     * - 非九键恒不取注释（返回 null），即使快照注释或展开注释有值。
     *
     * 原代码写 `index < size`，隐含索引非负（负索引会越界崩溃）；这里用 `index in indices`，
     * 对正常非负调用完全等价，对负索引返回 null 而不是崩溃。
     */
    fun extractSelectionTexts(
        isT9: Boolean,
        index: Int,
        expandedText: String?,
        expandedComment: String?,
        snapshotCandidates: List<String>,
        snapshotComments: List<String>,
    ): CandidateSelectionTexts {
        val selectedCandidate = expandedText
            ?: if (index in snapshotCandidates.indices) snapshotCandidates[index] else null
        val candidatePinyin = if (isT9) {
            expandedComment
                ?: if (index in snapshotComments.indices) snapshotComments[index] else null
        } else {
            null
        }
        return CandidateSelectionTexts(selectedCandidate, candidatePinyin)
    }

    /** 非九键调用引擎 selectCandidateAtRevision 的三个实参。 */
    data class RimeSelectionCall(
        val index: Int,
        val revision: Long,
        val global: Boolean,
    )

    /**
     * 对应 selectCandidateAsync 原代码 4419–4431 行「非九键才选原生候选」的分支。
     *
     * 两条路径的 revision 与 global 不同，不能混用：
     * - 手势修正重定位过（[relocated] 非 null，来自 refinedTapIndex）：用重定位索引，
     *   revision 用本次修正后的 [revision]，global = true（原 4420 行）。
     * - 未重定位：索引优先用插件候选动作记录的引擎索引（[actionEngineIndex] >= 0，原 4423–4424 行）；
     *   否则按候选文本去引擎原始候选列表回查真实下标，找不到或没有选中文本时退回界面索引
     *   （原 4425–4429 行，回查规则在 [resolveRimeCandidateIndex]）。
     *   revision 用快照的 [snapshotEngineRevision]，global 保持默认 false（原 4430 行）。
     *
     * [actionEngineIndex] 传 -1 表示没有可用的动作引擎索引（对应原代码 pendingAction 为空或 engineIndex < 0）。
     */
    fun nonT9SelectionCall(
        index: Int,
        selectedCandidate: String?,
        relocated: Int?,
        actionEngineIndex: Int,
        snapshotEngineRevision: Long,
        revision: Long,
        rawEngineCandidates: List<String>,
    ): RimeSelectionCall {
        if (relocated != null) return RimeSelectionCall(relocated, revision, global = true)
        val targetIndex = if (actionEngineIndex >= 0) {
            actionEngineIndex
        } else {
            resolveRimeCandidateIndex(index, selectedCandidate, rawEngineCandidates)
        }
        return RimeSelectionCall(targetIndex, snapshotEngineRevision, global = false)
    }

    /**
     * 选词的三种落地方式，对应 selectCandidateAsync 原代码 4436–4469 行的完整上屏分支
     * 与 4485–4503 行的其余分支：
     * - [Full]：完整上屏。[Full.fullCommitText] 是未加英文自动空格后缀的完整文本，即原代码的 fullCommitText，
     *   后续学习比较、滑翔记录与自动空格判断都用这一份。
     * - [Partial]：仅九键产生的部分上屏，累积进 service.t9PartialSegments。
     *   [Partial.segmentText] 为 null 对应原代码 selectedCandidate 为空时不加分段、但仍计数并通知 ForceSend 的情况。
     * - [EngineEmptyCommit]：仅非九键引擎没交出上屏文本时产生，原代码只更新界面（service.updateUI()）。
     */
    sealed interface CandidateSelectionOutcome
    data class Full(val fullCommitText: String) : CandidateSelectionOutcome
    data class Partial(val segmentText: String?, val pinyin: String) : CandidateSelectionOutcome
    data object EngineEmptyCommit : CandidateSelectionOutcome

    /**
     * 对应 selectCandidateAsync 原代码 4440–4469 行（完整上屏）与 4485–4503 行（其余分支）的判定。
     *
     * [engineCommittedText] 传引擎 select/commit 返回的 committedText
     * （非九键是 selection?.committedText.orEmpty()，九键没有引擎提交，传空串即可）。
     * [fullyConsumed] 是九键控制器 onT9RightCandidateWillBeSelected 的返回值，非九键恒为 false。
     * [partialTexts] 是 service.t9PartialSegments 当前已有分段的文本列表，保持原顺序。
     *
     * 规则逐条对应原代码：
     * 1. 是否完整上屏：九键看「控制器判定已完整消费且当前有选中候选文本」（原 4440–4441 行），
     *    非九键只看引擎提交文本非空（原 4443 行）。九键不看引擎提交文本，非九键不看控制器判定。
     * 2. 完整上屏的文本：九键用用户点选的候选文本作权威（原 4448–4449 行），
     *    非九键用引擎提交文本（原 4450–4451 行）。
     * 3. 九键且有累积分段时（原 4461–4466 行）：
     *    - 当前候选带注释（candidatePinyin 非空）：分段拼接 + 当前候选文本，不去重（同词会重复出现，这是现网行为）；
     *    - 当前候选无注释（candidatePinyin 为空，例如无拼音注释的 emoji 或分段词本身）：只交分段拼接文本，
     *      不再拼当前候选，避免重复。此分支是现网刻意的特殊规则，保留不改。
     *    非九键或九键无分段时直接用第 2 条得到的文本。
     * 4. 不完整上屏：九键产生 [Partial]（原 4489–4496 行把候选文本与拼音 `candidatePinyin ?: ""` 记入分段；
     *    selectedCandidate 为空时只计数不上屏，故 segmentText 可为 null），非九键产生 [EngineEmptyCommit]。
     */
    fun planOutcome(
        isT9: Boolean,
        selectedCandidate: String?,
        candidatePinyin: String?,
        engineCommittedText: String,
        fullyConsumed: Boolean,
        partialTexts: List<String>,
    ): CandidateSelectionOutcome {
        val isFullCommit = if (isT9) {
            fullyConsumed && selectedCandidate != null
        } else {
            engineCommittedText.isNotEmpty()
        }
        if (!isFullCommit) {
            return if (isT9) {
                Partial(selectedCandidate, candidatePinyin ?: "")
            } else {
                EngineEmptyCommit
            }
        }
        val textToMerge = if (isT9 && selectedCandidate != null) {
            selectedCandidate
        } else if (engineCommittedText.isNotEmpty()) {
            engineCommittedText
        } else {
            // 原代码 4452–4453 行。完整上屏时上面两种已覆盖所有情况（九键必有候选文本、非九键必有引擎文本），
            // 这里照抄原式只为逐字对应，实际不可达。
            selectedCandidate!!
        }
        val fullCommitText = if (isT9 && partialTexts.isNotEmpty()) {
            if (candidatePinyin == null) {
                partialTexts.joinToString("")
            } else {
                partialTexts.joinToString("") + textToMerge
            }
        } else {
            textToMerge
        }
        return Full(fullCommitText)
    }
}
