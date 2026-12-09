package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TapCorrectionTest {
    private val rects = Keyboards.qwerty()

    /** 只给 s 学一段习惯。 */
    private fun learned(dx: Float = -0.2f, samples: Float = 200f): TapOffsetModel =
        TapOffsetModel().also { it.observe('s', dx, 0f, samples) }

    @Test fun bellyNeverChanges() {
        val model = learned()
        assertNull(correctTap('s', 0.5f, 0.5f, rects, model, enabled = true))
        assertNull(correctTap('s', 0.7f, 0.7f, rects, model, enabled = true))
        assertNull(correctTap('s', 0.3f, 0.5f, rects, model, enabled = true))
    }

    @Test fun withoutSamplesNothingChanges() {
        val model = TapOffsetModel()
        assertNull(correctTap('s', 0.95f, 0.5f, rects, model, enabled = true))
    }

    @Test fun ownHabitAwayFromTheTapFlipsToTheNeighbor() {
        // s 习惯偏左，却按在右边缘：那一下更像按在 d 上，d 的期望中心也在左边。
        assertEquals('d', correctTap('s', 0.95f, 0.5f, rects, learned(), enabled = true))
    }

    @Test fun ownHabitPointingTheSameWayKeepsTheKey() {
        assertNull(correctTap('s', 0.95f, 0.5f, rects, learned(dx = 0.2f), enabled = true))
    }

    @Test fun advantageBelowMarginDoesNotFlip() {
        val strict = TapOffsetModel()
        val loose = TapOffsetModel(TapOffsetConfig(margin = 0.05f))
        strict.observe('s', -0.08f, 0f, 200f)
        loose.observe('s', -0.08f, 0f, 200f)
        // 邻键近了 0.074，不到默认的 0.1，但过了 0.05。
        assertNull(correctTap('s', 0.965f, 0.5f, rects, strict, enabled = true))
        assertEquals('d', correctTap('s', 0.965f, 0.5f, rects, loose, enabled = true))
    }

    @Test fun switchOffNeverChanges() {
        assertNull(correctTap('s', 0.95f, 0.5f, rects, learned(), enabled = false))
    }

    @Test fun nonLetterOrMissingGeometry() {
        val model = learned()
        assertNull(correctTap(';', 0.95f, 0.5f, rects, model, enabled = true))
        assertNull(correctTap('s', 0.95f, 0.5f, rects - 's', model, enabled = true))
        assertNull(correctTap('s', 0.95f, 0.5f, emptyMap(), model, enabled = true))
        val broken = rects + ('s' to LetterKeyRect(150f, 130f, 0f, 100f))
        assertNull(correctTap('s', 0.95f, 0.5f, broken, model, enabled = true))
    }

    /** 那一侧没有邻键时找不到就作罢：p 在最右边、a 在最左边。 */
    @Test fun edgeKeysHaveNoNeighborOnThatSide() {
        val model = TapOffsetModel()
        model.observe('p', -0.2f, 0f, 300f)
        model.observe('a', 0.2f, 0f, 300f)
        assertNull(correctTap('p', 0.95f, 0.5f, rects, model, enabled = true))
        assertNull(correctTap('a', 0.05f, 0.5f, rects, model, enabled = true))
    }

    @Test fun verticalFlipToTheRowBelow() {
        // 行贴行时纵向才有改判余地；上下两排都习惯偏上，按下排键的下边缘更像按在下面那颗。
        val stacked = Keyboards.touching()
        val model = TapOffsetModel()
        model.observe('s', 0f, -0.2f, 200f)
        model.observe('z', 0f, -0.2f, 200f)
        assertEquals('z', correctTap('s', 0.5f, 0.95f, stacked, model, enabled = true))
    }
}
