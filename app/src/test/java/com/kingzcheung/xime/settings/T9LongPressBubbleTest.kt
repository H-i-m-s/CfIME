package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 九键长按气泡的内容判定与底部行保存规则（不碰 SharedPreferences 的纯逻辑）。 */
class T9LongPressBubbleTest {
    @Test fun `single ascii letter enters pinyin and everything else goes straight through`() {
        assertTrue(T9LongPressBubble.isSingleLetter("a"))
        assertTrue(T9LongPressBubble.isSingleLetter("Z"))
        assertFalse(T9LongPressBubble.isSingleLetter(""))
        assertFalse(T9LongPressBubble.isSingleLetter("ab"))
        assertFalse(T9LongPressBubble.isSingleLetter("中"))
        assertFalse(T9LongPressBubble.isSingleLetter("①"))
        assertFalse(T9LongPressBubble.isSingleLetter("ü"))
        assertFalse(T9LongPressBubble.isSingleLetter("Ａ"))
    }

    @Test fun `normalization trims, uppercases single letters and keeps other content intact`() {
        assertEquals("A", T9LongPressBubble.normalizeItem("  a "))
        assertEquals("Z", T9LongPressBubble.normalizeItem("z"))
        assertEquals("中", T9LongPressBubble.normalizeItem(" 中 "))
        assertEquals("ab", T9LongPressBubble.normalizeItem(" ab "))
        assertEquals("①", T9LongPressBubble.normalizeItem(" ① "))
    }

    @Test fun `bottom items drop blanks and deduplicate after normalization without truncation`() {
        val values = listOf(" a ", "", "  ", "A", "b", "中", " 中 ", "①", "ab") + (1..10).map { "s$it" }
        val cleaned = T9LongPressBubble.cleanBottomItems(values)
        assertEquals(listOf("A", "B", "中", "①", "ab") + (1..10).map { "s$it" }, cleaned)
    }

    @Test fun `extras share normalization but are capped at the fixed limit`() {
        val values = (1..12).map { " $it " } + listOf("1")
        assertEquals(T9LongPressBubble.MAX_EXTRAS, T9LongPressBubble.cleanExtras(values).size)
        assertEquals((1..8).map { "$it" }, T9LongPressBubble.cleanExtras(values))
    }

    @Test fun `resolved bottom row keeps missing override distinct from an explicit empty list`() {
        assertEquals(listOf("A", "B", "C"), T9LongPressBubble.resolvedBottomItems(null, listOf("a", "b", "c")))
        assertEquals(emptyList<String>(), T9LongPressBubble.resolvedBottomItems(emptyList(), listOf("a", "b", "c")))
        assertEquals(listOf("中", "A", "①"),
            T9LongPressBubble.resolvedBottomItems(listOf(" 中 ", "a", "①"), listOf("a", "b", "c")))
    }

    @Test fun `hiding the bottom row keeps the existing override while normal save rewrites it`() {
        assertEquals(null, T9LongPressBubble.bottomItemsForSave(hideBottom = true, existingOverride = null,
            edited = listOf("x")))
        assertEquals(emptyList<String>(), T9LongPressBubble.bottomItemsForSave(hideBottom = true,
            existingOverride = emptyList(), edited = listOf("x")))
        assertEquals(listOf("中", "A"), T9LongPressBubble.bottomItemsForSave(hideBottom = true,
            existingOverride = listOf("中", "A"), edited = listOf("x")))
        assertEquals(listOf("X", "中"), T9LongPressBubble.bottomItemsForSave(hideBottom = false,
            existingOverride = listOf("旧"), edited = listOf(" x ", "中", "x")))
    }
}
