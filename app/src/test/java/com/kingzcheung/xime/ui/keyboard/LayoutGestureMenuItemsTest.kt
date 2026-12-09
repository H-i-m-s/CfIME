package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.keyboard.QuickActionLayout
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.settings.LayoutKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 布局手势开关是普通入口：可排列；只在适用的布局出现，状态取自当前设置。 */
class LayoutGestureMenuItemsTest {
    private val prefs = KeyboardInputPreferences(gesture = InputGesturePrefs(t9FlickLetters = true, fourteenLetterSwipe = false, kanaDirectionHints = true, flickDirectionDisc = false), glide = GlidePrefs(glideTyping = true))

    private fun shown(kind: LayoutKind) = ToolbarButton.LAYOUT_GESTURES.filter { it.appliesTo(kind) }

    @Test fun eachLayoutShowsOnlyItsOwnToggles() {
        assertEquals(listOf(ToolbarButton.GLIDE, ToolbarButton.T9_FLICK, ToolbarButton.FLICK_DISC), shown(LayoutKind.T9))
        assertEquals(listOf(ToolbarButton.FOURTEEN_SWIPE, ToolbarButton.FLICK_DISC), shown(LayoutKind.MERGED))
        assertEquals(listOf(ToolbarButton.KANA_HINTS, ToolbarButton.FLICK_DISC), shown(LayoutKind.KANA_KEYPAD))
        assertEquals(listOf(ToolbarButton.GLIDE), shown(LayoutKind.ALPHABETIC))
        for (kind in listOf(LayoutKind.HANDWRITING, LayoutKind.NUMBER, LayoutKind.STROKE_KEYPAD))
            assertTrue(shown(kind).isEmpty())
    }

    @Test fun stateFollowsSettings() {
        assertEquals(listOf(true, true, false, true, false), ToolbarButton.LAYOUT_GESTURES.map { it.gestureOn(prefs) })
        assertEquals(listOf("flick_direction_disc_v2", "flick_direction_disc"), ToolbarButton.FLICK_DISC.gestureKeys())
    }

    /** 用户 11-08：中文 26 键菜单里也要有滑行开关。中文键盘上它开关「中文滑行输入」，与英文滑行各管各的。 */
    @Test fun glideToggleOnChineseKeyboardsFollowsChineseGlide() {
        val english = prefs.copy(glide = prefs.glide.copy(glideTyping = true, chineseGlideTyping = false))
        assertTrue(ToolbarButton.GLIDE.gestureOn(english))
        assertEquals(false, ToolbarButton.GLIDE.gestureOn(english, chinese = true))
        assertTrue(ToolbarButton.GLIDE.gestureOn(english.copy(glide = english.glide.copy(glideTyping = false, chineseGlideTyping = true)), chinese = true))
        assertEquals(listOf(KeyboardInputPreferences.CHINESE_GLIDE_KEY), ToolbarButton.GLIDE.gestureKeys(chinese = true))
        assertEquals(listOf("glide_typing_v2", "glide_typing"), ToolbarButton.GLIDE.gestureKeys())
    }

    /** 用户 11-09：开了九键滑行，九键菜单里找不到地方关。九键上「滑行输入」开关的是「九键滑行」，不碰 26 键的两个。 */
    @Test fun glideToggleOnNineKeyFollowsNineKeyGlide() {
        val nine = prefs.copy(glide = prefs.glide.copy(glideTyping = false, chineseGlideTyping = false, t9GlideTyping = true))
        assertTrue(ToolbarButton.GLIDE.gestureOn(nine, nine = true))
        assertEquals(false, ToolbarButton.GLIDE.gestureOn(nine.copy(glide = nine.glide.copy(t9GlideTyping = false, glideTyping = true)), nine = true))
        assertEquals(listOf("t9_glide_typing"), ToolbarButton.GLIDE.gestureKeys(nine = true))
        assertEquals(listOf("t9_glide_typing"), ToolbarButton.GLIDE.gestureKeys(chinese = true, nine = true))
    }

    @Test fun nineKeyGlideOwnsDirectionalDragsAndRestoresPreviousFlickSetting() {
        val glide = prefs.copy(gesture = prefs.gesture.copy(cursorGesture = CursorGestureMode.NONE), glide = prefs.glide.copy(t9GlideTyping = true))
        assertEquals(false, ToolbarButton.T9_FLICK.gestureOn(glide))
        assertEquals("九键滑行", InputGestureLocks.lockFor(glide, InputGestureLock.Option.T9_FLICK_LETTERS, true)?.by)
        assertTrue(ToolbarButton.T9_FLICK.gestureOn(glide.copy(glide = glide.glide.copy(t9GlideTyping = false))))
    }

    @Test fun arrangeableTogglesInDefaultMenuBeforeArrange() {
        assertTrue(ToolbarButton.LAYOUT_GESTURES.all { it in ToolbarButton.CUSTOMIZABLE && it in ToolbarButton.TOGGLES })
        val menu = QuickActionLayout.defaultMenu(emptyList())
        assertEquals(ToolbarButton.ARRANGE.id, menu.last())
        assertEquals(ToolbarButton.LAYOUT_GESTURES.map { it.id }, menu.dropLast(1).takeLast(5))
    }

    /**
     * 用户 11-28：「键盘手写」是布局手势组里的普通开关，与滑行输入同组；只在 26 键出现，
     * 九键、14 键、注音、假名、数字、笔画上没有它（键盘手写在这些布局本来就不生效），默认也不进菜单。
     */
    @Test fun keyboardHandwritingIsAGestureToggleOnLetterLayoutsOnlyAndNotInTheDefaultMenu() {
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING in ToolbarButton.LAYOUT_GESTURE_GROUP)
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING in ToolbarButton.TOGGLES)
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING in ToolbarButton.CUSTOMIZABLE)
        assertEquals("keyboard_handwriting", ToolbarButton.KEYBOARD_HANDWRITING.id)
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.appliesTo(LayoutKind.ALPHABETIC))
        for (kind in LayoutKind.entries - LayoutKind.ALPHABETIC)
            assertEquals(kind.name, false, ToolbarButton.KEYBOARD_HANDWRITING.appliesTo(kind))
        // 存储键就是它自己的偏好键；状态取自偏好里的键盘手写开关。
        assertEquals(listOf(KeyboardInputPreferences.KEYBOARD_HANDWRITING_KEY), ToolbarButton.KEYBOARD_HANDWRITING.gestureKeys())
        assertEquals(false, ToolbarButton.KEYBOARD_HANDWRITING.gestureOn(prefs))
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.gestureOn(prefs.copy(handwriting = prefs.handwriting.copy(keyboardHandwriting = true), glide = prefs.glide.copy(glideTyping = false))))
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.id !in QuickActionLayout.defaultMenu(emptyList()))
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.id !in ToolbarButton.DEFAULT_VISIBLE.map { it.id })
    }
}
