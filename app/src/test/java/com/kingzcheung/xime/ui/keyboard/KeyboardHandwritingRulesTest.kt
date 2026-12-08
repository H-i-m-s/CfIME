package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.LayoutKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 删除键这一下的三套规矩：手写逐字摘、摘空后同一次按下停住、拖动两步少两个。
 * 断言都落在纯逻辑上，不经过 Compose。
 */
class KeyboardHandwritingRulesTest {

    /** 没确认的手写队列（还剩几个字）＋手写那一层删除；落到删正文的次数单独记。 */
    private class DeletePress(var pending: Int) {
        var bodyDeletes = 0
        private val layer = HandwritingDelete(remaining = { pending }, deleteOne = { pending-- })

        /** 删除键的一次回报：点按一下，或按住连删里的一下。 */
        fun pressDelete() {
            if (!layer.backspace()) bodyDeletes++
        }

        fun release() = layer.release()

        fun drag() = steppedDeleteDrag { layer.backspace() }
    }

    @Test
    fun tappingDeleteTakesOneRecognisedCharacterAtATime() {
        val press = DeletePress(pending = 2)
        press.pressDelete()
        assertEquals(1, press.pending)
        press.pressDelete()
        assertEquals(0, press.pending)
        assertEquals("有手写时一下只摘一个字，不碰正文", 0, press.bodyDeletes)
    }

    @Test
    fun emptyingStopsTheSamePressAndTheNextPressDeletesText() {
        val press = DeletePress(pending = 1)
        press.pressDelete()
        assertEquals(0, press.pending)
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
        val press = DeletePress(pending = 3)
        val drag = press.drag()
        drag.move(1)
        assertEquals(2, press.pending)
        drag.move(2)
        assertEquals(1, press.pending)
        // 再往下拖两三个：摘空以后停住，一次都不串到正文
        drag.move(5)
        assertEquals(0, press.pending)
        assertEquals(0, press.bodyDeletes)
        drag.finish()
    }

    @Test
    fun deleteTargetPrefersStrokesThenHandwritingThenText() {
        assertEquals(DeleteKeyTarget.STROKE, deleteKeyTarget("一丨", 2))
        assertEquals(DeleteKeyTarget.HANDWRITING, deleteKeyTarget("", 2))
        assertEquals(DeleteKeyTarget.TEXT, deleteKeyTarget("", 0))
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
