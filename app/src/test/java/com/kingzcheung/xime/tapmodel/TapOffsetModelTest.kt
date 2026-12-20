package com.kingzcheung.xime.tapmodel

import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapOffsetModelTest {
    private val lambda = 0.5.pow(1.0 / 2000.0)

    @Test fun noSamplesMeansZero() {
        val model = TapOffsetModel()
        val snapshot = model.snapshot
        assertEquals(0f, snapshot.offsetX(pos('a')), 0f)
        assertEquals(0f, snapshot.offsetY(pos('a')), 0f)
        assertEquals(0f, snapshot.keyboardX, 0f)
        assertFalse(snapshot.offsetX(pos('a')).isNaN())
        assertEquals(0.0, model.samples(pos('a')), 0.0)
    }

    /** 只写不结算：快照一直是旧的那份，写入计数在跑。 */
    @Test fun writesDoNotTouchTheSnapshot() {
        val model = TapOffsetModel()
        val before = model.snapshot
        repeat(100) { model.record(pos('s'), -0.2f, 0f) }
        assertEquals(100L, model.written)
        assertEquals(0L, model.dropped)
        assertEquals(before, model.snapshot)
        assertEquals(0f, model.snapshot.offsetX(pos('s')), 0f)
        assertEquals(0.0, model.samples(pos('s')), 0.0)
    }

    /** 结算生效：一批样本累加进去，结果与同一组公式直接算出来的一致。 */
    @Test fun flushAppliesTheBatch() {
        val model = TapOffsetModel()
        repeat(200) { model.record(pos('s'), -0.2f, 0f) }
        model.flush()
        // 200 次之后 n = (1-λ^200)/(1-λ)、sum = -0.2·n，全区 = sum/(n+40)，键层 = (sum + 50·全区)/(n+50)
        val n = (1.0 - lambda.pow(200.0)) / (1.0 - lambda)
        val global = -0.2 * n / (n + 40.0)
        val key = (-0.2 * n + 50.0 * global) / (n + 50.0)
        assertEquals(n, model.samples(pos('s')), 1e-3)
        assertEquals(global.toFloat(), model.snapshot.offsetX(pos('d')), 1e-4f)
        assertEquals(key.toFloat(), model.snapshot.offsetX(pos('s')), 1e-4f)
    }

    /** 缓冲满了丢新的：300 条只进去 256 条，另外 44 条记在丢弃计数上；累计落点数却算足 300。 */
    @Test fun bufferDropsTheNewest() {
        val model = TapOffsetModel()
        repeat(300) { model.record(pos('s'), -0.2f, 0f) }
        assertEquals(256L, model.written)
        assertEquals(44L, model.dropped)
        assertEquals(300L, model.totalTaps)
        model.flush()
        val n = (1.0 - lambda.pow(256.0)) / (1.0 - lambda)
        assertEquals(n, model.samples(pos('s')), 1e-3)
    }

    /** 空结算：不换快照、不动计数、不动统计。 */
    @Test fun emptyFlushChangesNothing() {
        val model = TapOffsetModel().press('s', 100, -0.2f)
        val before = model.snapshot
        val written = model.written
        val dropped = model.dropped
        val samples = model.samples(pos('s'))
        model.flush()
        model.flush()
        assertEquals(before, model.snapshot)
        assertEquals(written, model.written)
        assertEquals(dropped, model.dropped)
        assertEquals(samples, model.samples(pos('s')), 0.0)
    }

    /**
     * 衰减正确：分几批结算与逐条结算结果一致。差只来自双精度舍入——批内用 λ 的连乘代替逐步乘，
     * 每次差一个 ulp 量级，几百次累计到偏移上不到 1e-9，所以容差取 1e-6。
     */
    @Test fun batchesMatchPerTapDecay() {
        val batched = TapOffsetModel().press('s', 5, -0.2f).press('s', 3, -0.15f).press('s', 200, -0.2f)
        val perTap = TapOffsetModel()
        repeat(5) { perTap.record(pos('s'), -0.2f, 0f); perTap.flush() }
        repeat(3) { perTap.record(pos('s'), -0.15f, 0f); perTap.flush() }
        repeat(200) { perTap.record(pos('s'), -0.2f, 0f); perTap.flush() }
        assertEquals(perTap.snapshot.offsetX(pos('s')), batched.snapshot.offsetX(pos('s')), 1e-6f)
        assertEquals(perTap.snapshot.offsetX(pos('d')), batched.snapshot.offsetX(pos('d')), 1e-6f)
        assertEquals(perTap.snapshot.keyboardY, batched.snapshot.keyboardY, 1e-6f)
    }

    /** 快照构造后不再变：反复读同一份，结果一字不差。 */
    @Test fun snapshotIsStable() {
        val snapshot = TapOffsetModel().press('s', 200, -0.2f).snapshot
        // 26 个位置全读一遍：反复读同一份，结果一字不差。
        val values = (0 until 26).map { snapshot.offsetX(it) to snapshot.offsetY(it) }
        repeat(3) {
            (0 until 26).forEach { position ->
                assertEquals(values[position].first, snapshot.offsetX(position), 0f)
                assertEquals(values[position].second, snapshot.offsetY(position), 0f)
            }
        }
        assertEquals(0.30f, snapshot.band, 0f)
        assertEquals(0.10f, snapshot.margin, 0f)
        // m 没有样本，拿到的就是全区值
        assertEquals(snapshot.keyboardX, snapshot.offsetX(pos('m')), 0f)
    }

    /**
     * 单键不影响其他键：只有 s 有样本时，其余每颗键的偏移严格等于全区偏移。
     * 后半段说明全区本身也稳：那颗键只是 26 颗里的一颗，全区被大量零偏样本稀释后只偏离千分之几；
     * 而那 300 下 +0.2 也很久没被按过了，自身已经老化到接近 0。
     */
    @Test fun oneKeyDoesNotMoveTheOthers() {
        val model = TapOffsetModel().press('s', 300, -0.2f)
        val global = model.snapshot.offsetX(pos('a'))
        for (letter in "adfqzm") assertEquals(global, model.snapshot.offsetX(pos(letter)), 0f)
        assertTrue(global < -0.17f && global > -0.18f)

        val diluted = TapOffsetModel().press('s', 300, -0.2f)
        for (letter in 'a'..'z') if (letter != 's') diluted.press(letter, 500, 0f)
        assertTrue(abs(diluted.snapshot.offsetX(pos('a'))) < 0.005f)
        assertTrue(abs(diluted.snapshot.offsetX(pos('s'))) < 0.05f)
    }

    /** 样本够了以后，偏移贴着这颗键自己的平均值，不跟着全区走。 */
    @Test fun keyLayerPullsToItsOwnAverage() {
        val model = TapOffsetModel().press('a', 900, 0.2f).press('s', 300, -0.2f)
        val own = model.snapshot.offsetX(pos('s'))
        val global = model.snapshot.offsetX(pos('d'))
        assertTrue(own < -0.15f)
        assertTrue(abs(own + 0.2f) < abs(own - global))
        assertTrue(global > 0.05f)
    }

    /** 同样的平均值：样本少时收缩把它压得很低，样本多了才敢用。 */
    @Test fun fewerSamplesMeansWeakerOffset() {
        val few = TapOffsetModel().press('s', 5, -0.2f).snapshot.offsetX(pos('s'))
        val plenty = TapOffsetModel().press('s', 200, -0.2f).snapshot.offsetX(pos('s'))
        assertTrue(abs(few) < 0.06f)
        assertTrue(abs(plenty) > 0.19f)
    }

    /** 样本从 0 涨到 300：单调朝这颗键自己的平均值走，每一步都很小。 */
    @Test fun keyOffsetMovesSmoothlyWithSamples() {
        var previous = 0f
        var maxStep = 0f
        for (n in 0..300) {
            val value = TapOffsetModel().press('s', n, -0.2f).snapshot.offsetX(pos('s'))
            if (n > 0) {
                assertTrue(value <= previous)
                maxStep = maxOf(maxStep, abs(value - previous))
            }
            previous = value
        }
        assertTrue(maxStep < 0.02f)
        assertTrue(previous < -0.19f)
    }

    /** 键层压过全区：两排数据把全区抵到 0 附近，每颗键仍贴着自己的平均值。 */
    @Test fun keyLayerBeatsGlobal() {
        val snapshot = TapOffsetModel().press('q', 300, 0.2f).press('a', 300, -0.2f).snapshot
        assertTrue(snapshot.offsetX(pos('a')) < -0.16f)
        assertTrue(snapshot.offsetX(pos('q')) > 0.16f)
        assertTrue(abs(snapshot.offsetX(pos('d'))) < 0.02f)
    }

    @Test fun offsetIsClampedPerAxis() {
        val snapshot = TapOffsetModel().press('a', 1000, 2f, -2f).snapshot
        assertEquals(0.25f, snapshot.offsetX(pos('a')), 0f)
        assertEquals(-0.25f, snapshot.offsetY(pos('a')), 0f)
        assertEquals(0.25f, snapshot.keyboardX, 0f)
        assertEquals(-0.25f, snapshot.keyboardY, 0f)
    }

    @Test fun badInputIsIgnored() {
        val model = TapOffsetModel().press('s', 10, -0.2f)
        val written = model.written
        model.record(pos('a'), Float.NaN, 0f)
        model.record(pos('a'), 0.2f, Float.POSITIVE_INFINITY)
        // 不在这套键盘上的号：没有位置就没地方记，同样丢在门口。
        model.record(26, 0.2f, 0f)
        // 校验不过的直接丢在门口：不占容量、不算丢弃、也不算累计落点。
        assertEquals(written, model.written)
        assertEquals(0L, model.dropped)
        assertEquals(10L, model.totalTaps)
        model.flush()
        assertEquals(0.0, model.samples(pos('a')), 0.0)
        assertFalse(model.snapshot.offsetX(pos('a')).isNaN())
    }

    /**
     * 稳态：每次观测 n ← λn + 1，所以第 k 次之后 n_k = (1-λ^k)/(1-λ)，收敛到 1/(1-λ) ≈ 2885.9。
     * 一万次是五个半衰期，等比数列给 2795.7（离渐近线还差 1/32），再打一万次也只到 2883.1。
     */
    @Test fun samplesSettleAtTheSteadyState() {
        val model = TapOffsetModel().press('s', 10_000, -0.2f)
        val series = (1.0 - lambda.pow(10_000)) / (1.0 - lambda)
        assertEquals(series, model.samples(pos('s')), 1e-6)
        val steady = 1.0 / (1.0 - lambda)
        assertTrue(model.samples(pos('s')) < steady)
        assertTrue(model.samples(pos('s')) > 0.96 * steady)

        model.press('s', 10_000, -0.2f)
        assertTrue(model.samples(pos('s')) < steady)
        assertTrue(model.samples(pos('s')) - series < 0.04 * steady)
    }

    /**
     * 遗忘：先 5000 次 +0.2，再 3000 次 -0.2。
     *
     * 每次观测 n ← λn + 1、sum ← λsum + x，所以 k 次之后 n_k = (1-λ^k)/(1-λ)、sum_k = x·n_k。
     * - 5000 次 +0.2：n₁ = 2375.73、sum₁ = +475.15；
     * - 再 3000 次 -0.2 时旧数据只剩 λ^3000 = 0.5^1.5 = 0.353553：
     *   n = 0.353553 × 2375.73 + (1-0.353553)/(1-λ) = 2705.52
     *   sum = 0.353553 × 475.15 − 0.2 × 1865.5 = −205.13
     * - 全区 = −205.13/(2705.52+40) = −0.0747，键层 = (−205.13 + 50 × −0.0747)/2755.52 = −0.0758。
     *
     * 不衰减的话这两段是同一颗键的加权平均，结果是 +0.05；衰减后是 -0.076，符号都反了过来。
     */
    @Test fun oldTapsFadeAway() {
        val snapshot = TapOffsetModel().press('s', 5000, 0.2f).press('s', 3000, -0.2f).snapshot
        val offset = snapshot.offsetX(pos('s'))
        assertEquals(-0.075797f, offset, 1e-4f)
        assertTrue(offset < -0.05f)
    }

    /** 没被按到的键也整批老化：样本按 λ 缩，比值（也就是平均值）不变，向全区靠的比例变大。 */
    @Test fun untouchedKeysAgeToo() {
        val model = TapOffsetModel().press('a', 3000, -0.2f)
        val before = model.samples(pos('a'))
        val offsetBefore = model.snapshot.offsetX(pos('a'))
        model.press('s', 500, 0.2f)
        val after = model.samples(pos('a'))
        // 500 次 = 四分之一个半衰期：λ^500 = 0.5^0.25 = 0.840896
        assertEquals(0.840896, after / before, 1e-4)
        assertTrue(after < before)
        // 样本和之和一起缩，比值不变，所以它仍贴着自己的 -0.2；但样本变少，往全区（正的方向）多靠了一点。
        assertTrue(abs(model.snapshot.offsetX(pos('a')) + 0.2f) < 0.005f)
        assertTrue(abs(model.snapshot.offsetX(pos('a')) + 0.2f) > abs(offsetBefore + 0.2f))
    }

    /**
     * 短历史不受影响：50 次里最多丢掉 (50 − 49.58) = 0.42 个样本，不到 1%，偏移只差 0.0004，
     * 所以阈值取 0.002。对照值是不衰减时同一组公式：n = 50、sum = −10、全区 = −10/90、
     * 键层 = (−10 + 50 × (−10/90))/100 = −0.155556。
     */
    @Test fun shortHistoryBarelyMoves() {
        val offset = TapOffsetModel().press('s', 50, -0.2f).snapshot.offsetX(pos('s'))
        val noDecay = (-10f + 50f * (-10f / 90f)) / 100f
        assertEquals(noDecay, offset, 0.002f)
    }
}
