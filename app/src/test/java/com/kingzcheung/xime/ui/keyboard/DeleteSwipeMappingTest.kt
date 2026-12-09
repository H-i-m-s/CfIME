package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 删除键上下滑绑哪个动作只有一份判定：主键盘删除键和表情面板右下角那个删除键都读它。
 * 以前表情面板自己又推了一遍方向，把分支写反了，上滑变成撤回（用户 11-28 真机发现）。
 */
class DeleteSwipeMappingTest {
    @Test
    fun upSwipeClearsOnlyWhenTheDeleteKeyIsReversed() {
        // 「反转上下滑方向」和「删除键单独反向」合出来的结论就是「上滑清空」。
        assertTrue("上滑清空时 deleteSwipeReversed 为真",
            KeyboardInputPreferences(gesture = InputGesturePrefs(reverseSymbolSwipe = true)).deleteSwipeReversed)
        assertTrue("两个开关一起打开又回到上滑撤回，所以这里不为真",
            !KeyboardInputPreferences(gesture = InputGesturePrefs(reverseSymbolSwipe = true), deleteKey = DeleteKeyPrefs(reverseDeleteSwipe = true)).deleteSwipeReversed)
    }

    @Test
    fun upSwipeClearsExactlyWhenTheMainKeyboardDoes() {
        // 主键盘删除键写死上滑清空、下滑撤回，deleteSwipeReversed 为真时不再对调。
        for (reversed in listOf(false, true)) {
            val mainKeyboardUp = if (reversed) "clear_all" else "undo_clear"
            val mainKeyboardDown = if (reversed) "undo_clear" else "clear_all"
            assertEquals("上滑", mainKeyboardUp, deleteSwipeKey(reversed, up = true))
            assertEquals("下滑", mainKeyboardDown, deleteSwipeKey(reversed, up = false))
        }
    }

    @Test
    fun theTwoSwitchesGiveEveryCombination() {
        data class Case(val symbol: Boolean, val delete: Boolean, val up: String)
        val cases = listOf(
            // 两个开关都关：上滑撤回。
            Case(symbol = false, delete = false, up = "undo_clear"),
            // 只开「反转上下滑方向」：上滑清空（用户真机就是这个状态，面板以前给成了撤回）。
            Case(symbol = true, delete = false, up = "clear_all"),
            // 只开「删除键单独反向」：和上一行同一个结论，上滑清空。
            Case(symbol = false, delete = true, up = "clear_all"),
            // 两个都开：又对调回来，上滑撤回。
            Case(symbol = true, delete = true, up = "undo_clear"),
        )
        for (case in cases) {
            val preferences = KeyboardInputPreferences(gesture = InputGesturePrefs(reverseSymbolSwipe = case.symbol), deleteKey = DeleteKeyPrefs(reverseDeleteSwipe = case.delete))
            assertEquals("反转=${case.symbol} 单独反向=${case.delete}",
                case.up, preferences.deleteSwipeUpKey)
            assertEquals("反转=${case.symbol} 单独反向=${case.delete} 上滑与下滑要相反",
                if (case.up == "clear_all") "undo_clear" else "clear_all", preferences.deleteSwipeDownKey)
        }
    }

    @Test
    fun everyCombinationBindsBothDirectionsAndOnlyThose() {
        for (symbol in listOf(false, true)) for (delete in listOf(false, true)) {
            val preferences = KeyboardInputPreferences(gesture = InputGesturePrefs(reverseSymbolSwipe = symbol), deleteKey = DeleteKeyPrefs(reverseDeleteSwipe = delete))
            assertEquals("上滑下滑只有清空和撤回两种，且不重样",
                setOf("clear_all", "undo_clear"),
                setOf(preferences.deleteSwipeUpKey, preferences.deleteSwipeDownKey))
        }
    }
}
