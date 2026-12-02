package com.kingzcheung.xime.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyboardPanelMappingTest {
    @Test fun mainKeyboardItselfAndStrokeHaveNoPanelHeight() {
        assertNull(KeyboardPage.Main(MainType.FULL).panelForHeight())
        assertNull(KeyboardPage.Main(MainType.STROKE).panelForHeight())
    }

    @Test fun handwritingAndVoicePagesMapToTheirOwnPanel() {
        assertEquals(KeyboardPanel.handwriting, KeyboardPage.Main(MainType.HANDWRITING).panelForHeight())
        assertEquals(KeyboardPanel.voice, KeyboardPage.Main(MainType.VOICE).panelForHeight())
    }

    @Test fun numberAndCommonSymbolPagesMapToTheirOwnPanelWhoeverTheyReturnTo() {
        for (returnTo in MainType.entries) {
            assertEquals(KeyboardPanel.number_page, KeyboardPage.Panel(PanelType.NUMBER, returnTo).panelForHeight())
            assertEquals(KeyboardPanel.common_symbol_page, KeyboardPage.Panel(PanelType.COMMON_SYMBOL, returnTo).panelForHeight())
        }
    }

    @Test fun everyOverlayRouteMapsToItsOwnPanel() {
        val expected = listOf(
            OverlayRoute.Menu to KeyboardPanel.menu,
            OverlayRoute.Emoji to KeyboardPanel.emoji,
            OverlayRoute.Symbol to KeyboardPanel.symbol,
            OverlayRoute.Edit to KeyboardPanel.edit,
            OverlayRoute.SchemaList to KeyboardPanel.schema_list,
            OverlayRoute.Ocr to KeyboardPanel.ocr,
            OverlayRoute.ToolbarCustomize to KeyboardPanel.toolbar_arrange,
            OverlayRoute.ToolPanel to KeyboardPanel.plugin_panel,
            OverlayRoute.Clipboard() to KeyboardPanel.clipboard,
            OverlayRoute.SplitWords("文字") to KeyboardPanel.split_words,
        )
        for ((route, panel) in expected) {
            val page = KeyboardPage.Overlay(route, listOf(route), KeyboardPage.Main(MainType.FULL))
            assertEquals(panel, page.panelForHeight())
        }
        // 覆盖层 10 项加主键盘页 4 项，14 个面板都有页面能走到。
        val reached = expected.map { it.second }.toSet() + setOf(
            KeyboardPanel.handwriting, KeyboardPanel.voice, KeyboardPanel.number_page, KeyboardPanel.common_symbol_page,
        )
        assertEquals(KeyboardPanel.entries.toSet(), reached)
    }
}
