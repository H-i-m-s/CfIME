package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TapCorrectionTest {
    private val rects = Keyboards.qwerty()

    /** 只给 s 学一段习惯，结算一次，取那份快照。 */
    private fun snapshot(
        dx: Float = -0.2f,
        taps: Int = 200,
        config: TapOffsetConfig = TapOffsetConfig(),
    ): TapOffsetSnapshot = TapOffsetModel(config).press('s', taps, dx).snapshot

    @Test fun bellyNeverChanges() {
        val snapshot = snapshot()
        assertNull(correctTap('s', 0.5f, 0.5f, rects, snapshot, enabled = true))
        assertNull(correctTap('s', 0.7f, 0.7f, rects, snapshot, enabled = true))
        assertNull(correctTap('s', 0.3f, 0.5f, rects, snapshot, enabled = true))
    }

    @Test fun withoutSamplesNothingChanges() {
        assertNull(correctTap('s', 0.95f, 0.5f, rects, TapOffsetModel().snapshot, enabled = true))
    }

    @Test fun ownHabitAwayFromTheTapFlipsToTheNeighbor() {
        // s 习惯偏左，却按在右边缘：那一下更像按在 d 上，d 的期望中心也在左边。
        assertEquals('d', correctTap('s', 0.95f, 0.5f, rects, snapshot(), enabled = true))
    }

    @Test fun ownHabitPointingTheSameWayKeepsTheKey() {
        assertNull(correctTap('s', 0.95f, 0.5f, rects, snapshot(dx = 0.2f), enabled = true))
    }

    @Test fun advantageBelowMarginDoesNotFlip() {
        // 邻键近了 0.083，不到默认的 0.1，但过了 0.05；门槛跟着快照一起发布。
        val strict = snapshot(dx = -0.08f)
        val loose = snapshot(dx = -0.08f, config = TapOffsetConfig(margin = 0.05f))
        assertNull(correctTap('s', 0.97f, 0.5f, rects, strict, enabled = true))
        assertEquals('d', correctTap('s', 0.97f, 0.5f, rects, loose, enabled = true))
    }

    @Test fun switchOffNeverChanges() {
        assertNull(correctTap('s', 0.95f, 0.5f, rects, snapshot(), enabled = false))
    }

    @Test fun nonLetterOrMissingGeometry() {
        val snapshot = snapshot()
        assertNull(correctTap(';', 0.95f, 0.5f, rects, snapshot, enabled = true))
        assertNull(correctTap('s', 0.95f, 0.5f, rects - 's', snapshot, enabled = true))
        assertNull(correctTap('s', 0.95f, 0.5f, emptyMap(), snapshot, enabled = true))
        val broken = rects + ('s' to LetterKeyRect(150f, 130f, 0f, 100f))
        assertNull(correctTap('s', 0.95f, 0.5f, broken, snapshot, enabled = true))
    }

    /** 那一侧没有邻键时找不到就作罢：p 在最右边、a 在最左边。 */
    @Test fun edgeKeysHaveNoNeighborOnThatSide() {
        val model = TapOffsetModel()
        model.press('p', 300, -0.2f)
        model.press('a', 300, 0.2f)
        val snapshot = model.snapshot
        assertNull(correctTap('p', 0.95f, 0.5f, rects, snapshot, enabled = true))
        assertNull(correctTap('a', 0.05f, 0.5f, rects, snapshot, enabled = true))
    }

    @Test fun verticalFlipToTheRowBelow() {
        // 行贴行时纵向才有改判余地；上下两排都习惯偏上，按下排键的下边缘更像按在下面那颗。
        val stacked = Keyboards.touching()
        val snapshot = TapOffsetModel().press('s', 200, 0f, -0.2f).press('z', 200, 0f, -0.2f).snapshot
        assertEquals('z', correctTap('s', 0.5f, 0.95f, stacked, snapshot, enabled = true))
    }
}
