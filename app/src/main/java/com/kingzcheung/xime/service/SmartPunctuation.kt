package com.kingzcheung.xime.service

import android.content.Context
import android.text.SpannableStringBuilder
import android.view.inputmethod.InputConnection
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 智能标点（默认关）：中文键盘上，光标前一个字是数字或英文字母时，打的标点转成半角；
 * 紧接着以汉字开头的内容上屏时，再把那个标点改回全角（打完 iPhone 点逗号得 iPhone,，接着打「好」得 iPhone，好）。
 * 打中文时标点形态不变：字已经上屏后，前面那个字是汉字，标点照旧全角。
 *
 * 数字后面的「。」「，」「、」另有 [DigitSeparatorGuess] 管（小数点、千分位，同一个键再点、退格撤销），
 * 那三个键光标前是数字时先归它，这两个功能不会对同一个标点各处理一遍（见 ImeTextCommit.literalSubmission）。
 */
internal object SmartPunctuation {
    const val PREF_KEY = "smart_punctuation"
    const val DEFAULT_ENABLED = false

    /** 刚转成半角的一个符号与它原来的样子；下一次上屏以汉字开头时就改回去。 */
    data class PendingRevert(val half: String, val full: String)

    /** 默认关：这项功能本仓库新加，默认开等于所有人一装上标点形态就变了，由用户自己打开。 */
    fun isEnabled(context: Context): Boolean =
        SettingsPreferences.getPrefsPublic(context).getBoolean(PREF_KEY, DEFAULT_ENABLED)

    fun setEnabled(context: Context, enabled: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit().putBoolean(PREF_KEY, enabled).apply()
    }

    /** 上屏内容是否以汉字开头（用于决定是否把前一个智能半角标点改回全角）。 */
    fun startsWithHan(text: CharSequence?): Boolean {
        if (text.isNullOrEmpty()) return false
        return Character.UnicodeScript.of(Character.codePointAt(text, 0)) == Character.UnicodeScript.HAN
    }

    /** 光标前一个字是否为数字（半角/全角）或英文字母（半角/全角）。 */
    fun isDigitOrEnglish(c: Char?): Boolean = c != null && (c in '0'..'9' || c in '０'..'９' ||
        c in 'A'..'Z' || c in 'a'..'z' || c in 'Ａ'..'Ｚ' || c in 'ａ'..'ｚ')

    /** 把常见的中文/全角标点转成对应的半角符号；别的字原样留着。 */
    fun toHalfWidth(text: String): String {
        if (text.isEmpty()) return text
        if (text == "……") return "..."
        if (text == "——") return "--"
        val out = StringBuilder(text.length)
        for (c in text) {
            when (c) {
                '。', '｡', '·', '・' -> out.append('.')
                '，' -> out.append(',')
                '、', '､' -> out.append('\\')
                '？' -> out.append('?')
                '！' -> out.append('!')
                '：' -> out.append(':')
                '；' -> out.append(';')
                '“', '”', '「', '」', '『', '』', '｢', '｣' -> out.append('"')
                '‘', '’' -> out.append('\'')
                '（' -> out.append('(')
                '）' -> out.append(')')
                '【', '〔' -> out.append('[')
                '】', '〕' -> out.append(']')
                '《', '〈' -> out.append('<')
                '》', '〉' -> out.append('>')
                '～' -> out.append('~')
                '￥' -> out.append('$')
                '—', '－' -> out.append('-')
                '…' -> out.append("...")
                in '！'..'～' -> out.append((c.code - 0xFEE0).toChar())
                else -> out.append(c)
            }
        }
        return out.toString()
    }
}

/**
 * 上屏 [delivered] 之前把 [pending] 那个半角标点改回全角，两段文字在同一个批次里写给编辑框。
 * 删之前先核对光标前确实是它：光标挪过、应用改过文字就不动，返回 false 由调用方照常上屏 [delivered]。
 *
 * 用「删掉前一个字再上屏」而不是组合区改写：Android 的 InputConnection 在支持的系统版本上都没有「替换光标前一段文字」
 * 的接口，能做替换的只有先 setComposingRegion 再写组合文本，而网页编辑器把组合文本当输入法未完成的输入，
 * 会留着组合标记、触发它自己的自动改正，收尾还得再补一次结束组合。删和写的两步放在一个批次里，
 * 对编辑框是一次编辑，本仓库改光标前的字（[DigitSeparatorGuess]、成对符号的空对删除）也都是这么做的。
 */
internal fun InputConnection.commitRevertingSmartPunctuation(
    pending: SmartPunctuation.PendingRevert,
    delivered: CharSequence,
): Boolean {
    val before = runCatching { getTextBeforeCursor(pending.half.length, 0)?.toString() }.getOrNull()
    if (before != pending.half) return false
    beginBatchEdit()
    try {
        if (!deleteSurroundingText(pending.half.length, 0)) return false
        // 拼接而不是相加：这段文本带着语言标记，用字符串相加会把标记丢掉。
        val text = SpannableStringBuilder().append(pending.full).append(delivered)
        return commitText(text, 1)
    } finally {
        endBatchEdit()
    }
}
