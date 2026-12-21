package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyCornerAlignmentTest {
    @Test
    fun unsetCornerAlignKeepsDefaultTopEndAndBottomStart() {
        assertEquals(Alignment.TopEnd, upCornerAlignment(null))
        assertEquals(Alignment.BottomStart, downCornerAlignment(null))
        assertEquals(TextAlign.End, cornerTextAlign(Alignment.TopEnd))
        assertEquals(TextAlign.Start, cornerTextAlign(Alignment.BottomStart))
    }

    @Test
    fun cornerAlignMapsStartCenterEndForUpAndDown() {
        assertEquals(Alignment.TopStart, upCornerAlignment(KeyCustomStyleConfig.CORNER_ALIGN_START))
        assertEquals(Alignment.TopCenter, upCornerAlignment(KeyCustomStyleConfig.CORNER_ALIGN_CENTER))
        assertEquals(Alignment.TopEnd, upCornerAlignment(KeyCustomStyleConfig.CORNER_ALIGN_END))
        assertEquals(Alignment.BottomStart, downCornerAlignment(KeyCustomStyleConfig.CORNER_ALIGN_START))
        assertEquals(Alignment.BottomCenter, downCornerAlignment(KeyCustomStyleConfig.CORNER_ALIGN_CENTER))
        assertEquals(Alignment.BottomEnd, downCornerAlignment(KeyCustomStyleConfig.CORNER_ALIGN_END))
        assertEquals(TextAlign.Start, cornerTextAlign(Alignment.TopStart))
        assertEquals(TextAlign.Center, cornerTextAlign(Alignment.TopCenter))
        assertEquals(TextAlign.End, cornerTextAlign(Alignment.TopEnd))
    }

    @Test
    fun fullwidthCornerPunctuationGetsOpticalShiftOnlyWhenImbalanced() {
        assertTrue(isFullwidthCornerPunctuation('！'))
        assertFalse(isFullwidthCornerPunctuation('q'))
        assertEquals(30f, cornerOpticalHorizontalShiftPx(100f, 10f, 60f, Alignment.End), 0.001f)
        assertEquals(0f, cornerOpticalHorizontalShiftPx(100f, 10f, 60f, Alignment.Start), 0.001f)
        assertEquals(15f, cornerOpticalHorizontalShiftPx(100f, 10f, 60f, Alignment.CenterHorizontally), 0.001f)
        assertEquals(0f, cornerOpticalHorizontalShiftPx(100f, 30f, 70f, Alignment.End), 0.001f)
    }
}
