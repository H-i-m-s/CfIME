package com.kingzcheung.xime.service

import com.kingzcheung.xime.speech.cleanSpeechText
import com.kingzcheung.xime.settings.InputLanguage

private val dictatedPunctuation = Regex(" *(逗号|句号|问号|感叹号|叹号|顿号|冒号|分号|另起一行|换行) *")
/** With model marks kept, a dictated mark replaces the marks the model put right next to it. */
private val dictatedWithMarks = Regex("[，。？！、；：]*\\s*(逗号|句号|问号|感叹号|叹号|顿号|冒号|分号|另起一行|换行)\\s*[，。？！、；：]*")
// “句号这个符号”是在说标点的名字。不要连同模型在它前后加的标点一起吃掉。
private val punctuationNameSuffix = Regex("""\s*(?:[，,]\s*)?(?:这(?:一)?个(?:标点|符号|词)|这两个字|的(?:用法|写法|含义))""")

/** 前文紧跟这些元语言表达时，说明用户在谈论标点/换行本身，不做口令替换。 */
private val metaPrefixPhrases = listOf(
    "那个", "这个", "加个", "加一个", "打个", "打一个", "输个", "写个",
    "少个", "少一个", "缺个", "漏个", "删掉", "删除", "去掉", "改成", "换成",
)
private val metaPrefixSingle = setOf('把')
private val metaSuffixChars = setOf('删', '去', '改', '换', '放', '插', '字', '符', '键')
private val newlineMetaPrefixChars = setOf('动', '制', '软', '硬', '不')

private fun shouldSkipDictatedCommand(text: String, match: MatchResult): Boolean {
    val cmd = match.groupValues[1]
    val cmdStart = match.groups[1]?.range?.first ?: match.range.first
    val cmdEnd = (match.groups[1]?.range?.last ?: match.range.last) + 1
    // 跳过命令前紧挨着的空白和标点，看前文真实字符（防止"把那个，逗号，删掉"绕过判断）。
    var p = cmdStart - 1
    while (p >= 0 && (text[p] == ' ' || text[p] in "，。？！、；：")) p--
    var n = cmdEnd
    while (n < text.length && (text[n] == ' ' || text[n] in "，。？！、；：")) n++
    if (n < text.length && text[n] in metaSuffixChars) return true
    if (p >= 0) {
        if (text[p] in metaPrefixSingle) return true
        val before = text.substring(maxOf(0, p - 2), p + 1)
        if (metaPrefixPhrases.any { before.endsWith(it) }) return true
        if (cmd == "换行" && text[p] in newlineMetaPrefixChars) return true
    }
    return false
}

/**
 * Which of the model's marks 自动加标点 keeps; a dropped kind becomes spacing. Dictated marks always stay.
 * [trailing] = false drops only the model's marks at the very end of the dictation (every result is the whole text so far).
 */
internal data class VoiceMarks(val comma: Boolean = true, val period: Boolean = true, val question: Boolean = true,
    val trailing: Boolean = true) {
    val all get() = comma && period && question
}

private val trailingMarks = Regex("[，。？！、；：,.;:?!\\s]+$")

private val spacing = Regex(" {2,}")

/** Drops the model marks of the kinds turned off; numeric '.', ',' and ':' between digits stay. */
private fun dropMarks(text: String, marks: VoiceMarks): String {
    val kept = dropKinds(text, marks)
    return if (marks.trailing) kept else trailingMarks.replace(kept, "")
}

private fun dropKinds(text: String, marks: VoiceMarks): String {
    if (marks.all) return text
    val out = buildString {
        text.forEachIndexed { i, c ->
            val keep = when (c) {
                '，', '、', '；', '：', ',', ';', ':' -> marks.comma
                '。', '.' -> marks.period
                '？', '！', '?', '!' -> marks.question
                else -> true
            } || c in ".,:" && text.getOrNull(i - 1)?.isDigit() == true && text.getOrNull(i + 1)?.isDigit() == true
            append(if (keep) c else ' ')
        }
    }
    return spacing.replace(out, " ").trim()
}

/**
 * Call once on incoming ASR text, never on already rendered partial text.
 * [keepMarks]: 整句定稿 keeps the model's sentence/clause marks instead of turning them into spaces;
 * [marks] picks which kinds stay (自动加标点 → 逐项); [arabicNumbers]: 数字转阿拉伯数字 (Chinese only).
 */
internal fun normalizeVoiceText(text: String, language: InputLanguage = InputLanguage.CHINESE, keepMarks: Boolean = false,
    marks: VoiceMarks = VoiceMarks(), arabicNumbers: Boolean = false): String {
    val clean = cleanSpeechText(text, keepMarks).let { if (keepMarks) dropMarks(it, marks) else it }
    if (language != InputLanguage.CHINESE) return clean
    val punctuated = (if (keepMarks) dictatedWithMarks else dictatedPunctuation).replace(clean) { match ->
        val name = match.groups[1]!!
        if (punctuationNameSuffix.matchesAt(clean, name.range.last + 1) || shouldSkipDictatedCommand(clean, match)) {
            return@replace match.value
        }
        when (name.value) {
            "逗号" -> "，"
            "句号" -> "。"
            "问号" -> "？"
            "顿号" -> "、"
            "冒号" -> "："
            "分号" -> "；"
            "换行", "另起一行" -> "\n"
            else -> "！"
        }
    }
    return if (arabicNumbers) spokenNumbersToDigits(punctuated) else punctuated
}

/** 汉字、假名、中日文标点和全角符号：挨着它们的空格是停顿留下的，不是词与词之间的空格。 */
internal fun isCjkText(c: Char): Boolean = c in '　'..'ヿ' || c in '㐀'..'䶿' || c in '一'..'鿿' ||
    c in '豈'..'﫿' || c in '＀'..'￯'

/**
 * 「停顿处加空格」关掉时：去掉挨着中文（汉字、假名、全角标点）和换行符的空格；英文等单词之间的空格照留，
 * 「I love you」不会粘成一个词，韩文按词空格也不动。
 */
internal fun withoutCjkSpaces(text: String): String = buildString {
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c != ' ') { append(c); i++; continue }
        var next = i
        while (next < text.length && text[next] == ' ') next++
        val left = lastOrNull()
        val right = text.getOrNull(next)
        if (left != null && right != null && left != '\n' && right != '\n' && !isCjkText(left) && !isCjkText(right)) append(' ')
        i = next
    }
}

/** 先按用户设置接好原文，再让繁体词表识别横跨分段的姓名。 */
internal fun formatVoiceScript(text: String, keepPauseSpaces: Boolean, traditional: ((String) -> String)?): String {
    val spaced = if (keepPauseSpaces) text else withoutCjkSpaces(text)
    return traditional?.invoke(spaced) ?: spaced
}
