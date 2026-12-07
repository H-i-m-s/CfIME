package com.kingzcheung.xime.service

import com.kingzcheung.xime.settings.PhraseLineBreaks

/**
 * 直接上屏的框（登录页的手机号框、数字框、邮箱框：键盘强制数字或英文，按键不经过引擎）里的短语。
 * 群友 suoyine 11-28：这类框打 1 不出设好的手机号短语，把数字键盘左栏改成手机号点了也没反应；普通聊天框都可以。
 * 上游 1.16.8 只留了下面这一类框里「自己填的格」的判定（12-01 的提法），没带上「哪些框给短语」和「框收不收得下」两条，
 * 但这两条是我们这边在用的（直接上屏的框里出数字短语靠它们），所以两条都留下。
 */
internal object DirectFieldPhrases {
    /** 给短语的框：手机号、数字、邮箱/网址。密码框不给；日期、时间框用不上。 */
    private val kinds = setOf(EditorFieldPolicy.Kind.PHONE, EditorFieldPolicy.Kind.NUMBER, EditorFieldPolicy.Kind.ADDRESS)

    fun offersIn(kind: EditorFieldPolicy.Kind): Boolean = kind in kinds

    /** [words] 里这个框收得下的（[literal] 是框的过滤，收不下返回空）：手机号框不给中文、带字母的短语。 */
    fun accepted(words: List<String>, literal: (String) -> String): List<String> =
        words.filter { literal(PhraseLineBreaks.typed(it)).isNotEmpty() }

    /** 多字的键是不是数字键盘左栏、数字行里自己填的一格（是就按填的字上屏，不是就是功能键）。 */
    fun isCellText(key: String, cells: List<String>): Boolean = key.length > 1 && key in cells
}
