package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.keyboard.ToolbarButton
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 菜单里的键盘手写/笔画输入按当前这一键键盘读写，不拿别的键盘的开启状态去取反，也不改别的键盘。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LayoutGestureCurrentKeyboardTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun now() = KeyboardInputPreferences.read(app)
    private fun store(prefs: KeyboardInputPreferences) = prefs.save(app)

    @Test fun mergedHandwritingStartsFromItsOwnStateNotChinese26() {
        store(KeyboardInputPreferences().withKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.HANDWRITING))
        assertTrue(KeySlide.HANDWRITING in now().keySlides.chineseLetters)
        assertFalse(KeySlide.HANDWRITING in now().keySlides.merged)

        // 中文 26 开着时，合并键上的按钮仍应从「合并键自己没开」点成开，而不是被全局开启状态反成关。
        ToolbarButton.KEYBOARD_HANDWRITING.flipGesture(app, chinese = true, keyboard = SlideKeyboard.MERGED)
        assertTrue(KeySlide.HANDWRITING in now().keySlides.merged)
        assertTrue(KeySlide.HANDWRITING in now().keySlides.chineseLetters)

        ToolbarButton.KEYBOARD_HANDWRITING.flipGesture(app, chinese = true, keyboard = SlideKeyboard.MERGED)
        assertFalse(KeySlide.HANDWRITING in now().keySlides.merged)
        assertTrue(KeySlide.HANDWRITING in now().keySlides.chineseLetters)
    }

    @Test fun togglingHandwritingLeavesOtherKeyboardsAloneAndKeepsMutex() {
        store(KeyboardInputPreferences().withStrokeInput(true)
            .toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.GLIDE, true)
            .toggleKeySlide(SlideKeyboard.OTHER_LETTERS, KeySlide.GLIDE, true))
        assertTrue(now().strokeInput)
        assertTrue(KeySlide.GLIDE in now().keySlides.chineseLetters)
        assertTrue(KeySlide.GLIDE in now().keySlides.otherLetters)

        ToolbarButton.KEYBOARD_HANDWRITING.flipGesture(app, chinese = true, keyboard = SlideKeyboard.CHINESE_LETTERS)
        val after = now()
        assertTrue(KeySlide.HANDWRITING in after.keySlides.chineseLetters)
        assertFalse(KeySlide.GLIDE in after.keySlides.chineseLetters)
        assertFalse(after.strokeInput)
        // 英文键盘的滑行、合并键的手写不属于中文 26 键，不动。
        assertTrue(KeySlide.GLIDE in after.keySlides.otherLetters)
        assertFalse(KeySlide.HANDWRITING in after.keySlides.merged)
    }

    /** 笔画输入只与键盘手写互斥；滑行照旧留着（笔画输入只在有候选时接管那一笔，用户 12-22）。 */
    @Test fun strokeToggleOnlyClearsKeyboardsWhereStrokeInputApplies() {
        store(KeyboardInputPreferences().withKeyboardHandwriting(true)
            .toggleKeySlide(SlideKeyboard.OTHER_LETTERS, KeySlide.GLIDE, true)
            .toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.GLIDE, true)
            .toggleKeySlide(SlideKeyboard.T9, KeySlide.GLIDE, true))
        // 这里不测「手写与滑行互斥」的细节，只确认下面几个前提：合并键开着 Keyboard 手写，三类键盘开着滑行。
        // （中文 26 键开滑行会按冲突表关掉同一键盘上的手写，所以不要求它上面同时留着 Keyboard 手写。）
        assertTrue(KeySlide.HANDWRITING in now().keySlides.merged)
        assertTrue(KeySlide.GLIDE in now().keySlides.otherLetters)
        assertTrue(KeySlide.GLIDE in now().keySlides.chineseLetters)
        assertTrue(KeySlide.GLIDE in now().keySlides.t9)

        ToolbarButton.STROKE_INPUT.flipGesture(app, chinese = true, keyboard = SlideKeyboard.CHINESE_LETTERS)
        val after = now()
        assertTrue(after.strokeInput)
        assertFalse(KeySlide.HANDWRITING in after.keySlides.chineseLetters)
        // 滑行不再被笔画输入顶掉：没候选时那一笔归滑行。
        assertTrue(KeySlide.GLIDE in after.keySlides.chineseLetters)
        assertTrue(KeySlide.GLIDE in after.keySlides.t9)
        // 合并键与英文键盘不是笔画输入生效的键盘，保持原样。
        assertTrue(KeySlide.HANDWRITING in after.keySlides.merged)
        assertTrue(KeySlide.GLIDE in after.keySlides.otherLetters)

        ToolbarButton.STROKE_INPUT.flipGesture(app, chinese = true, keyboard = SlideKeyboard.CHINESE_LETTERS)
        assertFalse(now().strokeInput)
        assertTrue(KeySlide.HANDWRITING in now().keySlides.merged)
        assertTrue(KeySlide.GLIDE in now().keySlides.otherLetters)
    }
}
