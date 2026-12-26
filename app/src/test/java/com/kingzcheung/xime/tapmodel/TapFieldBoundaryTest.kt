package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 非字母「划界键」：只进几何与最近键竞争，不改判、不记样本、不进设置页圆点表，
 * 也不参与场的逆距离加权与满色标尺。位置号从 [TAP_FIELD_BOUNDARY_POSITION_BASE] 起，字母号不变。
 */
class TapFieldBoundaryTest {

    private val boundaryBase = TAP_FIELD_BOUNDARY_POSITION_BASE

    /**
     * 两颗字母键在上一排、一块宽划界矩形在它们下面：按在 b 左下角、场把落点往左推 20 dp 后，
     * 没有划界键时该改判给 a（位置 0）；加入划界键后它赢得「离谁近」的竞争，但永不能被当作改判目标，
     * 所以返回 null（原按键字母照旧送出）。
     */
    @Test
    fun boundaryKeyCompetesButIsNeverReturnedAsTarget() {
        val letters = linkedMapOf(
            0 to LetterKeyRect(0f, 0f, 100f, 100f),
            1 to LetterKeyRect(100f, 0f, 100f, 100f),
        )
        val boundaryRect = LetterKeyRect(0f, 100f, 300f, 100f)
        val withBoundary = LinkedHashMap(letters).apply { put(boundaryBase, boundaryRect) }
        val signature = tapFieldGeometrySignature(withBoundary)
        val field = rasterizeTapField(
            layoutVersion = 7,
            geometrySignature = signature,
            // 均匀横向场：所有字母键同偏移 +0.2 个键宽 = +20 dp（场里每格都是 20）。
            keys = letters.map { (position, rect) ->
                TapFieldKey(
                    position = position,
                    centerX = rect.centerX,
                    centerY = rect.centerY,
                    width = rect.width,
                    height = rect.height,
                    offsetX = 0.2f,
                    offsetY = 0f,
                )
            },
            left = 0f,
            top = 0f,
            right = 300f,
            bottom = 200f,
            spacing = 4f,
            power = 3f,
        )
        // 按在 b 左下角：落点 (101, 99)，减掉修正量 20 得 (81, 99)。
        // 对照：没有划界键时，离 a 中心 (50, 50) 归一化距离 0.5798、离 b 中心 (150, 50) 0.8463，
        // 领先 0.2665 > 0.1，改判给 a。
        assertEquals(
            0,
            correctTapByField(1, 0.01f, 0.99f, letters, field, 7, signature, 0.3f, 0.1f, true),
        )
        // 加入下方划界矩形（中心 (150, 150)，宽 300 高 100）：离它只有 0.5595，比 a 的 0.5798 近，
        // 它赢得竞争；但划界键不能被改判到，返回 null。
        assertNull(
            correctTapByField(1, 0.01f, 0.99f, withBoundary, field, 7, signature, 0.3f, 0.1f, true),
        )
    }

    /**
     * 七个字母一排、左右各压一颗宽划界键：没有划界键时两端字母的判定区被外框外的空白撑开，
     * 圆点明显外偏（±0.5 个键宽）；加入划界键后两端区域就是自己的键格，圆点回到正中，
     * 且返回表不含划界位置号。
     */
    @Test
    fun boundaryKeysStopEdgeLettersFromStretchingOutward() {
        val letters = LinkedHashMap<Int, LetterKeyRect>()
        for (i in 0 until 7) {
            letters[i] = LetterKeyRect(100f + i * 100f, 0f, 100f, 100f)
        }
        val withBoundary = LinkedHashMap(letters).apply {
            put(boundaryBase, LetterKeyRect(0f, 0f, 100f, 100f))
            put(boundaryBase + 1, LetterKeyRect(800f, 0f, 100f, 100f))
        }
        val offsets = TapOffsetSnapshot(FloatArray(TapOffsetSnapshot.sizeOf(7)), 0.3f, 0.1f)
        fun snapshot(geometry: TapFieldGeometry): TapFieldSnapshot = TapFieldSnapshot(
            offsets = offsets,
            field = null,
            geometry = geometry,
            layoutVersion = TapFieldSnapshot.NO_LAYOUT,
            fieldScaleX = 0f,
            globalSamples = 0L,
            keysWithData = 0,
            keySamples = FloatArray(7),
            drops = 0L,
            negatives = 0L,
            totalTaps = 0L,
            fieldPower = 8f,
        )

        // 两块几何用同一套外框：才能比较「有没有划界键」本身带来的差别。
        val withCenters = tapFieldCenterOffsets(snapshot(TapFieldGeometry(7, withBoundary, 0f, 0f, 900f, 100f)))
        val withoutCenters = tapFieldCenterOffsets(snapshot(TapFieldGeometry(7, letters, 0f, 0f, 900f, 100f)))

        assertEquals(letters.keys, withCenters.keys)
        assertTrue(withCenters.keys.none { it >= TAP_FIELD_BOUNDARY_POSITION_BASE })

        // 没有划界键：左端字母的判定区跨到 x=0（中心 100，键心 150）→ dx = -0.5，右端对称 +0.5。
        assertEquals(-0.5f, withoutCenters.getValue(0).dx, 0.03f)
        assertEquals(0.5f, withoutCenters.getValue(6).dx, 0.03f)
        // 有划界键：两端判定区收束到自己的键格（中心仍在 150 / 750），圆点回到正中。
        assertEquals(0f, withCenters.getValue(0).dx, 0.03f)
        assertEquals(0f, withCenters.getValue(6).dx, 0.03f)
        assertTrue(abs(withCenters.getValue(0).dx) < abs(withoutCenters.getValue(0).dx) * 0.2f)
        assertTrue(abs(withCenters.getValue(6).dx) < abs(withoutCenters.getValue(6).dx) * 0.2f)
    }

    /**
     * 模型侧：几何里多出周围零偏移的划界矩形，不会把字母的场修正量往 0 稀释，平均键宽标尺也不被
     * 宽空格、宽回车拉漂。
     */
    @Test
    fun boundaryKeysDoNotDiluteTheFieldOrScale() {
        val letters = Keyboards.qwertyPositions()
        val boundary = LinkedHashMap(letters).apply {
            put(boundaryBase, LetterKeyRect(0f, 260f, 150f, 100f))
            put(boundaryBase + 1, LetterKeyRect(850f, 260f, 150f, 100f))
        }

        fun modelFor(rects: Map<Int, LetterKeyRect>): TapOffsetModel =
            TapOffsetModel()
                .apply { setGeometry(TapFieldGeometry(7, rects, 0f, 0f, 1000f, 360f)) }
                .press('f', 300, -0.2f)

        val without = modelFor(letters)
        val with = modelFor(boundary)
        val fieldWithout = requireNotNull(without.fieldSnapshot.field)
        val fieldWith = requireNotNull(with.fieldSnapshot.field)
        val offsets = without.fieldSnapshot.offsets
        val rect = letters.getValue(pos('f'))
        val x = rect.centerX + offsets.offsetX(pos('f')) * rect.width
        val y = rect.centerY + offsets.offsetY(pos('f')) * rect.height

        fun TapField.correctionAt(px: Float, py: Float): Float {
            val column = ((px - left) / spacing).toInt().coerceIn(0, columns - 1)
            val row = ((py - top) / spacing).toInt().coerceIn(0, rows - 1)
            return correctionX(column, row)
        }

        val plain = fieldWithout.correctionAt(x, y)
        val withBoundary = fieldWith.correctionAt(x, y)
        assertTrue("字母 f 的场应真有修正，实际 $plain", plain < -10f)
        assertEquals(plain, withBoundary, 0.01f)
        assertEquals(25f, without.fieldSnapshot.fieldScaleX, 1e-4f)
        assertEquals(without.fieldSnapshot.fieldScaleX, with.fieldSnapshot.fieldScaleX, 1e-4f)
    }
}
