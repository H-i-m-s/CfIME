package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.settings.BuiltinLetterLayouts
import com.kingzcheung.xime.settings.CustomKeyboardLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第 5 批第 24 条：「自定义布局」页签能选到内置字母排列（Colemak 等），与用户布局共用 SCOPE_CUSTOM，
 * 选中后就能按布局编辑单键皮肤、尺寸圆角与滑动动作。
 */
class CustomLayoutStudioChoicesTest {
    @Test
    fun builtInLetterLayoutsAreSelectableNextToSavedLayouts() {
        val saved = CustomKeyboardLayout.fresh().copy(name = "我的布局")
        val choices = customLayoutStudioChoices(listOf(saved))
        assertEquals(listOf(saved.id) + BuiltinLetterLayouts.all.map { it.id }, choices.map { it.id })
        assertTrue(choices.any { it.id == "pinyin_colemak" && it.name == "Colemak" })
    }

    @Test
    fun savedCopyOfABuiltInLayoutReplacesThePreset() {
        val colemak = BuiltinLetterLayouts.find("pinyin_colemak")!!
        val adjusted = colemak.copy(redVowels = true)
        val choices = customLayoutStudioChoices(listOf(adjusted))
        assertEquals(1, choices.count { it.id == colemak.id })
        assertEquals(adjusted, choices.first { it.id == colemak.id })
        assertEquals(BuiltinLetterLayouts.all.size, choices.size)
    }
}
