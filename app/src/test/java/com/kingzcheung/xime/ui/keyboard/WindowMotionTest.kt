package com.kingzcheung.xime.ui.keyboard

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 拖动悬浮窗期间界面层要知道「在动」，松开后回到停稳（用户 11-19）。 */
class WindowMotionTest {
    @After fun reset() = WindowMotion.reset()

    @Test fun reportsMoveOnFirstHolderAndStopAfterTheLast() {
        val changes = mutableListOf<Boolean>()
        WindowMotion.onActiveChanged = { changes += it }
        WindowMotion.acquire()
        WindowMotion.acquire()
        WindowMotion.release()
        assertTrue(WindowMotion.active)
        WindowMotion.release()
        assertFalse(WindowMotion.active)
        assertEquals(listOf(true, false), changes)
    }

    @Test fun extraReleaseDoesNotGoNegative() {
        val changes = mutableListOf<Boolean>()
        WindowMotion.onActiveChanged = { changes += it }
        WindowMotion.release()
        WindowMotion.acquire()
        assertEquals(listOf(true), changes)
    }

    @Test fun serviceAttachedMidDragGetsToldRightAway() {
        WindowMotion.acquire()
        val changes = mutableListOf<Boolean>()
        WindowMotion.onActiveChanged = { changes += it }
        assertEquals(listOf(true), changes)
    }
}
