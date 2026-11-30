package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 候选笔画筛选：首字笔画前缀的匹配，加上一笔轨迹判成哪种笔画。 */
class CandidateStrokeFilterTest {

    private val table = CandidateStrokeTable(mapOf(
        "十" to listOf("hs"),
        "人" to listOf("pn"),
        "木" to listOf("hspn"),
        "厂" to listOf("hp"),
        "卜" to listOf("hn"),
        // 同一个字可能有两种写法：横在前、竖弯在前都算对。
        "大" to listOf("hpn", "hzn"),
    ))

    /** 按 x、y 依次给出轨迹点。 */
    private fun path(vararg xy: Float): List<Offset> =
        xy.toList().chunked(2).map { (x, y) -> Offset(x, y) }

    @Test fun prefixesOfTheFirstCharacterMatch() {
        assertTrue(table.matches("木", ""))
        assertTrue(table.matches("木", "h"))
        assertTrue(table.matches("木", "hs"))
        assertTrue(table.matches("木", "hspn"))
    }

    @Test fun wrongOrTooLongPrefixFails() {
        assertFalse(table.matches("木", "s"))
        assertFalse(table.matches("木", "hsn"))
        assertFalse(table.matches("木", "hspnh"))
    }

    @Test fun anySpellingOfTheFirstCharacterMatches() {
        assertTrue(table.matches("大", "hp"))
        assertTrue(table.matches("大", "hz"))
        assertFalse(table.matches("大", "hs"))
    }

    @Test fun onlyTheFirstCharacterOfTheCandidateCounts() {
        assertTrue(table.matches("十人", "hs"))
        // 人 在表里、以 pn 起头，但候选的首字是十，用第二字的笔画救不回来。
        assertFalse(table.matches("十人", "pn"))
        assertFalse(table.matches("木人", "pn"))
    }

    @Test fun charactersMissingFromTheTableNeverMatch() {
        assertFalse(table.matches("龘", "h"))
        assertFalse(table.matches("", "h"))
        assertTrue(table.matches("", ""))
    }

    @Test fun capitalNWildcardsLeftFallingAndDot() {
        assertTrue(table.matches("厂", "hN"))
        assertTrue(table.matches("卜", "hN"))
        // 以 h 开头的纯竖笔不该被 n 型模糊读法捞起来。
        assertFalse(table.matches("十", "hN"))
        // 小写 n 只认点，不模糊。
        assertFalse(table.matches("厂", "hn"))
    }

    @Test fun fiveDirectionsOfOneStroke() {
        assertEquals('h', classifyCandidateStroke(path(100f, 100f, 160f, 100f)))
        assertEquals('s', classifyCandidateStroke(path(100f, 100f, 100f, 180f)))
        assertEquals('p', classifyCandidateStroke(path(100f, 100f, 60f, 180f)))
        assertEquals('n', classifyCandidateStroke(path(100f, 100f, 108f, 112f)))
        assertEquals('z', classifyCandidateStroke(path(100f, 100f, 160f, 100f, 160f, 180f)))
    }

    @Test fun shortLeftDotReadsAsAmbiguousN() {
        val code = classifyCandidateStroke(path(100f, 100f, 96f, 110f))
        assertEquals('N', code)
        assertEquals("丶", candidateStrokeLabel(code.toString()))
    }

    @Test fun codesBecomeGlyphs() {
        assertEquals("一丨丿丶乛", candidateStrokeLabel("hspnz"))
        assertEquals("丶", candidateStrokeLabel("N"))
    }

    @Test fun sameShapeScaledByDensityClassifiesTheSame() {
        val dot = path(100f, 100f, 108f, 112f)
        val lean = path(100f, 100f, 60f, 180f)
        assertEquals('n', classifyCandidateStroke(dot))
        assertEquals('n', classifyCandidateStroke(dot.map { it * 2f }, density = 2f))
        assertEquals('p', classifyCandidateStroke(lean))
        assertEquals('p', classifyCandidateStroke(lean.map { it * 3f }, density = 3f))
    }

    @Test fun tinyTrajectoryIsNoStroke() {
        assertNull(classifyCandidateStroke(path(100f, 100f, 101f, 100f)))
        assertNull(classifyCandidateStroke(listOf(Offset(100f, 100f))))
    }
}
