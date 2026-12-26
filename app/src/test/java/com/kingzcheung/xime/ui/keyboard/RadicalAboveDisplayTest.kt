package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import com.kingzcheung.xime.rime.radicalReadingAbove
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 拆字注音位置「候选行上方」：编码与当前高亮字的读音同时显示，谁也不顶掉谁。
 * 屏幕候选栏（整行/小签/气泡）和实体键盘候选卡共用拼接与取读音的纯函数，这里按纯函数核对。
 */
class RadicalAboveDisplayTest {
    @Test fun codeAndReadingStaySideBySideWhenBothArePresent() {
        assertEquals("baishao  de", composeRadicalAboveText("baishao", "de"))
        // 带辅助码标签的编码也整体保留在读音前面。
        assertEquals("辅 ˉ  de", composeRadicalAboveText("辅 ˉ", "de"))
    }

    @Test fun codeStillShowsWhenReadingIsMissing() {
        assertEquals("baishao", composeRadicalAboveText("baishao", ""))
    }

    @Test fun onlyReadingShowsWhenCodeIsEmpty() {
        assertEquals("de", composeRadicalAboveText("", "de"))
        assertEquals("", composeRadicalAboveText("", ""))
    }

    @Test fun annotatedCodeKeepsSpanStylesWhenReadingIsAppended() {
        val code = AnnotatedString(
            "baishao",
            spanStyles = listOf(AnnotatedString.Range(SpanStyle(color = Color.Red), 0, 3)),
        )
        val merged = code.withRadicalAboveReading("de")
        assertEquals("baishao  de", merged.text)
        assertEquals(code.spanStyles, merged.spanStyles)
        assertEquals("没有读音时原样返回", code, code.withRadicalAboveReading(""))
    }

    @Test fun readingFollowsHighlightedCandidateAndIsEmptyWhenUnknownOrInactive() {
        val table = mapOf("的" to "de", "白" to "bai", "芍" to "shao")
        val lookup: (List<String>) -> List<String> = { texts -> texts.map { table[it].orEmpty() } }
        assertEquals("de", radicalReadingAbove(true, "的", lookup))
        // 高亮换到另一个字，读音跟着换。
        assertEquals("bai", radicalReadingAbove(true, "白", lookup))
        assertEquals("shao", radicalReadingAbove(true, "芍", lookup))
        // 生僻字查不到读音时给空串，调用方据空串照样显示编码。
        assertEquals("", radicalReadingAbove(true, "龘", lookup))
        // 开关/位置没生效或没有高亮候选时为空。
        assertEquals("", radicalReadingAbove(false, "的", lookup))
        assertEquals("", radicalReadingAbove(true, "", lookup))
    }
}
