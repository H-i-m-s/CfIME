package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 底排逗号、句号键长按候选解析：未覆盖保持原默认标点条，非空覆盖按用户顺序展示并挑默认选中项，
 * 空列表覆盖等于这一键不再弹气泡。
 */
class BottomPunctuationLongPressTest {
    private val defaultItems = listOf("，", "、", "？", "！")
    private val defaultCenter = listOf("，")

    @Test fun `no override keeps the default punctuation bar unchanged`() {
        val resolved = resolveBottomPunctuationLongPress(
            defaultItems = defaultItems,
            defaultCenterItems = defaultCenter,
            defaultFixedOrder = false,
            savedOverride = null,
        )
        assertEquals(defaultItems, resolved.items)
        assertEquals(defaultCenter, resolved.centerItems)
        assertFalse(resolved.fixedOrder)
    }

    @Test fun `non-empty override keeps saved order and prefers the original anchor`() {
        val resolved = resolveBottomPunctuationLongPress(
            defaultItems = defaultItems,
            defaultCenterItems = defaultCenter,
            defaultFixedOrder = true,
            savedOverride = listOf("！", "，", "？"),
        )
        assertEquals(listOf("！", "，", "？"), resolved.items)
        assertEquals(listOf("，"), resolved.centerItems)
        assertTrue(resolved.fixedOrder)
    }

    @Test fun `non-empty override falls back to the first saved item when anchor is gone`() {
        val resolved = resolveBottomPunctuationLongPress(
            defaultItems = defaultItems,
            defaultCenterItems = defaultCenter,
            defaultFixedOrder = true,
            savedOverride = listOf("！", "？"),
        )
        assertEquals(listOf("！", "？"), resolved.items)
        assertEquals(listOf("！"), resolved.centerItems)
        assertTrue(resolved.fixedOrder)
    }

    @Test fun `empty override removes the bubble`() {
        val resolved = resolveBottomPunctuationLongPress(
            defaultItems = defaultItems,
            defaultCenterItems = defaultCenter,
            defaultFixedOrder = true,
            savedOverride = emptyList(),
        )
        assertEquals(emptyList<String>(), resolved.items)
        assertEquals(emptyList<String>(), resolved.centerItems)
        assertTrue(resolved.fixedOrder)
    }

    @Test fun `zhuyin branch without explicit anchor uses the default list first item as anchor`() {
        val resolved = resolveBottomPunctuationLongPress(
            defaultItems = listOf("「", "」", "『"),
            defaultCenterItems = emptyList(),
            defaultFixedOrder = false,
            savedOverride = listOf("『", "「"),
        )
        assertEquals(listOf("『", "「"), resolved.items)
        assertEquals(listOf("「"), resolved.centerItems)
        assertTrue(resolved.fixedOrder)
    }
}
