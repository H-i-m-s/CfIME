package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.ClearFlowLayout
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.LetterFrameTemplate
import com.kingzcheung.xime.settings.LetterLayouts
import com.kingzcheung.xime.settings.RailSide
import com.kingzcheung.xime.settings.TypewiseLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** ClearFlow 五排侧栏外框：纯 JVM 放置计划、栏槽权重与几何口径。 */
class RailLetterFramePlanTest {
    private val preset = ClearFlowLayout.preset
    private val rows = preset.typingRows()
    private fun List<RailFrameCellSlot>.weightSum() = sumOf { it.weight.toDouble() }.toFloat()

    @After fun clear() = LetterLayouts.setForTest(InputLanguage.ENGLISH, null)

    @Test fun clearFlowRowsPlanAnchorsAndLettersToSixColumns() {
        assertEquals(listOf("qwcj", "yohevu", "xrtalb", "fsindz", "pmgk"), rows.map { it.joinToString("") })

        val row0 = planRailFrameRow(preset, 0, rows[0])
        assertEquals(6, row0.size)
        val first = row0.first() as AnchorSlot
        val last = row0.last() as AnchorSlot
        assertEquals("!", first.anchor.text)
        assertEquals("?", last.anchor.text)
        assertEquals(1f, first.weight, 0.001f)
        assertEquals(1f, last.weight, 0.001f)
        val row0Letters = row0.filterIsInstance<LetterSlot>()
        assertEquals(listOf("q", "w", "c", "j"), row0Letters.map { it.key })
        assertEquals(4f, row0Letters.sumOf { it.weight.toDouble() }.toFloat(), 0.001f)
        assertEquals(6f, row0.weightSum(), 0.001f)

        val row1 = planRailFrameRow(preset, 1, rows[1])
        assertEquals(6, row1.size)
        assertTrue(row1.all { it is LetterSlot })
        assertEquals(listOf("y", "o", "h", "e", "v", "u"), row1.filterIsInstance<LetterSlot>().map { it.key })
        assertTrue(row1.filterIsInstance<LetterSlot>().all { kotlin.math.abs(it.weight - 1f) <= 0.001f })
        assertEquals(6f, row1.weightSum(), 0.001f)

        val row4 = planRailFrameRow(preset, 4, rows[4])
        assertEquals(6, row4.size)
        assertEquals(",", (row4.first() as AnchorSlot).anchor.text)
        assertEquals(".", (row4.last() as AnchorSlot).anchor.text)
        assertEquals(listOf("p", "m", "g", "k"), row4.filterIsInstance<LetterSlot>().map { it.key })
        assertEquals(6f, row4.weightSum(), 0.001f)
    }

    @Test fun mergedAndManuallyWidenedKeysStillFillTheSixColumnFrame() {
        val merged = preset.merge("q")
        val mergedRow0 = merged.typingRows()[0]
        val plan = planRailFrameRow(merged, 0, mergedRow0)
        val letters = plan.filterIsInstance<LetterSlot>()
        assertEquals(listOf("qw", "c", "j"), letters.map { it.key })
        assertEquals(3, letters.size)
        assertEquals(letters[1].weight * 2f, letters[0].weight, 0.01f)
        assertEquals(4f, letters.sumOf { it.weight.toDouble() }.toFloat(), 0.01f)
        assertEquals(6f, plan.weightSum(), 0.01f)
        assertEquals("!", (plan.first() as AnchorSlot).anchor.text)
        assertEquals("?", (plan.last() as AnchorSlot).anchor.text)

        val widened = merged.withWidth("qw", 3f)
        val widePlan = planRailFrameRow(widened, 0, widened.typingRows()[0])
        val wideLetters = widePlan.filterIsInstance<LetterSlot>()
        assertEquals(listOf("qw", "c", "j"), wideLetters.map { it.key })
        assertEquals(6f, widePlan.weightSum(), 0.01f)
        assertEquals(4f, wideLetters.sumOf { it.weight.toDouble() }.toFloat(), 0.01f)
        assertTrue(wideLetters.first().weight > 2f)
    }

    @Test fun railSlotWeightsShareRowHeightsWithCentralRows() {
        val equal = railSlotRowWeights(preset, listOf(1f, 1f, 1f, 1f, 1f))
        assertEquals(listOf(1f, 1f, 2f, 1f), equal[RailSide.LEFT])
        assertEquals(listOf(2f, 2f, 1f), equal[RailSide.RIGHT])
        assertEquals(5f, equal[RailSide.LEFT]!!.sum(), 0.001f)
        assertEquals(5f, equal[RailSide.RIGHT]!!.sum(), 0.001f)

        val variedRows = listOf(2f, 1f, 1.5f, 1f, 1f)
        val varied = railSlotRowWeights(preset, variedRows)
        assertEquals(listOf(2f, 1f, 2.5f, 1f), varied[RailSide.LEFT])
        assertEquals(listOf(3f, 2.5f, 1f), varied[RailSide.RIGHT])
        assertEquals(6.5f, varied[RailSide.LEFT]!!.sum(), 0.001f)
        assertEquals(6.5f, varied[RailSide.RIGHT]!!.sum(), 0.001f)
        assertEquals(variedRows.sum(), varied[RailSide.LEFT]!!.sum(), 0.001f)
    }

    @Test fun bodyColumnsAndBaseRowsFollowTheRailTemplate() {
        val standardRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").map { it.map(Char::toString) }
        assertEquals(8f, letterBodyColumns(preset, rows, false))
        assertEquals(10f, letterBodyColumns(null, standardRows, false))
        assertEquals(7f, letterBodyColumns(null, TypewiseLayout.preset.typingRows(), false))
        assertEquals(7f, letterBodyColumns(TypewiseLayout.preset, TypewiseLayout.preset.typingRows(), false))
        assertEquals(5f, letterBodyBaseRowUnits(preset))
        assertEquals(4f, letterBodyBaseRowUnits(null))
        assertEquals(4f, letterBodyBaseRowUnits(TypewiseLayout.preset))
        assertEquals(LetterFrameTemplate.CLEARFLOW_GRID, preset.frame)
        assertTrue(preset.frame.hasSideRails)
        assertFalse(LetterFrameTemplate.STANDARD_ROWS.hasSideRails)
        assertFalse(LetterFrameTemplate.HONEYCOMB.hasSideRails)
    }

    @Test fun railSpacingPolicyMatchesDefaultQwertyGapsOnPhoneAndTablet() {
        val qwertyPolicy = letterBodyVisualPolicy(null)
        assertSame(KeyVisualPolicy.Qwerty, qwertyPolicy)
        assertSame(KeyVisualPolicy.Qwerty, letterBodyVisualPolicy(TypewiseLayout.preset))

        val columns = letterBodyColumns(preset, rows, false)
        val bodyRows = letterBodyBaseRowUnits(preset)
        assertEquals(8f, columns, 0f)
        assertEquals(5f, bodyRows, 0f)

        val spacing = null to null
        val qwerty = keyboardGridMetrics(KeyVisualPolicy.Qwerty, 360f, 264f, 10f, rows = 4f, growthSpacing = spacing)
        val clearFlow = keyboardGridMetrics(letterBodyVisualPolicy(preset), 360f, 264f, columns, rows = bodyRows, growthSpacing = spacing)
        assertEquals(8f, clearFlow.gutterX, 0.001f)
        assertEquals(8f, qwerty.gutterX, 0.001f)
        assertEquals(qwerty.insetX!!, clearFlow.insetX!!, 0.001f)
        assertEquals(4.5f, 2f * clearFlow.insetX!!, 0.001f)
        assertEquals(5.5f, 2f * clearFlow.insetY!!, 0.001f)

        // 大屏最大内容总宽与 26 键相同（两侧 gutter 一致）。
        val qwertyWide = keyboardGridMetrics(KeyVisualPolicy.Qwerty, 800f, 500f, 10f, rows = 4f, growthSpacing = spacing)
        val clearFlowWide = keyboardGridMetrics(letterBodyVisualPolicy(preset), 800f, 500f, columns, rows = bodyRows, growthSpacing = spacing)
        assertEquals(qwertyWide.gutterX, clearFlowWide.gutterX, 0.001f)

        // 吸附方键与默认尺寸估算共用同一套侧栏键缝口径。
        assertTrue(KeyboardSquareSnap.forCustomLayout(preset.frame)!!.sideRail)
        assertEquals(5f, KeyboardSquareSnap.forCustomLayout(preset.frame)!!.rows, 0f)
        assertFalse(KeyboardSquareSnap(10f, false, false).sideRail)
    }

    @Test fun anchorCommitTextFollowsFullWidthAndAsciiModes() {
        assertEquals("！", frameAnchorCommitText("!", false, true))
        assertEquals("？", frameAnchorCommitText("?", false, true))
        assertEquals("，", frameAnchorCommitText(",", false, true))
        assertEquals("。", frameAnchorCommitText(".", false, true))
        assertEquals("!", frameAnchorCommitText("!", false, false))
        assertEquals(",", frameAnchorCommitText(",", false, false))
        assertEquals("!", frameAnchorCommitText("!", true, true))
        assertEquals("?", frameAnchorCommitText("?", true, true))
        assertEquals(",", frameAnchorCommitText(",", true, true))
        assertEquals(".", frameAnchorCommitText(".", true, true))
    }

    @Test fun clearFlowIsNeverSplit() {
        assertTrue(supportsSplitKeyboard("rime_ice", true))
        LetterLayouts.setForTest(InputLanguage.ENGLISH, ClearFlowLayout.ID)
        assertFalse(supportsSplitKeyboard("rime_ice", true))
        assertFalse(supportsSplitKeyboard(ClearFlowLayout.ID, false))
    }
}
