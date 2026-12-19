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

    // 以下为上游 1.16.8 新增的用例，原样保留。
    @Test fun filtersByFirstCharacterAndPreservesAlternateCodes() {
        val table = CandidateStrokeTable(mapOf("王" to listOf("hhsh"), "重" to listOf("phsh", "shsh")))
        assertTrue(table.matches("王国", "hhs"))
        assertTrue(table.matches("重庆", "sh"))
        assertFalse(table.matches("王国", "hsp"))
        assertFalse(table.matches("未知", "h"))
    }
    @Test fun mainlandStrokeOrderReplacesTaiwanOrderWhenTheTableHasOne() {
        val table = CandidateStrokeTable.parse(sequenceOf(
            "name: stroke", "...",
            "草\tshhsszhhhs", "是\tszhhhshpn",
            "#The following entries inherited from the original table (duplicate entries removed), for compatibility with Mainland China's standard Hanzi glyph.",
            "# 以下詞條繼承自原碼表（已去重），用以兼容大陸規範字形。",
            "草\thssszhhhs",
            "# 以下詞條為人手增加，是CNS11643及源碼表以外的筆順資料",
            "草\thshsszhhhs", "重\tphsh",
        ))
        // 草字头按大陆规范 一丨丨：点 丨 不再出草字头的字。
        assertFalse(table.matches("草", "s"))
        assertTrue(table.matches("草", "hs"))
        assertFalse(table.matches("草", "hsh"))
        // 大陆那段没有的字照旧。
        assertTrue(table.matches("是", "s"))
        assertTrue(table.matches("重", "p"))
    }
    @Test fun shortLeftDotMatchesBothDotAndAmbiguousShortFallingStroke() {
        val table = CandidateStrokeTable(mapOf("雷" to listOf("hnzsnnnnszhsh"), "某" to listOf("hpzs")))
        val shortLeft = listOf(Offset(40f, 0f), Offset(26f, 18f))
        assertEquals('N', classifyCandidateStroke(shortLeft))
        assertTrue(table.matches("雷", "hN"))
        assertTrue(table.matches("某", "hN"))
        assertFalse(table.matches("某", "hn"))
        assertEquals("丶", candidateStrokeLabel("N"))
    }

    @Test fun shortDiagonalDotsAreIndependentOfDensityAndLongLeftStrokeRemainsPie() {
        val dot = listOf(Offset(0f, 0f), Offset(12f, 16f))
        assertEquals('n', classifyCandidateStroke(dot))
        assertEquals('n', classifyCandidateStroke(dot.map { it * 3f }, density = 3f))
        assertEquals('p', classifyCandidateStroke(listOf(Offset(60f, 0f), Offset(0f, 70f))))
    }
    @Test fun longerSteepDotsRemainDistinctFromMostlyVerticalStrokes() {
        val rightDot = listOf(Offset(0f, 0f), Offset(14f, 48f))
        val leftDot = listOf(Offset(20f, 0f), Offset(6f, 48f))
        val vertical = listOf(Offset(0f, 0f), Offset(5f, 48f))
        assertEquals('n', classifyCandidateStroke(rightDot))
        assertEquals('n', classifyCandidateStroke(listOf(Offset(0f, 0f), Offset(4f, 20f))))
        assertEquals('N', classifyCandidateStroke(leftDot))
        assertEquals('s', classifyCandidateStroke(vertical))
        assertEquals('n', classifyCandidateStroke(rightDot.map { it * 3f }, density = 3f))
        val table = CandidateStrokeTable(mapOf("雷" to listOf("hnzsnnnnszhsh"), "中" to listOf("szhsh")))
        assertTrue(table.matches("雷", "hN"))
        assertFalse(table.matches("中", "N"))
    }
    @Test fun deletingByDragClearsOnlyOnceEvenWhenMovingBackAndForth() {
        var clearCount = 0
        val drag = strokeFilterDeleteDrag { clearCount++ }
        drag.move(0)
        drag.move(1)
        drag.move(3)
        drag.move(0)
        drag.move(-2)
        drag.finish()
        assertEquals(1, clearCount)
    }
    @Test fun recognizesFiveStrokeDirections() {
        fun stroke(vararg p: Pair<Float, Float>) = classifyCandidateStroke(p.map { Offset(it.first, it.second) })
        assertEquals('h', stroke(0f to 0f, 80f to 2f))
        assertEquals('s', stroke(0f to 0f, 1f to 80f))
        assertEquals('p', stroke(60f to 0f, 0f to 70f))
        assertEquals('n', stroke(0f to 0f, 60f to 70f))
        assertEquals('z', stroke(0f to 0f, 80f to 0f, 80f to 80f))
    }
}
