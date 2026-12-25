package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 符号页点击值里，哪些是按键动作、哪些是上屏的字面符号。 */
class SymbolPanelKeyActionTest {
    @Test fun `delete clear undo space and enter are key actions`() {
        listOf("delete", "clear_all", "undo_clear", "space", "enter").forEach {
            assertTrue(it, isSymbolPanelKeyAction(it))
        }
    }

    @Test fun `printed symbols are committed as literal text`() {
        listOf("，", "。", "@", "（）", "（", "）", "℃", " ").forEach {
            assertFalse(it, isSymbolPanelKeyAction(it))
        }
    }
}
