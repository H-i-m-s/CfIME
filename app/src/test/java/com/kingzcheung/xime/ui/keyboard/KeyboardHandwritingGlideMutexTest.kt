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
        // 偏好里存的也是关：不是只在内存里的一份对象里关掉。
        assertFalse(raw().getBoolean("glide_typing_v2", true))
        assertFalse(raw().getBoolean("glide_typing", true))
        assertFalse(raw().getBoolean(KeyboardInputPreferences.CHINESE_GLIDE_KEY, true))
        assertTrue(raw().getBoolean(KeyboardInputPreferences.KEYBOARD_HANDWRITING_KEY, false))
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
        store(KeyboardInputPreferences().withKeyboardHandwriting(true))
        store(now().withT9GlideTyping(true))
        assertTrue(now().t9GlideTyping)
        assertTrue(now().keyboardHandwriting)
        // 九键菜单里那个开关也一样（走 flipGesture，不走 shared 函数以外的路）。
        ToolbarButton.GLIDE.flipGesture(app, now(), nine = true)
        assertFalse(now().t9GlideTyping)
        assertTrue(now().keyboardHandwriting)
        ToolbarButton.KEYBOARD_HANDWRITING.flipGesture(app, now())
        assertFalse(now().keyboardHandwriting)
        assertFalse(now().t9GlideTyping)
    }

    /** 工具栏、菜单上的开关和设置页改的是同一条规则，不能再有自己一套「只写自己的键」。 */
    @Test fun toolbarTogglesFollowTheSameRule() {
        bothGlidesOn()
        ToolbarButton.KEYBOARD_HANDWRITING.flipGesture(app, now())
        assertTrue(now().keyboardHandwriting)
        assertFalse(now().glideTyping)
        assertFalse(now().chineseGlideTyping)

        ToolbarButton.GLIDE.flipGesture(app, now())
        assertTrue(now().glideTyping)
        assertFalse(now().keyboardHandwriting)

        // 中文 26 键上的「滑行输入」同样关掉手写。
        store(now().withKeyboardHandwriting(true))
        ToolbarButton.GLIDE.flipGesture(app, now(), chinese = true)
        assertTrue(now().chineseGlideTyping)
        assertFalse(now().keyboardHandwriting)

        // 九键上的「滑行输入」不动手写。
        store(now().withKeyboardHandwriting(true))
        ToolbarButton.GLIDE.flipGesture(app, now(), nine = true)
        assertTrue(now().t9GlideTyping)
        assertTrue(now().keyboardHandwriting)
    }

    /** 旧版本、备份恢复留下的「两个都开」：整份保存时按手写优先收敛，和键盘上那条判据一致。 */
    @Test fun savingLegacyBothOnStateConvergesToHandwriting() {
        KeyboardInputPreferences(handwriting = HandwritingPrefs(keyboardHandwriting = true), glide = GlidePrefs(glideTyping = true, chineseGlideTyping = true)).save(app)
        val after = now()
        assertTrue(after.keyboardHandwriting)
        assertFalse(after.glideTyping)
        assertFalse(after.chineseGlideTyping)
    }
}
