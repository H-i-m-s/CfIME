package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickSendTransitionsTest {
    @Test fun everyOpeningTypesIntoTheFormText() {
        for (state in listOf(
            QuickSendTransitions.open(InputUIState()),
            QuickSendTransitions.open(InputUIState(), itemId = 7, text = "地址", code = "dz"),
            QuickSendTransitions.open(InputUIState(), text = "识别结果", ocr = true),
        )) {
            assertTrue(state.showQuickSendForm)
            assertEquals(InputTarget.QuickSend(code = false), state.inputTarget)
            assertEquals("换行", state.enterKeyText)
            assertFalse(state.kaomojiDraft)
            assertNull(state.quickSendFormError)
        }
        val edit = QuickSendTransitions.open(InputUIState(), itemId = 7, text = "地址", code = "dz")
        assertEquals(7L, edit.quickSendEditingItemId)
        assertEquals("dz", edit.quickSendEditingItemCode)
        assertFalse(edit.ocrDraft)
    }

    /** Closing an OCR draft or an edit leaves nothing of it for the next opening. */
    @Test fun closingLeavesTheSameStateWhateverWasOpen() {
        val fromOcr = QuickSendTransitions.close(
            QuickSendTransitions.codeFocus(QuickSendTransitions.open(InputUIState(), text = "x", ocr = true), true), "搜索")
        val fromEdit = QuickSendTransitions.close(QuickSendTransitions.open(InputUIState(), 3, "a", "b"), "搜索")
        val fromKaomoji = QuickSendTransitions.close(
            QuickSendTransitions.textFocus(QuickSendTransitions.open(InputUIState(), kaomoji = true), true), "搜索")
        assertEquals(fromOcr, fromEdit)
        assertEquals(fromOcr, fromKaomoji)
        assertEquals(InputTarget.Host, fromOcr.inputTarget)
        assertFalse(fromOcr.showQuickSendForm || fromOcr.ocrDraft)
        assertNull(fromOcr.quickSendEditingItemId)
        assertEquals("搜索", fromOcr.enterKeyText)
    }

    @Test fun focusMovesBetweenTextAndCode() {
        val open = QuickSendTransitions.open(InputUIState())
        val code = QuickSendTransitions.codeFocus(open, true)
        assertEquals(InputTarget.QuickSend(code = true), code.inputTarget)
        assertEquals("下一步", code.enterKeyText)
        val back = QuickSendTransitions.textFocus(code, true)
        assertEquals(InputTarget.QuickSend(code = false), back.inputTarget)
        assertEquals("换行", back.enterKeyText)
        // Leaving both fields keeps the form shown but types into the host again.
        val away = QuickSendTransitions.textFocus(back, false)
        assertTrue(away.showQuickSendForm)
        assertEquals(InputTarget.Host, away.inputTarget)
    }

    /** A kaomoji draft has no code or edit id, uses the return key, and keeps its flag as focus moves. */
    @Test fun kaomojiDraftIsItsOwnForm() {
        val open = QuickSendTransitions.open(InputUIState(), kaomoji = true)
        assertTrue(open.showQuickSendForm)
        assertTrue(open.kaomojiDraft)
        assertEquals("", open.quickSendEditingItemCode)
        assertEquals("", open.quickSendEditingItemText)
        assertNull(open.quickSendEditingItemId)
        assertFalse(open.ocrDraft)
        assertEquals("回车", open.enterKeyText)
        assertEquals(InputTarget.QuickSend(code = false), open.inputTarget)

        val away = QuickSendTransitions.textFocus(open, false)
        assertTrue(away.kaomojiDraft)
        assertEquals(InputTarget.Host, away.inputTarget)
        val back = QuickSendTransitions.textFocus(away, true)
        assertTrue(back.kaomojiDraft)
        assertEquals("回车", back.enterKeyText)
        assertEquals(InputTarget.QuickSend(code = false), back.inputTarget)

        val closed = QuickSendTransitions.close(back, "换行")
        assertFalse(closed.showQuickSendForm)
        assertFalse(closed.kaomojiDraft)
        assertFalse(closed.quickSendKaomojiDraft)
        assertEquals("", closed.quickSendEditingItemCode)
    }

    /** 保存失败的红字随表单存在：焦点切换保留，关闭或重新打开就清掉。 */
    @Test fun formErrorSurvivesFocusChangeAndClearsOnClose() {
        val open = QuickSendTransitions.open(InputUIState(), kaomoji = true)
        assertNull(open.quickSendFormError)
        val failed = QuickSendTransitions.withFormError(open, "请输入颜文字")
        assertEquals("请输入颜文字", failed.quickSendFormError)
        assertEquals("请输入颜文字", QuickSendTransitions.textFocus(failed, true).quickSendFormError)
        assertEquals("请输入颜文字", QuickSendTransitions.codeFocus(failed, true).quickSendFormError)
        val cleared = QuickSendTransitions.withFormError(failed, null)
        assertNull(cleared.quickSendFormError)
        assertNull(QuickSendTransitions.close(failed, "换行").quickSendFormError)
        assertNull(QuickSendTransitions.open(failed, kaomoji = true).quickSendFormError)
    }
}
