package com.kingzcheung.xime.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardPanelHeightTest {
    @Test fun hundredPercentIsExactlyTheMainKeyboard() {
        assertEquals(280, panelHeightDp(280, 100, 800))
        assertEquals(280, panelHeightDp(280, 100, 280))
    }

    @Test fun biggerPercentGrowsAndRoundsToWholeDp() {
        assertEquals(322, panelHeightDp(280, 115, 800))
        // 279 × 115% = 320.85，四舍五入 321。
        assertEquals(321, panelHeightDp(279, 115, 800))
        assertEquals(390, panelHeightDp(260, 150, 800))
    }

    @Test fun percentBelowHundredStillGivesTheMainHeight() {
        assertEquals(280, panelHeightDp(280, 90, 800))
        assertEquals(280, panelHeightDp(280, 0, 800))
    }

    @Test fun availableHeightCapsTheResult() {
        assertEquals(300, panelHeightDp(280, 115, 300))
    }

    @Test fun availableHeightBelowTheMainKeepsTheMainHeight() {
        assertEquals(280, panelHeightDp(280, 115, 200))
    }

    @Test fun zeroOrNegativeInputsGiveZero() {
        assertEquals(0, panelHeightDp(0, 115, 800))
        assertEquals(0, panelHeightDp(-10, 115, 800))
        assertEquals(0, panelHeightDp(280, 115, 0))
        assertEquals(0, panelHeightDp(280, 115, -5))
    }

    @Test fun registryKeepsTheAgreedDefaultsAndRanges() {
        assertEquals(14, KeyboardPanel.entries.size)
        assertEquals(115, KeyboardPanel.handwriting.defaultPercent)
        assertEquals(200, KeyboardPanel.handwriting.maxPercent)
        assertEquals(150, KeyboardPanel.emoji.maxPercent)
        for (panel in KeyboardPanel.entries) {
            if (panel != KeyboardPanel.handwriting) assertEquals(100, panel.defaultPercent)
            if (panel != KeyboardPanel.handwriting && panel != KeyboardPanel.emoji) assertEquals(160, panel.maxPercent)
            assertEquals(100, panel.minPercent)
            assertEquals(5, panel.stepPercent)
            assertEquals(panel.minPercent, panel.clampPercent(10))
            assertEquals(panel.maxPercent, panel.clampPercent(1000))
            assertEquals(panel.defaultPercent, panel.clampPercent(panel.defaultPercent))
        }
    }
}
