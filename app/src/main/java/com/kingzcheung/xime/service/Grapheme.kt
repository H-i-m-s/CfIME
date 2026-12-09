package com.kingzcheung.xime.service

/**
 * 光标前一个「字」从哪儿开始：代理对（😀、𠮷）、带组合符号的字母、ZWJ 拼成的 emoji（👨‍👩‍👧）、
 * 国旗（两个区域字母）都算一个字，退格删掉的是用户看到的那一个。
 *
 * 平台自带的字素切分在手机上（Android 的 ICU）本来就把这些算一个字，桌面 JDK 17 及更早只认代理对和组合符号：
 * 同一份代码在手机上删一整面旗，在单元测试里只删半个。这里在平台给出的边界上再往上收拢这几种组合，
 * 两个平台结果一致。只在光标前一小段上调用（见 [internalBackspaceRange]）。
 */
internal fun graphemeStartBefore(text: CharSequence, end: Int): Int {
    if (end <= 0) return 0
    val prefix = text.subSequence(0, end).toString()
    val breaks = java.text.BreakIterator.getCharacterInstance()
    // 平台给出的边界；认不出时退一个字（不该发生，兜底用）。
    fun platformStart(at: Int): Int {
        if (at <= 0) return 0
        breaks.setText(prefix.substring(0, at))
        val previous = breaks.preceding(at)
        return if (previous == java.text.BreakIterator.DONE) at - 1 else previous
    }
    var start = platformStart(end).coerceIn(0, end)
    while (start > 0) {
        val before = Character.codePointBefore(prefix, start)
        val at = Character.codePointAt(prefix, start)
        val next = when {
            // ZWJ 把前后两个 emoji 连成一串。
            before == ZWJ -> platformStart(start - 1)
            // 国旗是两个区域字母拼起来的：从这一串的开头按两个一组配对，多出来的那个自己算一个字。
            isRegionalIndicator(at) -> {
                var run = start
                var preceding = 0
                while (run > 0) {
                    val previous = Character.codePointBefore(prefix, run)
                    if (!isRegionalIndicator(previous)) break
                    run -= Character.charCount(previous)
                    preceding++
                }
                if (preceding % 2 == 1) start - Character.charCount(before) else start
            }
            // 变体选择符、肤色、键帽合成符都跟着前面那个字。
            isTrailingMark(at) -> start - Character.charCount(before)
            else -> start
        }
        if (next >= start) return start
        start = next.coerceAtLeast(0)
    }
    return start
}

private const val ZWJ = 0x200D

private fun isRegionalIndicator(codePoint: Int): Boolean = codePoint in 0x1F1E6..0x1F1FF

private fun isTrailingMark(codePoint: Int): Boolean =
    codePoint in 0xFE00..0xFE0F || codePoint in 0x1F3FB..0x1F3FF || codePoint == 0x20E3
