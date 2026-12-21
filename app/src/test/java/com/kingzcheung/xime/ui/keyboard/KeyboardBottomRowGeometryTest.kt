package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardBottomRowGeometryTest {
    private fun row(
        width: Int, height: Int, keyboardTotal: Int,
        hasButtons: Boolean = true, available: Boolean = true, bottomPadding: Int = 0,
    ): Int = bottomButtonRowDp(hasButtons, available, width, height, keyboardTotal, bottomPadding)

    @Test
    fun showsOnlyInPortraitWhenKeyboardLeavesEnoughRoom() {
        // 常见竖屏手机：键盘 300 + 导航 48，加一行按钮后还在屏高 55% 以内。
        assertEquals(BOTTOM_BUTTON_ROW_DP, row(412, 868, 300 + 48))
        // 平板竖屏：键盘高，但屏也高。
        assertEquals(BOTTOM_BUTTON_ROW_DP, row(800, 1232, 420 + 48))
        // 横屏不出。
        assertEquals(0, row(868, 412, 200))
        // 键盘调得很高，加一行超过屏高 55%：不出。
        assertEquals(0, row(412, 868, 500))
        // 已有底部留白比按钮行还高时整行用留白高度，且不重复补。
        assertEquals(60, row(412, 868, 250 + 48, bottomPadding = 60))
        assertEquals(60, row(412, 868, 424 + 48, bottomPadding = 60))
    }

    @Test
    fun unavailableModesNeverShowRow() {
        assertEquals(0, row(412, 868, 300, hasButtons = false))
        assertEquals(0, row(412, 868, 300, available = false))
    }
}
