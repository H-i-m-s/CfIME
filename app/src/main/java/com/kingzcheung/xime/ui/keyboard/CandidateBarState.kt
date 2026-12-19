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
        /**
         * 这些候选来自手写队列（键盘手写、整块手写页），不是引擎候选：渲染、点选、长按、那格键
         * 都和拼音候选走同一条路，只有引擎那边的东西（展开页、释义注释、学习标记）不接。
         */
        val handwriting: Boolean = false,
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
        /**
         * 手写攒着没确认的候选时那一栏：和拼音候选同一个 [ChineseCandidates]，不再另立纯联想态。
         *
         * [writtenText] 只给编码区显示「已经写出的字」，绝不进任何引擎判断；不要写进别处。
         */
        fun fromHandwriting(
            candidates: List<String>,
            comments: List<String>,
            writtenText: String = "",
        ): ChineseCandidates = ChineseCandidates(
            candidates = candidates,
            comments = comments,
            inputText = writtenText,
            preeditText = writtenText,
            highlightIndex = 0,
            handwriting = true,
        )

        /**
         * 栏里正摆着刚到的短信验证码，或刚复制的一串 4–8 位纯数字验证码：它比密码管理器的账号建议更急，
         * 先给它，不必先点「<」收起账号提示再选验证码（12-12 用户反馈）。点「<」收起剪贴板后照旧出账号建议。
         */
        fun verificationCodeFirst(state: CandidateBarState): Boolean {
            val display = state as? ClipboardDisplay ?: return false
            if (display.smsVerificationCode != null) return true
            return display.candidates.take(display.extractedCount + 1)
                .any { com.kingzcheung.xime.clipboard.VerificationCodeExtractor.isCode(it.trim()) }
        }

        /**
         * 候选栏右边出不出 ▾：所有语言、所有打法同一条规矩——打字候选不止一个或后面还有一页，联想（含英文等直接上屏的补全）
         * 不止一个。不许在别处按语言另开关（12-14 英文就是被单独关掉的），LanguageFeatureMatrixTest 按每种语言跑这条。
         */
        fun showsExpand(state: CandidateBarState): Boolean = when (state) {
            is ChineseCandidates -> state.hasMore || state.candidates.size > 1
            is AssociationOnly -> state.hasMore
            else -> false
        }

        /** 只留刚到的短信验证码，别的复制内容都不出；没有验证码就是空栏。 */
        fun smsCodeOnly(display: ClipboardDisplay): CandidateBarState =
            display.smsVerificationCode?.let { ClipboardDisplay(candidates = listOf(it), smsVerificationCode = it) } ?: Idle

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
                        // 不分中文、英文、别的语言：候选不止一个就有 ▾（12-14 他：英文展不开；以前英文补全单独关掉了 ▾）。
                        hasMore = !deletionRecovery && associationCandidates.size > 1,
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

/** 候选栏最左（或「经典」最右）那格取消键按下去到底做什么。 */
internal enum class CandidateCancelAction {
    /** 清掉还没确认的手写候选，输入框正文不动。 */
    CLEAR_HANDWRITING,
    /** 纯联想：只关掉联想词，键盘留着。 */
    CLEAR_ASSOCIATION,
    /** 清编码、清候选。 */
    CLEAR_COMPOSITION,
}

/**
 * 那格键归谁：有手写候选时它清手写（不管设置里「关联想用 ⊗」开没开），
 * 纯联想时它关联想，其余情况清编码。判断只写在这里一处，调用点照它分派。
 * 手写页与键盘手写在这一层是同一件事：手上有没确认的手写就清掉，手写页不在这里退出
 * （退出在相邻的 onBack）。
 */
internal fun candidateCancelAction(
    handwritingShown: Boolean,
    bar: CandidateBarState,
    pendingEnglish: Boolean,
    canClearAssociation: Boolean,
): CandidateCancelAction = when {
    handwritingShown -> CandidateCancelAction.CLEAR_HANDWRITING
    bar is CandidateBarState.AssociationOnly && !pendingEnglish && canClearAssociation ->
        CandidateCancelAction.CLEAR_ASSOCIATION
    else -> CandidateCancelAction.CLEAR_COMPOSITION
}
