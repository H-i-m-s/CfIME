package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.StudioSkinImageBucket
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LayoutPrefs
import com.kingzcheung.xime.ui.keyboard.NineGridFrame
import com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.runOwnedAnimatedSkin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class StudioKeyboardGeometryTest {

    @Test
    fun unifiedOverlayAspectRatioExcludesCandidateBarHeight() {
        val screenW = 393f
        val totalH = 280f
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = screenW,
            totalHeightDp = totalH,
            wideKeys = false,
            seamless = false,
        )
        assertTrue(metrics.bodyHeightDp < totalH - 30f)
        val rawAspect = screenW / totalH
        assertTrue(
            "4-row key body aspect (${metrics.unifiedOverlayAspectRatio()}) should be wider than full keyboard ($rawAspect)",
            metrics.unifiedOverlayAspectRatio() > rawAspect + 0.15f,
        )
    }

    @Test
    fun hidingCommaAndPeriodRedistributesWidthToSpaceAndUpdatesCropAspect() {
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = 393f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
        )
        val style = KeyCustomStyleConfig()
        val withPunct = KeyboardInputPreferences(layout = LayoutPrefs(qwertyCommaKey = true, qwertyPeriodKey = true))
        val noPunct = KeyboardInputPreferences(layout = LayoutPrefs(qwertyCommaKey = false, qwertyPeriodKey = false))

        val bottomWith = resolveStudioBottomRowWeights(metrics, QwertyBottomRowWeights.Standard, style, withPunct)
        val bottomWithout = resolveStudioBottomRowWeights(metrics, QwertyBottomRowWeights.Standard, style, noPunct)

        assertTrue(bottomWith.commaVisible && bottomWith.periodVisible)
        assertFalse(bottomWithout.commaVisible || bottomWithout.periodVisible)
        assertNull(bottomWithout.widthFractionOf("comma"))
        assertNull(bottomWithout.widthFractionOf("period"))

        val spaceFracWith = bottomWith.widthFractionOf("space")!!
        val spaceFracWithout = bottomWithout.widthFractionOf("space")!!
        assertTrue("Expected space to widen significantly when comma/period hidden: $spaceFracWith -> $spaceFracWithout", spaceFracWithout > spaceFracWith + 0.15f)

        val spaceAspectWith = resolveStudioSingleKeyAspectRatio("space", metrics, bottomWith, style)
        val spaceAspectWithout = resolveStudioSingleKeyAspectRatio("space", metrics, bottomWithout, style)
        assertTrue("Space crop aspect should widen when comma/period hidden: $spaceAspectWith -> $spaceAspectWithout", spaceAspectWithout > spaceAspectWith + 1.0f)
    }

    @Test
    fun bottomFunctionKeyIdsUseRealWidthsInsteadOfLetterWidth() {
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = 393f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
        )
        val style = KeyCustomStyleConfig()
        val prefs = KeyboardInputPreferences(layout = LayoutPrefs(qwertyCommaKey = true, qwertyPeriodKey = true))
        val bottom = resolveStudioBottomRowWeights(metrics, QwertyBottomRowWeights.Standard, style, prefs)

        val letterAspect = resolveStudioSingleKeyAspectRatio("a", metrics, bottom, style)
        val symbolAspect = resolveStudioSingleKeyAspectRatio("symbol", metrics, bottom, style)
        val numberAspect = resolveStudioSingleKeyAspectRatio("number", metrics, bottom, style)
        val enterAspect = resolveStudioSingleKeyAspectRatio("enter", metrics, bottom, style)

        assertTrue("symbol ($symbolAspect) should be wider than letter ($letterAspect)", symbolAspect > letterAspect * 1.15f)
        assertTrue("number ($numberAspect) should be wider than letter ($letterAspect)", numberAspect > letterAspect * 1.15f)
        assertTrue("enter ($enterAspect) should be wider than letter ($letterAspect)", enterAspect > letterAspect * 1.3f)
    }

    @Test
    fun nineGridMergedZeroHasSingleDoubleHeightEnterAndMatchesNineGridFrame() {
        val normal = resolveNineGridPreviewPlan(mergeZeroIntoEnter = false, symbolHidden = false, enterLabel = "↵")
        val merged = resolveNineGridPreviewPlan(mergeZeroIntoEnter = true, symbolHidden = true, enterLabel = "↵")

        assertEquals(NineGridFrame.SIDE, normal.sideWeight, 0.001f)
        assertEquals(NineGridFrame.MAIN, normal.mainWeight, 0.001f)
        assertEquals(NineGridFrame.ACTION, normal.actionWeight, 0.001f)
        assertEquals(listOf("delete", "reset", "0", "enter"), normal.rightSlots.map { it.keyId })
        assertEquals(4, normal.rightSlots.sumOf { it.rowSpan })

        assertEquals(listOf("delete", "reset", "enter"), merged.rightSlots.map { it.keyId })
        assertEquals(1, merged.rightSlots.count { it.keyId == "enter" })
        assertEquals(2, merged.rightSlots.first { it.keyId == "enter" }.rowSpan)
        assertEquals(4, merged.rightSlots.sumOf { it.rowSpan })
        assertEquals(4, merged.sidePanelRowSpan)
        assertFalse(merged.showSymbolKey)
        assertEquals(112, merged.heightForSpan(rowHeightDp = 54, gapDp = 4, span = 2))
    }

    @Test
    fun singleKeyPreviewBucketAvoidsBackgroundBudget() {
        assertEquals(StudioSkinImageBucket.KEY, studioKeyImageBucket("a"))
        assertEquals(StudioSkinImageBucket.KEY, studioKeyImageBucket("shift"))
        assertEquals(StudioSkinImageBucket.KEY, studioKeyImageBucket("delete"))
        assertEquals(StudioSkinImageBucket.KEY_WIDE, studioKeyImageBucket("space"))
        assertEquals(StudioSkinImageBucket.KEY_WIDE, studioKeyImageBucket("enter"))
        assertEquals(StudioSkinImageBucket.KEY_WIDE, studioKeyImageBucket("side_t9"))
    }

    @Test
    fun animatedSkinOwnershipReleasesEvenWhenCancelledDuringAcquire() = runBlocking {
        val acquireEntered = CountDownLatch(1)
        val allowAcquireReturn = CountDownLatch(1)
        val releasedCount = AtomicInteger(0)
        val token = Any()

        val job = launch(Dispatchers.Default) {
            runOwnedAnimatedSkin(
                acquire = {
                    acquireEntered.countDown()
                    allowAcquireReturn.await(3, TimeUnit.SECONDS)
                    token
                },
                release = { released ->
                    if (released === token) releasedCount.incrementAndGet()
                },
                onActiveChange = {},
                ioDispatcher = Dispatchers.IO,
            )
        }

        assertTrue(acquireEntered.await(3, TimeUnit.SECONDS))
        job.cancel(CancellationException("cancelled before IO return"))
        allowAcquireReturn.countDown()
        job.join()

        assertEquals("Acquired handle must be released exactly once even on cancellation", 1, releasedCount.get())
    }

    @Test
    fun outlineCellsFollowActualLayoutHiddenKeysNumberRowAndNineGridMerge() {
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = 390f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
        )
        val qwertyStyle = KeyCustomStyleConfig(
            enabled = true,
            hiddenKeys = setOf("comma", "period", "symbol"),
            row2LeftGapMode = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
            row2RightGapMode = KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR,
        )
        val qwertyPrefs = KeyboardInputPreferences(
            layout = LayoutPrefs(numberRow = true),
        )
        val qwertyCells = buildStudioKeyboardOutlineCells(
            form = KeyboardFormChip.QWERTY,
            customStyle = qwertyStyle,
            inputSettings = qwertyPrefs,
            bodyMetrics = metrics,
        )
        // 数字行开启时应包含数字键；隐藏的逗号、句号、符号键不得出现在轮廓中
        assertTrue(qwertyCells.any { it.keyId.startsWith("numrow_") })
        assertFalse(qwertyCells.any { it.keyId == "comma" || it.keyId == "period" || it.keyId == "symbol" })
        // Cf 没有 Cj 的「语言键放空格左侧」设置：语言键排在空格右侧、回车之前
        val langCell = qwertyCells.first { it.keyId == "language" }
        val spaceCell = qwertyCells.first { it.keyId == "space" }
        val enterCell = qwertyCells.first { it.keyId == "enter" }
        assertTrue(langCell.xFraction > spaceCell.xFraction)
        assertTrue(langCell.xFraction < enterCell.xFraction)
        // 第二排左留白隐藏后 'a' 从 0 贴左起始，右延展给 'l' 使 'l' 明显宽于 'a'
        val aCell = qwertyCells.first { it.keyId == "a" }
        val lCell = qwertyCells.first { it.keyId == "l" }
        assertEquals(0f, aCell.xFraction, 0.001f)
        assertTrue(lCell.widthFraction > aCell.widthFraction * 1.4f)

        // 九键：隐藏符号/数字键 + 合并 0 到回车
        val t9Cells = buildStudioKeyboardOutlineCells(
            form = KeyboardFormChip.T9,
            customStyle = KeyCustomStyleConfig(enabled = true, hiddenKeys = setOf("symbol", "number")),
            inputSettings = KeyboardInputPreferences(layout = LayoutPrefs(t9MergeZeroIntoEnter = true)),
            bodyMetrics = metrics,
        )
        val t9Side = t9Cells.first { it.keyId == "side_t9" }
        val t9Enter = t9Cells.first { it.keyId == "enter" }
        assertEquals(1.0f, t9Side.heightFraction, 0.01f)
        assertFalse(t9Cells.any { it.keyId == "symbol" || it.keyId == "number" || it.keyId == "0" })
        assertEquals(0.5f, t9Enter.heightFraction, 0.02f)
    }
}
