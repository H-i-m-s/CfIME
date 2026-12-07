package com.kingzcheung.xime.ui.keyboard

sealed interface CandidateBarState {

    data object Idle : CandidateBarState

    data class ChineseCandidates(
        val candidates: List<String> = emptyList(),
        val comments: List<String> = emptyList(),
        val inputText: String = "",
        val preeditText: String = "",
        val hasMore: Boolean = false,
        val associationCandidates: List<String> = emptyList(),
        val highlightIndex: Int = 0,
        /**
         * App 侧的拆字模式开着（候选由拆字索引给出，编码栏里只有部件码、找不到 uU 那样的前缀）。
         * 读音显示的几个判断靠它把「拆字输入」认出来，默认 false 让其它构造点不受影响。
         */
        val radicalLookup: Boolean = false,
    ) : CandidateBarState

    data class AssociationOnly(
        val candidates: List<String> = emptyList(),
        val comments: List<String> = emptyList(),
        val hasMore: Boolean = false,
        val highlightIndex: Int = -1,
        val deletionRecovery: Boolean = false,
    ) : CandidateBarState

    data class EnglishCandidates(
        val candidates: List<String> = emptyList(),
        val comments: List<String> = emptyList(),
        val pendingText: String = "",
    ) : CandidateBarState

    data class ClipboardDisplay(
        val candidates: List<String> = emptyList(),
        val smsVerificationCode: String? = null,
        val image: com.kingzcheung.xime.clipboard.ClipboardImage? = null,
        /** [candidates] 开头这几项是提取出来的链接、长数字，放在前面的短胶囊；0 时只有原文一个胶囊。 */
        val extractedCount: Int = 0,
    ) : CandidateBarState

    data class Calculator(
        val candidates: List<String> = emptyList(),
        val comments: List<String> = emptyList(),
        val expression: String = "",
        val result: String = "",
    ) : CandidateBarState

    companion object {
        fun from(
            candidates: List<String>,
            candidateComments: List<String>,
            inputText: String,
            preeditText: String = "",
            isComposing: Boolean,
            associationCandidates: List<String>,
            isShowingRecentClipboard: Boolean,
            hasNextPage: Boolean,
            isCalculatorActive: Boolean = false,
            smsVerificationCode: String? = null,
            clipboardImage: com.kingzcheung.xime.clipboard.ClipboardImage? = null,
            clipboardExtractedCount: Int = 0,
            highlightIndex: Int = 0,
            hardwareHighlightIndex: Int? = null,
            associationHighlightIndex: Int? = null,
            expandAssociations: Boolean = true,
            radicalLookup: Boolean = false,
            deletionRecovery: Boolean = false,
        ): CandidateBarState {
            val hasCandidates = candidates.isNotEmpty()
            val hasAssociations = associationCandidates.isNotEmpty()
            val hasInput = inputText.isNotEmpty()
            return when {
                isShowingRecentClipboard && (hasCandidates || clipboardImage != null) ->
                    ClipboardDisplay(candidates = candidates, smsVerificationCode = smsVerificationCode, image = clipboardImage,
                        extractedCount = clipboardExtractedCount.coerceIn(0, candidates.size))
                isCalculatorActive && hasCandidates ->
                    Calculator(candidates = candidates, comments = candidateComments)
                // 拆字模式即使没有候选、编码也还空着，也算组字态：进入的那一帧两样都是空的，
                // 掉到 Idle 就变成工具栏那一排图标，候选栏里连个「拆字」标签都没处画。
                isComposing && (hasCandidates || hasInput || radicalLookup) ->
                    ChineseCandidates(
                        candidates = candidates,
                        comments = candidateComments,
                        inputText = inputText,
                        preeditText = preeditText,
                        hasMore = hasCandidates && hasNextPage,
                        associationCandidates = associationCandidates,
                        highlightIndex = hardwareHighlightIndex ?: highlightIndex,
                        radicalLookup = radicalLookup,
                    )
                !isComposing && !hasInput && hasAssociations && !hasCandidates ->
                    AssociationOnly(
                        candidates = associationCandidates,
                        hasMore = !deletionRecovery && expandAssociations && associationCandidates.size > 1,
                        deletionRecovery = deletionRecovery,
                        highlightIndex = hardwareHighlightIndex ?: associationHighlightIndex ?: -1,
                    )
                hasCandidates || hasInput ->
                    ChineseCandidates(
                        candidates = candidates,
                        comments = candidateComments,
                        inputText = inputText,
                        preeditText = preeditText,
                        hasMore = hasCandidates && hasNextPage,
                        highlightIndex = hardwareHighlightIndex ?: highlightIndex,
                        radicalLookup = radicalLookup,
                    )
                else -> Idle
            }
        }
    }
}
