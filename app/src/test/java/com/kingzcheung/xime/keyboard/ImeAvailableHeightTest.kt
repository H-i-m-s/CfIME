package com.kingzcheung.xime.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class ImeAvailableHeightTest {
    @Test fun portraitTakesOffStatusBarNavigationAndBottomGap() {
        assertEquals(728, availableImeHeightDp(800, 24, 48, 0, 0))
        assertEquals(708, availableImeHeightDp(800, 24, 48, 20, 0))
    }

    @Test fun floatingDragBarComesOffToo() {
        assertEquals(700, availableImeHeightDp(800, 24, 48, 0, 28))
    }

    @Test fun impossibleScreenStillLeavesOneDp() {
        assertEquals(1, availableImeHeightDp(100, 200, 200, 0, 0))
        assertEquals(1, availableImeHeightDp(0, 0, 0, 0, 0))
    }
}
