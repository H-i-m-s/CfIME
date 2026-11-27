package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 读音行统一字号的缩放（[railFontScale]）。宽度用像素值直接给，不依赖字体：13sp Medium 下 shao≈28px、
 * shuang≈44px、a≈7px 这种量级，这里按同比例放大到整数便于读。
 */
class RailFontScaleTest {
    // 4 字母基准宽：shao = 100。
    private val reference = 100f

    /** 一栏里有 shao/shi/shuang：6 字母音节不再把整栏一起压小，只压它自己。 */
    @Test fun sixLetterSyllableNoLongerShrinksTheWholeRail() {
        val usable = 90f
        val shaoAndShi = railFontScale(usable, widestWidthPx = 100f, referenceWidthPx = reference, ownWidthPx = 100f)
        val withShuang = railFontScale(usable, widestWidthPx = 160f, referenceWidthPx = reference, ownWidthPx = 100f)
        // 混进 shuang 前后，4 字母那条的字号一样。
        assertEquals(shaoAndShi, withShuang, 0.0001f)
        // 而且不低于基准字号的 0.78 倍。
        assertTrue(withShuang >= RailMinFontScale)
        assertEquals(0.9f, withShuang, 0.0001f)
    }

    /** 超宽的那一条自己再缩一次，只影响它自己，并且缩到放得下（不溢出）。 */
    @Test fun overWideItemShrinksOnlyItselfAndStaysInside() {
        val usable = 90f
        val shuang = railFontScale(usable, widestWidthPx = 160f, referenceWidthPx = reference, ownWidthPx = 160f)
        val shao = railFontScale(usable, widestWidthPx = 160f, referenceWidthPx = reference, ownWidthPx = 100f)
        assertTrue(shuang < shao)
        assertEquals(shao * 100f, shuang * 160f, 0.01f) // 两者都正好占满可用宽度
        assertTrue(shuang * 160f <= usable + 0.01f)
    }

    /** 一栏只有 a/e：都不宽，整栏保持基准字号，没理由缩。 */
    @Test fun shortRailKeepsTheBaseSize() {
        val usable = 90f
        assertEquals(1f, railFontScale(usable, widestWidthPx = 25f, referenceWidthPx = reference, ownWidthPx = 25f), 0.0001f)
        assertEquals(1f, railFontScale(usable, widestWidthPx = 25f, referenceWidthPx = reference, ownWidthPx = 20f), 0.0001f)
    }

    /** 整栏基准的缩放不低于 0.78，但真的放不下时单条仍按自己的宽度缩到底。 */
    @Test fun railScaleIsFlooredButNothingOverflows() {
        val usable = 60f
        val shao = railFontScale(usable, widestWidthPx = 160f, referenceWidthPx = reference, ownWidthPx = 100f)
        val shuang = railFontScale(usable, widestWidthPx = 160f, referenceWidthPx = reference, ownWidthPx = 160f)
        assertTrue(shao * 100f <= usable + 0.01f)
        assertTrue(shuang * 160f <= usable + 0.01f)
        assertTrue(shuang <= shao)
    }

    /** 参考宽封顶生效：基准宽永远不会超过 4 字母参考宽，无论本栏最宽是多少。 */
    @Test fun referenceWidthCapsTheRailBaseline() {
        val usable = 1000f
        assertEquals(1f, railFontScale(usable, widestWidthPx = 400f, referenceWidthPx = reference, ownWidthPx = 400f), 0.0001f)
    }
}
