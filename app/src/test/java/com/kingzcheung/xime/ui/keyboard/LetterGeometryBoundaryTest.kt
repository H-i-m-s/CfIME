package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.geometry.Rect
import com.kingzcheung.xime.tapmodel.TAP_FIELD_BOUNDARY_POSITION_BASE
import com.kingzcheung.xime.tapmodel.tapFieldPositions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 非字母划界键登记：位置号在独立高位段、与上报顺序无关，字母号不变，不进字母位置表，
 * 也不污染邻键表与滑行键位（snapshot）。几何的外接框与标签跟着划界键走。
 */
class LetterGeometryBoundaryTest {

    private val positions = tapFieldPositions(listOf(listOf("a", "b"), listOf("c", "d")))

    private fun lettersOnly(): LetterGeometry {
        val geometry = LetterGeometry(publish = {}, tapPositions = positions)
        var x = 0f
        for (letter in listOf("a", "b", "c", "d")) {
            geometry.place(letter, Rect(x, 0f, x + 100f, 100f), letter)
            x += 100f
        }
        return geometry
    }

    @Test
    fun boundaryKeysTakeHighPositionsIndependentOfReportOrder() {
        val first = lettersOnly()
        first.placeBoundary("b-slot", Rect(0f, 100f, 80f, 200f), "B")
        first.placeBoundary("a-slot", Rect(200f, 100f, 320f, 200f), "A")
        val second = lettersOnly()
        second.placeBoundary("a-slot", Rect(200f, 100f, 320f, 200f), "A")
        second.placeBoundary("b-slot", Rect(0f, 100f, 80f, 200f), "B")

        fun boundaryPositions(geometry: LetterGeometry): Map<String, Int> =
            geometry.tapFieldKeys().filter { it.boundary }.associate { it.label to it.position }

        // 按 slotKey 字典序编号（a-slot 在前），与 placeBoundary 的调用先后无关。
        val expected = mapOf(
            "A" to TAP_FIELD_BOUNDARY_POSITION_BASE,
            "B" to TAP_FIELD_BOUNDARY_POSITION_BASE + 1,
        )
        assertEquals(expected, boundaryPositions(first))
        assertEquals(boundaryPositions(first), boundaryPositions(second))

        val keys = first.tapFieldKeys()
        assertEquals(6, keys.size)
        assertEquals(setOf(0, 1, 2, 3), keys.filter { !it.boundary }.map { it.position }.toSet())
        val boundary = keys.filter { it.boundary }
        assertEquals(2, boundary.size)
        assertTrue(boundary.all { it.position >= TAP_FIELD_BOUNDARY_POSITION_BASE })
        assertEquals(2, boundary.map { it.position }.toSet().size)
        assertTrue(boundary.all { it.letter == '\u0000' && it.send.isEmpty() })
        assertEquals(120f, boundary.first { it.label == "A" }.rect.width, 0f)
        assertEquals(80f, boundary.first { it.label == "B" }.rect.width, 0f)

        // 删除键报上来的字母换回位置时只认真字母，划界键不混进去。
        assertFalse(first.letterPositions().containsKey('\u0000'))
        assertEquals(setOf('a', 'b', 'c', 'd'), first.letterPositions().keys)
        assertEquals(positions, first.letterPositions())
        // 滑行键位（snapshot）仍只有字母键。
        assertEquals(setOf('a', 'b', 'c', 'd'), first.snapshot().keys)
    }

    @Test
    fun revisionMovesOnlyWhenBoundaryRectChanges() {
        val geometry = lettersOnly()
        val start = geometry.tapFieldRevision
        geometry.placeBoundary("space", Rect(0f, 100f, 200f, 200f), "空格")
        val first = geometry.tapFieldRevision
        assertEquals(start + 1, first)
        // 同一矩形重复上报：不动版本号。
        geometry.placeBoundary("space", Rect(0f, 100f, 200f, 200f), "空格")
        assertEquals(first, geometry.tapFieldRevision)
        // 矩形真的变了才加一。
        geometry.placeBoundary("space", Rect(0f, 110f, 200f, 200f), "空格")
        assertEquals(first + 1, geometry.tapFieldRevision)

        // 不可量的矩形全部忽略：宽高非正、坐标或宽高非有限，都不进表也不动版本号。
        val beforeInvalid = geometry.tapFieldRevision
        geometry.placeBoundary("zero-width", Rect(10f, 10f, 10f, 60f))
        geometry.placeBoundary("zero-height", Rect(10f, 10f, 60f, 10f))
        geometry.placeBoundary("nan", Rect(Float.NaN, 0f, 100f, 100f))
        geometry.placeBoundary("infinite", Rect(0f, 0f, Float.POSITIVE_INFINITY, 100f))
        assertEquals(beforeInvalid, geometry.tapFieldRevision)
        assertEquals(1, geometry.tapFieldKeys().count { it.boundary })
    }

    @Test
    fun geometryCoversBoundaryRectsAndCarriesLabels() {
        val geometry = lettersOnly()
        // 划界矩形在字母行下方，宽 400 像素（密度 2 时 200 dp 宽）。
        geometry.placeBoundary("space", Rect(0f, 100f, 400f, 200f), "空格")
        val keys = geometry.tapFieldKeys()
        val boundaryPosition = TAP_FIELD_BOUNDARY_POSITION_BASE
        val rects = tapFieldRectsOf(keys, pixelsPerDp = 2f)
        assertEquals(200f, rects.getValue(boundaryPosition).width, 0f)
        assertEquals(50f, rects.getValue(boundaryPosition).height, 0f)

        val field = requireNotNull(tapFieldGeometryOf(keys, pixelsPerDp = 2f, layoutVersion = 9))
        assertEquals(0f, field.left, 0f)
        assertEquals(0f, field.top, 0f)
        assertEquals(200f, field.right, 0f)
        // 外接框包含划界键：字母键只到 50 dp，加上下方划界键到 100 dp。
        assertEquals(100f, field.bottom, 0f)
        assertTrue(field.rects.containsKey(boundaryPosition))
        assertEquals("空格", field.labels[boundaryPosition])
        // 字母键仍是 0..3。
        assertEquals(setOf(0, 1, 2, 3), field.rects.keys.filter { it < TAP_FIELD_BOUNDARY_POSITION_BASE }.toSet())
    }

    @Test
    fun boundaryKeysAreNeverALetterCalibrationTarget() {
        val geometry = lettersOnly()
        geometry.placeBoundary("space", Rect(0f, 100f, 400f, 200f), "空格")
        val keys = geometry.tapFieldKeys()
        val calibration = LetterTapCalibration(
            letter = '\u0000',
            uppercase = false,
            geometry = { keys },
            pixelsPerDp = 1f,
            ctrlHeld = { false },
            tap = {},
            deliver = {},
        )
        assertNull(calibration.press(0.5f, 0.5f))
    }
}
