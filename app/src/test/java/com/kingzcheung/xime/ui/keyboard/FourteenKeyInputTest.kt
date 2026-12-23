package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.*
import org.junit.Test

class FourteenKeyInputTest {
    @Test fun pairedLettersFollowPrintedOrderAndCaseOnlyWhenEnabled() {
        for (group in listOf("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "zx", "cv", "bn")) {
            assertEquals(group[0].toString() to group[1].toString(), fourteenKeyLetters(group, true))
            assertEquals(group[0].uppercase() to group[1].uppercase(), fourteenKeyLetters(group.uppercase(), true))
            assertNull(fourteenKeyLetters(group, false))
        }
        for (group in listOf(null, "", "l", "m", "space", "12", "?!", "a1", "qw ")) assertNull(fourteenKeyLetters(group, true))
    }

    @Test fun customMergedLayoutsAlsoEnableLetterSwipe() {
        assertTrue(letterSwipeAvailable(fourteenKey = true, customHasMergedGroups = false))
        assertTrue(letterSwipeAvailable(fourteenKey = false, customHasMergedGroups = true))
        assertFalse(letterSwipeAvailable(fourteenKey = false, customHasMergedGroups = false))
    }

    @Test fun distanceBoundsAndStepAreStableForInvalidAndRestoredValues() {
        assertEquals(24f, normalizeLetterSwipeDistance(Float.NaN), 0f)
        assertEquals(24f, normalizeLetterSwipeDistance(Float.POSITIVE_INFINITY), 0f)
        assertEquals(12f, normalizeLetterSwipeDistance(-5f), 0f)
        assertEquals(72f, normalizeLetterSwipeDistance(100f), 0f)
        assertEquals(26f, normalizeLetterSwipeDistance(25f), 0f)
    }

    @Test fun longPressKeyMapRestoresFourteenKeyGroupsAndKeepsStandaloneLetters() {
        val rows = listOf(
            listOf("qw", "er", "ty", "ui", "op"),
            listOf("as", "df", "gh", "jk", "l"),
            listOf("zx", "cv", "bn", "m"),
        )
        val map = longPressOriginalKeyMap(rows)
        for (group in listOf("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "zx", "cv", "bn")) {
            assertEquals(group, map[group])
            assertEquals(group, map[group.take(1)])
            assertEquals(group, map[group.drop(1)])
        }
        assertEquals("l", map["l"])
        assertEquals("m", map["m"])
        assertNull(map["1"])
        // 同一份布局重复算、或重复传入行，映射都不变。
        assertEquals(map, longPressOriginalKeyMap(rows))
        assertEquals(map, longPressOriginalKeyMap(rows + rows))
    }

    @Test fun longPressKeyMapRestoresCustomMergedGroups() {
        val rows = listOf(listOf("we", "rt", "a"), listOf("s", "d"))
        val map = longPressOriginalKeyMap(rows)
        assertEquals("we", map["we"])
        assertEquals("we", map["w"])
        assertEquals("we", map["e"])
        assertEquals("rt", map["rt"])
        assertEquals("rt", map["r"])
        assertEquals("rt", map["t"])
        assertEquals("a", map["a"])
        assertEquals("s", map["s"])
    }

    @Test fun longPressKeyMapIsIdentityForUnsplitGroupsAndQwerty() {
        val customRows = listOf(listOf("we", "rt"), listOf("a", "s", "d"))
        val custom = longPressOriginalKeyMap(customRows)
        assertEquals("we", custom["we"])
        assertEquals("rt", custom["rt"])
        assertEquals("a", custom["a"])

        val qwertyRows = listOf(
            "qwertyuiop".map(Char::toString),
            "asdfghjkl".map(Char::toString),
            "zxcvbnm".map(Char::toString),
        )
        val qwerty = longPressOriginalKeyMap(qwertyRows)
        assertEquals(qwertyRows.flatten().associateWith { it }, qwerty)
    }
}
