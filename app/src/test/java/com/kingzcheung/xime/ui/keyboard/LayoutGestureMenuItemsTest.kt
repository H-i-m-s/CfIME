package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.keyboard.QuickActionLayout
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.settings.EngineProfile
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputLayout
import com.kingzcheung.xime.settings.InputProfile
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.LayoutKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 布局手势开关是普通入口：可排列；只在适用的语言布局出现，状态取自当前设置。 */
class LayoutGestureMenuItemsTest {
    private val prefs = KeyboardInputPreferences(gesture = InputGesturePrefs(t9FlickLetters = true, fourteenLetterSwipe = false, kanaDirectionHints = true, flickDirectionDisc = false), glide = GlidePrefs(glideTyping = true))

    private fun profile(
        language: InputLanguage = InputLanguage.CHINESE,
        kind: LayoutKind = LayoutKind.ALPHABETIC,
        scheme: InputScheme = InputScheme.PINYIN,
    ): InputProfile {
        val layout = when (kind) {
            LayoutKind.ALPHABETIC -> InputLayout.QWERTY
            LayoutKind.T9 -> InputLayout.T9
            LayoutKind.MERGED -> InputLayout.MERGED14
            LayoutKind.KANA_KEYPAD -> InputLayout.KANA
            LayoutKind.STROKE_KEYPAD -> InputLayout.STROKE
            LayoutKind.HANDWRITING -> InputLayout.HANDWRITING
            LayoutKind.NUMBER -> InputLayout.NUMBER
            LayoutKind.ZHUYIN -> InputLayout.ZHUYIN
        }
        return InputProfile(language, scheme, layout, EngineProfile.Rime("test"))
    }

    private fun shown(profile: InputProfile) = ToolbarButton.LAYOUT_GESTURES.filter { it.appliesTo(profile) }

    @Test fun eachLayoutShowsOnlyItsOwnToggles() {
        assertEquals(listOf(ToolbarButton.GLIDE, ToolbarButton.T9_FLICK, ToolbarButton.FLICK_DISC), shown(profile(kind = LayoutKind.T9)))
        assertEquals(listOf(ToolbarButton.FOURTEEN_SWIPE, ToolbarButton.FLICK_DISC), shown(profile(kind = LayoutKind.MERGED)))
        assertEquals(listOf(ToolbarButton.KANA_HINTS, ToolbarButton.FLICK_DISC), shown(profile(language = InputLanguage.JAPANESE, kind = LayoutKind.KANA_KEYPAD, scheme = InputScheme.KANA)))
        assertEquals(listOf(ToolbarButton.GLIDE), shown(profile(kind = LayoutKind.ALPHABETIC)))
        for (kind in listOf(LayoutKind.HANDWRITING, LayoutKind.NUMBER, LayoutKind.STROKE_KEYPAD))
            assertTrue(shown(profile(kind = kind)).isEmpty())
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
    }

    /** 用户 11-09：开了九键滑行，九键菜单里找不到地方关。九键上「滑行输入」开关的是「九键滑行」，不碰 26 键的两个。 */
    @Test fun glideToggleOnNineKeyFollowsNineKeyGlide() {
        val nine = prefs.copy(glide = prefs.glide.copy(glideTyping = false, chineseGlideTyping = false, t9GlideTyping = true))
        assertTrue(ToolbarButton.GLIDE.gestureOn(nine, nine = true))
        assertEquals(false, ToolbarButton.GLIDE.gestureOn(nine.copy(glide = nine.glide.copy(t9GlideTyping = false, glideTyping = true)), nine = true))
    }

    @Test fun nineKeyGlideOwnsDirectionalDragsAndRestoresPreviousFlickSetting() {
        val glide = prefs.copy(gesture = prefs.gesture.copy(cursorGesture = CursorGestureMode.NONE), glide = prefs.glide.copy(t9GlideTyping = true))
        assertEquals(false, ToolbarButton.T9_FLICK.gestureOn(glide))
        assertEquals(SlideKeyboard.T9 to KeySlide.KEY_LETTERS, ToolbarButton.T9_FLICK.keySlideTarget())
        assertEquals(SlideKeyboard.CHINESE_LETTERS to KeySlide.GLIDE, ToolbarButton.GLIDE.keySlideTarget(chinese = true))
        assertEquals(SlideKeyboard.T9 to KeySlide.GLIDE, ToolbarButton.GLIDE.keySlideTarget(chinese = true, nine = true))
        assertEquals(SlideKeyboard.OTHER_LETTERS to KeySlide.GLIDE, ToolbarButton.GLIDE.keySlideTarget())
        assertTrue(ToolbarButton.GLIDE.gestureKeys().isEmpty())
        assertTrue(ToolbarButton.T9_FLICK.gestureOn(glide.copy(glide = glide.glide.copy(t9GlideTyping = false))))
    }

    @Test fun arrangeableTogglesInDefaultMenuBeforeArrange() {
        assertTrue(ToolbarButton.LAYOUT_GESTURES.all { it in ToolbarButton.CUSTOMIZABLE && it in ToolbarButton.TOGGLES })
        val menu = QuickActionLayout.defaultMenu(emptyList())
        assertEquals(ToolbarButton.ARRANGE.id, menu.last())
        assertEquals(ToolbarButton.LAYOUT_GESTURES.map { it.id }, menu.dropLast(1).takeLast(5))
    }

    /**
     * 用户 11-28：「键盘手写」是布局手势组里的普通开关，与滑行输入同组；
     * 只在中文 26 键和中文合并键（14/17 键）出现，英文/其他语言及其他布局没有它；默认不进菜单。
     */
    @Test fun keyboardHandwritingIsAGestureToggleOnChineseLetterAndMergedLayoutsOnlyAndNotInTheDefaultMenu() {
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING in ToolbarButton.LAYOUT_GESTURE_GROUP)
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING in ToolbarButton.TOGGLES)
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING in ToolbarButton.CUSTOMIZABLE)
        assertEquals("keyboard_handwriting", ToolbarButton.KEYBOARD_HANDWRITING.id)
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.appliesTo(profile(kind = LayoutKind.ALPHABETIC)))
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.appliesTo(profile(kind = LayoutKind.MERGED)))
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.appliesTo(
            InputProfile(InputLanguage.CHINESE, InputScheme.PINYIN, InputLayout.MERGED17, EngineProfile.Rime("test"))))
        assertFalse(ToolbarButton.KEYBOARD_HANDWRITING.appliesTo(profile(language = InputLanguage.ENGLISH)))
        assertFalse(ToolbarButton.KEYBOARD_HANDWRITING.appliesTo(profile(language = InputLanguage.JAPANESE)))
        for (kind in LayoutKind.entries - setOf(LayoutKind.ALPHABETIC, LayoutKind.MERGED)) {
            val p = profile(kind = kind, scheme = if (kind == LayoutKind.KANA_KEYPAD) InputScheme.KANA else InputScheme.PINYIN)
            assertFalse(kind.name, ToolbarButton.KEYBOARD_HANDWRITING.appliesTo(p))
        }
        // 存储键就是它自己的偏好键；状态取自当前键盘的选择，不再看任意键盘的旧开关。
        assertEquals(listOf(KeyboardInputPreferences.KEYBOARD_HANDWRITING_KEY), ToolbarButton.KEYBOARD_HANDWRITING.gestureKeys())
        assertFalse(ToolbarButton.KEYBOARD_HANDWRITING.gestureOn(prefs))
        val chineseHandwriting = prefs.copy(gesture = prefs.gesture.copy(
            keySlides = KeySlides().with(SlideKeyboard.CHINESE_LETTERS, KeySlide.HANDWRITING)))
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.gestureOn(chineseHandwriting, keyboard = SlideKeyboard.CHINESE_LETTERS))
        assertFalse(ToolbarButton.KEYBOARD_HANDWRITING.gestureOn(chineseHandwriting, keyboard = SlideKeyboard.MERGED))
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.id !in QuickActionLayout.defaultMenu(emptyList()))
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.id !in ToolbarButton.DEFAULT_VISIBLE.map { it.id })
    }

    /** 笔画输入只在中文 26 键与九键出现；英文 26、合并键 14/17 与其他语言不出现。 */
    @Test fun strokeInputAppliesToChinese26AndNineOnly() {
        assertTrue(ToolbarButton.STROKE_INPUT.appliesTo(profile(kind = LayoutKind.ALPHABETIC)))
        assertTrue(ToolbarButton.STROKE_INPUT.appliesTo(profile(kind = LayoutKind.T9)))
        assertFalse(ToolbarButton.STROKE_INPUT.appliesTo(profile(kind = LayoutKind.MERGED)))
        assertFalse(ToolbarButton.STROKE_INPUT.appliesTo(
            InputProfile(InputLanguage.CHINESE, InputScheme.PINYIN, InputLayout.MERGED17, EngineProfile.Rime("test"))))
        assertFalse(ToolbarButton.STROKE_INPUT.appliesTo(profile(language = InputLanguage.ENGLISH)))
        assertFalse(ToolbarButton.STROKE_INPUT.appliesTo(profile(language = InputLanguage.JAPANESE, kind = LayoutKind.T9)))
        assertFalse(ToolbarButton.STROKE_INPUT.appliesTo(profile(language = InputLanguage.ENGLISH, kind = LayoutKind.T9)))
    }
}
