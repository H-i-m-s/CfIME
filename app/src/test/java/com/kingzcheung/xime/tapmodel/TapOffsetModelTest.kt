package com.kingzcheung.xime.tapmodel

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapOffsetModelTest {
    @Test fun noSamplesMeansZero() {
        val model = TapOffsetModel()
        assertEquals(0f, model.offsetX('a'), 0f)
        assertEquals(0f, model.offsetY('a'), 0f)
        assertFalse(model.offsetX('a').isNaN())
        assertFalse(model.offsetY('a').isNaN())
        assertEquals(0f, model.offsetX(';'), 0f)
    }

    /**
     * 单键不影响其他键：只有 s 有样本时，其余每颗键的偏移严格等于全区偏移。
     * 后半段说明全区本身也稳：等那颗键只是 26 颗里的一颗，全区被大量零偏样本稀释后只偏离千分之几。
     */
    @Test fun oneKeyDoesNotMoveTheOthers() {
        val model = TapOffsetModel()
        model.observe('s', -0.2f, 0f, 300f)
        val global = -60f / 340f
        for (letter in "adfqzm") assertEquals(global, model.offsetX(letter), 1e-6f)

        val diluted = TapOffsetModel()
        diluted.observe('s', -0.2f, 0f, 300f)
        for (letter in 'a'..'z') if (letter != 's') diluted.observe(letter, 0f, 0f, 500f)
        assertTrue(abs(diluted.offsetX('a')) < 0.005f)
        assertTrue(diluted.offsetX('s') < -0.17f)
    }

    /** 样本够了以后，偏移贴着这颗键自己的平均值，不跟着全区走。 */
    @Test fun keyLayerPullsToItsOwnAverage() {
        val model = TapOffsetModel()
        model.observe('a', 0.2f, 0f, 900f)
        model.observe('s', -0.2f, 0f, 300f)
        val own = model.offsetX('s')
        val global = model.offsetX('d')
        assertTrue(own < -0.15f)
        assertTrue(abs(own + 0.2f) < abs(own - global))
        assertTrue(global > 0.05f)
    }

    /** 同样的平均值：样本少时收缩把它压得很低，样本多了才敢用。 */
    @Test fun fewerSamplesMeansWeakerOffset() {
        val few = TapOffsetModel().also { model -> repeat(5) { model.observe('s', -0.2f, 0f) } }
        val plenty = TapOffsetModel().also { model -> repeat(200) { model.observe('s', -0.2f, 0f) } }
        assertTrue(abs(few.offsetX('s')) < 0.06f)
        assertTrue(abs(plenty.offsetX('s')) > 0.19f)
    }

    /** 样本从 0 涨到 300：单调朝这颗键自己的平均值走，每一步都很小。 */
    @Test fun keyOffsetMovesSmoothlyWithSamples() {
        var previous = 0f
        var maxStep = 0f
        for (n in 0..300) {
            val model = TapOffsetModel()
            repeat(n) { model.observe('s', -0.2f, 0f) }
            val value = model.offsetX('s')
            if (n > 0) {
                assertTrue(value <= previous)
                maxStep = maxOf(maxStep, abs(value - previous))
            }
            previous = value
        }
        assertTrue(maxStep < 0.02f)
        assertTrue(previous < -0.19f)
    }

    /** 键层压过全区：全区被上下两排抵成 0，每颗键仍贴着自己的平均值。 */
    @Test fun keyLayerBeatsGlobal() {
        val model = TapOffsetModel()
        model.observe('q', 0.2f, 0f, 300f)
        model.observe('a', -0.2f, 0f, 300f)
        assertEquals(-0.171429f, model.offsetX('a'), 1e-4f)
        assertEquals(0.171429f, model.offsetX('q'), 1e-4f)
        assertEquals(0f, model.offsetX('d'), 1e-4f)
    }

    @Test fun offsetIsClampedPerAxis() {
        val model = TapOffsetModel()
        model.observe('a', 2f, -2f, 1000f)
        assertEquals(0.25f, model.offsetX('a'), 0f)
        assertEquals(-0.25f, model.offsetY('a'), 0f)
    }

    @Test fun badInputIsIgnored() {
        val model = TapOffsetModel()
        model.observe('a', Float.NaN, 0f, 100f)
        model.observe('a', 0.2f, Float.POSITIVE_INFINITY, 100f)
        model.observe('a', 0.2f, 0f, 0f)
        model.observe('a', 0.2f, 0f, -3f)
        model.observe(';', 0.2f, 0f, 100f)
        assertEquals(0f, model.offsetX('a'), 0f)
        assertEquals(0f, model.offsetX('q'), 0f)
    }
}
