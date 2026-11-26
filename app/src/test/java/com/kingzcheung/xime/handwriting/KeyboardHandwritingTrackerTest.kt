package com.kingzcheung.xime.handwriting

import androidx.compose.ui.unit.Density
import com.kingzcheung.xime.handwriting.KeyboardHandwritingTracker.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首笔判定：只看累计路程、纯竖直向上、按下后的时长（对齐讯飞的做法）。
 * 密度取 2，于是字母区阈值 32dp = 64px，40dp 的笔画是 80px、每 4dp 一个点是 8px。
 */
class KeyboardHandwritingTrackerTest {

    private fun tracker(
        regionAt: (Float, Float) -> HandwritingRegion = { _, _ -> HandwritingRegion.LETTER },
    ) = KeyboardHandwritingTracker(
        config = KeyboardHandwritingTracker.Config(),
        density = Density(2f),
        writingArea = { _, _ -> true },
        regionAt = regionAt,
    )

    /** 先 down 在 (x0, y0)，再走 [steps] 步、每步 ([stepX], [stepY]) 像素；返回每次 move 的判定。 */
    private fun KeyboardHandwritingTracker.walk(
        x0: Float,
        y0: Float,
        stepX: Float,
        stepY: Float,
        steps: Int,
        stepMs: Long = 16L,
        startTime: Long = 0L,
    ): List<Decision> {
        down(x0, y0, startTime)
        return (1..steps).map { i -> move(x0 + stepX * i, y0 + stepY * i, startTime + stepMs * i) }
    }

    /** 竖直向下 40dp（10 步 × 4dp）走到会话开始。 */
    private fun KeyboardHandwritingTracker.writeDown(): List<Decision> =
        walk(100f, 100f, 0f, 8f, steps = 10)

    @Test
    fun verticalDownStrokeClaimsMidway() {
        val tracker = tracker()
        val decisions = tracker.writeDown()
        // 32dp = 64px，第 8 个点刚好到 64px。
        assertEquals(Decision.Pass, decisions[6])
        assertEquals(Decision.Claim, decisions[7])
        assertTrue(decisions.drop(7).all { it == Decision.Claim })
        assertTrue(tracker.inSession)
        assertEquals(Decision.Claim, tracker.up(200L))
    }

    @Test
    fun verticalUpStrokeAlwaysPasses() {
        val tracker = tracker()
        val decisions = tracker.walk(100f, 300f, 0f, -8f, steps = 10)
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
        assertEquals(Decision.Pass, tracker.up(200L))
        assertFalse(tracker.inSession)
    }

    @Test
    fun horizontalLeftStrokeClaims() {
        val tracker = tracker()
        // 讯飞只否决纯竖直向上，水平方向不限。
        val decisions = tracker.walk(200f, 100f, -8f, 0f, steps = 10)
        assertEquals(Decision.Pass, decisions[6])
        assertEquals(Decision.Claim, decisions[7])
        assertTrue(tracker.inSession)
    }

    @Test
    fun slowStrokeBeyondJudgeWindowNeverClaims() {
        val tracker = tracker()
        // 每点 100ms，第 4 个点时按下已过 400ms：整笔归按键。
        val decisions = tracker.walk(100f, 100f, 0f, 8f, steps = 10, stepMs = 100L)
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
    }

    @Test
    fun deleteKeyStartAlwaysPasses() {
        val tracker = tracker { _, _ -> HandwritingRegion.DELETE_KEY }
        val decisions = tracker.writeDown()
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
    }

    @Test
    fun controlRowStartAlwaysPasses() {
        val tracker = tracker { _, _ -> HandwritingRegion.CONTROL_ROW }
        val decisions = tracker.writeDown()
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
    }

    @Test
    fun inSessionDownRulesByRegion() {
        val tracker = tracker { x, y ->
            when {
                x > 400f -> HandwritingRegion.DELETE_KEY
                y > 400f -> HandwritingRegion.CONTROL_ROW
                else -> HandwritingRegion.LETTER
            }
        }
        tracker.writeDown()
        assertTrue(tracker.inSession)
        // 会话里字母区再按下：down 就 Claim。
        assertEquals(Decision.Claim, tracker.down(150f, 150f, 300L))
        // 会话里的控制行也算这一笔（现有设计）。
        assertEquals(Decision.Claim, tracker.down(150f, 500f, 400L))
        // 删除键整笔归按键，连笔画都不提交。
        assertEquals(Decision.Pass, tracker.down(450f, 150f, 500L))
        assertEquals(Decision.Pass, tracker.up(600L))
        assertTrue(tracker.inSession)
    }

    @Test
    fun strokePassedToKeysDoesNotBlockLaterHandwriting() {
        val tracker = tracker()
        val up = tracker.walk(100f, 300f, 0f, -8f, steps = 10)
        assertTrue(up.all { it == Decision.Pass })
        assertEquals(Decision.Pass, tracker.up(200L))
        assertFalse(tracker.inSession)
        tracker.endSession()
        // 会话结束之后再竖直向下写，照样能接管。
        val down = tracker.writeDown()
        assertEquals(Decision.Claim, down[7])
        assertTrue(tracker.inSession)
    }

    @Test
    fun verticalDownClaimIsSwipeCandidate() {
        val tracker = tracker()
        assertFalse(tracker.verticalDownCandidate)
        tracker.writeDown()
        // 接管那一刻相对按下点整笔竖直向下（80px 竖、0px 横），留给调用方抬手后挂起。
        assertTrue(tracker.verticalDownCandidate)
        // 调用方必须在 up 之前读：up 会清掉单笔观察量，连带把这个标记清掉。
        assertEquals(Decision.Claim, tracker.up(200L))
        assertFalse(tracker.verticalDownCandidate)
    }

    @Test
    fun otherDirectionsAreNotSwipeCandidates() {
        // 竖直向上整笔归按键，从来没接管。
        val up = tracker()
        assertTrue(up.walk(100f, 300f, 0f, -8f, steps = 10).all { it == Decision.Pass })
        assertFalse(up.verticalDownCandidate)
        // 水平向左照旧接管，但不是向下候选：抬手就确认，不挂起。
        val left = tracker()
        assertEquals(Decision.Claim, left.walk(200f, 100f, -8f, 0f, steps = 10)[7])
        assertTrue(left.inSession)
        assertFalse(left.verticalDownCandidate)
    }

    @Test
    fun inSessionDownIsNotSwipeCandidate() {
        val tracker = tracker()
        tracker.writeDown()
        assertTrue(tracker.verticalDownCandidate)
        // 会话中在字母区按下直接 Claim：连续的竖笔也不当候选，抬手就确认。
        assertEquals(Decision.Claim, tracker.down(150f, 150f, 300L))
        assertFalse(tracker.verticalDownCandidate)
    }
}
