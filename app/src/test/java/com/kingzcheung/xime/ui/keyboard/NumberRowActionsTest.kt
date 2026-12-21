package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.NumberRowAction
import org.junit.Assert.assertEquals
import org.junit.Test

class NumberRowActionsTest {
    @Test
    fun `dispatch routes every action type through the existing keyboard entry points`() {
        val input = mutableListOf<String>()
        val keyActions = mutableListOf<String>()
        val toolbarActions = mutableListOf<String>()
        val launchedApps = mutableListOf<Pair<String, String>>()
        val inputActions = KeyboardInputActions(
            onLetterSwipeAction = { keyActions += it },
            onToolbarAction = { toolbarActions += it },
            onLaunchApp = { packageName, label -> launchedApps += packageName to label },
        )

        dispatchNumberRowAction(NumberRowAction.None, { input += it }, inputActions)
        dispatchNumberRowAction(NumberRowAction.Text("，"), { input += it }, inputActions)
        dispatchNumberRowAction(NumberRowAction.KeyAction("undo"), { input += it }, inputActions)
        dispatchNumberRowAction(NumberRowAction.ToolbarAction("schema"), { input += it }, inputActions)
        dispatchNumberRowAction(NumberRowAction.LaunchApp("com.example.app", "示例"), { input += it }, inputActions)

        assertEquals(listOf("，"), input)
        assertEquals(listOf("undo"), keyActions)
        assertEquals(listOf("schema"), toolbarActions)
        assertEquals(listOf("com.example.app" to "示例"), launchedApps)
    }

    @Test
    fun `empty text and missing callbacks are ignored without throwing`() {
        val input = mutableListOf<String>()
        val inputActions = KeyboardInputActions()

        dispatchNumberRowAction(NumberRowAction.None, { input += it }, inputActions)
        dispatchNumberRowAction(NumberRowAction.Text(""), { input += it }, inputActions)
        dispatchNumberRowAction(NumberRowAction.KeyAction("undo"), { input += it }, inputActions)
        dispatchNumberRowAction(NumberRowAction.ToolbarAction("schema"), { input += it }, inputActions)
        dispatchNumberRowAction(NumberRowAction.LaunchApp("com.example.app"), { input += it }, inputActions)

        assertEquals(emptyList<String>(), input)
    }
}
