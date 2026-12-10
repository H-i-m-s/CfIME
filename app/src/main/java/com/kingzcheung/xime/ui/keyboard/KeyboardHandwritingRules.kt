package com.kingzcheung.xime.ui.keyboard

/**
 * 键盘手写这一套的判断：谁在接管手写、删除键这一下归谁。都只写在这里一处，
 * 界面上各处按结论分派，不再自己重写一遍条件。
 */

/**
 * 键盘手写此刻能不能接管：开关开着、没在打拼音、布局是字母的、语言是中文或英文。
 * 一开始打拼音（进入组合）这里就为假，攒着的候选也随之清掉。
 */
internal fun keyboardHandwritingAllowed(
    enabled: Boolean,
    composing: Boolean,
    layout: com.kingzcheung.xime.settings.LayoutKind,
    language: com.kingzcheung.xime.settings.InputLanguage,
): Boolean = enabled && !composing &&
    layout == com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC &&
    (language == com.kingzcheung.xime.settings.InputLanguage.CHINESE ||
        language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH)

/**
 * 删除键这一下删谁：候选栏画过笔画就删笔画，候选栏上有手写候选就删手写，都没有才删正文。
 * 点按、按住连删、按住后横滑三种手势都问这一个结论。
 *
 * 「有手写候选」指候选栏上真有东西可提交（[HandwritingCandidateQueue.hasCandidates]，预览也算），
 * 而不是「攒了几笔还没确认」：写字快的时候停顿识别跑不出来，后者恒为零。
 */
internal enum class DeleteKeyTarget { STROKE, HANDWRITING, TEXT }

internal fun deleteKeyTarget(strokeChars: CharSequence, hasHandwritingCandidate: Boolean): DeleteKeyTarget = when {
    strokeChars.isNotEmpty() -> DeleteKeyTarget.STROKE
    hasHandwritingCandidate -> DeleteKeyTarget.HANDWRITING
    else -> DeleteKeyTarget.TEXT
}

/**
 * 手写这一层的删除键：候选栏上有手写候选就由它来吃下这一下，吃掉以后同一次按下不再落到正文
 * （长按连删、横滑连删都算同一次按下），抬手之后下一次按下才恢复。
 *
 * 吃下这一下做两件不同的事，由 [deleteOne] 按队列状态分派：
 * 已定稿的摘掉最后一份；只有预览的那份笔迹还没定下来，整份作废（不确认、不上屏）。
 * 两种情况都算「这一下已经处理过了」，所以摘空/撤空之后都不会顺势去删正文。
 *
 * 和笔画那一层同一个思路（见 [StrokeDeletePress] 的 spent 标记），只是解锁放在抬手：
 * 按住连删每回报一次都会走一遍「按下」，记在按下那一刻的话状态会被自己解开。
 */
internal class HandwritingDelete(
    /** 候选栏上现在还有没有手写候选（含预览）。 */
    private val hasCandidate: () -> Boolean,
    /** 摘掉现在的这一份候选：已定稿的摘一个，只有预览的整份撤掉。 */
    private val deleteOne: () -> Unit,
) {
    private var spent = false

    /** 抬手：下一次按下又能删正文了。 */
    fun release() {
        spent = false
    }

    /** @return true ＝ 这一下已经由手写这一层处理（含着摘空之后的吞掉），不要再落到正文。 */
    fun backspace(): Boolean = when {
        hasCandidate() -> {
            deleteOne()
            if (!hasCandidate()) spent = true
            true
        }
        spent -> true
        else -> false
    }
}
