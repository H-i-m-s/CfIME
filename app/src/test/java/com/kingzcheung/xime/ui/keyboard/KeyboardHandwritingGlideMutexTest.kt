package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 键盘手写和 26 键滑行抢同一笔（都读字母区整条轨迹），偏好层互斥（用户 11-28）：
 * 打开键盘手写会关掉英文、中文滑行；打开任一 26 键滑行会关掉键盘手写；关掉谁都不影响另一个。
 * 九键滑行不在里面：键盘手写在九键上不生效，两者不抢同一笔。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KeyboardHandwritingGlideMutexTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    private fun now() = KeyboardInputPreferences.read(app)
    private fun store(prefs: KeyboardInputPreferences) = prefs.save(app)
    private fun raw() = SettingsPreferences.getPrefsPublic(app)

    /** 两个 26 键滑行都开着、手写关着的起点（和用户现在的状态一样）。 */
    private fun bothGlidesOn() {
        store(KeyboardInputPreferences().withGlideTyping(true).withChineseGlideTyping(true))
        assertTrue(now().glideTyping)
        assertTrue(now().chineseGlideTyping)
        assertFalse(now().keyboardHandwriting)
    }

    @Test fun openingKeyboardHandwritingClosesBoth26KeyGlides() {
        bothGlidesOn()
        store(now().withKeyboardHandwriting(true))

        val after = now()
        assertTrue(after.keyboardHandwriting)
        assertFalse(after.glideTyping)
        assertFalse(after.chineseGlideTyping)
        // 偏好里只存新的按键滑动组合，旧开关已删除；读回来两个 26 键滑行都关。
        assertFalse(raw().contains("glide_typing_v2"))
        assertFalse(raw().contains("glide_typing"))
        assertFalse(raw().contains(KeyboardInputPreferences.CHINESE_GLIDE_KEY))
        assertTrue(KeySlide.HANDWRITING in after.keySlides.chineseLetters)
        assertFalse(KeySlide.GLIDE in after.keySlides.chineseLetters)
        assertFalse(KeySlide.GLIDE in after.keySlides.otherLetters)
    }

    @Test fun openingChineseGlideClosesKeyboardHandwriting() {
        store(KeyboardInputPreferences().withKeyboardHandwriting(true))
        assertTrue(now().keyboardHandwriting)

        store(now().withChineseGlideTyping(true))
        assertTrue(now().chineseGlideTyping)
        assertFalse(now().keyboardHandwriting)
    }

    @Test fun openingEnglishGlideClosesKeyboardHandwriting() {
        store(KeyboardInputPreferences().withKeyboardHandwriting(true))

        store(now().withGlideTyping(true))
        assertTrue(now().glideTyping)
        assertFalse(now().keyboardHandwriting)
    }

    @Test fun closingEitherOneLeavesTheOtherAlone() {
        // 开着滑行时关掉滑行：手写保持关（不会因此被打开）。
        bothGlidesOn()
        store(now().withGlideTyping(false))
        assertFalse(now().glideTyping)
        assertFalse(now().keyboardHandwriting)
        store(now().withChineseGlideTyping(false))
        assertFalse(now().chineseGlideTyping)
        assertFalse(now().keyboardHandwriting)
        // 开着手写时关掉手写：两个滑行保持关（不会因此被打开）。
        store(now().withKeyboardHandwriting(true))
        store(now().withKeyboardHandwriting(false))
        assertFalse(now().keyboardHandwriting)
        assertFalse(now().glideTyping)
        assertFalse(now().chineseGlideTyping)
    }

    /** 九键那个开关管的是九键滑行，键盘手写在九键上不存在：开它不该关掉键盘手写，反之也一样。 */
    @Test fun nineKeyGlideDoesNotTouchKeyboardHandwriting() {
        store(KeyboardInputPreferences().withKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.HANDWRITING))
        store(now().withT9GlideTyping(true))
        assertTrue(now().t9GlideTyping)
        assertTrue(KeySlide.HANDWRITING in now().keySlides.chineseLetters)
        // 九键菜单里那个开关也一样（走 flipGesture，不走 shared 函数以外的路）。
        ToolbarButton.GLIDE.flipGesture(app, nine = true)
        assertFalse(now().t9GlideTyping)
        assertTrue(KeySlide.HANDWRITING in now().keySlides.chineseLetters)
        ToolbarButton.KEYBOARD_HANDWRITING.flipGesture(app, chinese = true, keyboard = SlideKeyboard.CHINESE_LETTERS)
        assertFalse(KeySlide.HANDWRITING in now().keySlides.chineseLetters)
        assertFalse(now().t9GlideTyping)
    }

    /** 工具栏、菜单上的开关按当前键盘各算各的，同一键盘上冲突的让位，别的键盘不受影响。 */
    @Test fun toolbarTogglesFollowTheSameRule() {
        bothGlidesOn()
        ToolbarButton.KEYBOARD_HANDWRITING.flipGesture(app, chinese = true, keyboard = SlideKeyboard.CHINESE_LETTERS)
        assertTrue(KeySlide.HANDWRITING in now().keySlides.chineseLetters)
        assertFalse(now().chineseGlideTyping)
        // 英文键盘的滑行和中文 26 键的手写分属两套键盘规则，开中文手写不清英文滑行。
        assertTrue(now().glideTyping)
        assertTrue(KeySlide.GLIDE in now().keySlides.otherLetters)

        ToolbarButton.GLIDE.flipGesture(app, keyboard = SlideKeyboard.OTHER_LETTERS)
        assertFalse(now().glideTyping)
        assertTrue(KeySlide.HANDWRITING in now().keySlides.chineseLetters)
        ToolbarButton.GLIDE.flipGesture(app, keyboard = SlideKeyboard.OTHER_LETTERS)
        assertTrue(now().glideTyping)
        assertTrue(KeySlide.HANDWRITING in now().keySlides.chineseLetters)

        // 中文 26 键上的「滑行输入」和手写抢同一个键盘的拖动，同一键盘上滑行顶掉手写。
        ToolbarButton.GLIDE.flipGesture(app, chinese = true, keyboard = SlideKeyboard.CHINESE_LETTERS)
        assertTrue(now().chineseGlideTyping)
        assertFalse(KeySlide.HANDWRITING in now().keySlides.chineseLetters)
        assertTrue(KeySlide.GLIDE in now().keySlides.chineseLetters)
        assertTrue(now().glideTyping)

        // 九键上的「滑行输入」不动 26 键手写。
        store(now().withKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.HANDWRITING))
        ToolbarButton.GLIDE.flipGesture(app, nine = true, keyboard = SlideKeyboard.T9)
        assertTrue(now().t9GlideTyping)
        assertTrue(KeySlide.HANDWRITING in now().keySlides.chineseLetters)
    }

    /** 旧版本、备份恢复留下的「两个都开」：保存时同一键盘上手写优先（中文 26 键让给手写），英文键盘的滑行不受影响。 */
    @Test fun savingLegacyBothOnStateConvergesToHandwriting() {
        KeyboardInputPreferences(handwriting = HandwritingPrefs(keyboardHandwriting = true), glide = GlidePrefs(glideTyping = true, chineseGlideTyping = true)).save(app)
        val after = now()
        assertTrue(after.keyboardHandwriting)
        assertTrue(KeySlide.HANDWRITING in after.keySlides.chineseLetters)
        assertTrue(KeySlide.HANDWRITING in after.keySlides.merged)
        assertFalse(KeySlide.GLIDE in after.keySlides.chineseLetters)
        assertFalse(after.chineseGlideTyping)
        // 英文键盘与中文键盘分开存，英文滑行不被中文手写清掉。
        assertTrue(after.glideTyping)
        assertTrue(KeySlide.GLIDE in after.keySlides.otherLetters)
    }
}
