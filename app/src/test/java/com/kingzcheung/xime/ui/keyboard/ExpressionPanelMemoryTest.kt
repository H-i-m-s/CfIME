package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 面板记忆：插件页签的页码与滚动位置、复位清空、复位后回到内置表情页。 */
class ExpressionPanelMemoryTest {

    @Test
    fun `插件页签的分类页码读写`() {
        val memory = ExpressionPanelMemory()
        assertEquals(-1, memory.pluginPageAt("pets"))
        memory.rememberPluginPage("pets", 2)
        assertEquals(2, memory.pluginPageAt("pets"))
        // 别的页签不受影响，同一个页签可以改。
        assertEquals(-1, memory.pluginPageAt("misc"))
        memory.rememberPluginPage("pets", 0)
        assertEquals(0, memory.pluginPageAt("pets"))
    }

    @Test
    fun `插件页签的滚动位置读写，按页签和分类分开`() {
        val memory = ExpressionPanelMemory()
        assertNull(memory.pluginScrollAt("pets", 1))
        memory.rememberPluginScroll("pets", 1, 3, 40)
        assertEquals(3 to 40, memory.pluginScrollAt("pets", 1))
        // 同一个页签的别的分类、别的页签都读不到这一条。
        assertNull(memory.pluginScrollAt("pets", 0))
        assertNull(memory.pluginScrollAt("misc", 1))
        memory.rememberPluginScroll("misc", 1, 0, 7)
        assertEquals(0 to 7, memory.pluginScrollAt("misc", 1))
        assertEquals(3 to 40, memory.pluginScrollAt("pets", 1))
    }

    @Test
    fun `复位清空插件页签的两份存储`() {
        val memory = ExpressionPanelMemory()
        memory.rememberPluginPage("pets", 2)
        memory.rememberPluginScroll("pets", 2, 5, 9)
        memory.reset()
        assertEquals(-1, memory.pluginPageAt("pets"))
        assertNull(memory.pluginScrollAt("pets", 2))
        // 复位次数加一：面板照它重新读一遍记忆。
        assertEquals(1, memory.revision)
    }

    @Test
    fun `复位之后页签回到内置表情页`() {
        val memory = ExpressionPanelMemory()
        memory.tabId = "pets"
        memory.reset()
        assertEquals(EXPRESSION_TAB_EMOJI, memory.tabId)
    }
}
