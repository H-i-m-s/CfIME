package com.kingzcheung.xime.handwriting

import androidx.compose.ui.unit.Density
import com.kingzcheung.xime.handwriting.KeyboardHandwritingTracker.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首笔判定：先减后加。向上让路、向下先当候选，离开候选或本来就不是候选的笔画按路程接管。
 *
 * 密度取 2，于是接管阈值 40dp = 80px，每 4dp 一个点是 8px。
 */
class KeyboardHandwritingTrackerTest {

    private fun tracker(
        regionAt: (Float, Float) -> HandwritingRegion = { _, _ -> HandwritingRegion.LETTER },
    ) = KeyboardHandwritingTracker(
        config = KeyboardHandwritingTracker.Config(),
        density = Density(2f),
        // 46dp 在密度 2 下是 92px，测试里的所有距离都按它换算。
        keyHeightPx = { 92f },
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

    /** 慢慢写一竖：50dp（10 步 × 5dp），每步 30ms，越过 200ms 的候选窗口后接管。 */
    private fun KeyboardHandwritingTracker.writeDownSlowly(startTime: Long = 0L): List<Decision> =
        walk(100f, 100f, 0f, 10f, steps = 10, stepMs = 30L, startTime = startTime)

    /** 快速向下一甩：同样 40dp，每步 16ms，全程都在候选窗口内。 */
    private fun KeyboardHandwritingTracker.flickDown(): List<Decision> =
        walk(100f, 100f, 0f, 8f, steps = 10, stepMs = 16L)

    /** 竖直向下写一小截：7 步 × 3dp = 21dp（42px，路程 42px），过了 0.4 行（36.8px）、不到 0.75 行（69px）。 */
    private fun KeyboardHandwritingTracker.shortVerticalDown(): List<Decision> =
        walk(100f, 100f, 0f, 6f, steps = 7, stepMs = 16L)

    @Test
    fun slowVerticalDownClaimsAfterCandidateWindow() {
        val tracker = tracker()
        val decisions = tracker.writeDownSlowly()
        // 前 6 步还在 200ms 候选窗口内（t = 180），第 7 步 t = 210 离开候选。
        assertEquals(Decision.Pass, decisions[6])
        // 第 8 步路程满 80px，越过阈值，接管。
        assertEquals(Decision.Claim, decisions[7])
        assertTrue(decisions.drop(7).all { it == Decision.Claim })
        assertTrue(tracker.inSession)
    }

    @Test
    fun shortVerticalStrokeIsSwipeCandidate() {
        val tracker = tracker()
        // 9 步 × 4dp = 36dp，过了 0.75 行（约 34.5dp）、不到 1.8 行：下拉角标候选。
        val decisions = tracker.walk(100f, 100f, 0f, 8f, steps = 9, stepMs = 16L)
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
        assertEquals(Decision.Pass, tracker.up(170L))
        assertTrue(tracker.candidateOnUp)
    }

    @Test
    fun shortVerticalStrokeFillsOnUp() {
        val tracker = tracker()
        // 42px 落在 [36.8, 69) 且路程 < 80px，不会接管；是竖直短竖，抬手应补画。
        val decisions = tracker.shortVerticalDown()
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
        assertEquals(Decision.Pass, tracker.up(128L))
        assertTrue(tracker.shortVerticalOnUp)
        assertFalse(tracker.candidateOnUp)
        assertFalse(tracker.strokeToKeysOnUp)
    }

    @Test
    fun sidewaysJitterIsNotShortVertical() {
        val tracker = tracker()
        // 每步横 8px、下 4px，5 步共 20px 纵向：不够竖直，按点按处理。
        val decisions = tracker.walk(100f, 100f, 8f, 4f, steps = 5, stepMs = 16L)
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
        assertEquals(Decision.Pass, tracker.up(96L))
        assertFalse(tracker.shortVerticalOnUp)
    }

    @Test
    fun verticalJitterBelowThresholdIsNotShortVertical() {
        val tracker = tracker()
        // 每步 6px、4 步共 24px：竖直向下但不到 0.4 行（36.8px），按点按处理。
        val decisions = tracker.walk(100f, 100f, 0f, 6f, steps = 4, stepMs = 16L)
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
        assertEquals(Decision.Pass, tracker.up(80L))
        assertFalse(tracker.shortVerticalOnUp)
    }

    @Test
    fun candidateBandUpIsCandidateNotShortVertical() {
        val tracker = tracker()
        // 每步 8px、9 步共 72px，落在 [69, 165.6) 的下拉候选带里：归按键的下滑，不是补画短竖。
        val decisions = tracker.walk(100f, 100f, 0f, 8f, steps = 9, stepMs = 16L)
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
        assertEquals(Decision.Pass, tracker.up(160L))
        assertTrue(tracker.candidateOnUp)
        assertFalse(tracker.shortVerticalOnUp)
    }

    @Test
    fun downClearsShortVerticalOnUpFromPreviousUp() {
        val tracker = tracker()
        tracker.shortVerticalDown()
        assertEquals(Decision.Pass, tracker.up(128L))
        assertTrue(tracker.shortVerticalOnUp)
        // 下一次按下立刻清掉上一次抬手的结果；没有移动就抬手，不算短竖。
        assertEquals(Decision.Pass, tracker.down(100f, 100f, 200L))
        assertFalse(tracker.shortVerticalOnUp)
        assertEquals(Decision.Pass, tracker.up(216L))
        assertFalse(tracker.shortVerticalOnUp)
    }

    @Test
    fun longVerticalStrokeClaims() {
        val tracker = tracker()
        // 30 步 × 4dp = 120dp，超过 1.8 行，第 21 步（168px，即 84dp）才离开候选、当步按路程接管。
        val decisions = tracker.walk(100f, 100f, 0f, 8f, steps = 30, stepMs = 8L)
        assertTrue(decisions.contains(Decision.Claim))
        assertTrue(tracker.inSession)
    }

    @Test
    fun turnOutOfVerticalLeavesCandidateAndClaims() {
        val tracker = tracker()
        tracker.down(100f, 100f, 0L)
        // 先向下 4 步（32px），仍在竖直范围。
        val straight = (1..4).map { i -> tracker.move(100f, 100f + 8f * i, 16L * i) }
        assertTrue(straight.all { it == Decision.Pass })
        // 接着往右拐：第 2 步起 |dy| 不再大于 2|dx|，离开候选，但还要再走到 80px 路程才接管。
        val turn = (1..6).map { i -> tracker.move(100f + 8f * i, 132f, 64L + 16L * i) }
        assertTrue("离开候选后应沿路程接管", turn.contains(Decision.Claim))
        assertTrue(tracker.inSession)
    }

    @Test
    fun verticalUpStrokeAlwaysPasses() {
        val tracker = tracker()
        val decisions = tracker.walk(100f, 300f, 0f, -8f, steps = 10)
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
        assertEquals(Decision.Pass, tracker.up(200L))
        assertFalse(tracker.candidateOnUp)
        assertFalse(tracker.shortVerticalOnUp)
        // 向上让路的这一笔已经归按键，抬手时不能再被补画成笔画。
        assertTrue(tracker.strokeToKeysOnUp)
        assertFalse(tracker.inSession)
    }

    @Test
    fun horizontalLeftStrokeClaims() {
        val tracker = tracker()
        // 横着走不进候选：方向既不够上也不够下，直接按路程接管。
        val decisions = tracker.walk(200f, 100f, -8f, 0f, steps = 10)
        assertEquals(Decision.Pass, decisions[8])
        assertEquals(Decision.Claim, decisions[9])
        assertTrue(tracker.inSession)
    }

    @Test
    fun slowStrokeBeyondJudgeWindowNeverClaims() {
        val tracker = tracker()
        // 每点 100ms：第 4 个点时按下已过 400ms，整笔归按兔。
        val decisions = tracker.walk(100f, 100f, 0f, 8f, steps = 10, stepMs = 100L)
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
    }

    @Test
    fun deleteKeyStartAlwaysPasses() {
        val tracker = tracker { _, _ -> HandwritingRegion.DELETE_KEY }
        val decisions = tracker.writeDownSlowly()
        assertTrue(decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
    }

    @Test
    fun controlRowStartAlwaysPasses() {
        val tracker = tracker { _, _ -> HandwritingRegion.CONTROL_ROW }
        val decisions = tracker.writeDownSlowly()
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
        tracker.writeDownSlowly()
        assertTrue(tracker.inSession)
        // 会话里字母区再按下：down 就 Claim，不再进候选。
        assertEquals(Decision.Claim, tracker.down(150f, 150f, 400L))
        // 会话里的控制行也算这一笔（现有设计）。
        assertEquals(Decision.Claim, tracker.down(150f, 500f, 500L))
        // 删除键整笔归按兔，连笔画都不提交。
        assertEquals(Decision.Pass, tracker.down(450f, 150f, 600L))
        assertEquals(Decision.Pass, tracker.up(700L))
        assertTrue(tracker.inSession)
    }

    @Test
    fun strokeDuringSuppressionWindowIsAllKeys() {
        val tracker = tracker()
        // 候选上屏：t = 0 开抑制，抑制到 125ms。
        tracker.suppressAfterInput(0L)
        // 抑制期内落笔，横着走 40dp，每步 16ms、全程 160ms：路程已够接管阈值，但这一笔已经归按键。
        val decisions = tracker.walk(200f, 100f, -8f, 0f, steps = 10, stepMs = 16L)
        assertTrue("抑制期内的一笔全程都不接管", decisions.all { it == Decision.Pass })
        assertFalse(tracker.inSession)
        assertEquals(Decision.Pass, tracker.up(160L))
        // 这一笔整个归按键（滑动符号照常），抬手时不能被补画成笔画；也不进下拉候选。
        assertTrue(tracker.strokeToKeysOnUp)
        assertFalse(tracker.candidateOnUp)
        assertFalse(tracker.inSession)
    }

    @Test
    fun strokeAfterSuppressionWindowClaimsAgain() {
        val tracker = tracker()
        // 抑制到 125ms；200ms 之后才落下的新的一笔按原有规则正常判定。
        tracker.suppressAfterInput(0L)
        val decisions = tracker.writeDownSlowly(startTime = 200L)
        // 第 8 步路程满 80px：同一个位置，抑制期外照样接管。
        assertEquals(Decision.Claim, decisions[7])
        assertTrue(decisions.drop(7).all { it == Decision.Claim })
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
        // 会话结束之后再慢慢写一竖，照样能接管。
        val down = tracker.writeDownSlowly()
        assertEquals(Decision.Claim, down[8])
        assertTrue(tracker.inSession)
    }
}
