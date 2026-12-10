package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.LayoutKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 删除键这一下的三套规矩：手写逐份摘、摘空后同一次按下停住、拖动两步少两份。
 * 断言都落在纯逻辑上，不经过 Compose。
 */
class KeyboardHandwritingRulesTest {

    /**
     * 候选栏那份手写候选的替身：已定稿几份、有没有预览；落到删正文的次数单独记。
     * 与真队列一致：预览也算「有候选」，只有定稿的才算「已定稿」。
     */
    private class DeletePress(var confirmed: Int = 0, var preview: Boolean = false) {
        var bodyDeletes = 0
        private val layer = HandwritingDelete(
            hasCandidate = { confirmed > 0 || preview },
            deleteOne = { if (confirmed > 0) confirmed-- else preview = false },
        )

        /** 删除键的一次回报：点按一下，或按住连删里的一下。 */
        fun pressDelete() {
            if (!layer.backspace()) bodyDeletes++
        }

        fun release() = layer.release()

        fun drag() = steppedDeleteDrag { layer.backspace() }
    }

    @Test
    fun tappingDeleteTakesOneRecognisedCharacterAtATime() {
        val press = DeletePress(confirmed = 2)
        press.pressDelete()
        assertEquals(1, press.confirmed)
        press.pressDelete()
        assertEquals(0, press.confirmed)
        assertEquals("有手写时一下只摘一个字，不碰正文", 0, press.bodyDeletes)
    }

    @Test
    fun emptyingStopsTheSamePressAndTheNextPressDeletesText() {
        val press = DeletePress(confirmed = 1)
        press.pressDelete()
        assertEquals(0, press.confirmed)
        // 同一次按下里接着按（长按连删）：摘空以后停住，不落到正文
        press.pressDelete()
        press.pressDelete()
        assertEquals(0, press.bodyDeletes)
        // 抬手以后再按：恢复正常，删正文
        press.release()
        press.pressDelete()
        assertEquals(1, press.bodyDeletes)
    }

    @Test
    fun draggingTwoStepsTakesTwoCharactersAndStopsWhenEmpty() {
        val press = DeletePress(confirmed = 3)
        val drag = press.drag()
        drag.move(1)
        assertEquals(2, press.confirmed)
        drag.move(2)
        assertEquals(1, press.confirmed)
        // 再往下拖两三个：摘空以后停住，一次都不串到正文
        drag.move(5)
        assertEquals(0, press.confirmed)
        assertEquals(0, press.bodyDeletes)
        drag.finish()
    }

    /** 只有预览（写字快、停顿识别没跑出来）：整份作废，同一次按下也不落到正文。 */
    @Test
    fun previewOnlyInkIsDiscardedAndNeverReachesTheBody() {
        val press = DeletePress(preview = true)
        press.pressDelete()
        assertFalse(press.preview)
        assertEquals(0, press.confirmed)
        assertEquals(0, press.bodyDeletes)
        // 同一次按下接着按：预览已撤，这一步仍然吞掉
        press.pressDelete()
        assertEquals(0, press.bodyDeletes)
        // 抬手以后再按：恢复删正文
        press.release()
        press.pressDelete()
        assertEquals(1, press.bodyDeletes)
    }

    @Test
    fun deleteTargetPrefersStrokesThenHandwritingThenText() {
        assertEquals(DeleteKeyTarget.STROKE, deleteKeyTarget("一丨", hasHandwritingCandidate = true))
        assertEquals(DeleteKeyTarget.HANDWRITING, deleteKeyTarget("", hasHandwritingCandidate = true))
        assertEquals(DeleteKeyTarget.TEXT, deleteKeyTarget("", hasHandwritingCandidate = false))
    }

    @Test
    fun startingPinyinTakesHandwritingOutOfTheLoop() {
        // 攒着手写、没在组字：键盘手写接管
        assertTrue(keyboardHandwritingAllowed(true, composing = false, LayoutKind.ALPHABETIC, InputLanguage.CHINESE))
        // 一开始打拼音（进入组合）：不再接管 —— 界面层照这条结论清掉没确认的手写
        assertFalse(keyboardHandwritingAllowed(true, composing = true, LayoutKind.ALPHABETIC, InputLanguage.CHINESE))
        // 其他布局、关着开关时同样不接管
        assertFalse(keyboardHandwritingAllowed(true, composing = false, LayoutKind.T9, InputLanguage.CHINESE))
        assertFalse(keyboardHandwritingAllowed(false, composing = false, LayoutKind.ALPHABETIC, InputLanguage.ENGLISH))
    }
}
