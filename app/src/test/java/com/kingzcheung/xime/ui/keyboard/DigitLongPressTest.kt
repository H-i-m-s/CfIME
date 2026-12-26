package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.LongPressBubbleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 数字键 0–9 长按候选解析：三处数字键共用 [DIGIT_BUBBLE_SCOPE]，
 * 未覆盖沿用各位置的默认排布与上标锚点，非空覆盖按用户保存顺序并优先保留原上标锚点，空列表覆盖不再弹气泡。
 */
class DigitLongPressTest {
    private val menu = KeyLongPressCatalog.digitMenu("1", colIndex = 0, colCount = 10)!!

    @Test fun `shared digit scope is a fixed layout scope and keys are reserved`() {
        assertEquals(LongPressBubbleScope.Layout("shared_digits", false), DIGIT_BUBBLE_SCOPE)
        assertEquals("digit.1", digitBubbleKey("1"))
        assertEquals("digit.0", digitBubbleKey("0"))
        assertTrue(menu.items.isNotEmpty())
    }

    @Test fun `no override keeps the per-position default digit menu`() {
        val resolved = resolveDigitLongPress(menu, savedOverride = null)
        assertEquals(menu.items, resolved.items)
        assertEquals(listOf("¹"), resolved.centerItems)
        assertTrue(resolved.fixedOrder)
    }

    @Test fun `non-empty override keeps saved order and prefers the superscript anchor`() {
        val resolved = resolveDigitLongPress(menu, savedOverride = listOf("⅓", "¹", "½"))
        assertEquals(listOf("⅓", "¹", "½"), resolved.items)
        assertEquals(listOf("¹"), resolved.centerItems)
        assertTrue(resolved.fixedOrder)
    }

    @Test fun `non-empty override without the anchor falls back to the first saved item`() {
        val resolved = resolveDigitLongPress(menu, savedOverride = listOf("½", "⅓"))
        assertEquals(listOf("½", "⅓"), resolved.items)
        assertEquals(listOf("½"), resolved.centerItems)
        assertTrue(resolved.fixedOrder)
    }

    @Test fun `empty override clears digit long press candidates`() {
        val resolved = resolveDigitLongPress(menu, savedOverride = emptyList())
        assertEquals(emptyList<String>(), resolved.items)
        assertEquals(emptyList<String>(), resolved.centerItems)
        assertTrue(resolved.fixedOrder)
    }

    @Test fun `missing default menu without override has no candidates`() {
        val resolved = resolveDigitLongPress(null, savedOverride = null)
        assertNull(resolved.items)
        assertEquals(emptyList<String>(), resolved.centerItems)
    }
}
