package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.T9InputController.SyllableOption
import com.kingzcheung.xime.rime.hasExactT9Letters
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputMode
import com.kingzcheung.xime.settings.InputProfile
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.LayoutKind

/** Display focus is tied to candidate identities, never a persistent engine selection. */
data class CandidateFocus(
    val index: Int,
    private val revision: Long,
    private val input: String,
    private val words: List<String>,
    private val comments: List<String>,
    private val actions: List<CandidateAction>,
    private val composing: Boolean,
) {
    internal fun matches(state: CandidateState): Boolean = composing == state.isComposing &&
        !state.isShowingRecentClipboard && revision == state.engineRevision && input == state.inputText &&
        words == state.t9NavigationWords && comments == state.candidateComments && actions == state.candidateActions

    companion object {
        internal fun at(index: Int, state: CandidateState) = CandidateFocus(index, state.engineRevision,
            state.inputText, state.t9NavigationWords, state.candidateComments, state.candidateActions, state.isComposing)
    }
}

/**
 * 「下一项」管得着的键盘：九键拼音、双拼，和笔画键盘（11-18 贡献者：笔画的 0 键也做成九键那样的下一项）。
 * 笔画的编码不是拼音，编码显示、左栏音节只按九键换（见 [shownPreedit]、[highlightedT9Syllable]）。
 */
fun CandidateState.usesT9CandidateNavigation(profile: InputProfile): Boolean =
    profile.language == InputLanguage.CHINESE && profile.mode == InputMode.KEYBOARD &&
        ((profile.layout.kind == LayoutKind.T9 &&
            (profile.scheme == InputScheme.PINYIN || profile.scheme == InputScheme.DOUBLE_PINYIN)) ||
            (profile.layout.kind == LayoutKind.STROKE_KEYPAD && profile.scheme == InputScheme.STROKE)) &&
        ((isComposing && inputText.isNotEmpty()) ||
            (!isComposing && inputText.isEmpty() && candidates.isEmpty() && associationCandidates.isNotEmpty() &&
                !isDeletionRecovery && !isDigitPhraseList)) &&
        pendingEnglishText.isEmpty() && !isShowingRecentClipboard

internal val CandidateState.t9NavigationWords get() = if (isComposing) candidates else associationCandidates
internal val CandidateState.focusedT9AssociationIndex: Int? get() = candidateFocus
    ?.takeIf { !isComposing && it.index in associationCandidates.indices && it.matches(this) }?.index

/** Missing/changed candidates reset to the first item, including after partial commit or editing. */
val CandidateState.highlightedCandidateIndex: Int get() = candidateFocus
    ?.takeIf { it.index in t9NavigationWords.indices && it.matches(this) }?.index ?: 0

internal fun CandidateState.advanceT9Candidate(profile: InputProfile): CandidateState =
    moveT9Candidate(profile, 1)

internal fun CandidateState.retreatT9Candidate(profile: InputProfile): CandidateState =
    moveT9Candidate(profile, -1)

/** 到首个、末个就停住，不绕到另一头（用户 10-31：左滑不能切到队尾）。 */
private fun CandidateState.moveT9Candidate(profile: InputProfile, direction: Int): CandidateState {
    val words = t9NavigationWords
    if (!usesT9CandidateNavigation(profile) || words.isEmpty()) return this
    // 筛过之后栏里的位序和引擎位序不再对应：此时按数字键、左右滑是在一份用户看不见的列表里跳，
    // 跳到的字和栏里看到的下一个不是同一个。候选或联想只要有一个在筛，这一下就不动。
    if (strokeFiltering()) return this
    val index = if (!isComposing && focusedT9AssociationIndex == null) {
        if (direction > 0) 0 else return this
    } else (highlightedCandidateIndex + direction).coerceIn(0, words.lastIndex)
    if (isComposing && index == highlightedCandidateIndex) return this
    if (!isComposing && index == focusedT9AssociationIndex) return this
    return copy(candidateFocus = CandidateFocus.at(index, this))
}

/** 候选或联想有一个正在按笔画筛（结论对得上这一版），见 [CandidateStrokePick]。 */
private fun CandidateState.strokeFiltering(): Boolean =
    CandidateStrokePick.engineIndexOfFirst(this) != null ||
        CandidateStrokePick.associationIndexOfFirst(this) != null

/**
 * 空格提交哪一项：九键默认是「下一项」高亮的那一项，其余是引擎第 0 个。
 * 收起态候选栏按笔画筛过时，两项规矩都先让给笔画：九键也提交栏里显示的第一个，而不是高亮那一位。
 * 强偏好晋升的表情已在第 1 位时，空格直接提交索引 0，九键的「下一项」高亮让位给它。
 * 结论由键盘层写进 [CandidateStrokePick]；它带着候选版本，候选换过就退回原来的规矩，不拿旧索引去提交错字。
 */
internal fun CandidateState.spaceCandidateIndex(profile: InputProfile): Int {
    CandidateStrokePick.engineIndexOfFirst(this)?.let { return it }
    if (isComposing && candidates.firstOrNull()?.let(::isPromotableBarEmojiText) == true) return 0
    return if (usesT9CandidateNavigation(profile)) highlightedCandidateIndex else 0
}

/** 候选栏首位是严格意义上的一整个表情（全部码位都属于表情序列，且至少有一个彩色表情码位）时，
 * 空格上屏它而不是九键高亮项；与 C++ emoji_limit.h 的 IsEmoji 判定一致，混排文字（如「好😄」）不算。 */
internal fun isPromotableBarEmojiText(text: String): Boolean {
    if (text.isEmpty()) return false
    var i = 0
    var pictographic = false
    while (i < text.length) {
        val cp = text.codePointAt(i)
        if (isPictographic(cp)) pictographic = true
        if (!isEmojiPart(cp)) return false
        i += Character.charCount(cp)
    }
    return pictographic
}

/** 与 C++ emoji_limit.h 的 Pictographic 一致。 */
private fun isPictographic(cp: Int): Boolean =
    cp in 0x1F000..0x1FAFF || cp == 0xFE0F || cp == 0x20E3 || isBmpEmojiPresentation(cp)

/** 与 C++ emoji_limit.h 的 EmojiPart 一致：表情序列允许的连接符、变体选择符、标签与构成符号。 */
private fun isEmojiPart(cp: Int): Boolean =
    isPictographic(cp) || cp == 0x200D || cp == 0xFE0E || cp in 0xE0020..0xE007F ||
        cp in 0x2000..0x2BFF || cp == 0x3030 || cp == 0x303D || cp == 0x3297 || cp == 0x3299 ||
        cp == 0x00A9 || cp == 0x00AE || cp in '0'.code..'9'.code || cp == '#'.code || cp == '*'.code

/** 与 C++ emoji_limit.h 的 BmpEmojiPresentation 同一组 BMP 彩色 emoji 码位；不含 ★、句号、顿号等文字符号。 */
private fun isBmpEmojiPresentation(cp: Int): Boolean = when (cp) {
    0x231A, 0x231B, 0x23F0, 0x23F3, 0x25FD, 0x25FE, 0x2614, 0x2615,
    0x267F, 0x2693, 0x26A1, 0x26AA, 0x26AB, 0x26BD, 0x26BE, 0x26C4,
    0x26C5, 0x26CE, 0x26D4, 0x26EA, 0x26F2, 0x26F3, 0x26F5, 0x26FA,
    0x26FD, 0x2705, 0x270A, 0x270B, 0x2728, 0x274C, 0x274E, 0x2753,
    0x2754, 0x2755, 0x2757, 0x2795, 0x2796, 0x2797, 0x27B0, 0x27BF,
    0x2B1B, 0x2B1C, 0x2B50, 0x2B55 -> true
    else -> cp in 0x23E9..0x23EC || cp in 0x2648..0x2653
}

/** 开语音、手写前要先上屏的高亮候选：只有「下一项」把高亮移开首选时才有，和空格上屏同一个；否则 null（照旧按首选）。
 * 首位是晋升表情时空格提交的就是索引 0，这里自然返回 null。 */
internal fun CandidateState.modeChangeCandidateIndex(profile: InputProfile): Int? =
    if (isComposing) spaceCandidateIndex(profile).takeIf { it > 0 } else null

/** 高亮候选自己的读音：九键候选注释就是拼音；没有注释的英文候选用它本身。 */
internal fun CandidateState.highlightedT9Reading(): String? {
    if (!isComposing) return null
    val index = highlightedCandidateIndex
    candidateComments.getOrNull(index)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    return candidates.getOrNull(index)?.takeIf { text -> text.isNotEmpty() && text.all { it in 'a'..'z' || it in 'A'..'Z' } }
        ?.lowercase()
}

/**
 * 屏上显示的编码，空格、回车和符号上屏都以它为准（用户 10-27：屏上任何地方都不能和高亮候选不一致）。
 * 「下一项」换了高亮时，换成高亮候选的拼音；没换高亮就是引擎给的 [CandidateState.preeditText]。
 */
fun CandidateState.shownPreedit(profile: InputProfile): String {
    if (profile.layout.kind != LayoutKind.T9 ||
        !usesT9CandidateNavigation(profile) || !isComposing || highlightedCandidateIndex == 0) return preeditText
    return t9PreeditWithReading(preeditText, highlightedT9Reading() ?: return preeditText) ?: preeditText
}

/** 回车、符号可能紧跟最后一次拂动，显示帧还少一个字母。显式切换高亮时仍尊重选中的读音。 */
internal fun CandidateState.rawCommitPreedit(profile: InputProfile, input: String): String =
    if (highlightedCandidateIndex == 0 && profile.hasExactT9Letters(input, preeditText)) input
    else shownPreedit(profile)

/** 左栏应标出的音节：「下一项」换了高亮时是高亮候选的第一个音节，否则 null（左栏照旧）。 */
fun CandidateState.highlightedT9Syllable(profile: InputProfile): String? {
    if (profile.layout.kind != LayoutKind.T9 ||
        !usesT9CandidateNavigation(profile) || !isComposing || highlightedCandidateIndex == 0) return null
    return highlightedT9Reading()?.split(' ', '\'')?.firstOrNull { it.isNotEmpty() }?.lowercase()
}

/** 同名读音可能吃掉不同数量的键。只有后续音节与剩余按键唯一对上时，才能确定是哪一项。 */
internal fun CandidateState.highlightedT9Option(
    profile: InputProfile, options: List<SyllableOption>, digits: String?,
): SyllableOption? {
    val first = highlightedT9Syllable(profile) ?: return null
    // 上游 1.16.8 的 SyllableOption.matches：读音相等，或打过的是它的别名（见 T9InputController）。
    val matches = options.filter { it.matches(first) }
    if (matches.size <= 1) return matches.firstOrNull()
    if (profile.scheme != InputScheme.PINYIN || digits.isNullOrEmpty() || digits.any { it !in '2'..'9' } ||
        candidateActions.getOrNull(highlightedCandidateIndex)?.isPluginCandidate == true) return null
    val reading = highlightedT9Reading()?.lowercase() ?: return null
    val rest = reading.drop(first.length).filterNot { it == ' ' || it == '\'' }
    if (rest.isEmpty()) return null
    val suffix = rest.map { T9_DIGIT[it] ?: return null }.joinToString("")
    val match = matches.singleOrNull { digits.startsWith(suffix, it.digitLength) }
    return match?.takeIf { it.digitLength + suffix.length == digits.length }
}

private val T9_DIGIT = mapOf('a' to '2', 'b' to '2', 'c' to '2', 'd' to '3', 'e' to '3', 'f' to '3',
    'g' to '4', 'h' to '4', 'i' to '4', 'j' to '5', 'k' to '5', 'l' to '5', 'm' to '6', 'n' to '6', 'o' to '6',
    'p' to '7', 'q' to '7', 'r' to '7', 's' to '7', 't' to '8', 'u' to '8', 'v' to '8', 'ü' to '8',
    'w' to '9', 'x' to '9', 'y' to '9', 'z' to '9')

/**
 * 把 [preedit] 里候选用掉的那段换成它的读音 [reading]，前面已选的汉字和后面没用掉的编码不动。
 * 读音的按键和编码开头相同（同键不同音，如 pen/ren）就按字母数替换；简拼等对不上时按音节数替换。
 */
internal fun t9PreeditWithReading(preedit: String, reading: String): String? {
    val start = preedit.indexOfFirst { it.lowercaseChar() in T9_DIGIT }
    if (start < 0) return null
    val prefix = preedit.substring(0, start)
    val code = preedit.substring(start)
    val syllables = reading.lowercase().split(' ', '\'').filter { it.isNotEmpty() }
    if (syllables.isEmpty()) return null
    val readingDigits = syllables.joinToString("").map { T9_DIGIT[it] ?: return null }.joinToString("")
    val codeDigits = code.filter { it.lowercaseChar() in T9_DIGIT }.map { T9_DIGIT.getValue(it.lowercaseChar()) }.joinToString("")
    val rest = if (codeDigits.startsWith(readingDigits)) {
        // 跳过读音用掉的字母，保留其余编码原来的分隔。
        var letters = readingDigits.length
        code.dropWhile { c -> if (letters == 0) false else { if (c.lowercaseChar() in T9_DIGIT) letters--; true } }
    } else {
        // 简拼按音节替换，但保留每一处分词的来源，包括末尾刚按下的分词。
        val segments = Regex("[^' ]+").findAll(code).take(syllables.size).toList()
        if (syllables.size > segments.size) return null
        code.substring(segments.last().range.last + 1)
    }
    val breaks = code.filter { it == '\'' || it == ' ' }
    return buildString {
        append(prefix)
        syllables.forEachIndexed { i, syllable ->
            if (i > 0) append(breaks.getOrNull(i - 1) ?: ' ')
            append(syllable)
        }
        if (rest.isNotEmpty() && rest.first() != ' ' && rest.first() != '\'') append(' ')
        append(rest)
    }
}
