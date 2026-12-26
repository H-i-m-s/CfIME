package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 外框四角锚点键长按气泡的保留键与编辑标题映射：`,` `.` 复用底排逗号、句号键的保留键以共享覆盖，
 * `!` `?` 各有独立保留键，其余文本退回按文本命名的稳定键。
 */
class FrameAnchorBubbleKeyTest {
    @Test fun `comma and period share bottom punctuation bubble keys`() {
        assertEquals(BOTTOM_COMMA_BUBBLE_KEY, frameAnchorBubbleKey(","))
        assertEquals(BOTTOM_PERIOD_BUBBLE_KEY, frameAnchorBubbleKey("."))
        assertEquals(bottomPunctuationTitle("comma"), frameAnchorBubbleTitle(","))
        assertEquals(bottomPunctuationTitle("period"), frameAnchorBubbleTitle("."))
    }

    @Test fun `bang and question use dedicated reserved keys`() {
        assertEquals("anchor.bang", frameAnchorBubbleKey("!"))
        assertEquals("anchor.question", frameAnchorBubbleKey("?"))
        assertEquals("感叹号键", frameAnchorBubbleTitle("!"))
        assertEquals("问号键", frameAnchorBubbleTitle("?"))
    }

    @Test fun `unknown anchor text falls back to stable key by text`() {
        assertEquals("anchor.*", frameAnchorBubbleKey("*"))
        assertEquals("锚点键", frameAnchorBubbleTitle("*"))
    }
}
