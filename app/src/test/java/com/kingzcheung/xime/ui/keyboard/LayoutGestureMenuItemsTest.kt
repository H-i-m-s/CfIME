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
import org.junit.Assert.assertNull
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
        // 默认菜单的布局手势序列：键盘手写紧跟滑行输入，然后是其余手势开关，最后是“排列”。
        assertEquals(listOf(ToolbarButton.GLIDE.id, ToolbarButton.KEYBOARD_HANDWRITING.id,
            ToolbarButton.T9_FLICK.id, ToolbarButton.FOURTEEN_SWIPE.id,
            ToolbarButton.KANA_HINTS.id, ToolbarButton.FLICK_DISC.id), menu.dropLast(1).takeLast(6))
    }

    /**
     * 用户 11-28：「键盘手写」是布局手势组里的普通开关，与滑行输入同组；
     * 只在中文 26 键和中文合并键（14/17 键）生效，英文/其他语言及其他布局下在菜单里置灰保留；
     * 本次起默认放进菜单（新装与已保存菜单补入一次），但仍不在工具栏默认可见项里。
     */
    @Test fun keyboardHandwritingIsAGestureToggleOnChineseLetterAndMergedLayoutsOnlyAndInTheDefaultMenu() {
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
        val defaultMenu = QuickActionLayout.defaultMenu(emptyList())
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.id in defaultMenu)
        assertTrue(defaultMenu.indexOf(ToolbarButton.KEYBOARD_HANDWRITING.id) < defaultMenu.indexOf(ToolbarButton.ARRANGE.id))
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

    /** 不适用的布局手势不再隐藏，而是给出通俗的原因（菜单、工具栏置灰时的提示）；可用时为 null。 */
    @Test fun unavailableReasonIsPlainWordsForEachBlocker() {
        val english = profile(language = InputLanguage.ENGLISH)
        assertEquals("键盘手写仅支持中文输入", ToolbarButton.KEYBOARD_HANDWRITING.gestureUnavailableReason(english))
        assertEquals("键盘手写需要字母键布局（如 26 键、14/17 键），当前键盘不支持",
            ToolbarButton.KEYBOARD_HANDWRITING.gestureUnavailableReason(profile(kind = LayoutKind.T9)))
        assertEquals("笔画输入仅在中文 26 键或九键可用", ToolbarButton.STROKE_INPUT.gestureUnavailableReason(english))
        assertEquals("拂动选字母仅在九键可用", ToolbarButton.T9_FLICK.gestureUnavailableReason(profile()))
        assertEquals("左右滑选字母仅在合并键布局可用", ToolbarButton.FOURTEEN_SWIPE.gestureUnavailableReason(profile()))
        assertEquals("假名提示仅在假名键盘可用", ToolbarButton.KANA_HINTS.gestureUnavailableReason(profile()))
        assertEquals("拂动圆盘仅在九键、合并键或假名键盘可用", ToolbarButton.FLICK_DISC.gestureUnavailableReason(profile()))
        // 滑行：布局不适用先报布局；适用时再报被光标手势占用、或当前键盘不开关滑行。
        assertEquals("滑行输入仅在 26 键或九键可用", ToolbarButton.GLIDE.gestureUnavailableReason(
            profile(language = InputLanguage.JAPANESE, kind = LayoutKind.KANA_KEYPAD, scheme = InputScheme.KANA)))
        assertEquals("左右滑已设为移动光标，滑行输入暂不可用",
            ToolbarButton.GLIDE.gestureUnavailableReason(profile(), glideBlockedByCursor = true))
        assertEquals("滑行输入仅在英文 26 键、中文全拼/双拼 26 键或九键可用",
            ToolbarButton.GLIDE.gestureUnavailableReason(profile(), glideContextAvailable = false))
        assertNull(ToolbarButton.GLIDE.gestureUnavailableReason(profile()))
        assertNull(ToolbarButton.KEYBOARD_HANDWRITING.gestureUnavailableReason(profile(kind = LayoutKind.MERGED)))
    }
}
