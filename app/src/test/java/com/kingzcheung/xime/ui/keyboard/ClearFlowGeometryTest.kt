package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.ClearFlowLayout
import com.kingzcheung.xime.settings.LetterFrameTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ClearFlow 外框的默认尺寸、方键吸附与候选页几何。 */
class ClearFlowGeometryTest {
    private val frame = LetterFrameTemplate.CLEARFLOW_GRID

    @Test fun defaultsKeepTheirLegacyTenByFourBaseline() {
        val defaults = LetterKeyboardDefaults(800)
        assertEquals(10f, defaults.bodyColumns)
        assertEquals(4f, defaults.bodyRows)
        // 现有测试依据：KeyboardDefaultGeometryTest 已验证 LetterKeyboardDefaults(800) 宽 360 时高度 276，
        // 以及 LetterKeyboardDefaults(1493) 在 934 宽时宽 934、偏移 0、高度在 400..420。
        assertEquals(ProtectedKeyboardSize(360, 276, 0), defaultLetterKeyboardSize(360, 360, defaults))
        val tablet = defaultLetterKeyboardSize(934, 934, LetterKeyboardDefaults(1493))
        assertEquals(934, tablet.width)
        assertEquals(0, tablet.offsetX)
        assertTrue(tablet.height in 400..420)
        assertEquals(defaultLetterKeyboardSize(934, 934, LetterKeyboardDefaults(1493)),
            defaultLetterKeyboardSize(934, 934,
                LetterKeyboardDefaults(1493, bodyColumns = 10f, bodyRows = 4f)))
    }

    @Test fun clearFlowDefaultsUseEightColumnsFiveRowsAndKeepKeysNearSquare() {
        val defaults = LetterKeyboardDefaults(1000, bodyColumns = frame.bodyColumns, bodyRows = frame.bodyRowUnits)
        assertEquals(8f, defaults.bodyColumns)
        assertEquals(5f, defaults.bodyRows)
        val size = defaultLetterKeyboardSize(480, 480, defaults)
        assertTrue(size.width in 1..480)
        assertTrue(size.height <= 450)
        val cellWidth = (size.width - 16f) / 8f
        val rowHeight = (size.height - 52f) / 5f
        assertTrue("cell=$cellWidth row=$rowHeight", kotlin.math.abs(cellWidth - rowHeight) <= 6f)
    }

    @Test fun squareSnapUsesTheFrameColumnsAndRowsAndIgnoresSplit() {
        val snap = KeyboardSquareSnap.forCustomLayout(frame, numberRow = false)!!
        assertEquals(8f, snap.columns, 0f)
        assertEquals(5f, snap.rows, 0f)
        assertFalse(snap.split)
        assertFalse(snap.keypad)
        val withNumbers = KeyboardSquareSnap.forCustomLayout(frame, numberRow = true, numberRowFullHeight = false)!!
        assertEquals(5f + numberRowHeightWeight(false), withNumbers.rows, 0f)
        val fullNumbers = KeyboardSquareSnap.forCustomLayout(frame, numberRow = true, numberRowFullHeight = true)!!
        assertEquals(5f + numberRowHeightWeight(true), fullNumbers.rows, 0f)
        assertFalse(KeyboardSquareSnap.forCustomLayout(frame, split = true)!!.split)
        assertNull(KeyboardSquareSnap.forCustomLayout(LetterFrameTemplate.STANDARD_ROWS))
        assertNull(KeyboardSquareSnap.forCustomLayout(LetterFrameTemplate.HONEYCOMB))
    }

    @Test fun railAspectLimitsAcceptTheDefaultEightByFiveShape() {
        val limits = KeyboardAspectLimits.RailLetters
        val bodyHeight = 300f
        val width = 16f + bodyHeight * 8f / 5f
        val height = 60f + bodyHeight
        assertTrue(width >= limits.minWidth(height))
        assertTrue(width <= limits.maxWidth(height))
    }

    @Test fun candidateGeometryUsesTheFrameBodyColumnsForClearFlow() {
        val preset = ClearFlowLayout.preset
        val geometry = candidateQwertyGeometry(preset.typingRows(), false, true, false, customLayout = preset)
        assertEquals(8f, geometry.columns, 0f)
        val standard = candidateQwertyGeometry(listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").map { it.map(Char::toString) },
            false, false, false)
        assertEquals(10f, standard.columns, 0f)
    }
}
